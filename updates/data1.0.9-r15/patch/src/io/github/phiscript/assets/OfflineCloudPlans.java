package io.github.phiscript.assets;

import static io.github.phiscript.root.UiDesign.words;
import android.content.Context;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/** One verified local file containing the published shards in the APK index's order. */
final class OfflineCloudPlans {
    static final String NAME="Phigros_Touch_Plans_4.2.0_v"+io.github.phiscript.input.PreparedTrajectory.VERSION+".zip";
    static final String SHARE_URL="https://share.feijipan.com/s/0hfX6hQd";
    private OfflineCloudPlans() {}

    static String packShareUrl(Context context){
        try{
            String share=CloudPlanSource.receipt(context).optString("feijipanShare",FeijipanSource.PLAN_SHARE);
            if(share.matches("[A-Za-z0-9]+"))return "https://share.feijipan.com/s/"+share;
        }catch(Exception ignored){ /* The installed index may still need a new signed release. */ }
        return FeijipanSource.PLAN_SHARE_URL;
    }

    /** Stable publisher links can be supplied in the existing "Import from a link" field. */
    static boolean isPublicPackUrl(java.net.URI link){
        String host=link.getHost(),path=link.getPath();
        if(host==null||path==null||!"https".equalsIgnoreCase(link.getScheme())||link.getUserInfo()!=null
                ||link.getPort()!=-1&&link.getPort()!=443||link.getRawQuery()!=null||link.getRawFragment()!=null)return false;
        host=host.toLowerCase(Locale.ROOT);
        return path.endsWith("/"+NAME)&&(host.equals("feijipan.com")||host.endsWith(".feijipan.com")
                ||host.equals("feejii.com")||host.endsWith(".feejii.com"));
    }

    /** The deterministic packer writes STORED entries with 30-byte local headers, ASCII names and no extras. */
    static byte[] readSharedRange(String url,long packBytes,int indexBytes,JSONArray shards,int number,
                                  long offset,int length,AtomicBoolean cancel)throws Exception {
        if(packBytes<=0||number<0||number>=shards.length()
                ||offset<0||length<=0||offset>shards.getJSONObject(number).getLong("bytes")-length)throw invalid();
        long start=30L+CloudPlanSource.INDEX.length()+indexBytes;
        int header=30+"phigros-plans-v1-000.bin".length();
        for(int i=0;i<number;i++)start+=header+shards.getJSONObject(i).getLong("bytes");
        return ChartDownload.exactRange(url,start+header+offset,length,packBytes,cancel);
    }

    private static File file(Context ctx,String indexHash){
        return new File(new File(ctx.getFilesDir(),"phigros-offline-plans-v"+io.github.phiscript.input.PreparedTrajectory.VERSION),indexHash+".bin");
    }

    static synchronized long installedBytes(Context context)throws Exception {
        File target=file(context,CloudPlanSource.indexHash(context));
        if(!target.exists())return 0;
        if(!target.isFile()||Files.isSymbolicLink(target.toPath())||
                !target.getCanonicalFile().equals(new File(new File(context.getFilesDir().getCanonicalFile(),
                "phigros-offline-plans-v"+io.github.phiscript.input.PreparedTrajectory.VERSION),target.getName())))throw invalid();
        return target.length();
    }

    static synchronized void removeInstalled(Context context,long confirmedSize)throws Exception {
        if(confirmedSize<=0||installedBytes(context)!=confirmedSize)throw invalid();
        Files.delete(file(context,CloudPlanSource.indexHash(context)).toPath());
    }

    private static final class PackageStream extends DigestInputStream {
        long bytes;
        final long limit;
        PackageStream(InputStream in,long limit) throws Exception {super(in,MessageDigest.getInstance("SHA-256"));this.limit=limit;}
        @Override public int read() throws IOException {
            int value=super.read();if(value>=0)count(1);return value;
        }
        @Override public int read(byte[] b,int off,int len) throws IOException {
            int n=super.read(b,off,len);if(n>0)count(n);return n;
        }
        private void count(int n)throws IOException {
            bytes+=n;
            if(bytes>limit)throw invalid();
        }
    }

    private static IOException invalid(){return new IOException(words("离线触点包不完整或校验失败，请重新选择完整的 ZIP。",
            "The offline touch pack is incomplete or failed verification. Select the complete ZIP again."));}

    private static boolean matches(MessageDigest digest,String hex){
        return sameDigest(digest.digest(),hex);
    }

    private static boolean sameDigest(byte[] bytes,String hex){
        if(hex.length()!=2*bytes.length)return false;
        for(int i=0;i<bytes.length;i++){
            int n=(Character.digit(hex.charAt(2*i),16)<<4)|Character.digit(hex.charAt(2*i+1),16);
            if(n!=(bytes[i]&255))return false;
        }
        return true;
    }

