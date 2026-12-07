package io.github.phiscript.assets;

import static io.github.phiscript.root.UiDesign.words;
import android.content.Context;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.engine.Chart;
import io.github.phiscript.input.PreparedChartStore;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import org.json.JSONObject;

/** The APK pins the identity, range and digest of each server-generated touch archive. */
final class CloudPlanSource {
    static final String INDEX="phigros-cloud-plans-v1.json";
    private static JSONObject manifest;
    private static JSONObject updates;

    // The base index must stay byte-identical for legacy range downloads.
    private static synchronized JSONObject bundled(Context context,String key)throws Exception{
        if(updates==null){
            byte[] bytes=ExternalCharts.read(context.getAssets().open("phigros-cloud-delta-v1.json"),1024*1024);
            JSONObject delta=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            if(!index(context).getString("chartCommit").equals(delta.getString("baseCommit")))
                throw new IOException(words("触点更新版本不匹配","Incompatible touch update"));
            updates=delta.getJSONObject("entries");
        }
        return updates.optJSONObject(key);
    }
    private static String indexDigest;
    private static int indexBytes;
    private static volatile long driveUnavailableUntil;
    private static volatile long feijipanUnavailableUntil;

    private CloudPlanSource(){}

    static synchronized JSONObject index(Context context)throws Exception{
        if(manifest!=null)return manifest;
        try(InputStream input=context.getAssets().open(INDEX)){
            ByteArrayOutputStream output=new ByteArrayOutputStream();
            byte[] block=new byte[16384];int n;
            while((n=input.read(block))!=-1){
                if(output.size()+n>4*1024*1024)throw new IOException(words("云端谱库目录过大","Cloud chart index is too large"));
                output.write(block,0,n);
            }
            byte[] bytes=output.toByteArray();
            JSONObject result=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            if(result.getInt("version")!=1)throw new IOException(words("云端谱库版本不支持","Unsupported cloud chart index"));
            result.getJSONObject("entries");result.getJSONArray("shards");
            indexDigest=PreparedChartStore.digest(bytes);indexBytes=bytes.length;manifest=result;
            return result;
        }
    }
    static synchronized String indexHash(Context context)throws Exception{index(context);return indexDigest;}

