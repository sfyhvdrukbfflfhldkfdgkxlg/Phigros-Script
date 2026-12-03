package io.github.phiscript.input;

import io.github.phiscript.assets.SharedChartImport;
import io.github.phiscript.engine.Chart;
import io.github.phiscript.engine.Note;
import io.github.phiscript.engine.Point;
import io.github.phiscript.engine.TouchEvent;
import io.github.phiscript.engine.Viewport;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;

/** Regression tests for Phira FlickTracker re-arming across continuing routes. */
public final class PhiraFlickRearmRegression {
    private static final Viewport VIEW = new Viewport(304, 0, 2560, 1440);
    private static final TouchBounds BOUNDS = new TouchBounds(304, 48, 2863, 1375);
    private static final float QUIET_WIDTH_PER_MS = .00025f;
    private static final double REVERSE_COS = -.88;
    private static final int SETTLE_MS = 34;

    private static Note note(int id, int type, double startSec, double endSec, float px, int line) {
        return new Note(id, type, startSec, endSec, px, 1f, 0f, true, line);
    }

    private static Chart syntheticChart(final float yNorm, final List<Note> notes) {
        return syntheticChart(yNorm, notes, (n, t, v) -> new Point(0f, 1f));
    }

    private static Chart syntheticChart(final float yNorm, final List<Note> notes,
            final kotlin.jvm.functions.Function3<Note, Double, Viewport, Point> normal) {
        List<Note> ordered = new ArrayList<>(notes);
        ordered.sort(Comparator.comparingDouble(Note::getTimeSeconds).thenComparingInt(Note::getId));
        return Chart.Companion.fromNative$app_debug(Collections.unmodifiableList(ordered), 0.0,
                (n, t, v) -> new Point((float) (v.getLeft() + n.getPositionX() * v.getWidth()), v.getTop() + yNorm * v.getHeight()),
                normal::invoke);
    }

    private static Chart movingHoldChart(final float yNorm) {
        Note hold = note(1, 3, 1.000, 1.380, .25f, 0);
        Note flick = note(2, 4, 1.250, 1.250, .52f, 0);
        return Chart.Companion.fromNative$app_debug(Arrays.asList(hold, flick), 0.0,
                (n, t, v) -> {
                    float xf = (float) (n == hold ? Math.min(.75, .25 + Math.max(0.0, t - 1.0) * .9) : n.getPositionX());
                    return new Point(v.getLeft() + xf * v.getWidth(), v.getTop() + yNorm * v.getHeight());
                },
                (n, t, v) -> new Point(0f, 1f));
    }

    private static double toPhiraX(Point p, Viewport v) {
        return (p.getX() - v.getLeft()) / v.getWidth() * 2.0 - 1.0;
    }

    private static double toPhiraY(Point p, Viewport v) {
        return ((p.getY() - v.getTop()) / v.getHeight() * 2.0 - 1.0) * v.getHeight() / v.getWidth();
    }

    private static List<ContactPlanner.Route> flickRoutesFor(Chart chart, GesturePlan plan, Note target) {
        List<ContactPlanner.Route> out = new ArrayList<>();
        long hitMs = ContactPlanner.hit(target);
        for (TouchEvent e : plan.events) {
            ContactPlanner.Route r = plan.routes.get(e);
            boolean matched = false;
            for (ContactPlanner.Anchor a : r.keys.values()) {
                if (a.note == target) {
                    matched = true;
                    break;
                }
            }
            if (!matched && r.head.getType() == 3 && e.getStartMs() <= hitMs + 40 && e.getEndMs() >= hitMs - 40) {
                if (pinnedStrokeSpan(chart, r, target) != null) matched = true;
            }
            if (matched) out.add(r);
        }
        return out;
    }