    static synchronized void install(Context ctx,InputStream input,AtomicBoolean cancel)throws Exception {
        JSONObject receipt=CloudPlanSource.receipt(ctx);
        long expectedBytes=receipt.getLong("packBytes");
        String expectedZip=receipt.getString("packSha256");
        try(PackageStream raw=new PackageStream(input,expectedBytes)){
            ChartDownload.check(cancel);
            String hash=CloudPlanSource.indexHash(ctx);
            JSONArray shards=CloudPlanSource.index(ctx).getJSONArray("shards");
            File target=file(ctx,hash),dir=target.getParentFile();
            if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException(words("无法创建离线触点目录","Could not create the offline touch directory"));
            File staging=new File(dir,hash+".importing");
            Map<String,Integer> numbers=new HashMap<>();long[] offsets=new long[shards.length()+1];
            for(int i=0;i<shards.length();i++){
                long size=shards.getJSONObject(i).getLong("bytes");
                if(size<1||size>32L*1024*1024)throw invalid();
                numbers.put(String.format(Locale.ROOT,"phigros-plans-v1-%03d.bin",i),i);
                offsets[i+1]=offsets[i]+size;
            }
            try{
                try(RandomAccessFile out=new RandomAccessFile(staging,"rw");
                    ZipInputStream zip=new ZipInputStream(new BufferedInputStream(raw,65536))){
                    out.setLength(0);
                    ZipEntry first=zip.getNextEntry();
                    if(first==null||first.isDirectory()||!CloudPlanSource.INDEX.equals(first.getName()))throw invalid();
                    MessageDigest indexDigest=MessageDigest.getInstance("SHA-256");
                    byte[] indexBlock=new byte[16384];int nIndex,totalIndex=0;
                    while((nIndex=zip.read(indexBlock))!=-1){
                        ChartDownload.check(cancel);totalIndex+=nIndex;
                        if(totalIndex>4*1024*1024)throw invalid();
                        indexDigest.update(indexBlock,0,nIndex);
                    }
                    if(totalIndex!=receipt.getInt("indexBytes")||!matches(indexDigest,hash))throw invalid();
                    zip.closeEntry();
                    Set<String> seen=new HashSet<>();byte[] buffer=new byte[65536];ZipEntry entry;
                    while((entry=zip.getNextEntry())!=null){
                        ChartDownload.check(cancel);
                        String name=entry.getName();Integer number=numbers.get(name);
                        if(entry.isDirectory()||!seen.add(name)||number==null)throw invalid();
                        JSONObject shard=shards.getJSONObject(number);
                        String expected=shard.getString("sha256");
                        long limit=shard.getLong("bytes");
                        out.seek(offsets[number]);
                        MessageDigest digest=MessageDigest.getInstance("SHA-256");long size=0;int n;
                        while((n=zip.read(buffer))!=-1){
                            ChartDownload.check(cancel);size+=n;if(size>limit)throw invalid();
                            digest.update(buffer,0,n);out.write(buffer,0,n);
                        }
                        if(size!=limit||!matches(digest,expected))throw invalid();
                        zip.closeEntry();
                    }
                    if(seen.size()!=shards.length()||out.length()!=offsets[shards.length()])throw invalid();
                    // The ZIP reader can stop at the central directory. Include every remaining byte in the package hash.
                    while(raw.read(buffer)!=-1)ChartDownload.check(cancel);
                    if(raw.bytes!=expectedBytes||!matches(raw.getMessageDigest(),expectedZip))throw invalid();
                    out.getFD().sync();
                }
                ChartDownload.check(cancel);
                Files.move(staging.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{staging.delete();}
        }
    }

    static byte[] read(Context ctx,String indexHash,JSONArray shards,int number,long offset,int length,String sha,AtomicBoolean cancel)throws Exception {
        File target=file(ctx,indexHash);
        if(!target.isFile())return null;
        long size=shards.getJSONObject(number).getLong("bytes");
        if(length<=0||offset<0||offset>size-length)throw invalid();
        long start=offset;
        for(int i=0;i<number;i++)start+=shards.getJSONObject(i).getLong("bytes");
        byte[] result=new byte[length];
        try(RandomAccessFile in=new RandomAccessFile(target,"r")){
            in.seek(start);
            for(int done=0;done<length;){
                ChartDownload.check(cancel);int n=in.read(result,done,Math.min(65536,length-done));
                if(n<0)throw invalid();done+=n;
            }
        }
        if(!io.github.phiscript.input.PreparedChartStore.digest(result).equals(sha))throw invalid();
        return result;
    }
}
