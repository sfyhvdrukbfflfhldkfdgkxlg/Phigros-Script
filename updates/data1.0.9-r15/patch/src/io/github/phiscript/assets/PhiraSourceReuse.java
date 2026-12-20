package io.github.phiscript.assets;

import android.content.Context;
import io.github.phiscript.input.ImportCache;
import io.github.phiscript.input.PreparedChartStore;
import io.github.phiscript.root.PhiraImportControl;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One native import invocation. A repeat may reuse a verified normalized
 * source, but must still merge and commit it and check the device plan.
 * No paths, input bytes or extra files are stored in the optional index hint.
 */
public final class PhiraSourceReuse {
    // Change this key when the normalization rules change. Unknown or missing
    // hints, including older indexes, always follow the full decoder.
    static final String KEY="sourceV1";
    private static final int MAX_INDEX=256*1024, MAX_JSON=64*1024*1024;
    private final File root;
    private final Map<String,JSONObject> records=new HashMap<>();
    private final Map<String,String> keys=new HashMap<>();
    private String pending;

    public PhiraSourceReuse(Context context,List<?> restored) {
        File base=context.getFilesDir();
        try{base=base.getCanonicalFile();}catch(IOException|SecurityException ignored){}
        root=new File(base,"phira");
        if(restored==null||restored.isEmpty()||restored.size()>64)return;
        // Called inside the companion's monitor immediately after restore().
        // Only use the committed file which restore validated.
        try {
            File index=new File(root,"index.json");
            int length=(int)index.length();
            if(length<=0||length>MAX_INDEX)return;
            JSONObject data=new JSONObject(new String(read(index,length),StandardCharsets.UTF_8));
            if(data.getInt("version")!=1)return;
            JSONArray rows=data.getJSONArray("entries");
            if(rows.length()!=restored.size())return;
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                String key=row.optString(KEY,"");
                if(!hash(key))continue;
                String id=row.getString("id");
                if(!hash(id)||!id.equals(identity(row)))continue;
                records.put(id,row);
                keys.put(id,key);
            }
        } catch(CancellationException stopped) {
            throw stopped;
        } catch(IOException|JSONException|SecurityException ignored) {
            records.clear();
            keys.clear();
        }
    }

    private static boolean hash(String value) {
        if(value==null||value.length()!=64)return false;
        for(int i=0;i<64;i++){
            char c=value.charAt(i);
            if(!(c>='0'&&c<='9'||c>='a'&&c<='f'))return false;
        }
        return true;
    }
    private static String bind(String source,String id){
        // A copied or misassociated hint must not select another chart.
        return PreparedChartStore.digest((source+id).getBytes(StandardCharsets.US_ASCII));
    }
    private static String identity(JSONObject row)throws JSONException {
        return PreparedChartStore.digest((row.getString("title")+'\0'+row.getString("level")+'\0'
                +row.getString("sha256")+'\0'+row.getBoolean("forceAspectRatio")+'\0'
                +row.getDouble("aspectRatio")).getBytes(StandardCharsets.UTF_8));
    }
    private static byte[] read(File file,int expected)throws IOException {
        if(Files.isSymbolicLink(file.toPath())||Files.isSymbolicLink(file.getParentFile().toPath())
                ||!file.isFile()||file.length()!=expected||!file.getCanonicalFile().equals(file.getAbsoluteFile()))
            throw new IOException("Chart file changed");
        try(FileInputStream stream=new FileInputStream(file)){
            byte[] out=new byte[expected];
            int pos=0;
            while(pos<out.length){
                PhiraImportControl.check();
                int n=stream.read(out,pos,Math.min(out.length-pos,65536));
                if(n<=0)throw new IOException("Short chart file");
                pos+=n;
            }
            if(stream.read()!=-1)throw new IOException("Chart file grew");
            return out;
        }
    }
    private static void integer(MessageDigest d,int n){
        d.update((byte)(n>>>24));d.update((byte)(n>>>16));d.update((byte)(n>>>8));d.update((byte)n);
    }
    private static void bytes(MessageDigest d,byte[] value){
        integer(d,value.length);
        for(int i=0;i<value.length;i+=65536){
            PhiraImportControl.check();
            d.update(value,i,Math.min(65536,value.length-i));
        }
    }
    private static void text(MessageDigest d,String value){
        // Preserve exact UTF-16 units, even if a provider supplied a malformed name.
        if(value==null){integer(d,-1);return;}
        integer(d,value.length());
        for(int i=0;i<value.length();i++){
            char ch=value.charAt(i);d.update((byte)(ch>>>8));d.update((byte)ch);
        }
    }
    private static String sourceKey(byte[] source,Map<String,String> meta,String chosen,Map<String,byte[]> files){
        MessageDigest d;
        try{d=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException missing){throw new AssertionError(missing);}
        text(d,KEY);text(d,chosen);
        bytes(d,source);
        integer(d,meta.size());
        for(Map.Entry<String,String> e:meta.entrySet()){
            text(d,e.getKey());text(d,e.getValue());
        }
        // Include the complete bounded map in decoder order. External areas
        // and chart selection can change without changing the chart JSON.
        integer(d,files.size());
        for(Map.Entry<String,byte[]> e:files.entrySet()){
            text(d,e.getKey());
            if(e.getValue()==source)integer(d,-1);
            else bytes(d,e.getValue());
        }
        return PreparedChartStore.digest(d.digest());
    }

    /** Called after the native archive checks and chart selection, before parsing. */
    public PhiraImportData lookup(byte[] source,Map<String,String> meta,String chosen,Map<String,byte[]> files) {
        pending=sourceKey(source,meta,chosen,files);
        JSONObject row=null;
        for(Map.Entry<String,JSONObject> entry:records.entrySet()){
            String id=entry.getKey();
            if(bind(pending,id).equals(entry.getValue().optString(KEY,""))){
                row=entry.getValue();
                break;
            }
        }
        if(row==null)return null;
        try {
            int length=row.getInt("bytes");
            if(length<=0||length>MAX_JSON)return null;
            byte[] json=read(new File(new File(root,"charts"),row.getString("id")+".json"),length);
            if(!PreparedChartStore.digest(json).equals(row.getString("sha256")))return null;
            PhiraImportControl.check();
            ImportCache.clear();
            return new PhiraImportData(row.getString("title"),row.getString("level"),
                    new String(json,StandardCharsets.UTF_8),row.getBoolean("forceAspectRatio"),row.getDouble("aspectRatio"));
        } catch(CancellationException stopped) {
            throw stopped;
        } catch(IOException|JSONException|SecurityException ignored) {
            return null;
        }
    }
    public void remember(String id){
        if(pending!=null)keys.put(id,bind(pending,id));
        pending=null;
    }
    /** Update only the rows surviving the native merge. The normal AtomicFile
     * commit also publishes these hints. Never enlarge an overfull index. */
    public void annotate(JSONObject index)throws JSONException {
        JSONArray rows=index.getJSONArray("entries");
        if(index.toString().getBytes(StandardCharsets.UTF_8).length>MAX_INDEX-96*rows.length())return;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String key=keys.get(row.getString("id"));
            if(key!=null)row.put(KEY,key);
        }
    }
}
