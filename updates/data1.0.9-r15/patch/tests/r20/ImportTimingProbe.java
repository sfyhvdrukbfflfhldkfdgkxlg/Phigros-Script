package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.AppSettings;
import io.github.phiscript.assets.SharedChartImport;
import io.github.phiscript.engine.Chart;
import io.github.phiscript.engine.Viewport;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Run against each signed DEX with the same host models and chart. Exclude the
 * first pass from timings. Compare the full timeline and contact data by digest.
 */
public final class ImportTimingProbe {
    private static String digest(byte[] data) throws Exception {
        StringBuilder out = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) {
            out.append(String.format(Locale.ROOT, "%02x", b & 255));
        }
        return out.toString();
    }

    public static void main(String[] args) throws Exception {
        Context context = new Context();
        AppSettings.smart = AppSettings.catchDrags = AppSettings.flicks = AppSettings.combos = true;
        AppSettings.edges = AppSettings.inward = true;
        AppSettings.values.put("tapmod_enabled", "false");
        AppSettings.values.put("tap_noise_avoid", "true");
        TapMod.init(context);
        String raw = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        Viewport view = new Viewport(0, 0, 3168, 1440);
        TouchBounds bounds = TouchSafety.read(context, 3168, 1440, view).bounds;
        GestureProfile profile = GestureProfile.read(context);
        int rounds = Integer.parseInt(args[1]);
        if (rounds < 2) throw new IllegalArgumentException("Run at least two passes");
        String expected = args.length > 2 ? args[2] : null;
        for (int i = 0; i < rounds; i++) {
            long start = System.nanoTime();
            Chart chart = SharedChartImport.parseJson(raw);
            TapMod.begin(chart);
            TapMod.preparationSalt(chart, 1234567L);
            long parsed = System.nanoTime();
            GesturePlan plan = ContactPlanner.build(chart, view, bounds, profile);
            long routed = System.nanoTime();
            PreparedTrajectory trajectory = PreparedTrajectory.prepare(chart, plan, profile, view, bounds, null);
            long sampled = System.nanoTime();
            byte[] data = PreparedTrajectory.encode(plan, trajectory,
                    "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
            String actual = digest(data);
            if (expected == null) expected = actual;
            if (!expected.equals(actual)) throw new AssertionError("Trajectory changed: " + actual);
            System.out.printf(Locale.ROOT,
                    "%d parse=%d plan=%d trajectory=%d prep=%d events=%d unavailable=%d sha=%s%n",
                    i, (parsed-start)/1000000, (routed-parsed)/1000000, (sampled-routed)/1000000,
                    (sampled-parsed)/1000000, plan.events.size(), plan.unavailableNotes, actual);
        }
    }
}
