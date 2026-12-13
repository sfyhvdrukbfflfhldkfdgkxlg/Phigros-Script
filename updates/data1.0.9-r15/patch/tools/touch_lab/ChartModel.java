package io.github.phiscript.input;

import io.github.phiscript.assets.SharedChartImport;
import io.github.phiscript.engine.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.zip.*;

/** Host-only. Snapshot the real moving judgement strips, independently of the track planner. */
public final class ChartModel {
    private static final Viewport VIEW = PreparedChartStore.CLOUD_VIEW;
    private static final TouchBounds BOUNDS = PreparedChartStore.CLOUD_BOUNDS;
    private static final int FIRST = -240, LAST = 180;
    private static final int LIMIT = 128 << 20;
    private static final int FORMAT = 0x54474c33; // TGL3, includes full hold tails

    private static byte[] read(ZipFile source, String name) throws IOException {
        ZipEntry entry = source.getEntry(name);
        if (entry == null || entry.getSize() < 1 || entry.getSize() > LIMIT) throw new IOException("Invalid size " + name);
        byte[] bytes = new byte[(int)entry.getSize()];
        try (DataInputStream in = new DataInputStream(source.getInputStream(entry))) {
            in.readFully(bytes);
            if (in.read() != -1) throw new IOException("Trailing chart data");
        }
        return bytes;
    }

    private static void model(byte[] raw, Path output, boolean withTrack) throws Exception {
        String fingerprint = PreparedChartStore.digest(raw);
        Path temp = Files.createTempFile(output.getParent(), "model-", ".part");
        Chart chart = SharedChartImport.parseJson(new String(raw, StandardCharsets.UTF_8));
        if (chart.getNotes().size() > 100000) throw new IOException("Too many notes");
        TapMod.begin(chart);
        TapMod.planning.set(true);
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                    new GZIPOutputStream(Files.newOutputStream(temp), 65536), 65536))) {
                out.writeInt(FORMAT);
                out.writeBytes(fingerprint);
                out.writeDouble(chart.getOffsetSeconds());
                out.writeInt(chart.getNotes().size());
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                DataOutputStream samples = new DataOutputStream(buffer);
                for (Note note : chart.getNotes()) {
                    long hit = ContactPlanner.hit(note);
                    out.writeInt(note.getId());
                    out.writeByte(note.getType());
                    out.writeInt(Math.toIntExact(hit));
                    int tail = Math.toIntExact(Math.round(note.getEndSeconds()*1000.0));
                    out.writeInt(tail);
                    buffer.reset();
                    Point previous = null, normal = null;
                    int count = 0;
                    // Use exact integer chart milliseconds. Run-length encoding changes no float.
                    long last = note.getType()==3 ? Math.max(LAST,tail-hit) : LAST;
                    if (last > 2500000) throw new IOException("Unbounded hold");
                    for (int dt = FIRST; dt <= last; dt++) {
                        double t = Math.max(0,hit+dt) / 1000.0;
                        Point p = chart.position(note,t,VIEW,false), d = chart.judgeNormal(note,t,VIEW);
                        if (p==null || d==null || !Float.isFinite(p.getX()) || !Float.isFinite(p.getY())
                                || !(Math.hypot(d.getX(),d.getY()) > 1e-7)) throw new IOException("Invalid line " + note.getId());
                        if (p.equals(previous) && d.equals(normal)) continue;
                        samples.writeInt(dt);
                        samples.writeFloat(p.getX()); samples.writeFloat(p.getY());
                        samples.writeFloat(d.getX()); samples.writeFloat(d.getY());
                        previous = p;
                        normal = d;
                        count++;
                    }
                    out.writeInt(count);
                    buffer.writeTo(out);
                }
                BlockAreaSet.writeCompiled(out,chart);
            }
            Files.move(temp,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {
            TapMod.planning.remove();
            Files.deleteIfExists(temp);
        }
        if (withTrack) {
            GestureProfile profile = GestureProfile.read(null);
            GesturePlan plan = ContactPlanner.build(chart,VIEW,BOUNDS,profile);
            if (plan.unavailableNotes!=0) throw new IOException("Planner cannot serve " + plan.unavailableNotes + " notes");
            PreparedTrajectory tracks = PreparedTrajectory.prepare(chart,plan,profile,VIEW,BOUNDS,null);
            byte[] bytes = PreparedTrajectory.encodePortable(tracks.finishGeometry(chart,plan,null),tracks,fingerprint);
            PlaybackArchive archive = PlaybackArchive.compile(chart,VIEW,bytes.length);
            try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(output.resolveSibling("local.ptg.gz")))) {
                archive.write(out,fingerprint,bytes);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createDirectories(Paths.get(args[1]));
        if (args.length == 2) {
            Path chart = Paths.get(args[0]);
            if (Files.size(chart) > LIMIT) throw new IOException("Chart size limit");
            model(Files.readAllBytes(chart), directory.resolve("local.geom.gz"),true);
            return;
        }
        try (ZipFile source = new ZipFile(args[0])) {
            JSONArray entries = new JSONObject(new String(read(source,"swordalt-catalog.json"),
                    StandardCharsets.UTF_8)).getJSONArray("entries");
            for (String row : Files.readAllLines(Paths.get(args[2]),StandardCharsets.UTF_8)) {
                JSONObject entry = entries.getJSONObject(Integer.parseInt(row.trim()));
                String key = entry.getString("sha1");
                if (!key.matches("[0-9a-f]{40}")) throw new IOException("Invalid catalog key");
                Path file = directory.resolve(key+".geom.gz");
                if (Files.exists(file)) continue;
                model(read(source,"charts/"+entry.getString("path")),file,false);
                System.out.println(row + " " + key + " " + Files.size(file));
            }
        }
    }
}
