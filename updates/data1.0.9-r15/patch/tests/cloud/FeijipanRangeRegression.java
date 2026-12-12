package io.github.phiscript.assets;

import io.github.phiscript.input.PreparedChartStore;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONObject;

/** Serve the real ZIP as a range-capable HTTPS origin without relying on a provider's test account. */
public final class FeijipanRangeRegression {
    private static RandomAccessFile pack;
    private static java.lang.reflect.Method reader;
    private static boolean lengthPinned;
    private static int status=206;
    private static long served, advertised;
    private static final AtomicBoolean CANCEL=new AtomicBoolean(false);

    private static HttpURLConnection response(URL url){
        return new HttpURLConnection(url){
            long first,last;
            public int getResponseCode(){
                String range=getRequestProperty("Range");
                if(range==null||!range.matches("bytes=[0-9]+-[0-9]+"))throw new AssertionError("No exact Range");
                String[] limits=range.substring(6).split("-");
                first=Long.parseLong(limits[0]);last=Long.parseLong(limits[1]);return status;
            }
            public String getContentType(){return "application/octet-stream";}
            public String getHeaderField(String key){return key.equals("Content-Range")?"bytes "+first+"-"+last+"/"+advertised:null;}
            public long getContentLengthLong(){return last-first+1;}
            public InputStream getInputStream()throws IOException{
                if(status!=206||advertised!=pack.length())throw new AssertionError("Unusable HTTP response body was consumed");
                byte[] bytes=new byte[(int)(last-first+1)];
                pack.seek(first);pack.readFully(bytes);served+=bytes.length;
                return new ByteArrayInputStream(bytes);
            }
            public void connect(){} public void disconnect(){} public boolean usingProxy(){return false;}
        };
    }
    private static byte[] read(String hash,int indexBytes,JSONArray shards,JSONObject plan)throws Exception{
        try{
            // This regression runs against the current APK and frozen historical APKs.
            Object identity = lengthPinned ? (Object)Long.valueOf(pack.length()) : hash;
            return (byte[])reader.invoke(null,OfflineCloudPlans.SHARE_URL,identity,indexBytes,shards,
                    plan.getInt("shard"),plan.getLong("offset"),plan.getInt("length"),CANCEL);
        }catch(java.lang.reflect.InvocationTargetException wrapped){
            if(wrapped.getCause() instanceof IOException)throw (IOException)wrapped.getCause();
            throw wrapped;
        }
    }
    public static void main(String[] args)throws Exception{
        URL.setURLStreamHandlerFactory(protocol->new URLStreamHandler(){
            protected URLConnection openConnection(URL url){return response(url);}
        });
        try(ZipFile zip=new ZipFile(args[0]);RandomAccessFile archive=new RandomAccessFile(args[0],"r")){
            pack=archive;advertised=pack.length();
            byte[] index=ExternalCharts.read(zip.getInputStream(zip.getEntry(CloudPlanSource.INDEX)),4*1024*1024);
            String hash=PreparedChartStore.digest(index);
            JSONObject metadata=new JSONObject(new String(index,"UTF-8")),entries=metadata.getJSONObject("entries");
            lengthPinned=metadata.optInt("trajectoryVersion")>=4;
            reader=OfflineCloudPlans.class.getDeclaredMethod("readSharedRange",String.class,lengthPinned?long.class:String.class,
                    int.class,JSONArray.class,int.class,long.class,int.class,AtomicBoolean.class);
            reader.setAccessible(true);
            JSONArray shards=metadata.getJSONArray("shards");
            Iterator<String> keys=entries.keys();
            long expected=0; int count=0; JSONObject plan=null;
            while(keys.hasNext()){
                plan=entries.getJSONObject(keys.next());
                byte[] bytes=read(hash,index.length,shards,plan);
                if(!PreparedChartStore.digest(bytes).equals(plan.getString("sha256")))throw new AssertionError("Incorrect chart member");
                expected+=plan.getInt("length");count++;
            }
            if(count!=1065||expected!=served||plan==null)throw new AssertionError("Missing or excessive range requests");
            status=200;
            try{read(hash,index.length,shards,plan);throw new AssertionError("Accepted full-file response");}catch(IOException correct){}
            status=206;advertised--;
            try{read(hash,index.length,shards,plan);throw new AssertionError("Accepted different archive length");}catch(IOException correct){}
            if(served!=expected)throw new AssertionError("Downloaded an unusable body");
            System.out.println("PASS "+count+" exact ZIP ranges; every touch archive digest verified; no full-file or wrong-size body consumed.");
        }
    }
}
