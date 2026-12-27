package io.github.phiscript.assets;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Rect;
import android.view.WindowManager;
import android.view.WindowMetrics;
import io.github.phiscript.AppSettings;
import io.github.phiscript.engine.BlockAreaSet;
import io.github.phiscript.engine.Chart;
import io.github.phiscript.input.GesturePlan;
import io.github.phiscript.input.PreparedChartStore;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.json.*;

/** Offline installation and playback through the actual APK. Run in its own JVM to intercept every HTTP request. */
public final class OfflineCloudPackRegression {
    private static final String INDEX = "phigros-cloud-plans-v1.json";
    private enum Fault { TRUNCATE, CHANGE_BYTE, CHANGE_PAYLOAD, CANCEL }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static InputStream faulty(Path file, Fault fault, AtomicBoolean cancel) throws IOException {
        long size = Files.size(file);
        return new FilterInputStream(Files.newInputStream(file)) {
            private long pos;
            @Override public int read(byte[] bytes, int off, int len) throws IOException {
                if (fault == Fault.TRUNCATE) {
                    long available = size - 5 - pos;
                    if (available <= 0) return -1;
                    len = (int)Math.min(len, available);
                }
                int count = super.read(bytes, off, len);
                if (count > 0) {
                    if (fault == Fault.CHANGE_BYTE && pos + count == size) bytes[off + count - 1] ^= 1;
                    // Alter the last shard instead of the ZIP footer, covering
                    // update-specific validation before the final pack digest.
                    long change = size - 128 * 1024;
                    if (fault == Fault.CHANGE_PAYLOAD && pos <= change && pos + count > change) {
                        bytes[off + (int)(change - pos)] ^= 1;
                    }
                    pos += count;
                    if (fault == Fault.CANCEL && pos >= 1024 * 1024) cancel.set(true);
                }
                return count;
            }
            @Override public int read() throws IOException {
                byte[] value = new byte[1];
                return read(value, 0, 1) < 0 ? -1 : value[0] & 255;
            }
        };
    }

