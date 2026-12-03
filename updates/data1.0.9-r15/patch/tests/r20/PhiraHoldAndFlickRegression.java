package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.AppSettings;
import io.github.phiscript.assets.SharedChartImport;
import io.github.phiscript.engine.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/**
 * Targeted regressions for hardware misses observed on iQOO 15 (Dec 2 run):
 * 1) Hold continuity when largeCoverage toggles across wide safe strips (84.94s / 88.35s).
 * 2) Fresh edge-adjacent flick stroke speed, inward direction, and window alignment (16.040s).
 */
public final class PhiraHoldAndFlickRegression {
    private static final Viewport VIEW = new Viewport(304, 0, 2560, 1440);
    private static final TouchBounds IQOO_BOUNDS = new TouchBounds(304, 88, 2863, 1343);
    private static final TouchBounds STD_BOUNDS = new TouchBounds(304, 48, 2863, 1375);

    private static void resetSettings() {
        AppSettings.values.clear();
        AppSettings.edges = false;
        AppSettings.inward = false;
        AppSettings.smart = true;
        AppSettings.catchDrags = true;
        AppSettings.flicks = true;
        AppSettings.combos = true;
        AppSettings.values.put("tapmod_enabled", "false");
        AppSettings.values.put("tap_noise_avoid", "true");
        AppSettings.values.put("tap_noise_clock_guard_ms", "0");
        TapMod.init(new Context());
        BlockAreaSet.clear();
    }

