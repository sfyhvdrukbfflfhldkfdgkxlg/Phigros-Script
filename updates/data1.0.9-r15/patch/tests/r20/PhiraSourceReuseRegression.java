package io.github.phiscript.input;

import android.content.Context;
import android.net.Uri;
import io.github.phiscript.AppSettings;
import io.github.phiscript.assets.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.json.JSONArray;
import org.json.JSONObject;
import kotlin.Unit;

/** Exercises both the real R15 decoder hook and the optional source hints. */
public final class PhiraSourceReuseRegression {
    private static int checks;
    private static void check(boolean condition,String message){
        checks++;
        if(!condition)throw new AssertionError(message);
    }
    private static byte[] utf8(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static JSONObject json(Path file)throws Exception{
        return new JSONObject(new String(Files.readAllBytes(file),StandardCharsets.UTF_8));
    }
    private static PhiraLibrary load(Context c,File...files){
        List<Uri> uris=new ArrayList<>();
        for(File file:files)uris.add(Uri.fromFile(file));
        return PhiraLibrary.Companion.importFiles(c,uris,s->Unit.INSTANCE);
    }
    private static File pack(File path,byte[] source,String name)throws Exception{
        try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(path))){
            zip.putNextEntry(new ZipEntry("chart.json"));zip.write(source);zip.closeEntry();
            zip.putNextEntry(new ZipEntry("info.txt"));
            zip.write(utf8("#\nName: "+name+"\nLevel: IN Lv.13\nChart: chart.json\n"));zip.closeEntry();
        }
        return path;
    }
    private static void batch()throws Exception{
        Context.root=Files.createTempDirectory("phira-input-batch").toFile();
        Context c=new Context();TapMod.init(c);
        JSONObject chart=json(Paths.get("patch/tests/r17/fixtures/pgr_v3_multihold.json"));
        File a=new File(c.getCacheDir(),"a.pez"),b=new File(c.getCacheDir(),"b.pez");
        pack(a,utf8(chart.put("offset",0).toString()),"Cache Alpha");
        pack(b,utf8(chart.put("offset",.125).toString()),"Cache Beta");
        Path root=c.getFilesDir().toPath().resolve("phira");
        Path index=root.resolve("index.json");
        PhiraLibrary current=load(c,a,b);
        JSONArray entries=json(index).getJSONArray("entries");
        check(entries.length()==2&&current.getEntries().size()==2,"batch index");
        for(int i=0;i<entries.length();i++){
            JSONObject row=entries.getJSONObject(i);
            check(row.getString("sourceV1").matches("[0-9a-f]{64}"),"missing source signature");
            String id=row.getString("id");
            check(PreparedChartStore.digest(Files.readAllBytes(root.resolve("charts/"+id+".json"))).equals(row.getString("sha256")),"wrong native source");
        }
        check(!entries.getJSONObject(0).getString("sourceV1").equals(entries.getJSONObject(1).getString("sourceV1")),"shared signature");
        // A cold decode populates ImportCache. A verified hit returns the
        // same data without constructing a second Chart or using stale state.
        byte[] archive=Files.readAllBytes(a.toPath());
        PhiraImportDecoder decoder=PhiraImportDecoder.INSTANCE;
        ImportCache.clear();
        PhiraImportData decoded=decoder.decode(new ByteArrayInputStream(archive),a.getName());
        check(ImportCache.takeChart()!=null,"cold decoder did not parse");
        ImportCache.clear();
        PhiraSourceReuse reuse=new PhiraSourceReuse(c,current.getEntries());
        java.lang.reflect.Method method=PhiraImportDecoder.class.getMethod("decodeCached",InputStream.class,String.class,PhiraSourceReuse.class);
        PhiraImportData restored=(PhiraImportData)method.invoke(decoder,new ByteArrayInputStream(archive),a.getName(),reuse);
        check(ImportCache.takeChart()==null,"unchanged native import reparsed the chart");
        check(restored.getNormalizedJson().equals(decoded.getNormalizedJson())&&restored.getTitle().equals(decoded.getTitle())
                &&restored.getLevel().equals(decoded.getLevel())&&restored.getAspectRatio()==decoded.getAspectRatio()
                &&restored.getForceAspectRatio()==decoded.getForceAspectRatio(),"cold and warm native results differ");
        ImportCache.clear();
        GesturePlan.clearPrepared();
        check(load(c,b,a).getEntries().size()==2,"repeat batch");
        for(int i=0;i<entries.length();i++){
            JSONObject row=entries.getJSONObject(i);
            String id=row.getString("id");
            check(PhiraLibrary.Companion.restore(c).load(id,row.getString("level"))!=null,"verified load after repeat");
        }
        pack(a,utf8(chart.put("offset",.25).toString()),"Cache Gamma");
        PhiraLibrary changed=load(c,a);
        check(changed.getEntries().stream().anyMatch(row->row.getTitle().equals("Cache Gamma")),"file replacement with identical name");
        JSONArray next=json(index).getJSONArray("entries");
        check(next.length()==3,"changed content must not use stale normalized JSON");
        for(int i=0;i<next.length();i++)check(next.getJSONObject(i).has("sourceV1"),"unchanged entry lost reuse key");
        JSONObject legacy=json(index);
        for(int i=0;i<next.length();i++)legacy.getJSONArray("entries").getJSONObject(i).remove("sourceV1");
        Files.write(index,utf8(legacy.toString()));
        check(load(c,b).getEntries().size()==3,"legacy fallback");
        JSONArray after=json(index).getJSONArray("entries");int count=0;
        for(int i=0;i<after.length();i++)if(after.getJSONObject(i).has("sourceV1"))count++;
        check(count==1,"only refreshed sources should have a key");
    }
    private static void direct()throws Exception{
        Context.root=Files.createTempDirectory("phira-source-hint").toFile();
        Context c=new Context();
        TapMod.init(c);
        Path root=c.getFilesDir().toPath().resolve("phira"), index=root.resolve("index.json");
        byte[] bytes=Files.readAllBytes(Paths.get("patch/tests/r17/fixtures/pgr_v3_multihold.json"));
        File file=pack(new File(c.getCacheDir(),"single.pez"),bytes,"Repeat Source");
        PhiraLibrary library=load(c,file);
        JSONObject manifest=json(index);
        JSONObject row=manifest.getJSONArray("entries").getJSONObject(0);
        String id=row.getString("id"),key=row.getString("sourceV1");
        Path saved=root.resolve("charts/"+id+".json");
        byte[] normalized=Files.readAllBytes(saved);
        Map<String,String> meta=new LinkedHashMap<>();
        meta.put("name","Repeat Source");meta.put("level","IN Lv.13");
        Map<String,byte[]> files=new LinkedHashMap<>();
        files.put("chart.json",bytes);files.put("areas.json",utf8("[]"));
        List<?> old=library.getEntries();
        PhiraSourceReuse fresh=new PhiraSourceReuse(c,old);
        check(fresh.lookup(bytes,meta,"chart.json",files)==null,"cannot reuse a different package");
        fresh.remember(id);
        fresh.annotate(manifest);
        check(!key.equals(row.getString("sourceV1")),"key must include the external data");
        Files.write(index,utf8(manifest.toString()));
        PhiraSourceReuse cache=new PhiraSourceReuse(c,old);
        PhiraImportData hit=cache.lookup(bytes,meta,"chart.json",files);
        check(hit!=null&&hit.getTitle().equals(row.getString("title"))&&hit.getLevel().equals(row.getString("level")),"matching import did not reuse metadata");
        check(Arrays.equals(utf8(hit.getNormalizedJson()),normalized),"reused JSON mismatch");
        check(hit.getForceAspectRatio()==row.getBoolean("forceAspectRatio")&&hit.getAspectRatio()==row.getDouble("aspectRatio"),"reused aspect mismatch");
        check(cache.lookup(bytes,meta,"other.json",files)==null,"changed selected chart");
        meta.put("offset","0.5");
        check(cache.lookup(bytes,meta,"chart.json",files)==null,"changed offset");
        meta.remove("offset");files.put("areas.json",utf8("{}"));
        check(cache.lookup(bytes,meta,"chart.json",files)==null,"same-size sidecar changed");
        files.put("areas.json",utf8("[]"));
        bytes[bytes.length/2]^=1;
        check(cache.lookup(bytes,meta,"chart.json",files)==null,"same-size chart changed");
        bytes[bytes.length/2]^=1;
        check(cache.lookup(bytes,meta,"chart.json",files)!=null,"restored package missed");
        check(new PhiraSourceReuse(c,Collections.emptyList()).lookup(bytes,meta,"chart.json",files)==null,"ignore an unverified library");
        byte[] bad=normalized.clone();bad[10]^=1;
        Files.write(saved,bad);
        check(cache.lookup(bytes,meta,"chart.json",files)==null,"corrupt saved JSON");
        Files.write(saved,new byte[0]);
        check(cache.lookup(bytes,meta,"chart.json",files)==null,"truncated saved JSON");
        Files.delete(saved);
        check(cache.lookup(bytes,meta,"chart.json",files)==null,"deleted saved JSON");
        Files.write(saved,normalized);
        String signature=row.getString("sourceV1");
        for(String property:Arrays.asList("title","level","sha256","id","sourceV1")){
            Object original=row.get(property);
            row.put(property,"sourceV1".equals(property)?key:"changed");
            Files.write(index,utf8(manifest.toString()));
            check(new PhiraSourceReuse(c,old).lookup(bytes,meta,"chart.json",files)==null,"invalid field "+property);
            row.put(property,original);
        }
        check(signature.equals(row.getString("sourceV1")),"test fixture restoration");
        Files.write(index,utf8("broken"));
        check(new PhiraSourceReuse(c,old).lookup(bytes,meta,"chart.json",files)==null,"bad index");
        Files.write(index,utf8(manifest.toString()));
        try{
            Path original=saved.resolveSibling("renamed.json");
            Files.move(saved,original);
            Files.createSymbolicLink(saved,original);
            check(cache.lookup(bytes,meta,"chart.json",files)==null,"symlink followed");
        }catch(IOException|UnsupportedOperationException|SecurityException unavailable){/* optional OS support */}
    }
    public static void main(String[]args)throws Exception{
        AppSettings.values.clear();
        AppSettings.smart=AppSettings.catchDrags=AppSettings.flicks=AppSettings.combos=true;
        AppSettings.edges=AppSettings.inward=false;
        AppSettings.values.put("tapmod_enabled","false");
        AppSettings.values.put("tap_noise_avoid","true");
        batch();direct();
        System.out.println("PASS "+checks+" Phira source reuse, changed packages, integrity, deletion and legacy checks");
    }
}
