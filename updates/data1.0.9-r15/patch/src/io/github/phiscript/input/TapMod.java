package io.github.phiscript.input;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;
import android.content.Context;
import io.github.phiscript.AppSettings;
import io.github.phiscript.engine.*;
import java.util.*;
import java.io.*;

/** Keep each note's prepared random offset stable across hold samples. */
public final class TapMod {
    static final ThreadLocal<Boolean> planning = new ThreadLocal<>();
    static final ThreadLocal<java.util.concurrent.atomic.AtomicBoolean> preparationStop=new ThreadLocal<>();
    static final ThreadLocal<long[]> planningQueryCounts=new ThreadLocal<>();
    static void checkPlanningCancelled(){java.util.concurrent.atomic.AtomicBoolean stop=preparationStop.get();if(Thread.currentThread().isInterrupted()||stop!=null&&stop.get())throw new java.util.concurrent.CancellationException(tr("谱面预计算已取消"));}
    // Include the dispatch-to-input delay when a moving noise edge reaches a touch.
    private static final class Guard {
        final int backMs,aheadMs;final double back,ahead;final double[] shifts;
        Guard(int extra){
            backMs=extra==0?4:extra;aheadMs=extra==0?12:extra;back=backMs/1000.0;ahead=aheadMs/1000.0;
            if(extra==0)shifts=new double[]{0,.004,.008,.012,-.004};
            else{shifts=new double[(backMs+aheadMs)/4+1];for(int i=0;i<shifts.length;i++)shifts[i]=(-backMs+4*i)/1000.0;}
        }
    }
    private static volatile Guard guard=new Guard(0);
    /** Current session's timing uncertainty, in chart milliseconds. */
    public static int noiseLookBackMs(){return guard.backMs;}
    public static int noiseLookAheadMs(){return guard.aheadMs;}
    static boolean noiseAvoidanceEnabled(){return noiseAvoid;}
    static double escapePixels(Viewport view){return view.getHeight()*escape/1000.0;}
    private static final long SEARCH_BUDGET_MS=8;
    private static final ThreadLocal<Boolean> runtimeSearch=new ThreadLocal<>();
    private static final java.util.concurrent.atomic.AtomicLong searchTimeouts=new java.util.concurrent.atomic.AtomicLong();
    public static long searchTimeouts(){return searchTimeouts.get();}
    static class NoSafePoint extends IllegalStateException {
        NoSafePoint(String message) { super(message); }
    }
    private static final class DeadlineExceeded extends NoSafePoint {
        DeadlineExceeded(){super(tr("噪域安全检查超时，先释放此触点并等待下一次重试"));}
    }
    private static Context app;
    private static volatile boolean enabled=true,noiseAvoid=true;
    private static volatile float vertical=35,jitter=6,escape=2000;
    private static volatile ContactVariation variation=new ContactVariation(6,3f);
    private static final Map<Chart,Long> salts=Collections.synchronizedMap(new WeakHashMap<Chart,Long>());
    public static void init(Context c){if(c!=null)app=c.getApplicationContext();reload();}
    /** The editor and both input backends use the same overrides, bounds and defaults. */
    public static final class Settings {
        public final boolean enabled,noiseAvoid;
        public final float vertical,jitter,drift,escape;
        public final int delay,clock;
        private Settings(AppSettings prefs,Properties file){
            enabled=bool(raw(prefs,file,"tapmod_enabled","true"));
            noiseAvoid=bool(raw(prefs,file,"tap_noise_avoid","true"));
            vertical=value(raw(prefs,file,"tap_vertical_permille","35"),35,0,200);
            jitter=value(raw(prefs,file,"tap_jitter_permille","6"),6,0,20);
            delay=Math.round(value(raw(prefs,file,"tap_random_delay_ms","6"),6,0,ContactVariation.MAX_DELAY_MS));
            drift=value(raw(prefs,file,"tap_screen_drift_permille","3"),3,0,ContactVariation.MAX_DRIFT_PERMILLE);
            escape=value(raw(prefs,file,"tap_noise_escape_permille","2000"),2000,0,2000);
            String setting=raw(prefs,file,"tap_noise_clock_guard_ms","0");
            clock="16".equals(setting)?16:"24".equals(setting)?24:0;
        }
        private static String raw(AppSettings prefs,Properties file,String key,String fallback){
            String override=prefs==null?"":prefs.text(key,"");
            return override.isEmpty()?file.getProperty(key,fallback):override;
        }
    }
    public static Settings readSettings(Context context){
        Properties file=new Properties();
        try(InputStream in=new FileInputStream("/sdcard/PhigrosScript/tapmod.conf")){file.load(in);}catch(Exception ignored){}
        return new Settings(context==null?null:new AppSettings(context),file);
    }
    public static synchronized void reload(){
        Settings settings=readSettings(app);
        enabled=settings.enabled;noiseAvoid=settings.noiseAvoid;
        vertical=settings.vertical;jitter=settings.jitter;escape=settings.escape;
        variation=enabled?new ContactVariation(settings.delay,settings.drift):ContactVariation.OFF;
        guard=new Guard(settings.clock);
    }
    private static boolean bool(String s){return "true".equalsIgnoreCase(s)||"1".equals(s)||"yes".equalsIgnoreCase(s)||"on".equalsIgnoreCase(s);}
    private static float value(String s,float d,float lo,float hi){try{float v=Float.parseFloat(s);return Float.isFinite(v)?Math.max(lo,Math.min(hi,v)):d;}catch(Exception e){return d;}}
    public static void begin(Chart c){reload();salts.put(c,ContactVariation.chartSeed(c));searchTimeouts.set(0);}
    /** Exact preparation inputs; changing the safe-gap algorithm invalidates old paths. */
    static ContactVariation contactVariation(){return variation;}
    static String baseSignature(){
        return PreparedTrajectory.POLICY+"|"+enabled+"|"+noiseAvoid+"|"+Float.toHexString(enabled?vertical:0)
                +"|"+Float.toHexString(enabled?jitter:0)+"|"+Float.toHexString(noiseAvoid?escape:0)
                +"|"+(noiseAvoid?guard.backMs:0)+"|"+(noiseAvoid?guard.aheadMs:0)
                +"|"+preparationEdgeGuard()+"|"+preparationInwardFlick();
    }
    public static String preparationSignature(){return baseSignature()+"|"+variation.maxDelay+"|"+Float.toHexString(variation.maxDrift)+"|device2";}
    /** The distributed tracks already contain the base offset and note routing.
     * Timing guards and the final delay/drift are applied when installing each legacy track. */
    static boolean supportsCloudRouting(){
        return enabled&&noiseAvoid&&vertical==35&&jitter==6&&escape==2000&&preparationEdgeGuard()&&preparationInwardFlick();
    }
    public static boolean preparationEdgeGuard(){return app==null||new AppSettings(app).flag("gesture_edge_guard",true);}
    public static boolean preparationInwardFlick(){return app==null||new AppSettings(app).flag("gesture_flick_inward",true);}
    public static long preparationSalt(Chart c){synchronized(salts){Long salt=salts.get(c);if(salt==null){salt=ContactVariation.chartSeed(c);salts.put(c,salt);}return salt;}}
    public static void preparationSalt(Chart c,long salt){synchronized(salts){salts.put(c,salt);}}
    private static long mix(long x){x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;x=(x^(x>>>27))*0x94d049bb133111ebL;return x^(x>>>31);}
    private static double unit(long x){return (mix(x)>>>11)*0x1.0p-53*2-1;}
    private static long seed(Chart c,Note n){synchronized(salts){Long s=salts.get(c);if(s==null){s=ContactVariation.chartSeed(c);salts.put(c,s);}return s^Double.doubleToLongBits(n.getTimeSeconds())^mix(Double.doubleToLongBits(n.getPositionX()))^((long)n.getLineIndex()<<17)^(n.getAbove()?31:63);}}
    private static Point normal(Chart c,Note n,double t,Viewport v){Point p=c.judgeNormal(n,t,v);double m=Math.hypot(p.getX(),p.getY());if(!Double.isFinite(m)||m<1e-9)throw new IllegalStateException(tr("判定线方向无效"));return new Point((float)(p.getX()/m),(float)(p.getY()/m));}
    public static boolean avoids(Chart c){return noiseAvoid&&BlockAreaSet.count(c)>0;}
    private static boolean blocked(Chart c,Viewport v,Point p,double t){return BlockAreaSet.touchesNoise(c,v,p,t);}
    public static Point adjustNote(Chart c,Note n,double t,Viewport v,boolean visual,Point p){
        if(visual||p==null)return p;
        if(!enabled)return avoid(c,n,t,v,p);
        if(!Float.isFinite(p.getX())||!Float.isFinite(p.getY())||v.getWidth()<=2||v.getHeight()<=2)throw new IllegalArgumentException(tr("无效点击坐标"));
        Point dir=normal(c,n,t,v);long seed=seed(c,n);float amount=v.getHeight()*vertical/1000,amp=v.getHeight()*jitter/1000;
        float shift=amount+(float)unit(seed)*amp;
        float dx=dir.getX()*shift,dy=dir.getY()*shift,factor=1;
        if(dx>0)factor=Math.min(factor,(v.getRight()-1-p.getX())/dx);
        if(dx<0)factor=Math.min(factor,(v.getLeft()+1-p.getX())/dx);
        if(dy>0)factor=Math.min(factor,(v.getBottom()-1-p.getY())/dy);
        if(dy<0)factor=Math.min(factor,(v.getTop()+1-p.getY())/dy);
        factor=Math.max(0,factor);
        return avoid(c,n,t,v,new Point(p.getX()+dx*factor,p.getY()+dy*factor));
    }
    public static Point avoid(Chart c,Note n,double t,Viewport v,Point p){
        if(Boolean.TRUE.equals(planning.get()) || clearAt(c,v,p,t))return p;
        return withinBounds(c,n,t,v,p,new TouchBounds(v.getLeft(),v.getTop(),Math.nextDown(v.getRight()),Math.nextDown(v.getBottom())));
    }
    static boolean clearAt(Chart c,Viewport v,Point p,double t) {
        return clearAt(c,v,p,t,guard,Long.MAX_VALUE);
    }
    static boolean clearAt(Chart c,Viewport v,Point p,double t,long deadlineNanos) {
        return clearAt(c,v,p,t,guard,deadlineNanos);
    }
    private static boolean clearAt(Chart c,Viewport v,Point p,double t,Guard timing,long deadline) {
        long[] counts=planningQueryCounts.get();if(counts!=null)counts[0]++;
        checkDeadline(deadline);
        if(!avoids(c))return true;
        if(!BlockAreaSet.mayTouchPath(c,v,p,p,t-timing.back,t+timing.ahead)){checkDeadline(deadline);return true;}
        float rx=Math.round(p.getX()),ry=Math.round(p.getY());
        Point rounded=rx==p.getX()&&ry==p.getY()?p:new Point(rx,ry);
        for(double shift:timing.shifts){
            checkDeadline(deadline);boolean first=blocked(c,v,p,t+shift);checkDeadline(deadline);if(first)return false;
            if(rounded!=p&&blocked(c,v,rounded,t+shift))return false;
            checkDeadline(deadline);
        }
        boolean blocked=BlockAreaSet.blockedAtChanges(c,v,p,rounded,t-timing.back,t+timing.ahead);checkDeadline(deadline);if(blocked)return false;
        blocked=BlockAreaSet.crossesTranslation(c,v,p,p,t-timing.back,t+timing.ahead);checkDeadline(deadline);if(blocked)return false;
        if(rounded==p)return true;
        blocked=BlockAreaSet.crossesTranslation(c,v,rounded,rounded,t-timing.back,t+timing.ahead);checkDeadline(deadline);return !blocked;
    }
    static Point withinBounds(Chart c,Note n,double time,Viewport v,Point p,TouchBounds bounds) {
        return withinBounds(c,n,time,v,p,bounds,null,0);
    }
    static Point runtimeWithinBounds(Chart c,Note n,double time,Viewport v,Point p,TouchBounds bounds,Point previous,long previousMs){
        return runtimeWithinBounds(c,n,time,v,p,bounds,previous,previousMs,n.getType()==3);
    }
    static Point runtimeWithinBounds(Chart c,Note n,double time,Viewport v,Point p,TouchBounds bounds,Point previous,long previousMs,boolean pureHold){
        return runtimeWithinBounds(c,n,time,v,p,bounds,previous,previousMs,pureHold,n.getType()!=4);
    }
    static Point runtimeWithinBounds(Chart c,Note n,double time,Viewport v,Point p,TouchBounds bounds,Point previous,long previousMs,boolean pureHold,boolean preferInterior){
        Boolean old=runtimeSearch.get();runtimeSearch.set(true);
        try{return withinBounds(c,n,time,v,p,bounds,previous,previousMs,pureHold,preferInterior);}
        catch(DeadlineExceeded exceeded){searchTimeouts.incrementAndGet();throw exceeded;}
        finally{if(old==null)runtimeSearch.remove();else runtimeSearch.set(old);}
    }
    /** Prefer a reachable point in the same judgement band before releasing a held finger. */
    static Point withinBounds(Chart c,Note n,double time,Viewport v,Point p,TouchBounds bounds,Point previous,long previousMs) {
        return withinBounds(c,n,time,v,p,bounds,previous,previousMs,n.getType()==3);
    }
    static Point withinBounds(Chart c,Note n,double time,Viewport v,Point p,TouchBounds bounds,Point previous,long previousMs,boolean pureHold) {
        return withinBounds(c,n,time,v,p,bounds,previous,previousMs,pureHold,n.getType()!=4);
    }
    static Point withinBounds(Chart c,Note n,double time,Viewport v,Point p,TouchBounds bounds,Point previous,long previousMs,boolean pureHold,boolean preferInterior){
        Guard timing=guard;
        // Preflight may search exhaustively before the music clock starts.
        // Runtime search must yield to the dispatch loop so a held pointer is
        // lifted rather than left alive while an expensive search misses its tail.
        long deadline=avoids(c)&&Boolean.TRUE.equals(runtimeSearch.get())&&!Boolean.TRUE.equals(planning.get())?System.nanoTime()+SEARCH_BUDGET_MS*1000000L:Long.MAX_VALUE;
        Point start=new Point(bounds.x(p.getX()),bounds.y(p.getY()));
        boolean originalClear=clearAt(c,v,start,time,timing,deadline)&&connects(c,v,previous,start,previousMs,time,deadline);
        // A FLICK's planned endpoints already encode its direction and distance. Keep
        // these endpoints during preparation; its origin was chosen before building the swipe.
        boolean style=preferInterior && avoids(c);
        boolean holdAnchor=pureHold && style && previous!=null;
        boolean center=style && BlockAreaSet.largeCoverage(c,v,time);
        if(originalClear && (!holdAnchor || !center && Math.hypot(start.getX()-previous.getX(),start.getY()-previous.getY())<=v.getHeight()*.09)
                && !center && (!style || !BlockAreaSet.nearNoise(c,v,start,time)))return start;
        Point d=normal(c,n,time,v);
        float nx=d.getX(),ny=d.getY();
        double max=v.getHeight()*escape/1000.0, radius=ContactPlanner.radius(v);
        // A shared drag/flick anchor may already be displaced laterally. Measure any
        // further escape against the note's actual judgement strip, not that anchor.
        Boolean planningBefore=planning.get();
        planning.set(true);
        Point judge;
        try{judge=c.position(n,time,v,false);}
        finally{if(planningBefore==null)planning.remove();else planning.set(planningBefore);}
        if(judge==null)judge=p;
        double clipping=(start.getX()-judge.getX())*ny-(start.getY()-judge.getY())*nx;
        Point best=originalClear?start:null;
        boolean preferred=false;
        double nearest=Double.POSITIVE_INFINITY;
        // Gap centers are inserted between the judge normal and the regular
        // lanes. Generate the fixed lanes only when the search reaches them.
        ArrayList<Double> openings=new ArrayList<>();
        for(int lane=0;lane<25+openings.size();lane++) {
            checkSearchBudget(deadline);
            int grid=lane-openings.size();
            double shift=lane==0?0:grid<=0?openings.get(lane-1):
                    (grid%2==1?radius:-radius)*((grid+1)/2)/12;
            // For a non-hold this is a strict lower bound on the old score.
            if(!holdAnchor&&preferred&&shift*shift>=nearest)continue;
            if(Math.abs(shift+clipping)>radius+.01 || Math.abs(shift)>max)continue;
            Point origin=new Point((float)(start.getX()+shift*ny),(float)(start.getY()-shift*nx));
            double reach=Math.sqrt(Math.max(0,max*max-shift*shift));
            double[] span={-reach,reach};
            if(!BlockAreaSet.clip(origin.getX(),nx,bounds.left,bounds.right,span) ||
               !BlockAreaSet.clip(origin.getY(),ny,bounds.top,bounds.bottom,span))continue;
            List<double[]> gaps=safeGaps(c,v,origin,nx,ny,time,timing,span,deadline);
            for(double[] gap:gaps){
                double lo=gap[0],hi=gap[1],mid=(lo+hi)*.5;
                // Distances here start at the boundary of the hard touch footprint.
                // Preserve additional free space around a lone hazard; in a narrow opening
                // the two preferred margins meet at its center.
                double inset=style?Math.max(2,v.getHeight()*(1.0/30-1.0/108)+1):2;
                double left=lo<=span[0]+.001?lo:Math.min(mid,lo+inset);
                double right=hi>=span[1]-.001?hi:Math.max(mid,hi-inset);
                double target=center?mid:Math.max(left,Math.min(0,right));
                double projection=previous==null?0:(previous.getX()-origin.getX())*nx+(previous.getY()-origin.getY())*ny;
                double holdProjection=Math.max(left,Math.min(projection,right));
                boolean smoothTarget=holdAnchor && !center && Math.abs(target-holdProjection)<=v.getHeight()*.09;
                // If the styled point is unreachable during approach, also try the closest
                // interior point and the previous finger's projection before giving up.
                double hardInset=Math.min(2,(hi-lo)*.5);
                double[] candidates=holdAnchor && !smoothTarget
                        ? new double[]{holdProjection,target,Math.max(lo+hardInset,Math.min(projection,hi-hardInset)),
                                Math.max(lo+hardInset,Math.min(0,hi-hardInset))}
                        : new double[]{target,Math.max(lo+hardInset,Math.min(projection,hi-hardInset)),
                                Math.max(lo+hardInset,Math.min(0,hi-hardInset))};
                for(int attempt=0;attempt<candidates.length;attempt++){
                    double k=candidates[attempt];
                    boolean duplicate=false;
                    for(int earlier=0;earlier<attempt;earlier++)if(k==candidates[earlier]){duplicate=true;break;}
                    if(duplicate)continue;
                    Point point=at(bounds,origin,nx,ny,k);
                    boolean narrowCenter=center && k==mid && hi-lo<2*inset;
                    // Active continuous holds preserve interior projections across largeCoverage flips
                    // instead of jumping across open safe corridors to mid or raw edges.
                    boolean interior=holdAnchor
                            ? (!BlockAreaSet.nearNoise(c,v,point,time) || narrowCenter)
                            : ((!style || !BlockAreaSet.nearNoise(c,v,point,time)) && (!center || attempt==0) || narrowCenter);
                    double dxp=holdAnchor && !smoothTarget?point.getX()-previous.getX():k;
                    double dyp=holdAnchor && !smoothTarget?point.getY()-previous.getY():shift;
                    double distance=dxp*dxp+dyp*dyp;
                    if(best!=null && (preferred && !interior || preferred==interior && distance>=nearest))continue;
                    if(clearAt(c,v,point,time,timing,deadline)&&connects(c,v,previous,point,previousMs,time,deadline)){
                        best=point;nearest=distance;preferred=interior;
                    }
                }
            }
            if(lane==0 && preferred && (!holdAnchor || Math.hypot(best.getX()-previous.getX(),best.getY()-previous.getY())<=Math.max(16,v.getHeight()*.09)))return best;
            // The finite lateral grid can miss a narrow vertical opening altogether.
            // Try actual gap centers across the judgement band at this note's position.
            if(lane==0 && center && !preferred){
                double width=Math.min(max,radius);
                double[] band={Math.max(-width,-radius-clipping),Math.min(width,radius-clipping)};
                if(BlockAreaSet.clip(start.getX(),ny,bounds.left,bounds.right,band)
                        && BlockAreaSet.clip(start.getY(),-nx,bounds.top,bounds.bottom,band)){
                    Point across=null;double acrossDistance=Double.POSITIVE_INFINITY;
                    for(double[] gap:safeGaps(c,v,start,ny,-nx,time,timing,band,deadline)){
                        double mid=(gap[0]+gap[1])*.5;
                        if(Math.abs(mid)>.001)openings.add(mid);
                        // A slit parallel to the judge normal can fall entirely between the
                        // sampled lanes. Its transverse midpoint has the most edge reserve.
                        if(gap[1]-gap[0]<band[1]-band[0]-.01 && Math.abs(mid)<acrossDistance){
                            Point point=at(bounds,start,ny,-nx,mid);
                            if(clearAt(c,v,point,time,timing,deadline) && connects(c,v,previous,point,previousMs,time,deadline)){
                                across=point;acrossDistance=Math.abs(mid);
                            }
                        }
                    }
                    if(across!=null)return across;
                }
            }
        }
        if(best!=null)return best;
        // A held finger can already occupy a safe slit between two sampled lateral lanes.
        // Retain it only inside the current judgement band and escape distance, and certify
        // the entire stationary connection against moving noise at the actual chart times.
        if(pureHold&&previous!=null&&previous.getX()==bounds.x(previous.getX())&&previous.getY()==bounds.y(previous.getY())){
            double dx=previous.getX()-start.getX(),dy=previous.getY()-start.getY();
            double lateral=clipping+dx*ny-dy*nx;
            if(dx*dx+dy*dy<=max*max&&Math.abs(lateral)<=radius
                    &&clearAt(c,v,previous,time,timing,deadline)
                    &&connects(c,v,previous,previous,previousMs,time,deadline))return previous;
        }
        throw new NoSafePoint(tr("噪域内找不到可触控的同判定带落点"));
    }
    /** Merge adjacent cells after positive and subtractive masks have been composed.
     * A cancelled raw boundary must not shift the midpoint of a real opening. */
    private static List<double[]> safeGaps(Chart chart,Viewport view,Point origin,float nx,float ny,double time,
            Guard timing,double[] span,long deadline){
        ArrayList<Double> edges=new ArrayList<>();
        edges.add(span[0]);edges.add(span[1]);
        for(double shift:timing.shifts){
            checkDeadline(deadline);
            BlockAreaSet.cuts(chart,view,origin,nx,ny,time+shift,span[0],span[1],edges);
        }
        BlockAreaSet.cutsAtChanges(chart,view,origin,nx,ny,time-timing.back,time+timing.ahead,span[0],span[1],edges);
        Collections.sort(edges);
        ArrayList<double[]> gaps=new ArrayList<>();
        for(int i=1;i<edges.size();i++){
            double lo=edges.get(i-1),hi=edges.get(i);
            if(hi-lo<.00001)continue;
            double mid=(lo+hi)*.5;
            Point p=new Point((float)(origin.getX()+mid*nx),(float)(origin.getY()+mid*ny));
            if(!clearAt(chart,view,p,time,timing,deadline))continue;
            double[] last=gaps.isEmpty()?null:gaps.get(gaps.size()-1);
            if(last!=null && Math.abs(last[1]-lo)<.00001 && clearAt(chart,view,
                    new Point((float)(origin.getX()+lo*nx),(float)(origin.getY()+lo*ny)),time,timing,deadline))
                last[1]=hi;
            else gaps.add(new double[]{lo,hi});
        }
        return gaps;
    }
    private static Point at(TouchBounds bounds,Point origin,float nx,float ny,double offset){return new Point(bounds.x((float)(origin.getX()+offset*nx)),bounds.y((float)(origin.getY()+offset*ny)));}
    private static void checkSearchBudget(long deadline){
        checkDeadline(deadline);
    }
    private static void checkDeadline(long deadline){
        checkPlanningCancelled();
        if(deadline!=Long.MAX_VALUE&&System.nanoTime()>=deadline)throw new DeadlineExceeded();
    }
    private static boolean connects(Chart c,Viewport v,Point from,Point to,long fromMs,double seconds,long deadline){
        if(from==null||!avoids(c))return true;
        try{segment(c,v,from,to,fromMs,Math.round(seconds*1000),deadline);return true;}
        catch(DeadlineExceeded exceeded){throw exceeded;}
        catch(NoSafePoint blocked){return false;}
    }
    public static void segment(Chart c,Viewport v,Point a,Point b,long from,long to){
        segment(c,v,a,b,from,to,Long.MAX_VALUE);
    }
    /** Cooperative deadline between geometry queries and samples. One
     * BlockAreaSet primitive itself cannot be interrupted mid-query. */
    public static void segment(Chart c,Viewport v,Point a,Point b,long from,long to,long deadline){
        long[] counts=planningQueryCounts.get();if(counts!=null)counts[1]++;
        checkDeadline(deadline);
        Guard timing=guard;
        if(!avoids(c)||!BlockAreaSet.overlaps(c,from-timing.backMs,to+timing.aheadMs))return;
        if(!BlockAreaSet.mayTouchPath(c,v,a,b,from/1000.0-timing.back,to/1000.0+timing.ahead)){checkDeadline(deadline);return;}
        // A fast diagonal can share its overall bounding box with a moving mask
        // while remaining separated at every instant. Certify the actual swept
        // pieces with the same complete timing guard, including both endpoints.
        long duration=to-from;
        if(deadline!=Long.MAX_VALUE && duration>1 && duration<=32
                && Math.max(Math.abs(b.getX()-a.getX()),Math.abs(b.getY()-a.getY()))>2){
            int pieces=(int)Math.min(duration,8);
            Point previous=a;
            boolean separated=true;
            for(int i=1;i<=pieces;i++){
                checkDeadline(deadline);
                double f=i/(double)pieces;
                Point next=i==pieces?b:new Point((float)(a.getX()+((double)b.getX()-a.getX())*f),
                        (float)(a.getY()+((double)b.getY()-a.getY())*f));
                double start=(from+duration*((i-1)/(double)pieces))/1000.0;
                double finish=(from+duration*f)/1000.0;
                if(BlockAreaSet.mayTouchPath(c,v,previous,next,start-timing.back,finish+timing.ahead)){
                    separated=false;break;
                }
                previous=next;
            }
            if(separated){checkDeadline(deadline);return;}
        }
        for(double shift:timing.shifts){checkDeadline(deadline);boolean blocked=BlockAreaSet.crossesTranslation(c,v,a,b,from/1000.0+shift,to/1000.0+shift);checkDeadline(deadline);if(blocked)throw new NoSafePoint(tr("移动噪域将扫过连续触点，应在此抬指"));}
        double dx=b.getX()-a.getX(),dy=b.getY()-a.getY(),distance=Math.hypot(dx,dy);
        int slices=(int)Math.min(4096,Math.max(1,Math.ceil(Math.abs(to-from)/4.0)));
        // Test intersections analytically as well as sampled pixels. A sub-pixel-wide
        // static strip can lie entirely between consecutive touch samples.
        if(distance>.001)for(int k=0;k<slices;k++){
            checkDeadline(deadline);
            double lo=k/(double)slices,hi=(k+1)/(double)slices;
            double time=(from+(to-from)*(lo+hi)*.5)/1000.0;
            ArrayList<Double> edges=new ArrayList<>();
            BlockAreaSet.cuts(c,v,a,(float)dx,(float)dy,time,lo,hi,edges);
            checkDeadline(deadline);
            BlockAreaSet.cutsAtChanges(c,v,a,(float)dx,(float)dy,
                (from+(to-from)*lo)/1000.0-timing.back,(from+(to-from)*hi)/1000.0+timing.ahead,lo,hi,edges);
            checkDeadline(deadline);
            if(edges.isEmpty())continue;
            edges.add(lo);edges.add(hi);Collections.sort(edges);
            for(int j=1;j<edges.size();j++){
                checkDeadline(deadline);
                double f=(edges.get(j-1)+edges.get(j))*.5;
                Point q=new Point((float)(a.getX()+dx*f),(float)(a.getY()+dy*f));
                if(!clearAt(c,v,q,(from+(to-from)*f)/1000.0,timing,deadline))throw new NoSafePoint(tr("连续手势穿过噪域"));
            }
        }
        // Translation has an analytic sweep, rotation and scale still require
        // samples. Cover every archived millisecond, including odd ticks of a
        // stationary HOLD. Keep the spatial subdivision for long moves.
        int ticks=(int)Math.max(1,Math.min(16384,Math.abs(duration)));
        int perTick=(int)Math.max(1,Math.min(16384/ticks,Math.ceil(distance/(2*ticks))));
        int count=ticks*perTick;
        for(int i=0;i<=count;i++){
            double f=i/(double)count;
            Point p=i==0?a:i==count?b:new Point(a.getX()+(b.getX()-a.getX())*(float)f,
                    a.getY()+(b.getY()-a.getY())*(float)f);
            checkDeadline(deadline);
            if(!clearAt(c,v,p,(from+duration*f)/1000,timing,deadline))
                throw new NoSafePoint(tr("此段连续手势经过噪域，应在此抬指"));
        }
    }
}