    private static long[] pinnedStrokeSpan(Chart chart, ContactPlanner.Route r, Note target) {
        List<Map.Entry<Long, ContactPlanner.Anchor>> keys = new ArrayList<>(r.keys.entrySet());
        long hitMs = ContactPlanner.hit(target);
        for (int i = 0; i + 2 < keys.size(); i++) {
            Map.Entry<Long, ContactPlanner.Anchor> e0 = keys.get(i);
            Map.Entry<Long, ContactPlanner.Anchor> e1 = keys.get(i + 1);
            Map.Entry<Long, ContactPlanner.Anchor> e2 = keys.get(i + 2);
            if (!e0.getValue().pin || !e1.getValue().pin || !e2.getValue().pin) continue;
            if (e0.getValue().note == target && e1.getValue().note == target && e2.getValue().note == target) {
                long t0 = e0.getKey(), t2 = e2.getKey();
                if (i + 3 < keys.size() && keys.get(i + 3).getValue().note == target && keys.get(i + 3).getValue().pin
                        && e0.getValue().dx == e1.getValue().dx && e0.getValue().dy == e1.getValue().dy) {
                    t0 = e1.getKey();
                    t2 = keys.get(i + 3).getKey();
                }
                return new long[] { t0, t2 };
            }
            if (r.head.getType() == 3 && e0.getValue().note == r.head && e1.getValue().note == r.head && e2.getValue().note == r.head) {
                long t0 = e0.getKey(), t2 = e2.getKey();
                if (i + 3 < keys.size() && keys.get(i + 3).getValue().note == r.head && keys.get(i + 3).getValue().pin
                        && e0.getValue().dx == e1.getValue().dx && e0.getValue().dy == e1.getValue().dy) {
                    t0 = e1.getKey();
                    t2 = keys.get(i + 3).getKey();
                }
                if (t0 <= hitMs + 36 && t2 >= hitMs - 36 && t2 > t0) {
                    long midT = (t0 + t2) / 2;
                    Point mp = e1.getValue().at(chart, midT, VIEW, BOUNDS);
                    Point nc;
                    try { nc = chart.position(target, midT / 1000.0, VIEW, false); }
                    catch (TapMod.NoSafePoint blocked) { continue; }
                    Point nn = chart.judgeNormal(target, midT / 1000.0, VIEW);
                    if (nc == null || nn == null) continue;
                    double nl = Math.hypot(nn.getX(), nn.getY());
                    if (nl > 1e-6) {
                        double dist = Math.abs((toPhiraX(mp, VIEW) - toPhiraX(nc, VIEW)) * nn.getY()
                                - (toPhiraY(mp, VIEW) - toPhiraY(nc, VIEW)) * nn.getX()) / nl;
                        if (dist <= 0.23625) return new long[] { t0, t2 };
                    }
                }
            }
        }
        return null;
    }

    private static boolean routeQuietInWindow(Chart chart, ContactPlanner.Route r, long startMs, double quietPxPerMs) {
        long winStart = Math.max(r.start, startMs - SETTLE_MS);
        Point nextPt = r.at(chart, startMs, VIEW, BOUNDS);
        long nextT = startMs;
        NavigableMap<Long, ContactPlanner.Anchor> sub = r.keys.subMap(winStart, false, startMs, false);
        for (Long kt : sub.descendingKeySet()) {
            Point pt = r.keys.get(kt).at(chart, kt, VIEW, BOUNDS);
            if (Math.hypot(nextPt.getX() - pt.getX(), nextPt.getY() - pt.getY()) > quietPxPerMs * Math.max(1L, nextT - kt)) {
                return false;
            }
            nextPt = pt;
            nextT = kt;
        }
        Point winPt = r.at(chart, winStart, VIEW, BOUNDS);
        return Math.hypot(nextPt.getX() - winPt.getX(), nextPt.getY() - winPt.getY()) <= quietPxPerMs * Math.max(1L, nextT - winStart);
    }