    private static void require(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static JSONObject rect(double left, double top, double right, double bottom, boolean subtract, double on, double off) throws JSONException {
        return new JSONObject()
                .put("bottomLeftPercentage", new JSONObject().put("x", left / VIEW.getWidth()).put("y", 1.0 - bottom / VIEW.getHeight()))
                .put("topRightPercentage", new JSONObject().put("x", right / VIEW.getWidth()).put("y", 1.0 - top / VIEW.getHeight()))
                .put("isSubtract", subtract)
                .put("appearTime", on).put("enableTime", on)
                .put("disableTime", off).put("disappearTime", off);
    }

    private static double phiraSpeed(Point a, Point b, long dtMs) {
        return (2.0 * Math.hypot(b.getX() - a.getX(), b.getY() - a.getY()) / VIEW.getWidth()) / (dtMs / 1000.0);
    }

    /** Check Phira 17-phase 60Hz requirement (>= 2 intervals > 1.14 u/s). */
    private static void verify60HzPhases(GesturePlan prep, TouchEvent ev, String label) {
        for (int phase = 0; phase < 17; phase++) {
            int fast = 0;
            Point prev = null;
            for (long t = ev.getStartMs() + phase; t <= ev.getEndMs(); t += 17) {
                try {
                    Point cur = prep.preparedPoint(ev, t, prev, prev == null ? t : t - 17);
                    if (prev != null && phiraSpeed(prev, cur, 17) > 1.14) fast++;
                    prev = cur;
                } catch (TapMod.NoSafePoint blocked) {
                    prev = null;
                }
            }
            require(fast >= 2, label + ": 60Hz phase " + phase + " only had " + fast + " fast frames (< 2)");
        }
    }

    /**
     * Simulate an 8ms RootDaemon hardware stream with realistic touch-resampling ramp-in
     * and Phira's strict FlickTracker (threshold 1.14 u/s, 32ms consumable timeout, window [-5..+80]ms).
     */
    private static boolean simulateEarlyClockFlickHit(GesturePlan prep, TouchEvent ev, long hitMs, long clockShiftMs) {
        List<double[]> hw = new ArrayList<>();
        Point pPrev = null;
        for (long t = ev.getStartMs(); t <= ev.getEndMs(); t += 8) {
            Point raw = prep.preparedPoint(ev, t, null, t);
            // Smooth first 8ms motion transition slightly as observed on Android hardware digitizer
            double hx = pPrev == null ? raw.getX() : pPrev.getX() * 0.15 + raw.getX() * 0.85;
            double hy = pPrev == null ? raw.getY() : pPrev.getY() * 0.15 + raw.getY() * 0.85;
            hw.add(new double[]{t + clockShiftMs, hx, hy});
            pPrev = raw;
        }
        boolean locked = false, cons = false;
        long consAt = Long.MIN_VALUE;
        double lvx = 0, lvy = 0, lsp = 0;
        for (int i = 1; i < hw.size(); i++) {
            long t0 = (long) hw.get(i - 1)[0], t1 = (long) hw.get(i)[0];
            double vx = 2.0 * (hw.get(i)[1] - hw.get(i - 1)[1]) / (VIEW.getWidth() * Math.max(0.001, (t1 - t0) / 1000.0));
            double vy = 2.0 * (hw.get(i)[2] - hw.get(i - 1)[2]) / (VIEW.getWidth() * Math.max(0.001, (t1 - t0) / 1000.0));
            double sp = Math.hypot(vx, vy);
            if (sp < 0.5) {
                if (cons && t1 - consAt > 32) cons = false;
                lsp = sp;
            } else if (sp < 1.14) {
                if (cons && t1 - consAt > 32) cons = false;
                lvx = vx; lvy = vy; lsp = sp;
            } else {
                if (!locked) {
                    cons = true; consAt = t1; locked = true;
                } else {
                    double dot = lsp > 1e-6 ? (vx * lvx + vy * lvy) / (sp * lsp) : 0.0;
                    if (dot < 0.1 || sp >= 5.0 * lsp) { cons = true; consAt = t1; }
                    else if (t1 - consAt > 32) cons = false;
                }
                lvx = vx; lvy = vy; lsp = sp;
            }
            if (cons && t1 >= hitMs - 5 && t1 <= hitMs + 80) return true;
        }
        return false;
    }

    private static void syntheticHoldCoverageFlip() throws Exception {
        resetSettings();
        Note hold = new Note(1, 3, 0.2, 2.0, 0.5, 1, 0, true, 0);
        // Raw anchor slides diagonally to the right across the safe corridor.
        Chart chart = Chart.Companion.fromNative$app_debug(Collections.singletonList(hold), 0,
                (n, t, v) -> new Point((float) (v.getLeft() + v.getWidth() * (0.55 + 0.18 * Math.min(1.0, t))), v.getTop() + v.getHeight() * 0.5f),
                (n, t, v) -> new Point(1, 0));
        // Disjoint subtracted wing so XOR parity opens [0..1750] (>20/49 largeCoverage) until 1.0s,
        // leaving only [750..1650] (<20/49) after 1.0s without overlap-cancellation.
        JSONObject full = rect(-200, -200, VIEW.getWidth() + 200, VIEW.getHeight() + 200, false, 0.0, 2.5);
        JSONObject mainSafe = rect(750, -100, 1650, VIEW.getHeight() + 100, true, 0.0, 2.5);
        JSONObject auxCover = rect(0, -100, 700, VIEW.getHeight() + 100, true, 0.0, 1.0);
        BlockAreaSet.capture(new JSONObject().put("blockAreaList", new JSONArray().put(full).put(mainSafe).put(auxCover)));
        BlockAreaSet.bind(chart);
        TapMod.begin(chart);

        GesturePlan prep = GesturePlan.prepareForImport(chart, GestureProfile.read(null), VIEW, IQOO_BOUNDS, null);
        require(prep.unavailableNotes == 0 && prep.events.size() == 1, "synthetic hold dropped or split");
        TouchEvent ev = prep.events.get(0);
        Point prev2 = null, prev = null;
        double maxStep = 0;
        for (long t = 250; t <= 1950; t += 4) {
            Point cur = prep.preparedPoint(ev, t, prev, prev == null ? t : t - 4);
            if (prev != null) maxStep = Math.max(maxStep, Math.hypot(cur.getX() - prev.getX(), cur.getY() - prev.getY()));
            if (prev2 != null) {
                Point os = new Point((float) (cur.getX() + 0.30 * (cur.getX() - prev2.getX())),
                        (float) (cur.getY() + 0.30 * (cur.getY() - prev2.getY())));
                require(TapMod.clearAt(chart, VIEW, os, t / 1000.0), "synthetic hold 30% overshoot entered noise at t=" + t);
            }
            require(!BlockAreaSet.nearNoise(chart, VIEW, cur, t / 1000.0), "synthetic hold approached noise margin at t=" + t);
            prev2 = prev;
            prev = cur;
        }
        require(maxStep <= 80.0, "synthetic hold teleported " + maxStep + "px on coverage flip");
        System.out.println("CHECK synthetic-hold-coverage-flip -> PASS (maxStep=" + Math.round(maxStep) + "px)");
    }

    private static void syntheticEdgeFlickEarlyClock() {
        resetSettings();
        Note flick = new Note(1, 4, 1.0, 1.0, 0.78, 1, 0, true, 0);
        // Horizontal line near the bottom bound (only 145px below raw position vs 1100px open upward).
        Chart chart = Chart.Companion.fromNative$app_debug(Collections.singletonList(flick), 0,
                (n, t, v) -> new Point(v.getLeft() + v.getWidth() * 0.82f, 1198.0f),
                (n, t, v) -> new Point(0, 1));
        TapMod.begin(chart);
        GesturePlan prep = GesturePlan.prepareForImport(chart, GestureProfile.read(null), VIEW, IQOO_BOUNDS, null);
        require(prep.unavailableNotes == 0 && prep.events.size() == 1, "synthetic edge flick dropped");
        TouchEvent ev = prep.events.get(0);
        verify60HzPhases(prep, ev, "synthetic-edge-flick");

        // Extract active swipe endpoints from prepared points.
        Point p0 = prep.preparedPoint(ev, ev.getStartMs(), null, ev.getStartMs());
        long moveStart = -1, moveEnd = -1;
        Point prev = p0;
        for (long t = ev.getStartMs() + 1; t <= ev.getEndMs(); t++) {
            Point cur = prep.preparedPoint(ev, t, prev, t - 1);
            if (Math.hypot(cur.getX() - prev.getX(), cur.getY() - prev.getY()) > 0.2) {
                if (moveStart < 0) moveStart = t - 1;
                moveEnd = t;
            }
            prev = cur;
        }
        Point ms0 = prep.preparedPoint(ev, moveStart, null, moveStart);
        Point ms1 = prep.preparedPoint(ev, moveEnd, null, moveEnd);
        double speed = phiraSpeed(ms0, ms1, moveEnd - moveStart);
        require(ms1.getY() < ms0.getY() - 120.0, "edge flick swiped into bottom bezel instead of open interior (" + ms0.getY() + "->" + ms1.getY() + ")");
        require(speed >= 2.8, "edge flick planned speed too slow: " + speed + " u/s");
        for (long shift : new long[]{-22, -19, -15, 0, 15, 22}) {
            require(simulateEarlyClockFlickHit(prep, ev, 1000, shift),
                    "synthetic edge flick missed under clockOffset=" + shift + "ms");
        }
        System.out.println("CHECK synthetic-edge-flick-early   -> PASS (spd=" + String.format(Locale.US, "%.2f", speed) + " u/s)");
    }

    private static Chart loadDesultory(String raw, TouchBounds bounds, GesturePlan[] outPlan) {
        resetSettings();
        Chart chart = SharedChartImport.parseJson(raw);
        TapMod.begin(chart);
        outPlan[0] = GesturePlan.prepareForImport(chart, GestureProfile.read(null), VIEW, bounds, null);
        require(outPlan[0].unavailableNotes == 0, "unavailableNotes=" + outPlan[0].unavailableNotes);
        return chart;
    }

    private static void verifyDesultoryFlick(String raw) {
        for (String label : new String[]{"IQOO", "STD"}) {
            TouchBounds bounds = label.equals("IQOO") ? IQOO_BOUNDS : STD_BOUNDS;
            GesturePlan[] plans = new GesturePlan[1];
            loadDesultory(raw, bounds, plans);
            GesturePlan prep = plans[0];

            TouchEvent ev337 = null;
            for (TouchEvent e : prep.events) if (e.getNote().getId() == 337) { ev337 = e; break; }
            require(ev337 != null, label + ": L1 N31 missing");
            verify60HzPhases(prep, ev337, label + "-L1-N31");
            long m0 = -1, m1 = -1;
            Point prev = prep.preparedPoint(ev337, ev337.getStartMs(), null, ev337.getStartMs());
            for (long t = ev337.getStartMs() + 1; t <= ev337.getEndMs(); t++) {
                Point cur = prep.preparedPoint(ev337, t, prev, t - 1);
                if (Math.hypot(cur.getX() - prev.getX(), cur.getY() - prev.getY()) > 0.2) {
                    if (m0 < 0) m0 = t - 1;
                    m1 = t;
                }
                prev = cur;
            }
            Point ps = prep.preparedPoint(ev337, m0, null, m0), pe = prep.preparedPoint(ev337, m1, null, m1);
            double spd337 = phiraSpeed(ps, pe, m1 - m0);
            require(pe.getY() < ps.getY() - 120.0, label + ": L1 N31 swiped toward bottom margin instead of upward");
            require(spd337 >= 2.8, label + ": L1 N31 speed too slow (" + spd337 + " u/s)");
            for (long shift : new long[]{-22, -19, 0, 20}) {
                require(simulateEarlyClockFlickHit(prep, ev337, 16040, shift),
                        label + ": L1 N31 missed at clockOffset=" + shift + "ms");
            }
        }
        System.out.println("CHECK desultory-L1-N31-flick        -> PASS");
    }

    private static void verifyDesultoryDualHolds(String raw) {
        for (String label : new String[]{"IQOO", "STD"}) {
            TouchBounds bounds = label.equals("IQOO") ? IQOO_BOUNDS : STD_BOUNDS;
            GesturePlan[] plans = new GesturePlan[1];
            Chart chart = loadDesultory(raw, bounds, plans);
            GesturePlan prep = plans[0];

            int holdCount = 0;
            for (TouchEvent e : prep.events) {
                int nid = e.getNote().getId();
                if ((nid != 621 && nid != 990) || e.getStartMs() > 84500) continue;
                holdCount++;
                Point p2 = null, p1 = null; long pt = e.getStartMs();
                for (long t = e.getStartMs(); t <= e.getEndMs(); t += 4) {
                    try {
                        Point cur = prep.preparedPoint(e, t, p1, pt);
                        if (p1 != null && t - pt == 4) {
                            double d = Math.hypot(cur.getX() - p1.getX(), cur.getY() - p1.getY());
                            if ((t >= 84880 && t <= 85020) || (t >= 88300 && t <= 88420)) {
                                require(d <= 40.0, label + " hold " + nid + " jumped " + d + "px at t=" + t);
                                require(!BlockAreaSet.nearNoise(chart, VIEW, cur, t / 1000.0),
                                        label + " hold " + nid + " entered nearNoise at t=" + t);
                            }
                        }
                        if (p2 != null) {
                            Point os = new Point((float) (cur.getX() + 0.30 * (cur.getX() - p2.getX())),
                                    (float) (cur.getY() + 0.30 * (cur.getY() - p2.getY())));
                            require(TapMod.clearAt(chart, VIEW, os, t / 1000.0),
                                    label + " hold " + nid + " 30% overshoot hit blocked noise at t=" + t);
                        }
                        p2 = p1; p1 = cur; pt = t;
                    } catch (TapMod.NoSafePoint blocked) {
                        p2 = null; p1 = null;
                    }
                }
            }
            require(holdCount == 2, label + ": expected 2 holds (621 & 990), found " + holdCount);
        }
        System.out.println("CHECK desultory-dual-hold-84s-88s  -> PASS");
    }

    @FunctionalInterface
    private interface Check { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        List<String> failures = new ArrayList<>();
        Map<String, Check> checks = new LinkedHashMap<>();
        checks.put("synthetic-hold-coverage-flip", PhiraHoldAndFlickRegression::syntheticHoldCoverageFlip);
        checks.put("synthetic-edge-flick-early", PhiraHoldAndFlickRegression::syntheticEdgeFlickEarlyClock);
        if (args.length > 0) {
            String raw = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
            checks.put("desultory-L1-N31-flick", () -> verifyDesultoryFlick(raw));
            checks.put("desultory-dual-hold-84s-88s", () -> verifyDesultoryDualHolds(raw));
        }
        for (Map.Entry<String, Check> entry : checks.entrySet()) {
            try {
                entry.getValue().run();
            } catch (Throwable t) {
                System.out.println("CHECK " + entry.getKey() + " -> FAIL: " + t.getMessage());
                failures.add(entry.getKey() + ": " + t.getMessage());
            }
        }
        if (!failures.isEmpty()) throw new AssertionError("Failed checks: " + failures);
        System.out.println("PASS PhiraHoldAndFlickRegression");
    }
}