    private static String sha(MessageDigest digest) {
        StringBuilder hex = new StringBuilder();
        for (byte value : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", value & 255));
        return hex.toString();
    }

    private static void checkStore(Path file, JSONArray shards) throws Exception {
        byte[] block = new byte[64 * 1024];
        try (InputStream input = Files.newInputStream(file)) {
            for (int i = 0; i < shards.length(); i++) {
                JSONObject shard = shards.getJSONObject(i);
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long remaining = shard.getLong("bytes");
                while (remaining > 0) {
                    int count = input.read(block, 0, (int)Math.min(remaining, block.length));
                    check(count > 0, "Truncated installed shard " + i);
                    digest.update(block, 0, count);
                    remaining -= count;
                }
                check(sha(digest).equals(shard.getString("sha256")), "Installed shard differs: " + i);
            }
            check(input.read() == -1, "Unexpected bytes after the indexed shards");
        }
    }

    private static void checkRandomReads(Context ctx, String hash, JSONObject index) throws Exception {
        JSONObject entries = index.getJSONObject("entries");
        JSONArray shards = index.getJSONArray("shards");
        JSONObject[] selected = new JSONObject[shards.length()];
        for (Iterator<String> it = entries.keys(); it.hasNext();) {
            JSONObject plan = entries.getJSONObject(it.next());
            int number = plan.getInt("shard");
            if (selected[number] == null || selected[number].getLong("offset") < plan.getLong("offset"))
                selected[number] = plan;
        }
        for (int i = selected.length - 1; i >= 0; i--) {
            JSONObject plan = selected[i];
            check(plan != null, "No indexed chart in shard " + i);
            byte[] data = OfflineCloudPlans.read(ctx, hash, shards, i, plan.getLong("offset"),
                plan.getInt("length"), plan.getString("sha256"), new AtomicBoolean(false));
            check(data != null && data.length == plan.getInt("length")
                && PreparedChartStore.digest(data).equals(plan.getString("sha256")), "Wrong chart range in shard " + i);
        }
    }

    private static void loadSong(Context ctx) throws Exception {
        Chart chart=loadChart(ctx,"DesultorySignals.technoplanet.0/AT.json");
        check(chart.getNotes().size()==2026&&BlockAreaSet.count(chart)==160,"Incomplete Desultory Signals AT");
    }

    private static Chart loadChart(Context ctx,String path) throws Exception {
        JSONObject catalog;
        try (InputStream input = ctx.getAssets().open(SwordaltSource.ASSET)) {
            catalog = new JSONObject(new String(ExternalCharts.read(input, 4 * 1024 * 1024), StandardCharsets.UTF_8));
        }
        catalog.put("phiscriptCloudPlans", 1);
        ChartLibrary library = ExternalCharts.fromSwordaltCatalog(ctx, catalog);
        String id = ExternalCharts.hash(path);
        for (ChartLocation row : library.getLocations()) {
            if ("AT".equals(row.getDifficulty()) && (id.equals(row.getAssetKey()) || id.equals(row.getBundleEntry()))) {
                return ExternalCharts.loadSelected(library, row.getSongId(), row.getDifficulty(), new AtomicBoolean(false));
            }
        }
        throw new AssertionError("Missing AT chart " + path);
    }

    private static void verifyChapter(Context ctx,Path root,JSONObject index,boolean cached)throws Exception{
        String source=System.getProperty("phiscript.chapter");
        if(source==null)return;
        JSONArray rows=new JSONArray(new String(Files.readAllBytes(Paths.get(source)),StandardCharsets.UTF_8));
        check(rows.length()==8,"Chapter IX AT coverage");
        Set<String> seen=new HashSet<>();
        String export=System.getProperty("phiscript.export");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String key=row.getString("sha1");
            String digest=index.getJSONObject("entries").getJSONObject(key).getString("fingerprint");
            check(seen.add(digest),"Duplicate chart");
            GesturePlan.clearPrepared();
            Chart chart=loadChart(ctx,row.getString("path"));
            check(!chart.getNotes().isEmpty(),"No notes in "+key);
            Path cache;
            try(Stream<Path> all=Files.walk(root)){
                cache=all.filter(path->path.getFileName().toString().startsWith(digest+".")
                        &&path.getFileName().toString().endsWith(".ptg")).findFirst()
                        .orElseThrow(()->new AssertionError("No device cache for "+key));
            }
            if(export!=null){
                Path out=Files.createDirectories(Paths.get(export)).resolve(key+".ptg");
                if(cached)check(Arrays.equals(Files.readAllBytes(cache),Files.readAllBytes(out)),"Cache changed on replay");
                else Files.copy(cache,out,StandardCopyOption.REPLACE_EXISTING);
            }
            System.out.println("PASS "+(cached?"cached":"cold")+" AT "+row.getString("title")+" notes="+chart.getNotes().size());
        }
    }

