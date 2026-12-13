package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.root.UiDesign;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

/**
 * Upgrade the immutable v5 download without storing a second library on the
 * device. The APK contains one compressed XOR stream per source fingerprint.
 * The original archive is verified by CloudPlanSource and the reconstructed
 * track stream is verified by PreparedTrajectory, including its SHA-256.
 */
final class CloudTrackUpdate extends InputStream {
    private static final int MAGIC=0x50544431; // PTD1
    private final DataInputStream original,delta;
    private final byte[] block=new byte[8192];
    private final AtomicBoolean cancel;
    final int length;
    private int remaining,baseRemaining;

    static GesturePlan install(Context context, DataInputStream original, int size, String key,
            io.github.phiscript.engine.Chart chart, GestureProfile profile,
            io.github.phiscript.engine.Viewport reference, TouchBounds full,
            io.github.phiscript.engine.Viewport destination, TouchBounds bounds, AtomicBoolean cancel)
            throws IOException {
        if(!key.matches("[0-9a-f]{64}"))throw invalid();
        try(InputStream file=context.getAssets().open("touch-v9/"+key+".gz");
                DataInputStream delta=new DataInputStream(new GZIPInputStream(file,8192))){
            CloudTrackUpdate update=new CloudTrackUpdate(original,size,delta,cancel);
            return PreparedTrajectory.readCloud(chart,profile,reference,full,update,update.length,
                    key,destination,bounds,cancel);
        }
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

    @Override public int read(byte[] out,int start,int count)throws IOException{
        if(start<0||count<0||count>out.length-start)throw new IndexOutOfBoundsException();
        if(count==0)return 0;
        PreparedTrajectory.cancelled(cancel);
        if(remaining==0){
            if(delta.read()!=-1)throw invalid();
            // A shorter replacement can discard the tail, but still check the
            // base stream's advertised size and gzip trailer before installation.
            while(baseRemaining>0){
                PreparedTrajectory.cancelled(cancel);
                int n=Math.min(baseRemaining,block.length);
                original.readFully(block,0,n);
                baseRemaining-=n;
            }
            if(original.read()!=-1)throw invalid();
            return -1;
        }
        int n=Math.min(Math.min(remaining,count),block.length);
        delta.readFully(out,start,n);
        int shared=Math.min(n,baseRemaining);
        original.readFully(block,0,shared);
        for(int i=0;i<shared;i++)out[start+i]^=block[i];
        remaining-=n;
        baseRemaining-=shared;
        return n;
    }

    @Override public int read()throws IOException{
        byte[] one=new byte[1];
        return read(one,0,1)<0?-1:one[0]&255;
    }

    private static IOException invalid(){
        return new IOException(UiDesign.words("触点更新数据与谱库不匹配，请重新导入配套的 v5 整包。",
                "Touch updates do not match the library. Import the matching v5 offline pack again."));
    }
}