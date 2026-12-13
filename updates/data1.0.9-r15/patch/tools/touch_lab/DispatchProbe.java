package io.github.phiscript.input;

import android.accessibilityservice.GestureDescription;
import android.accessibilityservice.GestureDescription.StrokeDescription;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.WindowManager;
import android.view.WindowMetrics;
import io.github.phiscript.AppSettings;
import io.github.phiscript.engine.*;
import io.github.phiscript.root.InputBackend;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicBoolean;
import kotlin.Unit;
import org.json.*;

/** Capture the Android player with the repository's accessibility framework model.
 * The test uses a virtual clock. It never opens a game, network, or actual input device. */
public final class DispatchProbe {
    static final int EPOCH=100000;
    static final int WIDTH=Integer.getInteger("phiscript.width",1920),HEIGHT=Integer.getInteger("phiscript.height",1080);
    static final int DPI=Integer.getInteger("phiscript.dpi",160);
    static final Viewport VIEW=new Viewport(0,0,WIDTH,HEIGHT);
    static final class Device extends TouchService {
        Device(){
            displayWidth=WIDTH;displayHeight=HEIGHT;
            callbackMs=Integer.getInteger("phiscript.callback",2);
            if(callbackMs<0||callbackMs>100)throw new IllegalArgumentException("callback out of range");
        }
        @Override public android.content.res.Resources getResources(){
            return new android.content.res.Resources(){
                @Override public android.util.DisplayMetrics getDisplayMetrics(){
                    android.util.DisplayMetrics m=super.getDisplayMetrics();
                    m.widthPixels=WIDTH;m.heightPixels=HEIGHT;m.density=DPI/160f;
                    return m;
                }
            };
        }
        @Override public Object getSystemService(String name) {
            if(!WINDOW_SERVICE.equals(name))return super.getSystemService(name);
            return new WindowManager(){
                @Override public WindowMetrics getMaximumWindowMetrics(){
                    return new WindowMetrics(){
                        @Override public Rect getBounds(){return new Rect(){
                            @Override public int width(){return WIDTH;}
                            @Override public int height(){return HEIGHT;}
                        };}
                    };
                }
            };
        }
    }
    static void capture(String key,Path in,Path out)throws Exception{
        Device service=new Device();
        TapMod.init(service);
        Path source=in.resolve(key+".ptg");
        Chart chart;
        try (DataInputStream d=new DataInputStream(new BufferedInputStream(Files.newInputStream(source)))){
            d.mark(114);
            d.readInt();d.readInt();
            String fingerprint=d.readUTF();
            d.reset();
            PlaybackArchive archive=PlaybackArchive.readHeader(d,Files.size(source),fingerprint);
            chart=archive.chart();
            TouchBounds b=TouchSafety.read(service,WIDTH,HEIGHT,VIEW).bounds;
            GesturePlan.decodePrepared(chart,GestureProfile.read(service),VIEW,b,d,archive.trackLength,fingerprint);
        }
        try(DataOutputStream log=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(out.resolve(key+".strokes"))))){
            log.writeInt(0x54535433);
            log.writeBytes(key);
            log.writeInt(WIDTH);log.writeInt(HEIGHT);log.writeInt(DPI);log.writeInt(service.callbackMs);
            service.after=g->{
                long duration=0;
                for(StrokeDescription s:g.strokes)duration=Math.max(duration,s.start+s.duration);
                long base=SystemClock.now-duration-service.callbackMs-EPOCH;
                try{
                    for(StrokeDescription s:g.strokes){
                        log.writeInt(s.getId());
                        log.writeInt(s.parent);
                        log.writeInt(Math.toIntExact(base+s.start));
                        log.writeInt(Math.toIntExact(s.duration));
                        log.writeBoolean(s.keep);
                        log.writeInt(s.path.points.size());
                        for(float[] p:s.path.points){log.writeFloat(p[0]);log.writeFloat(p[1]);}
                    }
                }catch(IOException failure){throw new UncheckedIOException(failure);}
            };
            SystemClock.now=EPOCH-250;
            ChartMultiTouchPlayer.play(service,chart,EPOCH,VIEW,new AtomicBoolean(),
                    s->{System.out.println(s);return Unit.INSTANCE;},new AtomicBoolean(),new AtomicBoolean());
            if(service.frameworkFailed||service.cancellationReason!=null||!service.roots.isEmpty())
                throw new AssertionError("Invalid Android continuation "+service.cancellationReason);
            System.out.println(key+" batches="+service.sends+" peak="+service.peak+" downs="+service.downs.size()+" ups="+service.ups.size());
            GesturePlan.clearPrepared();
        }
    }
    public static void main(String[] args)throws Exception{
        InputBackend.rootEnabled=false;
        AppSettings.smart=AppSettings.catchDrags=AppSettings.flicks=AppSettings.combos=true;
        AppSettings.edges=AppSettings.inward=true;
        AppSettings.values.clear();
        AppSettings.values.put("phiraAutomaticViewport","true");
        GestureDescription.maxStrokes=10;
        JSONArray ix=new JSONArray(new String(Files.readAllBytes(Paths.get(args[1])),"UTF-8"));
        Path out=Files.createDirectories(Paths.get(args[2]));
        for(int i=0;i<ix.length();i++){
            if(args.length>3&&!args[3].contains(String.valueOf(i+1)))continue;
            String key=ix.getJSONObject(i).getString("sha1");
            if(!key.matches("[a-f0-9]{40}"))throw new IOException("Bad key");
            capture(key,Paths.get(args[0]),out);
        }
    }
}
