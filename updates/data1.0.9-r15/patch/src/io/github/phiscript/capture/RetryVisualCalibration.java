package io.github.phiscript.capture;

import android.graphics.RectF;
import android.os.SystemClock;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.SessionSettings;
import io.github.phiscript.engine.Chart;
import io.github.phiscript.engine.Viewport;
import io.github.phiscript.input.ChartPlaybackClock;
import io.github.phiscript.vision.VisualNoteDetector;
import static io.github.phiscript.root.UiDesign.words;

/** A read-only observer of the existing gameplay watchdog frames. The
 * scheduler is the only writer to contacts and applies corrections at slice
 * boundaries. There is no extra capture, retry, chart seek or preference write. */
public final class RetryVisualCalibration {
    public static final String ENABLED="phigros_visual_refine";
    private final int width,height;
    private final long compensation,initial;
    private final ChartPlaybackClock playback;
    private final PhigrosCourseClock alignment;
    private final CourseHudProbe hud;
    private final VisualNoteDetector detector=new VisualNoteDetector(new RectF(0,0,1,1));
    private long next,reported=-1;
    private boolean disabled;

    public RetryVisualCalibration(Chart chart,long start,Viewport view,int width,int height,
            SessionSettings settings,ChartPlaybackClock playback){
        this.playback=playback;this.width=width;this.height=height;initial=start;
        compensation=(long)settings.getTouchOffsetMs()-settings.getCaptureLagMs();
        alignment=PhigrosCourseClock.forRetry(chart,start-compensation,width,height,view);
        hud=new CourseHudProbe(settings.getPhiraPauseRoi());
        next=start-compensation+Math.round(chart.getFirstNoteSeconds()*1000)-1800;
    }
    public void observe(CapturedFrame frame){
        if(disabled || frame.getScreenWidth()!=width || frame.getScreenHeight()!=height)return;
        long at=frame.getUptimeMs(),now=SystemClock.uptimeMillis();
        if(at<next || at>now || now-at>220)return;
        next=at+65;
        try{
            if(hud.observe(frame.getBitmap())==null)return;
            long estimate=alignment.observe(detector.detect(frame.getBitmap()),at,SystemClock.uptimeMillis());
            if(estimate<0)return;
            long target=estimate+compensation;
            now=SystemClock.uptimeMillis();
            if(Math.abs(target-initial)>80 || now-at>250)return;
            boolean corrected=playback.refine(target,now);
            if((corrected || Math.abs(target-initial)<4) && (reported<0 || now-reported>=15000)){
                reported=now;
                RuntimeState.INSTANCE.log(words("音符校准 · 相对原时钟 ","Visual alignment · estimated offset ")+
                        (target>initial?"+":"")+(target-initial)+" ms");
            }
        }catch(RuntimeException|OutOfMemoryError unavailable){
            disabled=true;
            RuntimeState.INSTANCE.log(words("画面校准不可用，沿用当前时钟。","Visual correction unavailable. Keeping current timing."));
        }
    }
}