    private static String checkNoteRearmInvariant(Chart chart, GesturePlan plan, Note target, String label) {
        List<ContactPlanner.Route> rs = flickRoutesFor(chart, plan, target);
        if (rs.isEmpty()) return label + ": no route covers flick note id=" + target.getId();
        for (ContactPlanner.Route r : rs) {
            long[] span = pinnedStrokeSpan(chart, r, target);
            if (span == null) continue;
            long start = span[0], end = span[1];
            if (start <= r.start) return null; // Fresh stroke from DOWN.
            if (routeQuietInWindow(chart, r, start, VIEW.getWidth() * QUIET_WIDTH_PER_MS)) return null;
            long lookMs = Math.max(r.start, start - SETTLE_MS);
            Point pLook = r.at(chart, lookMs, VIEW, BOUNDS);
            Point pStart = r.at(chart, start, VIEW, BOUNDS);
            Point pEnd = r.at(chart, end, VIEW, BOUNDS);
            double vx = pStart.getX() - pLook.getX(), vy = pStart.getY() - pLook.getY();
            double sx = pEnd.getX() - pStart.getX(), sy = pEnd.getY() - pStart.getY();
            double vl = Math.hypot(vx, vy), sl = Math.hypot(sx, sy);
            double cos = (vl > 1e-3 && sl > 1e-3) ? (vx * sx + vy * sy) / (vl * sl) : 1.0;
            if (cos <= REVERSE_COS) return null;
            return String.format("%s: moving continuation without %dms quiet settle or reversal (cos=%.3f, vIn=%.2f u/s)",
                    label, SETTLE_MS, cos, vl / (Math.max(1L, start - lookMs) / 1000.0) * 2.0 / VIEW.getWidth());
        }
        return label + ": no pinned flick stroke found on covering routes";
    }

    private static final class TrackerState {
        double x, y, px, py, pt;
        double lvx, lvy, lsp;
        boolean cons, locked;
        double consT = -1e9;
    }

