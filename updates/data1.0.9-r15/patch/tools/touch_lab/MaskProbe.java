package io.github.phiscript.input;

import io.github.phiscript.engine.*;
import java.io.*;
import java.nio.file.*;
import java.util.Random;
import java.util.zip.GZIPInputStream;
import org.json.*;

/** Reproducible mask samples from the Android implementation, independent of the JS decoder. */
public final class MaskProbe {
    public static void main(String[] args) throws Exception {
        Path members = Paths.get(args[0]);
        JSONArray charts = new JSONArray(new String(Files.readAllBytes(Paths.get(args[1])), "UTF-8"));
        Path destination = Files.createDirectories(Paths.get(args[2]));
        for (int i = 0; i < charts.length(); i++) {
            JSONObject row = charts.getJSONObject(i);
            String key = row.getString("sha1");
            if (!key.matches("[a-f0-9]{40}")) throw new IOException("Chart ID");
            Path file = members.resolve(key + ".ptg.gz");
            try (RandomAccessFile index = new RandomAccessFile(file.toFile(), "r");
                 DataInputStream input = new DataInputStream(new BufferedInputStream(
                         new GZIPInputStream(Files.newInputStream(file))))) {
                index.seek(index.length() - 4);
                int length = Integer.reverseBytes(index.readInt());
                input.mark(114);
                input.readInt();
                input.readInt();
                String fingerprint = input.readUTF();
                input.reset();
                Chart c = PlaybackArchive.readHeader(input, length, fingerprint).chart();
                long end = 0;
                for (Note note : c.getNotes()) {
                    end = Math.max(end, Math.round(Math.max(note.getTimeSeconds(),note.getEndSeconds())*1000));
                }
                Random random = new Random(95642);
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                        Files.newOutputStream(destination.resolve(key + ".bin"))))) {
                    for (int t = 0; t <= end; t += 13) {
                        if (!BlockAreaSet.overlaps(c,t,t)) continue;
                        for (int j=0; j<5; j++) {
                            int x = random.nextInt(1920), y = random.nextInt(1080);
                            out.writeInt(t);
                            out.writeShort(x);
                            out.writeShort(y);
                            out.writeBoolean(BlockAreaSet.covers(c, x, y, 0, 0, 1920, 1080, t / 1000.));
                        }
                    }
                }
                System.out.println("Mask " + key + " " + (Files.size(destination.resolve(key+".bin")) / 9));
            }
        }
    }
}
