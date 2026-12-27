package io.github.phiscript.assets;

import static io.github.phiscript.root.UiDesign.words;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.input.PreparedChartStore;
import io.github.phiscript.root.HomeScreen;
import io.github.phiscript.root.RootPanel;
import io.github.phiscript.root.UiDesign;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;

/** A download may have only a prepared timeline, only JSON, or both.
 * Pair the APK's immutable plan index with its own song catalog, even if
 * the user has switched to a different library since downloading. */
final class DownloadedCharts {
    private DownloadedCharts() {}
    static final class Item {
        final String id, title, level;
        final List<File> originals=new ArrayList<>();
        final Map<File,String> versions=new LinkedHashMap<>();
        long bytes;
        Item(String id,String title,String level){this.id=id;this.title=title;this.level=level;}
        void include(File f) throws IOException {
            if(!f.exists())return;
            requireFile(f);
            bytes+=f.length();
            versions.put(f,f.length()+":"+f.lastModified());
        }
    }
    private static void requireFile(File file)throws IOException {
        if(!file.getAbsoluteFile().equals(file.getCanonicalFile()) || Files.isSymbolicLink(file.toPath()) || !file.isFile())
            throw new IOException(words("缓存文件路径异常","Invalid download cache path"));
    }
    private static void localFiles(File dir,Map<String,Item> items)throws Exception {
        if(!dir.getAbsoluteFile().equals(dir.getCanonicalFile()))throw new IOException("Invalid cache directory");
        File[] list=dir.listFiles();
        if(list==null)throw new IOException(words("无法读取下载目录","Cannot read download directory"));
        Set<String> stems=new TreeSet<>();
        for(File f:list){
            String base=f.getName().replaceFirst("\\.(new|bak)$","");
            if(base.endsWith(".json")||base.endsWith(".meta"))stems.add(base.substring(0,base.length()-5));
        }
        for(String stem:stems){
            if(stem.isEmpty())continue;
            File json=new File(dir,stem+".json"),meta=new File(dir,stem+".meta");
            File selected=new File(meta+".bak");
            if(!selected.isFile())selected=meta;
            JSONObject data=new JSONObject();
            if(selected.exists()){
                requireFile(selected);
                try{
                    data=new JSONObject(new String(ExternalCharts.read(new FileInputStream(selected),65536),StandardCharsets.UTF_8));
                }catch(JSONException|IOException damaged){/* The orphaned local copy can still be removed. */}
            }
            String id=data.optString("sha256","");
            if(!id.matches("[a-f0-9]{64}"))id=dir.getParentFile().getName()+"/"+stem;
            Item item=items.get(id);
            if(item==null){
                item=new Item(id,data.optString("title",stem),data.optString("level",""));
                items.put(id,item);
            }
            item.originals.add(json);
            for(String suffix:new String[]{"",".bak",".new"}){
                item.include(new File(json+suffix));
                item.include(new File(meta+suffix));
            }
        }
    }
    private static Set<String> protectedPhira(Context context)throws Exception{
        File index=new File(context.getFilesDir().getCanonicalFile(),"phira/index.json");
        if(new File(index+".bak").isFile())index=new File(index+".bak");
        if(!index.exists())return Collections.emptySet();
        requireFile(index);
        JSONArray rows=new JSONObject(new String(ExternalCharts.read(new FileInputStream(index),16*1024*1024),
                StandardCharsets.UTF_8)).getJSONArray("entries");
        Set<String> local=new HashSet<>();
        for(int i=0;i<rows.length();i++)local.add(rows.getJSONObject(i).optString("sha256",""));
        return local;
    }
    static List<Item> scan(Context context)throws Exception{
        Map<String,Item> items=new LinkedHashMap<>();
        JSONObject plans=CloudPlanSource.index(context).getJSONObject("entries");
        JSONArray catalog=new JSONObject(new String(ExternalCharts.read(context.getAssets().open(SwordaltSource.ASSET),
                4*1024*1024),StandardCharsets.UTF_8)).getJSONArray("entries");
        for(int i=0;i<catalog.length();i++){
            JSONObject row=catalog.getJSONObject(i), plan=plans.optJSONObject(row.getString("sha1"));
            if(plan==null)continue;
            String id=plan.getString("fingerprint");
            items.put(id,new Item(id,row.getString("title"),row.getString("difficulty")));
        }
        localFiles(ExternalCharts.cache(context),items);
        localFiles(SwordaltSource.cacheDirectory(context),items);
        Set<String> allowed=new HashSet<>(items.keySet());
        // A normalized Phira input can, in principle, have identical content.
        // Protect its generations when we cannot prove ownership by filename.
        allowed.removeAll(protectedPhira(context));
        Map<String,Long> prepared=PreparedChartStore.downloadedSizes(context,allowed);
        List<Item> result=new ArrayList<>();
        for(Item item:items.values()){
            item.bytes+=prepared.getOrDefault(item.id,0L);
            if(prepared.containsKey(item.id)||!item.originals.isEmpty())result.add(item);
        }
        // Avoid Comparator's Java 8 default-method chain here. The APK is
        // also exercised through dex2jar on desktop Java, where that chain
        // can be emitted as an incompatible invokeinterface call.
        Collections.sort(result,new Comparator<Item>(){
            public int compare(Item a,Item b){
                int title=String.CASE_INSENSITIVE_ORDER.compare(a.title,b.title);
                if(title!=0)return title;
                int level=a.level.compareTo(b.level);
                return level!=0?level:a.id.compareTo(b.id);
            }
        });
        return result;
    }
    static int remove(Context context,List<Item> selection)throws Exception{
        if(RuntimeState.INSTANCE.getRunning().get()||RuntimeState.INSTANCE.getActiveTouchStop().get()!=null)
            throw new IOException(words("请先停止演奏","Stop playback first"));
        Map<String,Item> fresh=new HashMap<>();
        for(Item item:scan(context))fresh.put(item.id,item);
        List<File> originals=new ArrayList<>();
        Set<String> ids=new HashSet<>();
        for(Item prior:selection){
            Item item=fresh.get(prior.id);
            if(item==null||!item.versions.equals(prior.versions)||item.bytes!=prior.bytes)
                throw new IOException(words("缓存已变化，请重新选择。","Downloads changed. Select the charts again."));
            originals.addAll(item.originals);
            if(item.id.matches("[a-f0-9]{64}"))ids.add(item.id);
        }
        ids.removeAll(protectedPhira(context));
        int failures=ExternalCharts.deleteCacheFiles(context,originals);
        return failures+PreparedChartStore.deleteDownloaded(context,ids);
    }