    private static Set<Note> simulateFlickTracker(Chart chart, GesturePlan plan, List<Note> flicks, double dtSec, double phaseSec) {
        double maxEnd = 0.0;
        for (Note n : flicks) maxEnd = Math.max(maxEnd, n.getTimeSeconds() + 0.16);
        for (TouchEvent e : plan.events) maxEnd = Math.max(maxEnd, e.getEndMs() / 1000.0 + 0.02);
        Map<ContactPlanner.Route, TrackerState> active = new IdentityHashMap<>();
        Set<Note> hitNotes = Collections.newSetFromMap(new IdentityHashMap<Note, Boolean>());
        for (double ft = phaseSec; ft <= maxEnd; ft += dtSec) {
            long ftMs = Math.round(ft * 1000.0);
            Set<ContactPlanner.Route> liveNow = Collections.newSetFromMap(new IdentityHashMap<ContactPlanner.Route, Boolean>());
            for (TouchEvent e : plan.events) {
                if (e.getStartMs() > ftMs || e.getEndMs() < ftMs) continue;
                ContactPlanner.Route r = plan.routes.get(e);
                Point p = r.at(chart, ftMs, VIEW, BOUNDS);
                double px = toPhiraX(p, VIEW), py = toPhiraY(p, VIEW);
                liveNow.add(r);
                TrackerState s = active.get(r);
                if (s == null) {
                    s = new TrackerState();
                    s.x = s.px = px;
                    s.y = s.py = py;
                    s.pt = ft;
                    active.put(r, s);
                } else {
                    s.x = px;
                    s.y = py;
                }
            }
            active.keySet().retainAll(liveNow);
            for (TrackerState s : active.values()) {
                double df = ft - s.pt;
                if (df <= 1e-6) continue;
                double vx = (s.x - s.px) / df, vy = (s.y - s.py) / df;
                s.px = s.x; s.py = s.y; s.pt = ft;
                double sp = Math.hypot(vx, vy);
                if (sp < 0.5) {
                    s.locked = false;
                    if (s.cons && (ft - s.consT) * 1000.0 > 80.0) s.cons = false;
                    s.lsp = sp;
                } else if (sp < 1.14) {
                    if (s.cons && (ft - s.consT) * 1000.0 > 80.0) s.cons = false;
                    s.lvx = vx; s.lvy = vy; s.lsp = sp;
                } else if (!s.locked) {
                    s.cons = true; s.consT = ft; s.lvx = vx; s.lvy = vy; s.lsp = sp; s.locked = true;
                } else {
                    double dot = s.lsp > 1e-6 ? (vx * s.lvx + vy * s.lvy) / (sp * s.lsp) : 0.0;
                    if (dot < 0.1 || sp >= 5.0 * s.lsp) {
                        s.cons = true; s.consT = ft; s.lvx = vx; s.lvy = vy; s.lsp = sp;
                    } else {
                        if ((ft - s.consT) * 1000.0 > 80.0) s.cons = false;
                        s.lvx = vx; s.lvy = vy; s.lsp = sp;
                    }
                }
            }
            for (Note fn : flicks) {
                if (hitNotes.contains(fn) || fn.getTimeSeconds() - 0.005 > ft || fn.getTimeSeconds() + 0.135 < ft) continue;
                Point nc;
                try { nc = chart.position(fn, ft, VIEW, false); }
                catch (TapMod.NoSafePoint blocked) { continue; }
                Point nn = chart.judgeNormal(fn, ft, VIEW);
                if (nc == null || nn == null) continue;
                double cx = toPhiraX(nc, VIEW), cy = toPhiraY(nc, VIEW);
                double nx = nn.getX(), ny = nn.getY(), nl = Math.hypot(nx, ny);
                if (nl < 1e-6) continue;
                for (TrackerState s : active.values()) {
                    if (!s.cons) continue;
                    double dist = Math.abs((s.x - cx) * ny - (s.y - cy) * nx) / nl;
                    if (dist <= 0.23625) {
                        hitNotes.add(fn);
                        s.cons = false;
                        break;
                    }
                }
            }
        }
        return hitNotes;
    }

    private static void verifyChart(Chart chart, List<Note> checkedFlicks, String label, List<String> failures) {
        TapMod.begin(chart);
        GesturePlan plan = ContactPlanner.build(chart, VIEW, BOUNDS, GestureProfile.read(null));
        int failStart = failures.size();
        for (Note f : checkedFlicks) {
            String err = checkNoteRearmInvariant(chart, plan, f, label + "#id=" + f.getId());
            if (err != null) failures.add(err);
        }
        List<Note> allFlicks = new ArrayList<>();
        for (Note n : chart.getNotes()) if (n.getType() == 4) allFlicks.add(n);
        double[][] cadences = { { 1.0 / 120.0, 0.0 }, { 1.0 / 120.0, 0.004 }, { 1.0 / 60.0, 0.0 }, { 1.0 / 60.0, 0.008333 } };
        for (double[] c : cadences) {
            Set<Note> hits = simulateFlickTracker(chart, plan, allFlicks, c[0], c[1]);
            for (Note f : allFlicks) {
                if (!hits.contains(f)) {
                    failures.add(String.format("%s: FlickTracker missed note id=%d line=%d hit=%dms at dt=%.5fs phase=%.5fs",
                            label, f.getId(), f.getLineIndex(), ContactPlanner.hit(f), c[0], c[1]));
                }
            }
        }
        System.out.printf("CHECK %-28s -> %s%n", label, failures.size() == failStart ? "PASS" : "FAIL (" + (failures.size() - failStart) + " issues)");
    }

