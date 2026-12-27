package io.github.phiscript.assets;

import android.content.Context;
import android.content.res.AssetManager;
import io.github.phiscript.AppSettings;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.input.PreparedChartStore;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipFile;
import org.json.*;

public final class DownloadedChartsRegression {
    private static void require(boolean condition,String why){if(!condition)throw new AssertionError(why);}
    private static final String NEVER="78e7219cbe0cfd957ec277dd9a37f1067a039290";
    private static final String PIERROT="e81a19a7d8ffdfce76f0c84dd69cbbc8b11712a9";
    private static void load(Context ctx,String key)throws Exception{
        JSONArray rows=new JSONObject(new String(ExternalCharts.read(ctx.getAssets().open(SwordaltSource.ASSET),
                4*1024*1024),StandardCharsets.UTF_8)).getJSONArray("entries");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(!key.equals(row.getString("sha1")))continue;
            require(!CloudPlanSource.load(ctx,row,"",new AtomicBoolean()).getNotes().isEmpty(),"Empty chart "+key);
            return;
        }
        throw new AssertionError("Missing chart "+key);
    }
    private static void write(File f,String text)throws Exception{
        f.getParentFile().mkdirs();
        Files.write(f.toPath(),text.getBytes(StandardCharsets.UTF_8));
    }
    public static void main(String[] args)throws Exception {
        Path tmp=Files.createTempDirectory("downloads-");
        Context.root=tmp.toFile();
        AppSettings.values.clear();
        AppSettings.values.put("phiraAutomaticViewport","true");
        AppSettings.smart=AppSettings.catchDrags=AppSettings.flicks=AppSettings.combos=true;
        AppSettings.edges=AppSettings.inward=true;
        try(ZipFile apk=new ZipFile(args[0])){
            Context ctx=new Context(){
                @Override public AssetManager getAssets(){return new AssetManager(){
                    @Override public InputStream open(String name)throws IOException{
                        if(name.startsWith("touch-v10/"))throw new AssertionError("Complete member touched a legacy asset: "+name);
                        if(apk.getEntry("assets/"+name)==null)throw new FileNotFoundException(name);
                        return apk.getInputStream(apk.getEntry("assets/"+name));
                    }
                };}
                @Override public Object getSystemService(String name){
                    return new android.view.WindowManager(){
                        @Override public android.view.WindowMetrics getMaximumWindowMetrics(){
                            return new android.view.WindowMetrics(){
                                @Override public android.graphics.Rect getBounds(){return new android.graphics.Rect(){
                                    @Override public int width(){return 2400;}
                                    @Override public int height(){return 1080;}
                                };}
                            };
                        }
                    };
                }
            };
            require(DownloadedCharts.scan(ctx).isEmpty(),"Fresh cache");
            try(InputStream in=Files.newInputStream(Paths.get(args[1]))){OfflineCloudPlans.install(ctx,in,new AtomicBoolean());}
            long pack=OfflineCloudPlans.installedBytes(ctx);
            require(pack>100000000,"Missing installed ZIP");
            load(ctx,NEVER);load(ctx,PIERROT);
            List<DownloadedCharts.Item> rows=DownloadedCharts.scan(ctx);
            require(rows.size()==2,"Missing downloads");
            DownloadedCharts.Item song=rows.get(0);
            require("Never Say Goodbye".equals(song.title)&&"AT".equals(song.level)&&song.id.startsWith("cc0c2776"),"Wrong chart");
            File prepared=new File(ctx.getFilesDir(),"prepared-touch-v1");
            File variant=new File(prepared,song.id+"."+repeat('c')+".ptg");
            write(new File(variant+".new"),"unfinished");write(new File(variant+".bak"),"backup");
            File unrelated=new File(prepared,repeat('f')+"."+repeat('d')+".ptg");
            write(unrelated,"Phira");
            try{DownloadedCharts.remove(ctx,Collections.singletonList(song));throw new AssertionError("Accepted stale selection");}
            catch(IOException expected){}
            song=DownloadedCharts.scan(ctx).get(0);
            RuntimeState.INSTANCE.getRunning().set(true);
            try{DownloadedCharts.remove(ctx,Collections.singletonList(song));throw new AssertionError("Deleted during playback");}
            catch(IOException expected){}finally{RuntimeState.INSTANCE.getRunning().set(false);}
            require(DownloadedCharts.remove(ctx,Collections.singletonList(song))==0,"Deletion failed");
            require(!new File(variant+".bak").exists()&&!new File(variant+".new").exists(),"Backup revived chart");
            require(DownloadedCharts.scan(ctx).size()==1&&PreparedChartStore.statistics(ctx)[0]==2,"Sibling removed");
            try{PreparedChartStore.openPlayback(ctx,song.id,16.0/9,false);throw new AssertionError("Deleted chart reopened");}
            catch(IOException expected){}
            load(ctx,NEVER);
            File old=new File(SwordaltSource.cacheDirectory(ctx),"old.meta");
            write(old,new JSONObject().put("sha256",song.id).put("title",song.title).put("level","AT").toString());
            File legacy=new File(ExternalCharts.cache(ctx),"legacy.json");
            write(legacy,"{}");write(new File(legacy+".bak"),"{}");
            File catalog=new File(SwordaltSource.directory(ctx),"catalog.json");write(catalog,"untouched");
            rows=DownloadedCharts.scan(ctx);
            require(rows.size()==3,"Failed to group related metadata");
            require(DownloadedCharts.remove(ctx,rows)==0&&DownloadedCharts.scan(ctx).isEmpty(),"Bulk removal failed");
            require(!legacy.exists()&&!old.exists()&&unrelated.exists()&&catalog.exists(),"Unrelated data loss or orphan");
            require(OfflineCloudPlans.installedBytes(ctx)==pack,"Deleting one chart removed pack");
            OfflineCloudPlans.removeInstalled(ctx,pack);
            require(OfflineCloudPlans.installedBytes(ctx)==0&&Files.exists(Paths.get(args[1])),"Unexpected ZIP handling");
            System.out.println("PASS Never Say Goodbye AT + Pierrot Fixer IN, no delta lookup, variants, stale selection, busy, legacy files, single/bulk delete, reimport and ZIP isolation.");
        }finally{
            try(java.util.stream.Stream<Path> files=Files.walk(tmp)){
                for(Path path:files.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(path);
            }
        }
    }
    private static String repeat(char c){char[] chars=new char[64];Arrays.fill(chars,c);return new String(chars);}
}
