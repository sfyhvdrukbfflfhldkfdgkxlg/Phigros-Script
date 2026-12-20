package io.github.phiscript.input;

import android.content.Context;
import android.net.Uri;
import android.content.res.Resources;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.WindowMetrics;
import io.github.phiscript.AppSettings;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.assets.PhiraLibrary;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import kotlin.Unit;
import org.json.JSONArray;
import org.json.JSONObject;

/** Time the native APK import, including PEZ extraction, planning and persistence. */
public final class PezImportBenchmark {
    private static final class Device extends Context {
        @Override public Resources getResources() {
            return new Resources() {
                @Override public DisplayMetrics getDisplayMetrics() {
                    DisplayMetrics metrics = super.getDisplayMetrics();
                    metrics.widthPixels = 1920;
                    metrics.heightPixels = 1080;
                    metrics.density = 1;
                    return metrics;
                }
            };
        }
        @Override public Object getSystemService(String name) {
            if (!WINDOW_SERVICE.equals(name)) return super.getSystemService(name);
            return new WindowManager() {
                @Override public WindowMetrics getMaximumWindowMetrics() {
                    return new WindowMetrics() {
                        @Override public Rect getBounds() {
                            return new Rect() {
                                @Override public int width() { return 1920; }
                                @Override public int height() { return 1080; }
                            };
                        }
                    };
                }
            };
        }
    }

    private static List<String> tracks(Context context, int expected) throws Exception {
        Path directory = new File(context.getFilesDir(), "prepared-touch-v1").toPath();
        List<String> hashes = new ArrayList<>();
        try (Stream<Path> entries = Files.list(directory)) {
            for (Path file : (Iterable<Path>) entries::iterator) {
                if (file.toString().endsWith(".ptg")) {
                    hashes.add(PreparedChartStore.digest(Files.readAllBytes(file)));
                }
            }
        }
        if (hashes.size() != expected) {
            throw new AssertionError("Expected " + expected + " prepared charts, got " + hashes.size()
                    + ". Import log: " + RuntimeState.logs);
        }
        Collections.sort(hashes);
        return hashes;
    }

    private static long timed(Context context, List<Uri> sources) {
        RuntimeState.logs.clear();
        long start = System.nanoTime();
        PhiraLibrary library = PhiraLibrary.Companion.importFiles(context, sources, message -> Unit.INSTANCE);
        long elapsed = System.nanoTime() - start;
        if (library.getEntries().size() != sources.size()) throw new AssertionError("Incomplete library");
        return elapsed / 1000000L;
    }

    public static void main(String[] args) throws Exception {
        AppSettings.smart = AppSettings.catchDrags = AppSettings.flicks = AppSettings.combos = true;
        AppSettings.edges = AppSettings.inward = true;
        AppSettings.values.put("tapmod_enabled", "false");
        AppSettings.values.put("tap_noise_avoid", "true");
        int rounds = Integer.parseInt(args[0]);
        List<Uri> sources = new ArrayList<>();
        for (int i = 1; i < args.length; i++) sources.add(Uri.fromFile(new File(args[i])));
        if (sources.isEmpty() || rounds < 1) throw new IllegalArgumentException("rounds file.pez [...]");
        List<String> reference = null;
        for (int sample = 0; sample < rounds; sample++) {
            Context.root = Files.createTempDirectory("pez-sample-").toFile();
            Context context = new Device();
            TapMod.init(context);
            GesturePlan.clearPrepared();
            System.gc();
            long fresh = timed(context, sources);
            List<String> prepared = tracks(context, sources.size());
            if (reference != null && !prepared.equals(reference)) throw new AssertionError("Unstable output");
            reference = prepared;
            GesturePlan.clearPrepared();
            long repeated = timed(context, sources);
            if (!prepared.equals(tracks(context, sources.size()))) {
                throw new AssertionError("Cache content changed on repeat import");
            }
            System.out.println("PEZ_SAMPLE " + new JSONObject().put("round", sample + 1)
                    .put("freshMs", fresh).put("reimportMs", repeated)
                    .put("cacheSha256", new JSONArray(prepared)));
        }
    }
}