    public static void main(String[] args) throws Exception {
        TapMod.reload();
        List<String> failures = new ArrayList<>();

        // 1. Tap -> 105ms horizontal bridge -> perpendicular flick (generalizes L3 N100 at 46.114s).
        Note tapA = note(1, 1, 2.000, 2.000, .62f, 0);
        Note flickA = note(2, 4, 2.149, 2.149, .48f, 0);
        verifyChart(syntheticChart(.70f, Arrays.asList(tapA, flickA)), Arrays.asList(flickA), "synthetic-tap-105ms-orth", failures);

        // 2. Tap -> 67ms bridge -> perpendicular flick, plus same-direction Tap -> 55ms -> collinear flick.
        Note tapB = note(1, 1, 1.000, 1.000, .65f, 0);
        Note flickB = note(2, 4, 1.111, 1.111, .45f, 0);
        Note tapC = note(3, 1, 3.000, 3.000, .65f, 0);
        Note flickC = note(4, 4, 3.099, 3.099, .38f, 0);
        verifyChart(syntheticChart(.68f, Arrays.asList(tapB, flickB, tapC, flickC),
                (n, t, v) -> n.getId() <= 2 ? new Point(0f, 1f) : new Point(-1f, 0f)),
                Arrays.asList(flickB, flickC), "synthetic-short-bridge", failures);

        // 3. Moving Hold -> Flick must stay covered and trigger cleanly.
        Chart mh = movingHoldChart(.60f);
        verifyChart(mh, Arrays.asList(mh.getNotes().get(1)), "synthetic-moving-hold", failures);

        // 4. Static Hold catching Drag + Flick remains single-contact and triggers cleanly.
        Note h = note(1, 3, 1.000, 1.800, .50f, 0);
        Note d = note(2, 2, 1.300, 1.300, .50f, 1);
        Note f = note(3, 4, 1.500, 1.500, .50f, 1);
        Chart held = syntheticChart(.60f, Arrays.asList(h, d, f));
        TapMod.begin(held);
        GesturePlan heldPlan = ContactPlanner.build(held, VIEW, BOUNDS, GestureProfile.read(null));
        if (heldPlan.events.size() != 1) failures.add("held compatibility expected 1 route, got " + heldPlan.events.size());
        verifyChart(held, Arrays.asList(f), "synthetic-held-flick", failures);

        if (args.length > 0) {
            byte[] raw = Files.readAllBytes(Paths.get(args[0]));
            Chart chart = SharedChartImport.parseJson(new String(raw, StandardCharsets.UTF_8));
            Note n100 = null, n101 = null;
            for (Note n : chart.getNotes()) {
                if (n.getLineIndex() == 3 && n.getType() == 4 && ContactPlanner.hit(n) == 46114L) {
                    if (n.getPositionX() < 0) n100 = n;
                    else n101 = n;
                }
            }
            if (n100 == null || n101 == null) {
                failures.add("failed to locate desultory L3 N100/N101 flicks");
            } else {
                verifyChart(chart, Arrays.asList(n100, n101), "desultory-L3-N100-N101", failures);
            }

            // Confirm 84208..88515 (87.43s dual hold) preserves simultaneous dual-hold routes.
            TapMod.begin(chart);
            GesturePlan dPlan = ContactPlanner.build(chart, VIEW, BOUNDS, GestureProfile.read(null));
            int dualHolds = 0;
            for (TouchEvent e : dPlan.events) {
                if (e.getNote().getType() == 3 && e.getStartMs() <= 84220 && e.getEndMs() >= 88490) dualHolds++;
            }
            if (dualHolds < 2) failures.add("expected >=2 simultaneous dual holds at 87.43s, got " + dualHolds);
            System.out.printf("CHECK %-28s -> %s (dualHolds=%d)%n", "desultory-dual-hold-87s", dualHolds >= 2 ? "PASS" : "FAIL", dualHolds);
        }
        if (!failures.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String s : failures) sb.append(s).append('\n');
            throw new AssertionError(sb.toString().trim());
        }
        System.out.println("PASS PhiraFlickRearmRegression");
    }
}