    static void show(Activity activity,AtomicBoolean busy){work(activity,busy,null);}
    private static void work(Activity a,AtomicBoolean busy,List<Item> selection){
        if(RootPanel.blocked(a)||!busy.compareAndSet(false,true))return;
        Context app=a.getApplicationContext();
        HomeScreen.refresh(a);
        new Thread(()->{
            try{
                int failed=selection==null?0:remove(app,selection);
                List<Item> items=scan(app);
                long pack=OfflineCloudPlans.installedBytes(app);
                a.runOnUiThread(()->{
                    busy.set(false);
                    if(a.isFinishing()||a.isDestroyed())return;
                    HomeScreen.refresh(a);
                    if(failed>0){
                        ExternalCharts.message(a,words("部分删除失败","Deletion incomplete"),
                                words("未清理的缓存文件数为 ","Remaining cache files: ")+failed);
                        return;
                    }
                    if(selection!=null)android.widget.Toast.makeText(a,words("下载缓存已删除","Downloads cleared"),
                            android.widget.Toast.LENGTH_SHORT).show();
                    if(!items.isEmpty()||pack>0||selection==null)picker(a,busy,items,pack);
                });
            }catch(Exception problem){
                busy.set(false);
                a.runOnUiThread(()->{
                    if(a.isFinishing()||a.isDestroyed())return;
                    HomeScreen.refresh(a);
                    ExternalCharts.message(a,words("缓存操作未完成","Cache operation failed"),String.valueOf(problem.getMessage()));
                });
            }
        },"phi-download-cache").start();
    }
    private static String size(long bytes){return String.format(Locale.ROOT,"%.2f MiB",bytes/1048576.0);}
    private static void picker(Activity a,AtomicBoolean busy,List<Item> items,long pack){
        String title=words("已下载谱面","Downloaded charts");
        if(items.isEmpty()&&pack==0){
            ExternalCharts.message(a,title,words("没有已下载的谱面。曲目目录会保留。","No downloads. The catalog stays available."));
            return;
        }
        long total=0;
        List<UiDesign.ListItem> rows=new ArrayList<>();
        for(Item item:items){
            total+=item.bytes;
            rows.add(new UiDesign.ListItem(item.title,size(item.bytes),item.level,UiDesign.difficultyTone(item.level),
                    null,UiDesign.TONE_NEUTRAL,item.title+" "+item.level));
        }
        int all=rows.size();
        if(!items.isEmpty())rows.add(new UiDesign.ListItem(words("删除全部下载缓存","Clear all downloads"),
                size(total),"",UiDesign.TONE_DANGER,null,UiDesign.TONE_NEUTRAL,words("全部","all")));
        if(pack>0)rows.add(new UiDesign.ListItem(words("移除离线整包副本","Remove installed offline pack"),
                size(pack),"ZIP",UiDesign.TONE_DANGER,null,UiDesign.TONE_NEUTRAL,"ZIP "+words("离线","offline")));
        UiDesign.showItemPicker(a,title,items.size()+words(" 张 · "," charts · ")+size(total)
                +words("。保留曲目目录和原始文件。"," • Catalog and original files are kept."),
                rows,items.size()>6,words("筛选曲名或难度","Filter by title or difficulty"),
                words("没有匹配的谱面","No matching charts"),index->{
                    boolean offline=index>=all+(items.isEmpty()?0:1);
                    String label=offline?words("仅移除应用内的离线整包。原 ZIP 和已准备的单曲会保留。",
                            "Remove the installed pack only. The source ZIP and prepared songs are kept.")
                            :(index==all?words("清除全部下载缓存","Clear all downloads"):items.get(index).title+" / "+items.get(index).level)
                            +words("\n此操作清除对应难度的触点和下载文件。再次选择时可重新下载或从离线包恢复。",
                            "\nThis removes the downloaded files and prepared touches for the selected charts. They can be downloaded or restored from the offline pack later.");
                    AlertDialog prompt=UiDesign.show(UiDesign.dialog(a,words("确认删除？","Confirm removal?"))
                            .setMessage(label).setNegativeButton(words("取消","Cancel"),null)
                            .setPositiveButton(words("删除","Delete"),(d,w)->{
                                if(RootPanel.blocked(a))return;
                                if(offline){
                                    try{
                                        OfflineCloudPlans.removeInstalled(a,pack);
                                        HomeScreen.refresh(a);
                                        android.widget.Toast.makeText(a,words("已移除离线整包副本","Installed pack removed"),
                                                android.widget.Toast.LENGTH_SHORT).show();
                                        show(a,busy);
                                    }catch(Exception ex){ExternalCharts.message(a,words("删除失败","Removal failed"),ex.getMessage());}
                                }else work(a,busy,index==all?items:Collections.singletonList(items.get(index)));
                            }).create());
                    prompt.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(UiDesign.palette(a).danger);
                });
    }
}