    // Run without the base pack and with all networking disabled. A stale
    // manifest or accidental fallback to the old SHA must fail this test.
    private static void checkUpdates(Context ctx, JSONObject base, AtomicBoolean hidePayloads) throws Exception {
        JSONObject catalog=new JSONObject(new String(ExternalCharts.read(
                ctx.getAssets().open(SwordaltSource.ASSET),4*1024*1024),StandardCharsets.UTF_8));
        check("4.1.0.1".equals(catalog.getString("version")),"Wrong chart revision");
        Map<String,Integer> expected=new HashMap<>();
        expected.put("OMG.DopamnevszEnsEn.0/IN.json",951);
        expected.put("STARGAZERS.proxime.0/HD.json",885);
        expected.put("STARGAZERS.proxime.0/IN.json",1731);
        expected.put("STARGAZERS.proxime.0/AT.json",1908);
        JSONArray rows=catalog.getJSONArray("entries");
        check(rows.length()==1065,"Incomplete catalog");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String path=row.getString("path");
            Integer count=expected.remove(path);
            boolean prior=base.getJSONObject("entries").has(row.getString("sha1"));
            check(prior==(count==null),"Unexpected update "+path);
            if(count==null)continue;
            catalog.put("phiscriptCloudPlans", 1);
            for (String source : new String[]{"", "https://share.feijipan.com/s/tbfjmtpP"}) {
                catalog.put("phiscriptFeijipanPack", source);
                GesturePlan.clearPrepared();
                // The first pass must load the bundled update. On the second
                // pass only the saved per-device cache is available.
                hidePayloads.set(!source.isEmpty());
                try {
                    Chart chart = SwordaltSource.loadChart(ctx, catalog, row, new AtomicBoolean(false));
                    check(chart.getNotes().size() == count, "Wrong timeline for " + path);
                } finally {
                    hidePayloads.set(false);
                }
            }
        }
        check(expected.isEmpty(),"Missing updated charts");
        System.out.println("PASS 4.1.0.1: 1061 base charts plus 4 bundled updates without network or offline pack");
    }

    private static long preparedFiles(Path root) throws IOException {
        try (Stream<Path> all = Files.walk(root)) {
            return all.filter(path -> path.toString().endsWith(".ptg")).count();
        }
    }

    public static void main(String[] args) throws Exception {
        Path pack = Paths.get(args[1]);
        boolean releasePack = args.length >= 3 && "--release".equals(args[2]);
        int format = args.length>=3 && "--v5".equals(args[2])?5:args.length>=3 && "--v4".equals(args[2])?4:0;
        boolean pinned = format!=0;
        if (!releasePack && !pinned) check(Files.size(pack) == 433403067L, "Expected the legacy touch ZIP");
        URL.setURLStreamHandlerFactory(protocol -> {
            if (!"https".equals(protocol) && !"http".equals(protocol)) return null;
            return new URLStreamHandler() {
                @Override protected URLConnection openConnection(URL url) { throw new AssertionError("Unexpected network request: " + url); }
            };
        });
        Path root = Files.createTempDirectory("offline-cloud-pack-");
        Context.root = root.toFile();
        AppSettings.values.clear();
        AppSettings.values.put("phiraAutomaticViewport", "true");
        AppSettings.smart = AppSettings.catchDrags = AppSettings.flicks = AppSettings.combos = true;
        AppSettings.edges = AppSettings.inward = true;
        try (ZipFile apk = new ZipFile(args[0])) {
            final AtomicBoolean hidePayloads = new AtomicBoolean(false);
            final AssetManager assets = new AssetManager() {
                @Override public InputStream open(String name) throws IOException {
                    if (hidePayloads.get() && name.startsWith("touch-"))
                        throw new AssertionError("Device cache missed for " + name);
                    if (apk.getEntry("assets/" + name) == null) throw new FileNotFoundException(name);
                    return apk.getInputStream(apk.getEntry("assets/" + name));
                }
            };
            Context ctx = new Context() {
                @Override public android.content.res.Resources getResources(){
                    return new android.content.res.Resources(){
                        @Override public android.util.DisplayMetrics getDisplayMetrics(){
                            android.util.DisplayMetrics m=super.getDisplayMetrics();
                            m.widthPixels=Integer.getInteger("phiscript.width",1920);
                            m.heightPixels=Integer.getInteger("phiscript.height",1080);
                            m.density=Integer.getInteger("phiscript.dpi",160)/160f;
                            return m;
                        }
                    };
                }
                @Override public AssetManager getAssets() { return assets; }
                @Override public Object getSystemService(String name) {
                    if (!WINDOW_SERVICE.equals(name)) return super.getSystemService(name);
                    return new WindowManager() {
                        @Override public WindowMetrics getMaximumWindowMetrics() {
                            return new WindowMetrics() {
                                @Override public Rect getBounds() { return new Rect() {
                                    @Override public int width() { return Integer.getInteger("phiscript.width",1920); }
                                    @Override public int height() { return Integer.getInteger("phiscript.height",1080); }
                                }; }
                            };
                        }
                    };
                }
            };
            if (releasePack || pinned) {
                JSONObject receipt = new JSONObject(new String(ExternalCharts.read(
                        assets.open("phigros-cloud-release-v1.json"), 65536), StandardCharsets.UTF_8));
                check(Files.size(pack) == receipt.getLong("packBytes"), "Expected the 4.1.0.1 touch ZIP");
                check((apk.getEntry("assets/phigros-cloud-delta-v1.json") != null)==releasePack, "Unexpected delta state");
                if (pinned) check(receipt.getInt("trajectoryVersion")==format, "Wrong release policy");

            }
            byte[] raw;
            try (InputStream input = assets.open(INDEX)) { raw = ExternalCharts.read(input, 4 * 1024 * 1024); }
            String hash = PreparedChartStore.digest(raw);
            JSONObject index = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            JSONArray shards = index.getJSONArray("shards");
            boolean completeV10=format==5 && "4.2.0".equals(index.optString("chartVersion"));
            check((completeV10 ? shards.length()==10 : pinned ? shards.length()>0 : shards.length()==33)
                && index.getJSONObject("entries").length()==(completeV10?1075:1065), "Incomplete signed index");
            if(pinned)check(index.getInt("trajectoryVersion")==format &&
                    (completeV10?"gesture-clearance-v10":format==5?"gesture-clearance-v8":"gesture-clearance-v7").equals(index.getString("planner")),"Wrong planner");
            long totalBytes=0;
            for(int i=0;i<shards.length();i++)totalBytes+=shards.getJSONObject(i).getLong("bytes");
            Path directory = ctx.getFilesDir().toPath().resolve("phigros-offline-plans-v"+(pinned?format:1));
            Path store = directory.resolve(hash + ".bin");
            Path staging = directory.resolve(hash + ".importing");
            try {
                OfflineCloudPlans.install(ctx, new ByteArrayInputStream(new byte[256]), new AtomicBoolean(false));
                throw new AssertionError("Accepted a different file on fresh install");
            } catch (IOException expected) {
                check(!Files.exists(store) && !Files.exists(staging), "Invalid first import created a store");
            }
            try (InputStream input = Files.newInputStream(pack)) { OfflineCloudPlans.install(ctx, input, new AtomicBoolean(false)); }
            check(!Files.exists(staging) && Files.size(store) == totalBytes, "Incomplete committed pack");
            checkStore(store, shards);
            for (Fault fault : Fault.values()) {
                AtomicBoolean cancel = new AtomicBoolean(false);
                try (InputStream input = faulty(pack, fault, cancel)) {
                    OfflineCloudPlans.install(ctx, input, cancel);
                    throw new AssertionError("Accepted " + fault);
                } catch (IOException expected) {
                    check((expected instanceof InterruptedIOException) == (fault == Fault.CANCEL), "Wrong failure for " + fault);
                    check(!Files.exists(staging) && Files.exists(store), "Failed import changed active store");
                }
            }
            if(pinned && args.length>3){
                try(InputStream input=Files.newInputStream(Paths.get(args[3]))){
                    OfflineCloudPlans.install(ctx,input,new AtomicBoolean());
                    throw new AssertionError("Accepted obsolete ZIP");
                }catch(IOException expected){
                    check(Files.exists(store) && !Files.exists(staging),"Old package corrupted current store");
                }
            }
            checkStore(store, shards);
            checkRandomReads(ctx, hash, index);
            check(preparedFiles(root) == 0, "Per-chart cache was already warm");
            loadSong(ctx);
            check(preparedFiles(root) > 0, "Cold playback did not persist chart tracks");
            if(format==5)verifyChapter(ctx,root,index,false);
            GesturePlan.clearPrepared();
            Files.move(store, directory.resolve("saved-pack.bin"));
            if (apk.getEntry("assets/phigros-cloud-delta-v1.json") != null) {
                checkUpdates(ctx, index, hidePayloads);
            }
            hidePayloads.set(true);
            loadSong(ctx);
            if(format==5)verifyChapter(ctx,root,index,true);
            System.out.println("PASS offline ZIP, "+index.getJSONObject("entries").length()+" plans, "
                    +shards.length()+" verified shards, random reads, atomic rejection of bad replacement, "
                    +"network-blocked cold and cached Desultory Signals AT playback");
        } finally {
            try (Stream<Path> all = Files.walk(root)) {
                Path[] files = all.sorted(Comparator.reverseOrder()).toArray(Path[]::new);
                for (Path file : files) Files.deleteIfExists(file);
            }
        }
    }
}