    static Chart load(Context context,JSONObject entry,String feijipanPack,AtomicBoolean cancel)throws Exception{
        ChartDownload.check(cancel);
        boolean publicShards=FeijipanSource.PLAN_SHARE_URL.equals(feijipanPack);
        if(!feijipanPack.isEmpty()&&!publicShards&&!OfflineCloudPlans.SHARE_URL.equals(feijipanPack)
                &&!OfflineCloudPlans.isPublicPackUrl(new java.net.URI(feijipanPack)))
            throw new IOException(words("小飞机触点直链无效","Invalid Feijipan touch pack link"));
        JSONObject index=index(context);
        String key=entry.getString("sha1");
        JSONObject plan=index.getJSONObject("entries").optJSONObject(key);
        boolean local=plan==null;
        if(local)plan=bundled(context,key);
        if(plan==null)throw new IOException(words("这张谱面没有对应的云端触点，请在 Swordalt 谱库准备谱面。",
                "No published touch track matches this chart. Prepare it in the Swordalt library."));
        String fingerprint=plan.getString("fingerprint");
        if(!fingerprint.matches("[0-9a-f]{64}"))throw new IOException(words("云端谱面指纹无效","Invalid cloud chart fingerprint"));
        try{return PreparedChartStore.openPlayback(context,fingerprint,16.0/9,false);}
        catch(IOException unavailable){ChartDownload.check(cancel);}

        PreparedChartStore.checkCloudProfile(context);
        int length=plan.getInt("length"),size=plan.getInt("bytes");

        String sha=plan.getString("sha256");
        if(size<=0||size>65*1024*1024||!sha.matches("[0-9a-f]{64}"))
            throw new IOException(words("云端谱面校验信息无效","Invalid cloud chart verification data"));
        if(local){
            if(length<=0||length>16*1024*1024||!key.matches("[0-9a-f]{40}"))throw new IOException("Invalid touch update");
            byte[] data=ExternalCharts.read(context.getAssets().open("touch-"+key+".bin"),length);
            if(data.length!=length)throw new IOException("Truncated touch update");
            verifyMember(data,sha);
            return install(context,fingerprint,data,size,cancel);
        }
        long offset=plan.getLong("offset");
        int number=plan.getInt("shard");
        JSONObject shard=index.getJSONArray("shards").getJSONObject(number);
        String id=shard.optString("drive");
        byte[] bytes=null;
        try{bytes=OfflineCloudPlans.read(context,indexDigest,index.getJSONArray("shards"),number,offset,length,sha,cancel);}
        catch(IOException failed){
            ChartDownload.check(cancel);
            RuntimeState.INSTANCE.log(words("本地触点分片损坏，请重新导入离线包。正在尝试在线下载。",
                    "The local touch shard is damaged. Reimport the offline pack. Trying an online copy."));
        }
        RuntimeState.INSTANCE.log((bytes==null?words("下载演奏时间轴与触点：","Downloading timeline and touches: "):
                words("读取离线时间轴与触点：","Reading offline timeline and touches: "))+entry.getString("title")+" / "+entry.getString("difficulty"));
        if(bytes==null&&!feijipanPack.isEmpty()){
            long retry=feijipanUnavailableUntil;
            if(!publicShards||retry==0||System.nanoTime()-retry>=0){
                try{
                    byte[] member=publicShards?FeijipanSource.planRange(number,offset,length,shard.getLong("bytes"),cancel)
                        :OfflineCloudPlans.readSharedRange(feijipanPack,indexDigest,indexBytes,index.getJSONArray("shards"),number,offset,length,cancel);
                    verifyMember(member,sha);
                    bytes=member;
                    RuntimeState.INSTANCE.log(words("已从小飞机网盘读取该难度的触点。","Loaded this difficulty's touch data from Feijipan."));
                }catch(IOException unavailable){
                    ChartDownload.check(cancel);
                    RuntimeState.INSTANCE.log(words("小飞机网盘读取失败：","Feijipan read failed: ")+unavailable.getMessage());
                    if(publicShards)feijipanUnavailableUntil=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
                }
            }
            if(bytes==null)RuntimeState.INSTANCE.log(words("小飞机网盘未提供可用的触点分段，正在从 GitHub 镜像下载该难度。","Feijipan did not provide a usable chart range. Downloading this difficulty from the GitHub mirror."));
        }
        long retryAfter=driveUnavailableUntil;
        if(bytes==null&&feijipanPack.isEmpty()&&id.matches("[a-zA-Z0-9_-]{10,128}")&&(retryAfter==0||System.nanoTime()-retryAfter>=0)){
            try{
                bytes=download("https://drive.usercontent.google.com/download?export=download&confirm=t&id="+id,offset,length,sha,cancel);
            }catch(IOException failure){
                ChartDownload.check(cancel);
                driveUnavailableUntil=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
                RuntimeState.INSTANCE.log(words("Google 云盘暂时不可用，正在使用 GitHub 镜像。","Google Drive is unavailable. Trying the GitHub mirror."));
            }
        }
        if(bytes==null)bytes=download(shard.getString("github"),offset,length,sha,cancel);
        return install(context,fingerprint,bytes,size,cancel);
    }

    private static Chart install(Context context,String fingerprint,byte[] bytes,int size,AtomicBoolean cancel)throws Exception{
        ChartDownload.check(cancel);
        try(InputStream input=new GZIPInputStream(new ByteArrayInputStream(bytes))){
            Chart chart=PreparedChartStore.installCloud(context,fingerprint,input,size,cancel);
            ChartDownload.check(cancel);
            return chart;
        }
    }

    private static byte[] download(String url,long offset,int length,String sha,AtomicBoolean cancel)throws IOException{
        byte[] bytes=ChartDownload.range(url,offset,length,cancel);
        verifyMember(bytes,sha);
        return bytes;
    }
    private static void verifyMember(byte[] bytes,String sha)throws IOException{
        if(!PreparedChartStore.digest(bytes).equals(sha))throw new IOException(words("云端触点分段校验失败","Cloud touch archive checksum mismatch"));
    }
}
