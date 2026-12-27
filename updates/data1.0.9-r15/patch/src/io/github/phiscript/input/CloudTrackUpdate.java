package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.root.UiDesign;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

/**
 * Upgrade the immutable v5 download without storing a second library on the
 * device. The APK stores only changed tracks. PTD2 consumes both streams
 * sequentially, even when a gesture is split and every later byte shifts.
 * The original archive is verified by CloudPlanSource and the reconstructed
 * track stream is verified by PreparedTrajectory, including its SHA-256.
 */
final class CloudTrackUpdate extends InputStream {
    private static final int MAGIC=0x50544432; // PTD2
    private final DataInputStream original,delta;
    private final byte[] block=new byte[8192];
    private final AtomicBoolean cancel;
    final int length;
    private int remaining,baseRemaining,run;
    private boolean copy;
    private final byte[] single=new byte[1];

    static GesturePlan install(Context context, DataInputStream original, int size, String key,
            io.github.phiscript.engine.Chart chart, GestureProfile profile,
            io.github.phiscript.engine.Viewport reference, TouchBounds full,
            io.github.phiscript.engine.Viewport destination, TouchBounds bounds, AtomicBoolean cancel)
            throws IOException {
        if(!key.matches("[0-9a-f]{64}"))throw invalid();
        // Decide by the signed member header. A complete portable track must
        // never touch AssetManager, even if an obsolete delta happens to exist.
        if (portable(original, size, key)) {
            return PreparedTrajectory.readCloud(chart,profile,reference,full,original,size,
                    key,destination,bounds,cancel);
        }
        InputStream file;
        try { file=context.getAssets().open("touch-v10/"+key+".gz"); }
        catch (FileNotFoundException absent) { throw invalid(); }
        try(InputStream deltaFile=file;
                DataInputStream delta=new DataInputStream(new BufferedInputStream(new GZIPInputStream(deltaFile,16384),16384))){
            CloudTrackUpdate update=new CloudTrackUpdate(original,size,delta,cancel);
            return PreparedTrajectory.readCloud(chart,profile,reference,full,update,update.length,
                    key,destination,bounds,cancel);
        }
    }

    private static boolean portable(DataInputStream source,int length,String fingerprint) throws IOException {
        // installCloud wraps the decompressed archive in BufferedInputStream.
        // Bound both UTF fields before reading them. The full decoder verifies
        // geometry, event bounds, checksums and the gzip trailer after reset.
        if (!source.markSupported() || length < 76) throw invalid();
        source.mark(512);
        try {
            if (source.readInt()!=PreparedTrajectory.MAGIC
                    || source.readInt()!=PreparedTrajectory.VERSION
                    || source.readUnsignedShort()!=64) throw invalid();
            byte[] id=new byte[64];
            source.readFully(id);
            if (!fingerprint.equals(new String(id, java.nio.charset.StandardCharsets.US_ASCII))) throw invalid();
            int count=source.readUnsignedShort();
            if (count<1 || count>384 || 76+count>length-32) throw invalid();
            byte[] settings=new byte[count];
            source.readFully(settings);
            return PreparedChartStore.PORTABLE_SETTINGS.equals(
                    new String(settings,java.nio.charset.StandardCharsets.US_ASCII));
        } finally { source.reset(); }
    }

    CloudTrackUpdate(DataInputStream original,int size,DataInputStream delta,AtomicBoolean cancel)throws IOException{
        if(delta.readInt()!=MAGIC || delta.readInt()!=size)throw invalid();
        length=delta.readInt();
        if(length<64 || length>PreparedTrajectory.MAX_BYTES || size<64 || size>PreparedTrajectory.MAX_BYTES)throw invalid();
        remaining=length;
        baseRemaining=size;
        this.original=original;
        this.delta=delta;
        this.cancel=cancel;
    }

    private void discard(int count)throws IOException{
        while(count>0){
            PreparedTrajectory.cancelled(cancel);
            int n=Math.min(count,block.length);
            original.readFully(block,0,n);
            baseRemaining-=n;
            count-=n;
        }
    }

    @Override public int read(byte[] out,int start,int count)throws IOException{
        if(start<0||count<0||start>out.length-count)throw new IndexOutOfBoundsException();
        if(count==0)return 0;
        PreparedTrajectory.cancelled(cancel);
        if(remaining==0){
            if(delta.read()!=-1)throw invalid();
            // Validate the full downloaded member, including its gzip trailer.
            discard(baseRemaining);
            if(original.read()!=-1)throw invalid();
            return -1;
        }
        if(run==0){
            int skip=delta.readInt(),size=delta.readInt();
            if(skip<0||skip>baseRemaining||size==0||size>remaining||size< -remaining)throw invalid();
            copy=size>0;
            run=Math.abs(size);
            if(copy&&run>baseRemaining-skip)throw invalid();
            discard(skip);
        }
        int n=Math.min(count,Math.min(run,16384));
        (copy?original:delta).readFully(out,start,n);
        if(copy)baseRemaining-=n;
        remaining-=n;
        run-=n;
        return n;
    }

    @Override public int read()throws IOException{
        return read(single,0,1)<0?-1:single[0]&255;
    }

    private static IOException invalid(){
        return new IOException(UiDesign.words("触点更新数据与谱库不匹配，请重新导入配套的 v5 整包。",
                "Touch updates do not match the library. Import the matching v5 offline pack again."));
    }
}
