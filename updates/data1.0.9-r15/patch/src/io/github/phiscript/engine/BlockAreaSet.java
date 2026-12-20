package io.github.phiscript.engine;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.util.Log;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.DoublePredicate;
import org.json.JSONArray;
import org.json.JSONObject;

/* JADX INFO: loaded from: /workspace/scratch/2b9f58baff87/analysis/classes11.dex */
public final class BlockAreaSet {
    private static final ThreadLocal<BlockAreaSet> pending = new ThreadLocal<>();
    public static void clear(){pending.remove();}
    private final BlockArea[] normal;
    private final BlockArea[] subtract;
    private final ActiveIndex normalIndex,subtractIndex;
    private final boolean cacheWindows;
    private final double[] changeTimes;
    private final java.util.concurrent.atomic.AtomicReferenceArray<WindowBounds> windows =
            new java.util.concurrent.atomic.AtomicReferenceArray<>(8);
    private final java.util.concurrent.atomic.AtomicReferenceArray<MaskWindow> maskWindows =
            new java.util.concurrent.atomic.AtomicReferenceArray<>(16);
    private boolean singleInvert;
    private double coverageTime=Double.NaN,coverageAspect;
    private boolean latestCoverage;
    // Radius in units of viewport height: 10 physical pixels at 1080p.
    private static final double TOUCH_RADIUS = 1.0 / 108.0;
    private static final Map<Object, BlockAreaSet> MAP = Collections.synchronizedMap(new WeakHashMap());
    private static final BlockAreaSet EMPTY = new BlockAreaSet(new BlockArea[0], new BlockArea[0]);
    private static final int AREA_HEADER_BYTES = 6 * Double.BYTES + 3 * Integer.BYTES;
    private static final int KEY_BYTES = 3 * Double.BYTES + 2;
    private static final int ANCHORED_KEY_BYTES = KEY_BYTES + 2 * Double.BYTES;

    private BlockAreaSet(BlockArea[] blockAreaArr, BlockArea[] blockAreaArr2) {
        this.normal = blockAreaArr;
        this.subtract = blockAreaArr2;
        this.normalIndex=new ActiveIndex(blockAreaArr);this.subtractIndex=new ActiveIndex(blockAreaArr2);
        cacheWindows=boundedWindows(blockAreaArr,blockAreaArr2);
        ArrayList<Double> times=new ArrayList<>();
        for(BlockArea[] group:new BlockArea[][]{normal,subtract})for(BlockArea area:group){
            if(area.appear>=area.disappear)continue;
            times.add(area.appear);times.add(area.disappear);
            for(double[] track:new double[][]{area.move.time,area.rotate.time,area.scale.time})
                for(double time:track)if(time>area.appear && time<area.disappear)times.add(time);
        }
        Collections.sort(times);
        double[] unique=new double[times.size()];int size=0;
        for(double time:times)if(size==0 || time!=unique[size-1])unique[size++]=time;
        changeTimes=Arrays.copyOf(unique,size);
    }

    // The fast path stores geometry only for a 1/16-second bucket. Count the
    // maximum overlap of those expanded intervals, including both endpoints,
    // instead of disabling it for an entire chart with many short-lived areas.
    private static boolean boundedWindows(BlockArea[] normal,BlockArea[] subtract){
        int count=normal.length+subtract.length;
        if(count<=2048)return true;
        double[] starts=new double[count],ends=new double[count];
        int n=0;
        for(BlockArea[] group:new BlockArea[][]{normal,subtract})for(BlockArea area:group){
            if(area.appear>=area.disappear)continue;
            starts[n]=Math.nextDown(area.appear-1.0/16);
            ends[n++]=area.disappear;
        }
        Arrays.sort(starts,0,n);Arrays.sort(ends,0,n);
        for(int i=0,removed=0;i<n;i++){
            while(removed<i && ends[removed]<starts[i])removed++;
            if(i+1-removed>2048)return false;
        }
        return true;
    }

    /** Sample both sides of a chart event, including extremely short enabled intervals. */
    private boolean atChanges(double from,double to,DoublePredicate test){
        int i=Arrays.binarySearch(changeTimes,from);
        if(i<0)i=-i-1;
        double previous=from;
        for(;i<changeTimes.length && changeTimes[i]<=to;i++){
            double time=changeTimes[i];
            if(time>previous && (test.test(previous+(time-previous)*.5) || test.test(Math.nextDown(time))))return true;
            if(test.test(time))return true;
            previous=time;
        }
        return previous!=from && previous<to && test.test(previous+(to-previous)*.5);
    }

    public static boolean blockedAtChanges(Chart chart,Viewport view,Point p,Point rounded,double from,double to){
        BlockAreaSet set=MAP.get(chart);
        if(set==null || set.changeTimes.length==0)return false;
        double offset=chart.getOffsetSeconds(),aspect=(double)view.getWidth()/view.getHeight();
        double x=(p.getX()-view.getLeft())/view.getWidth(),y=1.0-(p.getY()-view.getTop())/view.getHeight();
        double rx=(rounded.getX()-view.getLeft())/view.getWidth(),ry=1.0-(rounded.getY()-view.getTop())/view.getHeight();
        boolean distinct=x!=rx||y!=ry;
        return set.atChanges(from+offset,to+offset,t->set.touchCovered(x,y,t,aspect) || distinct && set.touchCovered(rx,ry,t,aspect));
    }

    /** Detect a moving touch crossing a static or translating rectangle between samples.
     * Movement easing is a piecewise-linear 101-entry table; split at its knots,
     * then solve the relative touch/rectangle motion, including subtractive holes.
     * Rotating/scaling intervals retain the existing sampled checks in TapMod.
     */
    public static boolean crossesTranslation(Chart chart,Viewport view,Point first,Point last,double from,double to){
        BlockAreaSet set=MAP.get(chart);
        if(set==null||(set.normal.length==0&&set.subtract.length==0)||to<from)return false;
        double offset=chart.getOffsetSeconds(),a=from+offset,b=to+offset,aspect=(double)view.getWidth()/view.getHeight();
        double x0=(first.getX()-view.getLeft())/view.getWidth(),y0=1-(first.getY()-view.getTop())/view.getHeight();
        double x1=(last.getX()-view.getLeft())/view.getWidth(),y1=1-(last.getY()-view.getTop())/view.getHeight();
        if(set.touchCovered(x0,y0,a,aspect)||set.touchCovered(x1,y1,b,aspect))return true;
        if(a==b)return false;
        Sweep sweep=set.sweep(a,b);
        if(sweep.active.length==0)return false;
        double[] cuts=sweep.cuts;
        for(int i=1;i<cuts.length;i++){
            double left=cuts[i-1],right=cuts[i],l=Math.nextUp(left),r=Math.nextDown(right),mid=left+(right-left)*.5;
            BlockArea[] moving=sweep.moving==null?sweep.active:sweep.moving[i-1];
            java.util.TreeSet<Double> crossings=null;
            for(BlockArea area:moving){
                if(sweep.moving==null&&(mid<area.appear||mid>=area.disappear||!area.translationOnly(l,r)))continue;
                double[] p=area.local(lerp(x0,x1,(l-a)/(b-a)),lerp(y0,y1,(l-a)/(b-a)),l,aspect);
                double[] q=area.local(lerp(x0,x1,(r-a)/(b-a)),lerp(y0,y1,(r-a)/(b-a)),r,aspect);
                if(p==null||q==null)continue;
                if(crossings==null){
                    crossings=new java.util.TreeSet<>();
                    crossings.add(0.0);crossings.add(1.0);
                }
                cutCrossings(crossings,area,p,q,l,aspect,TOUCH_RADIUS);
                if(set.subtract.length!=0)cutCrossings(crossings,area,p,q,l,aspect,-TOUCH_RADIUS);
            }
            if(crossings==null)continue;
            double previous=0;
            for(double f:crossings){
                double t=lerp(l,r,(previous+f)*.5),u=(t-a)/(b-a);
                if(set.touchCovered(lerp(x0,x1,u),lerp(y0,y1,u),t,aspect))return true;
                t=lerp(l,r,f);u=(t-a)/(b-a);
                if(set.touchCovered(lerp(x0,x1,u),lerp(y0,y1,u),t,aspect))return true;
                previous=f;
            }
        }
        // A step may be active only at the exact keyframe, outside either limit.
        for(double t:cuts){double u=(t-a)/(b-a);if(set.touchCovered(lerp(x0,x1,u),lerp(y0,y1,u),t,aspect))return true;}
        return false;
    }
    // Time cuts and pure translations depend on chart time, never on the
    // touch coordinates. Reuse them for the float/pixel pair and every lane.
    // Keep exact double timestamps. Never reuse the result of a collision.
    private final java.util.concurrent.atomic.AtomicReferenceArray<Sweep> sweeps=
            new java.util.concurrent.atomic.AtomicReferenceArray<>(16);
    private Sweep sweep(double a,double b){
        long key=Double.doubleToLongBits(a)*0x9e3779b97f4a7c15L+Double.doubleToLongBits(b);
        int slot=(int)(key>>>60);
        Sweep cached=sweeps.get(slot);
        if(cached!=null&&cached.from==a&&cached.to==b)return cached;
        Sweep result=new Sweep(this,a,b);
        if(cacheWindows&&result.active.length<=2048&&result.cuts.length<=128&&result.moving!=null)
            sweeps.set(slot,result);
        return result;
    }
    private static final class Sweep {
        final double from,to;
        final double[] cuts;
        final BlockArea[] active;
        final BlockArea[][] moving;
        Sweep(BlockAreaSet set,double a,double b){
            from=a;to=b;
            ArrayList<BlockArea> areas=new ArrayList<>();
            if(set.normal.length!=0)set.normalIndex.collectWindow(1,0,set.normal.length,a,b,areas);
            if(set.subtract.length!=0)set.subtractIndex.collectWindow(1,0,set.subtract.length,a,b,areas);
            active=areas.toArray(new BlockArea[areas.size()]);
            java.util.TreeSet<Double> times=new java.util.TreeSet<>();
            times.add(a);times.add(b);
            for(BlockArea area:active){
                timeCut(times,area.appear,a,b);timeCut(times,area.disappear,a,b);
                addKeys(times,area.move,a,b,true);
                addKeys(times,area.rotate,a,b,false);
                addKeys(times,area.scale,a,b,false);
            }
            cuts=new double[times.size()];
            int n=0;
            for(double t:times)cuts[n++]=t;
            // Avoid a large Cartesian product for adversarial animation data.
            // The uncached branch checks the same conditions per interval.
            if(!set.cacheWindows||(long)active.length*cuts.length>16384||cuts.length>128){
                moving=null;
                return;
            }
            moving=new BlockArea[cuts.length-1][];
            for(int i=1;i<cuts.length;i++){
                double left=cuts[i-1],right=cuts[i],mid=left+(right-left)*.5;
                double l=Math.nextUp(left),r=Math.nextDown(right);
                areas.clear();
                for(BlockArea area:active)
                    if(mid>=area.appear&&mid<area.disappear&&area.translationOnly(l,r))areas.add(area);
                moving[i-1]=areas.toArray(new BlockArea[areas.size()]);
            }
        }
        private static void addKeys(java.util.Set<Double> times,Track track,double a,double b,boolean move){
            int first=Arrays.binarySearch(track.time,a);
            if(first<0)first=-first-1;
            // The first key after b can terminate an easing segment spanning
            // this whole interval. Include its internal knots as well.
            for(int i=first;i<track.time.length&&(i==0||track.time[i-1]<b);i++){
                double stamp=track.time[i];
                timeCut(times,stamp,a,b);
                if(!move||i==0||stamp<=a||track.time[i-1]>=b)continue;
                if(track.easeX[i-1]==0&&track.easeY[i-1]==0)continue;
                double start=track.time[i-1],span=stamp-start;
                if(span<=0)continue;
                int lo=Math.max(1,(int)Math.floor((a-start)/span*100)),hi=Math.min(99,(int)Math.ceil((b-start)/span*100));
                for(int k=lo;k<=hi;k++)timeCut(times,start+span*k/100,a,b);
            }
        }
    }

    private static void cutCrossings(java.util.Set<Double> crossings,BlockArea area,double[] p,double[] q,
                                     double time,double aspect,double radius){
        BlockArea.Geometry g=area.geometry(time,aspect);
        double x=radius/(aspect*g.sx)+1e-8,y=radius/g.sy+1e-8;
        crossing(crossings,p[0],q[0],area.minX-x);crossing(crossings,p[0],q[0],area.maxX+x);
        crossing(crossings,p[1],q[1],area.minY-y);crossing(crossings,p[1],q[1],area.maxY+y);
    }
    private static double lerp(double a,double b,double f){return a+(b-a)*f;}
    private static void timeCut(java.util.Set<Double> out,double time,double from,double to){if(time>from&&time<to)out.add(time);}
    private static void crossing(java.util.Set<Double> out,double a,double b,double edge){if(a==b)return;double f=(edge-a)/(b-a);if(f>0&&f<1)out.add(f);}

    public static void capture(JSONObject jSONObject) {
        BlockArea blockArea;
        if (jSONObject == null) {
            pending.remove();
            return;
        }
        try {
            JSONArray jSONArrayOptJSONArray = jSONObject.optJSONArray(jSONObject.has("blockAreaList")?"blockAreaList":"BlockAreaList");
            if((jSONObject.has("blockAreaList")||jSONObject.has("BlockAreaList"))&&jSONArrayOptJSONArray==null)throw new IllegalArgumentException(tr("噪域列表格式无效"));
            if(jSONArrayOptJSONArray!=null&&jSONArrayOptJSONArray.length()>32768)throw new IllegalArgumentException(tr("噪域数量超过 32768"));
            if (jSONArrayOptJSONArray != null) {
                ArrayList arrayList = new ArrayList(jSONArrayOptJSONArray.length());
                ArrayList arrayList2 = new ArrayList();
                for (int i = 0; i < jSONArrayOptJSONArray.length(); i++) {
                    JSONObject jSONObjectOptJSONObject = jSONArrayOptJSONArray.optJSONObject(i);
                    if (jSONObjectOptJSONObject != null && (blockArea = BlockArea.parse(jSONObjectOptJSONObject)) != null) {
                        if (blockArea.isSubtract) {
                            arrayList2.add(blockArea);
                        } else {
                            arrayList.add(blockArea);
                        }
                    }else throw new IllegalArgumentException(tr("噪域数据缺少坐标或事件无效：")+i);
                }
                BlockAreaSet captured=new BlockAreaSet((BlockArea[]) arrayList.toArray(new BlockArea[arrayList.size()]), (BlockArea[]) arrayList2.toArray(new BlockArea[arrayList2.size()]));
                captured.singleInvert=jSONObject.optBoolean("phiscriptNoiseSingleInvert",false);pending.set(captured);
                Log.i("BlockAreaSet", "captured areas=" + arrayList.size() + "+" + arrayList2.size());
                return;
            }
            pending.set(EMPTY);
        } catch (Exception th) {
            pending.remove();throw new IllegalArgumentException(tr("无法读取噪域数据：")+th.getMessage(),th);
        }
    }

    public static void bind(Object obj) {
        int length;
        if (obj == null) {
            return;
        }
        BlockAreaSet blockAreaSet = pending.get();
        pending.remove();
        MAP.put(obj, blockAreaSet == null ? EMPTY : blockAreaSet);
        StringBuilder sbAppend = new StringBuilder().append("bind chart, areas=");
        if (blockAreaSet == null) {
            length = 0;
        } else {
            length = blockAreaSet.subtract.length + blockAreaSet.normal.length;
        }
        Log.i("BlockAreaSet", sbAppend.append(length).toString());
    }

    public static boolean hasMetadata(Object obj){BlockAreaSet b=MAP.get(obj);return b!=null&&b!=EMPTY;}

    /** Numeric noise timeline for checking the actual submission time of prepared touches. */
    public static void writeCompiled(DataOutputStream out, Chart chart) throws IOException {
        BlockAreaSet set = MAP.get(chart);
        if (set == null || set == EMPTY) {
            out.writeByte(0);
            return;
        }
        out.writeByte(set.singleInvert ? 2 : 1);
        out.writeInt(set.normal.length);
        out.writeInt(set.subtract.length);
        for (BlockArea[] group : new BlockArea[][] {set.normal, set.subtract}) {
            for (BlockArea area : group) {
                out.writeDouble(area.minX);
                out.writeDouble(area.maxX);
                out.writeDouble(area.minY);
                out.writeDouble(area.maxY);
                out.writeDouble(area.appear);
                out.writeDouble(area.disappear);
                writeTrack(out, area.move, null);
                writeTrack(out, area.scale, area.scaleAnchor);
                writeTrack(out, area.rotate, area.rotateAnchor);
            }
        }
    }

    private static void writeTrack(DataOutputStream out, Track track, Anchors anchors) throws IOException {
        out.writeInt(track.time.length);
        for (int i = 0; i < track.time.length; i++) {
            out.writeDouble(track.time[i]);
            out.writeDouble(track.x[i]);
            out.writeDouble(track.y[i]);
            out.writeByte(track.easeX[i]);
            out.writeByte(track.easeY[i]);
            if (anchors != null) {
                out.writeDouble(anchors.x[i]);
                out.writeDouble(anchors.y[i]);
            }
        }
    }

    /** Reads from the enclosing length-bounded plan buffer. Only bind after the whole section validates. */
    public static void readCompiled(DataInputStream in, Chart chart) throws IOException {
        int flags = in.readUnsignedByte();
        if (flags == 0) {
            MAP.put(chart, EMPTY);
            return;
        }
        int normalCount = in.readInt();
        int subtractCount = in.readInt();
        long count = (long) normalCount + subtractCount;
        if (flags > 2 || normalCount < 0 || subtractCount < 0 || count > 32768 ||
                count * AREA_HEADER_BYTES > in.available()) throw invalidCompiled();
        BlockArea[] normal = new BlockArea[normalCount];
        BlockArea[] subtract = new BlockArea[subtractCount];
        for (BlockArea[] group : new BlockArea[][] {normal, subtract}) {
            for (int i = 0; i < group.length; i++) {
                double minX = readFinite(in), maxX = readFinite(in);
                double minY = readFinite(in), maxY = readFinite(in);
                double appear = readFinite(in), disappear = readFinite(in);
                if (maxX < minX || maxY < minY) throw invalidCompiled();
                double cx = (minX + maxX) * .5, cy = (minY + maxY) * .5;
                Track move = readTrack(in, readKeyCount(in, KEY_BYTES), cx, cy, null);
                Anchors scaleAnchor = new Anchors(readKeyCount(in, ANCHORED_KEY_BYTES), cx, cy);
                Track scale = readTrack(in, scaleAnchor.time.length, 1, 1, scaleAnchor);
                Anchors rotateAnchor = new Anchors(readKeyCount(in, ANCHORED_KEY_BYTES), cx, cy);
                Track rotate = readTrack(in, rotateAnchor.time.length, 0, 0, rotateAnchor);
                group[i] = new BlockArea(minX, maxX, minY, maxY, appear, disappear, group == subtract,
                        move, scale, rotate, scaleAnchor, rotateAnchor);
            }
        }
        BlockAreaSet set = new BlockAreaSet(normal, subtract);
        set.singleInvert = flags == 2;
        MAP.put(chart, set);
    }

    private static int readKeyCount(DataInputStream in, int bytesPerKey) throws IOException {
        int count = in.readInt();
        if (count < 0 || (long) count * bytesPerKey > in.available()) throw invalidCompiled();
        return count;
    }

    private static Track readTrack(DataInputStream in, int count, double x, double y, Anchors anchors) throws IOException {
        Track track = new Track(count, x, y);
        for (int i = 0; i < count; i++) {
            track.time[i] = readFinite(in);
            track.x[i] = readFinite(in);
            track.y[i] = readFinite(in);
            track.easeX[i] = in.readUnsignedByte();
            track.easeY[i] = in.readUnsignedByte();
            if ((i > 0 && track.time[i] < track.time[i - 1]) || track.easeX[i] > 14 || track.easeY[i] > 14)
                throw invalidCompiled();
            if (anchors != null) {
                anchors.time[i] = track.time[i];
                anchors.x[i] = readFinite(in);
                anchors.y[i] = readFinite(in);
            }
        }
        return track;
    }

    private static double readFinite(DataInputStream in) throws IOException {
        double value = in.readDouble();
        if (!Double.isFinite(value)) throw invalidCompiled();
        return value;
    }

    private static IOException invalidCompiled() {
        return new IOException(tr("噪域列表格式无效"));
    }

    public static int count(Object obj) {
        BlockAreaSet blockAreaSet = obj == null ? null : MAP.get(obj);
        if (blockAreaSet == null) {
            return 0;
        }
        return blockAreaSet.normal.length + blockAreaSet.subtract.length;
    }

    public static boolean covers(Object obj, float f, float f2, float f3, float f4, float f5, float f6, double d) {
        boolean z;
        BlockAreaSet blockAreaSet = obj == null ? null : MAP.get(obj);
        if (blockAreaSet == null || blockAreaSet == EMPTY || f5 <= 0.0f || f6 <= 0.0f || Double.isNaN(d) || Double.isInfinite(d)) {
            return false;
        }
        if(obj instanceof Chart)d += ((Chart)obj).getOffsetSeconds();
        double d2 = (f - f3) / f5;
        double d3 = (f2 - f4) / f6;
        Double.isNaN(d3);
        double d4 = 1.0d - d3;
        double aspect=(double)f5/f6;
        return blockAreaSet.covered(d2,d4,d,aspect);
    }

    private boolean covered(double x,double y,double t,double aspect){
        if(cacheWindows){
            Frame current=frame(t,aspect);
            int inverted=current.inversions(x,y,0);
            return current.positive(x,y,0) ^ (singleInvert?inverted==1:(inverted&1)!=0);
        }
        int inverted=subtractIndex.count(x,y,t,aspect,0);
        return normalIndex.covers(x,y,t,aspect,0) ^ (singleInvert?inverted==1:(inverted&1)!=0);
    }

    public static boolean touchesNoise(Chart chart,Viewport view,Point point,double seconds){
        BlockAreaSet set=MAP.get(chart);
        if(set==null||set==EMPTY)return false;
        double x=(point.getX()-view.getLeft())/view.getWidth();
        double y=1.0-(point.getY()-view.getTop())/view.getHeight();
        return set.touchCovered(x,y,seconds+chart.getOffsetSeconds(),(double)view.getWidth()/view.getHeight());
    }

    private boolean touchCovered(double x,double y,double time,double aspect){
        return touchCovered(x,y,time,aspect,TOUCH_RADIUS);
    }

    /** More room for Android's moving finger; the original footprint remains the hard limit in narrow gaps. */
    public static boolean nearNoise(Chart chart,Viewport view,Point p,double seconds){
        BlockAreaSet set=MAP.get(chart);
        if(set==null || set==EMPTY)return false;
        double x=(p.getX()-view.getLeft())/view.getWidth(),y=1.0-(p.getY()-view.getTop())/view.getHeight();
        return set.touchCovered(x,y,seconds+chart.getOffsetSeconds(),(double)view.getWidth()/view.getHeight(),1.0/30);
    }

    /** The composed mask, including holes, decides when to center. The grid only selects a
     * preference. The final candidate and the connection always pass the full geometric checks. */
    public static boolean largeCoverage(Chart chart,Viewport view,double seconds){
        BlockAreaSet set=MAP.get(chart);
        if(set==null || set==EMPTY)return false;
        double time=seconds+chart.getOffsetSeconds(),aspect=(double)view.getWidth()/view.getHeight();
        if(!(set.normal.length>0 && set.normalIndex.overlaps(1,0,set.normal.length,time,time))
                && !(set.subtract.length>0 && set.subtractIndex.overlaps(1,0,set.subtract.length,time,time)))return false;
        synchronized(set){if(set.coverageTime==time && set.coverageAspect==aspect)return set.latestCoverage;}
        int blocked=0;
        for(int y=0;y<7;y++)for(int x=0;x<7;x++)
            if(set.covered((x+.5)/7,(y+.5)/7,time,aspect))blocked++;
        boolean large=blocked>=20;
        synchronized(set){
            set.coverageTime=time;set.coverageAspect=aspect;set.latestCoverage=large;
        }
        return large;
    }

    // Lanes, rounded pixels and segment checks sample the same clock repeatedly.
    // Publish only complete immutable frames. Never round time across an activation
    // or reuse a transform for a different viewport aspect ratio.
    private final java.util.concurrent.atomic.AtomicReferenceArray<Frame> frames =
            new java.util.concurrent.atomic.AtomicReferenceArray<>(64);
    private static final class Frame {
        final double time,aspect;
        final BlockArea[] areas;
        final BlockArea.Geometry[] poses;
        final int positives;
        final TileIndex tiles;
        Frame(BlockAreaSet set,double time,double aspect){
            this.time=time;this.aspect=aspect;
            // Dense particle effects can cover hundreds of regions per sample.
            // Share the window's conservative shortlist, never a verdict or pose.
            MaskWindow window=set.normal.length>=32&&Math.abs(time)<Integer.MAX_VALUE
                    &&aspect>=1.0/32&&aspect<=32?set.mask((long)Math.floor(time*64),aspect):null;
            tiles=window==null?null:window.tiles;
            if(tiles!=null){
                areas=tiles.shapes;
                positives=areas.length;
                poses=new BlockArea.Geometry[positives];
                return;
            }
            ArrayList<BlockArea> active=new ArrayList<>();
            if(set.normal.length!=0)set.normalIndex.collectWindow(1,0,set.normal.length,time,time,active);
            positives=active.size();
            if(set.subtract.length!=0)set.subtractIndex.collectWindow(1,0,set.subtract.length,time,time,active);
            areas=active.toArray(new BlockArea[active.size()]);
            poses=new BlockArea.Geometry[areas.length];
            for(int i=0;i<areas.length;i++)poses[i]=areas[i].geometry(time,aspect);
        }
        BlockArea.Geometry pose(int i){
            BlockArea area=areas[i];
            if(time<area.appear||time>=area.disappear)return null;
            // The element is immutable and determined only by this frame.
            // Concurrent misses can compute identical poses independently.
            BlockArea.Geometry g=poses[i];
            if(g==null)poses[i]=g=area.geometry(time,aspect);
            return g;
        }
        boolean positive(double x,double y,double r){
            if(tiles!=null&&x>=0&&x<=1&&y>=0&&y<=1&&Math.abs(r)<=1.0/30){
                int col=TileIndex.cell(x)*tiles.words,row=TileIndex.cell(y)*tiles.words;
                for(int w=0;w<tiles.words;w++){
                    long bits=tiles.columns[col+w]&tiles.rows[row+w];
                    for(;bits!=0;bits&=bits-1){
                        int i=(w<<6)+Long.numberOfTrailingZeros(bits);
                        BlockArea.Geometry g=pose(i);
                        if(g!=null&&areas[i].contains(g,x,y,aspect,r))return true;
                    }
                }
            }else for(int i=0;i<positives;i++){
                BlockArea.Geometry g=tiles==null?poses[i]:pose(i);
                if(g!=null&&areas[i].contains(g,x,y,aspect,r))return true;
            }
            return false;
        }
        // The high 16 bits count certain inversions, the low bits possible
        // inversions. An eroded rectangle is always a subset of the expanded one.
        int inversions(double x,double y,double r){
            int counts=0;
            for(int i=positives;i<areas.length;i++){
                BlockArea area=areas[i];
                if(area.contains(poses[i],x,y,aspect,r)){
                    counts++;
                    if(r>0&&area.contains(poses[i],x,y,aspect,-r))counts+=1<<16;
                }
            }
            return counts;
        }
    }
    private Frame frame(double time,double aspect){
        long bits=Double.doubleToLongBits(time)*0x9e3779b97f4a7c15L;
        // A second slot keeps adjacent clock-guard samples from evicting each
        // other on hash collisions. The frame never rounds the timestamp.
        int slot=(int)(bits>>>59);
        Frame frame=frames.get(slot);
        if(frame==null || frame.time!=time || frame.aspect!=aspect){
            Frame backup=frames.get(slot+32);
            if(backup!=null&&backup.time==time&&backup.aspect==aspect)return backup;
            frames.set(slot+32,frame);
            frame=new Frame(this,time,aspect);
            frames.set(slot,frame);
        }
        return frame;
    }

    /** Bound all inside/outside states of the touch footprint before composing the XOR mask.
     * Expanding a subtractive rectangle unconditionally would enlarge safe holes. */
    private boolean touchCovered(double x,double y,double t,double aspect,double radius){
        // Bound per-chart retention even on adversarial, highly overlapping charts.
        Frame frame=cacheWindows?frame(t,aspect):null;
        int counts=frame!=null?frame.inversions(x,y,radius):0;
        int possible=frame!=null?counts&65535:subtractIndex.count(x,y,t,aspect,radius);
        if(possible==0)return positive(frame,x,y,t,aspect,radius);
        int certain=frame!=null?counts>>>16:subtractIndex.count(x,y,t,aspect,-radius);
        boolean mayInvert=singleInvert ? certain<=1 && possible>=1 : possible!=certain || (certain&1)!=0;
        boolean mayKeep=singleInvert ? certain!=1 || possible!=1 : possible!=certain || (certain&1)==0;
        boolean unsafe=(mayKeep && positive(frame,x,y,t,aspect,radius))
            || (mayInvert && !positive(frame,x,y,t,aspect,-radius));
        if(!unsafe || possible==certain || (possible==1 && normal.length==0) || covered(x,y,t,aspect))return unsafe;
        // A coincident positive and subtractive edge cannot change membership
        // independently. Preserve cancellation through the whole footprint,
        // including where translating or rotating edges exactly coincide.
        return uncertainMaskCanBlock(x,y,t,aspect,radius);
    }

    private boolean positive(Frame frame,double x,double y,double t,double aspect,double radius){
        return frame!=null?frame.positive(x,y,radius):normalIndex.covers(x,y,t,aspect,radius);
    }

    private static final class Footprint {
        final BlockArea.Geometry g;
        final double width,height;
        int inversions;
        boolean positive,definite;
        Footprint(BlockArea.Geometry g,double width,double height){this.g=g;this.width=width;this.height=height;}
        boolean same(BlockArea.Geometry other,double w,double h){
            return g.x==other.x && g.y==other.y && g.c==other.c && g.s==other.s && width==w && height==h;
        }
    }

    private boolean uncertainMaskCanBlock(double x,double y,double time,double aspect,double radius){
        ArrayList<BlockArea> active=new ArrayList<>();
        if(normal.length>0)normalIndex.collectWindow(1,0,normal.length,time,time,active);
        if(subtract.length>0)subtractIndex.collectWindow(1,0,subtract.length,time,time,active);
        ArrayList<Footprint> shapes=new ArrayList<>();
        for(BlockArea area:active){
            if(!area.covers(x,y,time,aspect,radius))continue;
            BlockArea.Geometry geometry=area.geometry(time,aspect);
            double w=(area.maxX-area.minX)*geometry.sx,h=(area.maxY-area.minY)*geometry.sy;
            Footprint match=null;
            for(Footprint existing:shapes)if(existing.same(geometry,w,h)){match=existing;break;}
            if(match==null){match=new Footprint(geometry,w,h);shapes.add(match);}
            if(area.isSubtract)match.inversions++;else match.positive=true;
            match.definite|=area.covers(x,y,time,aspect,-radius);
        }
        // Six states: positive union on/off, and zero, one or multiple
        // inversions (parity instead when the chart uses parity inversion).
        int states=1;
        for(Footprint shape:shapes){
            int next=shape.definite?0:states;
            for(int state=0;state<6;state++)if((states&(1<<state))!=0){
                int count=state%3+shape.inversions;
                int result=(state>=3||shape.positive?3:0)+(singleInvert?Math.min(2,count):count&1);
                next|=1<<result;
            }
            states=next;
        }
        return (states&((1<<1)|(1<<3)|(1<<5)))!=0;
    }

    public static boolean overlaps(Chart chart,long fromMs,long toMs) {
        BlockAreaSet set=MAP.get(chart);
        if(set==null)return false;
        double offset=chart.getOffsetSeconds();
        double from=fromMs/1000.0+offset,to=toMs/1000.0+offset;
        return (set.normal.length>0&&set.normalIndex.overlaps(1,0,set.normal.length,from,to)) || (set.subtract.length>0&&set.subtractIndex.overlaps(1,0,set.subtract.length,from,to));
    }

    /** Broad phase for import. A negative result proves the full path, including
     * Android pixel rounding, misses every expanded positive and subtractive area. */
    public static boolean mayTouchPath(Chart chart, Viewport view, Point a, Point b, double from, double to) {
        BlockAreaSet set = MAP.get(chart);
        if (set == null || set == EMPTY) return false;
        double lo = Math.nextDown(from + chart.getOffsetSeconds()), hi = Math.nextUp(to + chart.getOffsetSeconds());
        double width = view.getWidth(), height = view.getHeight(), aspect = width / height;
        // Longer intervals and crowded windows use the regular indexed sweep.
        if (!(width > 0 && height > 0 && aspect>=1.0/32 && aspect<=32 && lo <= hi && hi - lo <= .125
                && Math.abs(lo) < Integer.MAX_VALUE && Math.abs(hi) < Integer.MAX_VALUE
                && Math.abs(view.getLeft()) <= 32768 && Math.abs(view.getTop()) <= 32768
                && width <= 32768 && height <= 32768
                && Math.abs(a.getX()) <= 65536 && Math.abs(a.getY()) <= 65536
                && Math.abs(b.getX()) <= 65536 && Math.abs(b.getY()) <= 65536)
                || !set.cacheWindows) return true;
        double x0 = (Math.min(a.getX(), b.getX()) - (double)view.getLeft() - 1) / width;
        double x1 = (Math.max(a.getX(), b.getX()) - (double)view.getLeft() + 1) / width;
        double y0 = 1 - (Math.max(a.getY(), b.getY()) - (double)view.getTop() + 1) / height;
        double y1 = 1 - (Math.min(a.getY(), b.getY()) - (double)view.getTop() - 1) / height;
        long last = (long)Math.floor(hi * 16);
        for (long key = (long)Math.floor(lo * 16); key <= last; key++) {
            int slot = (int)(key & 7);
            WindowBounds window = set.windows.get(slot);
            if (window == null || window.key != key || window.aspect != aspect) {
                window = new WindowBounds(set, key, aspect);
                set.windows.set(slot, window);
            }
            if(window.overlaps(x0,x1,y0,y1)){
                // The full-screen inverse in Desultory Signals intersects every path AABB.
                // A whole guarded stroke can still lie entirely inside a moving positive hole.
                long firstCell=(long)Math.floor(Math.max(lo,key/16.0)*64);
                long lastCell=(long)Math.floor(Math.min(hi,(key+1)/16.0)*64);
                for(long cell=firstCell;cell<=lastCell;cell++){
                    MaskWindow mask=set.mask(cell,aspect);
                    if(!mask.clear(x0,x1,y0,y1,set.singleInvert)
                            && !mask.clearRefined(set,x0,x1,y0,y1,lo,hi))return true;
                }
            }
        }
        return false;
    }

    private MaskWindow mask(long cell,double aspect){
        int slot=(int)(cell&15);
        MaskWindow result=maskWindows.get(slot);
        if(result==null||result.key!=cell||result.aspect!=aspect){
            result=new MaskWindow(this,cell,aspect);
            maskWindows.set(slot,result);
        }
        return result;
    }

    /** Screen-space broad phase for positive rectangles. A circle encloses
     * every rotated pose over the window, including the larger soft margin.
     * Unbounded transforms go in every cell. Exact tests retain the time,
     * orientation and original local coordinates of every potential hit. */
    private static final class TileIndex {
        static final int SIDE=24;
        final int words;
        final BlockArea[] shapes;
        final long[] columns,rows;
        static int cell(double value){return Math.min(SIDE-1,Math.max(0,(int)(value*SIDE)));}
        // Each shape occupies a contiguous range on either axis. A shape
        // intersecting a query can start between its two endpoints.
        long range(int word,int col0,int col1,int row0,int row1){
            long horizontal=0,vertical=0;
            for(int x=col0;x<=col1;x++)horizontal|=columns[x*words+word];
            if(horizontal==0)return 0;
            for(int y=row0;y<=row1;y++)vertical|=rows[y*words+word];
            return horizontal&vertical;
        }
        TileIndex(ArrayList<BlockArea> active,ArrayList<PoseEnvelope> bounds,double aspect){
            shapes=active.toArray(new BlockArea[active.size()]);
            words=(shapes.length+63)>>>6;
            columns=new long[words*SIDE];rows=new long[words*SIDE];
            for(int i=0;i<shapes.length;i++){
                PoseEnvelope box=bounds.get(i);
                if(box.empty)continue;
                int left=0,right=SIDE-1,bottom=0,top=SIDE-1;
                if(box.known){
                    double radius=Math.hypot(box.maxWidth+1.0/30,box.maxHeight+1.0/30)
                            +box.centerTravel+1e-7;
                    left=cell((box.x-radius)/aspect);right=cell((box.x+radius)/aspect);
                    bottom=cell(box.y-radius);top=cell(box.y+radius);
                }
                for(int x=left;x<=right;x++)columns[x*words+(i>>>6)]|=1L<<(i&63);
                for(int y=bottom;y<=top;y++)rows[y*words+(i>>>6)]|=1L<<(i&63);
            }
        }
    }

    /** Each pose bounds both the possible and the guaranteed extent of a shape for one
     * short, binary-exact time window. Unknown motion remains possible but never certain. */
    private static final class MaskWindow {
        final long key;
        final double aspect,from,to;
        final ArrayList<PoseEnvelope> areas=new ArrayList<>();
        final boolean hasInversions;
        final TileIndex tiles;
        private volatile MaskWindow[] refined;
        MaskWindow(BlockAreaSet set,long key,double aspect){
            this(set,key,aspect,key/64.0,(key+1)/64.0);
        }
        private MaskWindow(BlockAreaSet set,long key,double aspect,double from,double to){
            this.key=key;this.aspect=aspect;this.from=from;this.to=to;
            ArrayList<BlockArea> active=new ArrayList<>();
            if(set.normal.length>0)set.normalIndex.collectWindow(1,0,set.normal.length,from,to,active);
            int positives=active.size();
            if(set.subtract.length>0)set.subtractIndex.collectWindow(1,0,set.subtract.length,from,to,active);
            hasInversions=active.size()!=positives;
            for(BlockArea area:active)areas.add(new PoseEnvelope(area,aspect,from,to));
            tiles=!hasInversions&&positives>=32
                    ?new TileIndex(active,areas,aspect):null;
        }
        // Restrict ambiguous bounds to short stretches with a single set of active
        // transform segments. Adjacent representable timestamps guarantee each
        // activation/keyframe is checked with precisely its new transform.
        boolean clearRefined(BlockAreaSet set,double x0,double x1,double y0,double y1,double lo,double hi){
            MaskWindow[] parts=refined;
            if(parts==null){
                ArrayList<MaskWindow> built=new ArrayList<>();
                int change=Arrays.binarySearch(set.changeTimes,from);
                change=change<0?-change-1:change+1;
                double start=from;
                for(int slice=1;slice<=8;slice++){
                    double end=from+slice/512.0;
                    while(change<set.changeTimes.length&&set.changeTimes[change]<=end){
                        double boundary=set.changeTimes[change++];
                        if(built.size()>=40){refined=new MaskWindow[0];return false;}
                        if(start<boundary)built.add(new MaskWindow(set,key,aspect,start,Math.nextDown(boundary)));
                        start=boundary;
                    }
                    if(start<end || slice==8)built.add(new MaskWindow(set,key,aspect,start,end));
                    start=end;
                }
                parts=built.toArray(new MaskWindow[built.size()]);
                refined=parts;
            }
            if(parts.length==0)return false;
            for(MaskWindow part:parts){
                if(part.to<lo||part.from>hi)continue;
                if(!part.clear(x0,x1,y0,y1,set.singleInvert))return false;
            }
            return true;
        }
        boolean clear(double x0,double x1,double y0,double y1,boolean single){
            boolean possiblePositive=false,certainPositive=false;
            int possibleInvert=0,certainInvert=0;
            double px=(x0+x1)*.5*aspect,py=(y0+y1)*.5,hx=(x1-x0)*.5*aspect,hy=(y1-y0)*.5;
            double radius=Math.sqrt(hx*hx+hy*hy);
            if(tiles!=null&&x0>=0&&y0>=0&&x1<=1&&y1<=1&&x0<=x1&&y0<=y1){
                int xMin=TileIndex.cell(x0),xMax=TileIndex.cell(x1);
                int yMin=TileIndex.cell(y0),yMax=TileIndex.cell(y1);
                for(int w=0;w<tiles.words;w++){
                    long bits=tiles.range(w,xMin,xMax,yMin,yMax);
                    for(;bits!=0;bits&=bits-1){
                        PoseEnvelope area=areas.get((w<<6)+Long.numberOfTrailingZeros(bits));
                        if(area.containment(px,py,hx,hy,radius)!=0)return false;
                    }
                }
                return true;
            }
            for(PoseEnvelope area:areas){
                int state=area.containment(px,py,hx,hy,radius);
                if(!hasInversions&&state>0)return false;
                if(area.subtract){if(state>0)possibleInvert++;if(state==2)certainInvert++;}
                else{possiblePositive|=state>0;certainPositive|=state==2;}
            }
            boolean mayInvert=single?certainInvert<=1 && possibleInvert>=1:certainInvert!=possibleInvert || (certainInvert&1)!=0;
            boolean mayKeep=single?certainInvert!=1 || possibleInvert!=1:certainInvert!=possibleInvert || (certainInvert&1)==0;
            return !(mayKeep && possiblePositive || mayInvert && !certainPositive);
        }
    }
    private static final class PoseEnvelope {
        final boolean subtract,alwaysActive;
        boolean known,empty;
        double x,y,cos,sin,angleChange,centerTravel,minWidth,maxWidth,minHeight,maxHeight;
        PoseEnvelope(BlockArea area,double aspect,double from,double to){
            subtract=area.isSubtract;alwaysActive=area.appear<=from && area.disappear>to;
            if(!area.proofInputsBounded)return;
            // The end is exclusive. A transform at disappearance belongs to
            // neither this window's active part nor the shape's old pose.
            double a=Math.max(from,area.appear),b=Math.min(to,Math.nextDown(area.disappear));
            if(a>b){empty=true;return;}
            int m=BlockArea.last(area.move.time,a),r=BlockArea.last(area.rotate.time,a),s=BlockArea.last(area.scale.time,a);
            if(m!=BlockArea.last(area.move.time,b)||r!=BlockArea.last(area.rotate.time,b)||s!=BlockArea.last(area.scale.time,b))return;
            BlockArea.Geometry pose=area.geometry(a,aspect);
            x=pose.x*aspect;y=pose.y;cos=pose.c;sin=pose.s;
            // Within a single easing segment each axis is monotone, including step easing.
            double mx=area.move.valueAt(m,a,true),my=area.move.valueAt(m,a,false);
            centerTravel=Math.hypot((mx-area.move.valueAt(m,b,true))*aspect,my-area.move.valueAt(m,b,false));
            double sx=area.scale.valueAt(s,a,true),sy=area.scale.valueAt(s,a,false);
            double ex=area.scale.valueAt(s,b,true),ey=area.scale.valueAt(s,b,false);
            // On a single monotone scale segment, a collapsed axis is empty
            // throughout if both endpoints are below the geometry threshold.
            // A crossing can still be bounded on the outside, but never used
            // as a guaranteed interior (important for subtractive holes).
            if(Math.max(Math.abs(sx),Math.abs(ex))<.999e-6 ||
                    Math.max(Math.abs(sy),Math.abs(ey))<.999e-6){empty=true;return;}
            boolean collapses=sx*ex<=0 || sy*ey<=0 ||
                    Math.min(Math.min(Math.abs(sx),Math.abs(ex)),Math.min(Math.abs(sy),Math.abs(ey)))<1.001e-6;
            minWidth=collapses?0:Math.min(Math.abs(sx),Math.abs(ex))*(area.maxX-area.minX)*aspect*.5;
            maxWidth=Math.max(Math.abs(sx),Math.abs(ex))*(area.maxX-area.minX)*aspect*.5;
            minHeight=collapses?0:Math.min(Math.abs(sy),Math.abs(ey))*(area.maxY-area.minY)*.5;
            maxHeight=Math.max(Math.abs(sy),Math.abs(ey))*(area.maxY-area.minY)*.5;
            if(s>=0 && s+1<area.scale.time.length){
                double dx=(area.scaledCenterX[s]-area.scaleAnchor.x[s])*
                        (BlockArea.ratio(sx,area.scale.x[s])-BlockArea.ratio(ex,area.scale.x[s]))*aspect;
                double dy=(area.scaledCenterY[s]-area.scaleAnchor.y[s])*
                        (BlockArea.ratio(sy,area.scale.y[s])-BlockArea.ratio(ey,area.scale.y[s]));
                centerTravel+=Math.hypot(dx,dy);
            }
            angleChange=Math.min(2,Math.toRadians(Math.abs(area.rotate.valueAt(r,a,true)-area.rotate.valueAt(r,b,true))));
            if(angleChange>0 && r>=0){
                double dx=x-(mx-area.centerX+area.rotateAnchor.x[r])*aspect;
                double dy=y-(my-area.centerY+area.rotateAnchor.y[r]);
                centerTravel+=Math.hypot(dx,dy)*angleChange;
            }
            // Include the normalized epsilon used by BlockArea.covers, per-axis rounding
            // and accumulated transforms. Huge or non-finite intermediates disable proof.
            double extent=Math.max(Math.max(Math.abs(x),Math.abs(y)),Math.max(maxWidth,maxHeight));
            centerTravel+=1e-7*(1+extent+Math.max(Math.abs(sx),Math.abs(ex))*aspect+Math.max(Math.abs(sy),Math.abs(ey)));
            known=Double.isFinite(centerTravel) && Double.isFinite(extent) && extent<1e6;
        }
        int containment(double px,double py,double halfX,double halfY,double halfRadius){
            if(empty)return 0;
            if(!known)return 1;
            double dx=px-x,dy=py-y;
            double localX=Math.abs(dx*cos+dy*sin),localY=Math.abs(dy*cos-dx*sin);
            double margin=TOUCH_RADIUS+centerTravel;
            // Known envelope inputs are finite and bounded. Round the bound
            // outwards to keep the fast rejection conservative.
            if(angleChange!=0)margin+=angleChange*(Math.sqrt(dx*dx+dy*dy)+halfRadius+1e-9);
            double deltaX=margin+Math.abs(cos)*halfX+Math.abs(sin)*halfY;
            double deltaY=margin+Math.abs(sin)*halfX+Math.abs(cos)*halfY;
            if(localX-deltaX>maxWidth || localY-deltaY>maxHeight)return 0;
            if(alwaysActive && localX+deltaX<minWidth && localY+deltaY<minHeight)return 2;
            return 1;
        }
    }

    private static final class WindowBounds {
        final long key;
        final double aspect;
        final double[] rectangles;

        WindowBounds(BlockAreaSet set, long key, double aspect) {
            this.key = key;
            this.aspect = aspect;
            // Binary-exact bucket boundaries. Both ends are included, even if
            // an area's key or activation lands exactly on a bucket boundary.
            double from = key / 16.0, to = (key + 1) / 16.0;
            ArrayList<BlockArea> active = new ArrayList<>();
            if (set.normal.length > 0) set.normalIndex.collectWindow(1, 0, set.normal.length, from, to, active);
            if (set.subtract.length > 0) set.subtractIndex.collectWindow(1, 0, set.subtract.length, from, to, active);
            double[] boxes = new double[4 * active.size()];
            for (int i = 0; i < active.size(); i++) {
                if (!active.get(i).sweepBounds(from, to, aspect, boxes, 4 * i)) {
                    boxes = null;
                    break;
                }
            }
            rectangles = boxes;
        }

        boolean overlaps(double x0, double x1, double y0, double y1) {
            if (rectangles == null) return true;
            for (int i = 0; i < rectangles.length; i += 4) {
                if (!(x1 < rectangles[i] || x0 > rectangles[i+1]
                        || y1 < rectangles[i+2] || y0 > rectangles[i+3])) return true;
            }
            return false;
        }
    }

    /** Cut a screen-space line at all active positive and subtractive rectangle edges. */
    public static void cuts(Chart chart, Viewport v, Point p, float dx, float dy, double t,
                            double low, double high, java.util.List<Double> edges) {
        BlockAreaSet set=MAP.get(chart);
        if(set==null)return;
        set.cutAt(v,p,dx,dy,t+chart.getOffsetSeconds(),low,high,edges);
    }
    public static void cutsAtChanges(Chart chart,Viewport v,Point p,float dx,float dy,double from,double to,
                                     double low,double high,java.util.List<Double> edges){
        BlockAreaSet set=MAP.get(chart);
        if(set==null || set.changeTimes.length==0)return;
        double offset=chart.getOffsetSeconds();
        set.atChanges(from+offset,to+offset,t->{set.cutAt(v,p,dx,dy,t,low,high,edges);return false;});
    }
    private void cutAt(Viewport v,Point p,float dx,float dy,double stamp,
                       double low,double high,java.util.List<Double> edges){
        double x=(p.getX()-v.getLeft())/v.getWidth(),y=1.0-(p.getY()-v.getTop())/v.getHeight();
        double aspect=(double)v.getWidth()/v.getHeight();
        double vx=dx/v.getWidth(),vy=-dy/v.getHeight();
        boolean both=subtract.length!=0;
        // The candidate lanes query the same exact clock samples. Share the
        // active shapes and poses with footprint tests at those timestamps.
        if(cacheWindows){
            Frame active=frame(stamp,aspect);
            double[] span=new double[2];
            TileIndex index=active.tiles;
            double x0=x+low*vx,x1=x+high*vx,y0=y+low*vy,y1=y+high*vy;
            // Clamp exterior lanes to edge cells, which include every
            // off-screen box on that side. Huge or non-finite rays fall back.
            if(index!=null&&Math.abs(low)<=32768&&Math.abs(high)<=32768
                    &&Math.abs(vx)<=64&&Math.abs(vy)<=64&&Math.abs(x)<=64&&Math.abs(y)<=64){
                int xMin=TileIndex.cell(Math.min(x0,x1)),xMax=TileIndex.cell(Math.max(x0,x1));
                int yMin=TileIndex.cell(Math.min(y0,y1)),yMax=TileIndex.cell(Math.max(y0,y1));
                for(int w=0;w<index.words;w++){
                    long bits=index.range(w,xMin,xMax,yMin,yMax);
                    for(;bits!=0;bits&=bits-1){
                        int i=(w<<6)+Long.numberOfTrailingZeros(bits);
                        BlockArea.Geometry pose=active.pose(i);
                        if(pose!=null)active.areas[i].edges(x,y,vx,vy,pose,aspect,low,high,edges,both,span);
                    }
                }
            }else for(int i=0;i<active.areas.length;i++){
                BlockArea.Geometry pose=active.pose(i);
                if(pose!=null)active.areas[i].edges(x,y,vx,vy,pose,aspect,low,high,edges,both,span);
            }
        }else{
            if(normal.length!=0)normalIndex.edges(1,0,normal.length,x,y,vx,vy,stamp,aspect,low,high,edges,both);
            if(both)subtractIndex.edges(1,0,subtract.length,x,y,vx,vy,stamp,aspect,low,high,edges,true);
        }
    }
    public static boolean clip(double p,double step,double low,double high,double[] limits) {
        if(Math.abs(step)<1e-13)return p>=low && p<=high;
        double a=(low-p)/step,b=(high-p)/step;
        limits[0]=Math.max(limits[0],Math.min(a,b));limits[1]=Math.min(limits[1],Math.max(a,b));
        return limits[0]<=limits[1];
    }

    /** Interval index avoids scanning thousands of inactive areas for every touch sample. */
    private static final class ActiveIndex {
        final BlockArea[] areas;final double[] maxEnd;
        ActiveIndex(BlockArea[] source){areas=source.clone();java.util.Arrays.sort(areas,(a,b)->Double.compare(a.appear,b.appear));maxEnd=new double[Math.max(1,areas.length*4)];if(areas.length>0)build(1,0,areas.length);}
        double build(int node,int lo,int hi){if(hi-lo==1)return maxEnd[node]=areas[lo].disappear;int mid=(lo+hi)>>>1;return maxEnd[node]=Math.max(build(node*2,lo,mid),build(node*2+1,mid,hi));}
        boolean overlaps(int node,int lo,int hi,double left,double right) {
            if(maxEnd[node]<=left || areas[lo].appear>right)return false;
            if(hi-lo==1)return areas[lo].appear<areas[lo].disappear;
            int mid=(lo+hi)>>>1;
            return overlaps(node*2,lo,mid,left,right)||overlaps(node*2+1,mid,hi,left,right);
        }
        void collectWindow(int node,int lo,int hi,double left,double right,java.util.List<BlockArea> out){
            if(maxEnd[node]<=left||areas[lo].appear>right)return;
            if(hi-lo==1){if(areas[lo].appear<areas[lo].disappear)out.add(areas[lo]);return;}
            int mid=(lo+hi)>>>1;collectWindow(node*2,lo,mid,left,right,out);collectWindow(node*2+1,mid,hi,left,right,out);
        }
        void edges(int node,int lo,int hi,double x,double y,double dx,double dy,double t,double aspect,
                   double low,double high,java.util.List<Double> out,boolean both) {
            if(maxEnd[node]<=t || areas[lo].appear>t)return;
            if(hi-lo==1) {
                if(t<areas[lo].disappear){
                    areas[lo].edges(x,y,dx,dy,areas[lo].geometry(t,aspect),aspect,low,high,out,both,new double[2]);
                }
                return;
            }
            int mid=(lo+hi)>>>1;
            edges(node*2,lo,mid,x,y,dx,dy,t,aspect,low,high,out,both);
            edges(node*2+1,mid,hi,x,y,dx,dy,t,aspect,low,high,out,both);
        }
        boolean covers(double x,double y,double time,double aspect,double radius){return areas.length>0&&find(1,0,areas.length,x,y,time,aspect,radius);}
        int count(double x,double y,double time,double aspect,double radius){return areas.length==0?0:count(1,0,areas.length,x,y,time,aspect,radius);}
        int count(int node,int lo,int hi,double x,double y,double time,double aspect,double radius){
            if(maxEnd[node]<=time||areas[lo].appear>time)return 0;
            if(hi-lo==1)return areas[lo].covers(x,y,time,aspect,radius)?1:0;
            int mid=(lo+hi)>>>1;return count(node*2,lo,mid,x,y,time,aspect,radius)+count(node*2+1,mid,hi,x,y,time,aspect,radius);
        }
        boolean find(int node,int lo,int hi,double x,double y,double time,double aspect,double radius){
            if(maxEnd[node]<=time||areas[lo].appear>time)return false;
            if(hi-lo==1)return areas[lo].covers(x,y,time,aspect,radius);
            int mid=(lo+hi)>>>1;return find(node*2,lo,mid,x,y,time,aspect,radius)||find(node*2+1,mid,hi,x,y,time,aspect,radius);
        }
    }

    private static final class Track {
        final double defaultX;
        final double defaultY;
        final int[] easeX;
        final int[] easeY;
        final double[] time;
        final double[] x;
        final double[] y;

        Track(int i, double d, double d2) {
            this.time = new double[i];
            this.x = new double[i];
            this.y = new double[i];
            this.easeX = new int[i];
            this.easeY = new int[i];
            this.defaultX = d;
            this.defaultY = d2;
        }

        double value(double stamp, boolean horizontal) {
            return valueAt(BlockArea.last(time, stamp), stamp, horizontal);
        }

        double valueAt(int i, double stamp, boolean horizontal) {
            if (i < 0) return horizontal ? defaultX : defaultY;
            double[] values = horizontal ? x : y;
            double value = values[i];
            if (i + 1 == time.length) return value;
            double span = time[i+1] - time[i];
            double progress = span <= 0 ? 1 : (stamp - time[i]) / span;
            return value + (values[i+1] - value) * ease(progress, horizontal ? easeX[i] : easeY[i]);
        }
    }

    private static final class Anchors {
        final double defaultX;
        final double defaultY;
        final double[] time;
        final double[] x;
        final double[] y;

        Anchors(int i, double d, double d2) {
            this.time = new double[i];
            this.x = new double[i];
            this.y = new double[i];
            this.defaultX = d;
            this.defaultY = d2;
        }

        double value(double d, boolean z) {
            int length = this.time.length;
            if (length != 0) {
                int i = 0;
                if (d >= this.time[0]) {
                    int i2 = length - 1;
                    int i3 = 0;
                    while (i <= i2) {
                        int i4 = (i + i2) >>> 1;
                        if (this.time[i4] <= d) {
                            i = i4 + 1;
                            i3 = i4;
                        } else {
                            i2 = i4 - 1;
                        }
                    }
                    return z ? this.x[i3] : this.y[i3];
                }
            }
            return z ? this.defaultX : this.defaultY;
        }
    }

    private static final class BlockArea {
        final double appear;
        final double centerX;
        final double centerY;
        final double disappear;
        final boolean isSubtract;
        final double maxX;
        final double maxY;
        final double minX;
        final double minY;
        final Track move;
        final Track rotate;
        final Anchors rotateAnchor;
        final Track scale;
        final Anchors scaleAnchor;
        private final double[] scaledCenterX,scaledCenterY;
        private final boolean proofInputsBounded;
        private RotationPrefix[] rotationPrefixes;
        private int nextRotationPrefix;
        // A chart can contain 32k short-lived shapes. A small direct cache
        // bounds inactive memory and avoids re-hashing a ring on every miss.
        private volatile Geometry[] geometries;

        /** Immutable exact-time samples; no interpolation or temporal rounding. */
        private static final class Geometry {
            final long time,aspect;final double x,y,sx,sy,c,s;
            Geometry(double t,double aspect,double x,double y,double sx,double sy,double angle){
                time=Double.doubleToLongBits(t);this.aspect=Double.doubleToLongBits(aspect);
                this.x=x;this.y=y;this.sx=sx;this.sy=sy;c=Math.cos(angle);s=Math.sin(angle);
            }
        }
        /** Completed rotations as affine transforms in (aspect*x,y) space. */
        private static final class RotationPrefix {
            final long aspect;final double[] a,b,c,d,x,y;
            RotationPrefix(Track rotation,Anchors anchor,double metric){
                aspect=Double.doubleToLongBits(metric);int n=rotation.time.length;
                a=new double[n];b=new double[n];c=new double[n];d=new double[n];x=new double[n];y=new double[n];a[0]=d[0]=1;
                for(int i=0;i+1<n;i++){
                    double theta=Math.toRadians(rotation.x[i+1]-rotation.x[i]),cos=Math.cos(theta),sin=Math.sin(theta),ax=anchor.x[i]*metric,ay=anchor.y[i];
                    a[i+1]=cos*a[i]-sin*c[i];b[i+1]=cos*b[i]-sin*d[i];
                    c[i+1]=sin*a[i]+cos*c[i];d[i+1]=sin*b[i]+cos*d[i];
                    double dx=x[i]-ax,dy=y[i]-ay;x[i+1]=ax+dx*cos-dy*sin;y[i+1]=ay+dx*sin+dy*cos;
                }
            }
        }

        private BlockArea(double d, double d2, double d3, double d4, double d5, double d6, boolean z, Track track, Track track2, Track track3, Anchors anchors, Anchors anchors2) {
            this.minX = d;
            this.maxX = d2;
            this.minY = d3;
            this.maxY = d4;
            this.centerX = (d + d2) * 0.5d;
            this.centerY = (d3 + d4) * 0.5d;
            this.appear = d5;
            this.disappear = d6;
            this.isSubtract = z;
            this.move = track;
            this.scale = track2;
            this.rotate = track3;
            this.scaleAnchor = anchors;
            this.rotateAnchor = anchors2;
            int count=Math.max(1,scale.time.length);scaledCenterX=new double[count];scaledCenterY=new double[count];scaledCenterX[0]=centerX;scaledCenterY[0]=centerY;
            for(int i=0;i+1<scale.time.length;i++){
                scaledCenterX[i+1]=scaleAnchor.x[i]+(scaledCenterX[i]-scaleAnchor.x[i])*ratio(scale.x[i+1],scale.x[i]);
                scaledCenterY[i+1]=scaleAnchor.y[i]+(scaledCenterY[i]-scaleAnchor.y[i])*ratio(scale.y[i+1],scale.y[i]);
            }
            // The inverse transform adds the original center even after a huge move cancels it.
            // Bound source values and accumulated pivots once, before either broad-phase proof.
            proofInputsBounded=Math.max(Math.max(Math.abs(minX),Math.abs(maxX)),
                    Math.max(Math.abs(minY),Math.abs(maxY)))<=64
                    && rotate.time.length<=256 && scale.time.length<=256
                    && bounded(move.x,64) && bounded(move.y,64)
                    && bounded(rotate.x,36000) && bounded(rotate.y,36000)
                    && bounded(scale.x,128) && bounded(scale.y,128)
                    && bounded(scaleAnchor.x,64) && bounded(scaleAnchor.y,64)
                    && bounded(rotateAnchor.x,64) && bounded(rotateAnchor.y,64)
                    && bounded(scaledCenterX,64) && bounded(scaledCenterY,64);
        }

        private static boolean bounded(double[] values,double limit){
            for(double value:values)if(!(Math.abs(value)<=limit))return false;
            return true;
        }

        static BlockArea parse(JSONObject jSONObject) {
            try {
                JSONObject jSONObjectOptJSONObject = jSONObject.optJSONObject("topRightPercentage");
                JSONObject jSONObjectOptJSONObject2 = jSONObject.optJSONObject("bottomLeftPercentage");
                if (jSONObjectOptJSONObject != null && jSONObjectOptJSONObject2 != null) {
                    double dOptDouble = jSONObjectOptJSONObject.optDouble("x", 0.5d);
                    double dOptDouble2 = jSONObjectOptJSONObject.optDouble("y", 0.5d);
                    double dOptDouble3 = jSONObjectOptJSONObject2.optDouble("x", 0.5d);
                    double dOptDouble4 = jSONObjectOptJSONObject2.optDouble("y", 0.5d);
                    if(!Double.isFinite(dOptDouble)||!Double.isFinite(dOptDouble2)||!Double.isFinite(dOptDouble3)||!Double.isFinite(dOptDouble4))return null;
                    double dMin = Math.min(dOptDouble, dOptDouble3);
                    double dMax = Math.max(dOptDouble, dOptDouble3);
                    double dMin2 = Math.min(dOptDouble2, dOptDouble4);
                    double dMax2 = Math.max(dOptDouble2, dOptDouble4);
                    double d = (dMin + dMax) * 0.5d;
                    double d2 = (dMin2 + dMax2) * 0.5d;
                    Track track = parseTrack(jSONObject.optJSONArray("moveEvents"), 0, d, d2);
                    Track track2 = parseTrack(jSONObject.optJSONArray("scaleEvents"), 1, 1.0d, 1.0d);
                    Track track3 = parseTrack(jSONObject.optJSONArray("rotateEvents"), 2, 0.0d, 0.0d);
                    Anchors anchors = parseAnchors(jSONObject.optJSONArray("scaleEvents"), d, d2);
                    Anchors anchors2 = parseAnchors(jSONObject.optJSONArray("rotateEvents"), d, d2);
                    double dOptDouble5 = jSONObject.optDouble("appearTime", 0.0d);
                    return new BlockArea(dMin, dMax, dMin2, dMax2, Math.max(dOptDouble5, jSONObject.optDouble("enableTime", dOptDouble5)), Math.min(jSONObject.optDouble("disableTime", Double.MAX_VALUE), jSONObject.optDouble("disappearTime", Double.MAX_VALUE)), jSONObject.optBoolean("isSubtract", false), track, track2, track3, anchors, anchors2);
                }
                return null;
            } catch (Throwable th) {
                return null;
            }
        }

        private static Track parseTrack(JSONArray jSONArray, int i, double d, double d2) {
            ArrayList<JSONObject> arrayListCollect = collect(jSONArray);
            sort(arrayListCollect);
            Track track = new Track(arrayListCollect.size(), d, d2);
            for (int i2 = 0; i2 < arrayListCollect.size(); i2++) {
                JSONObject jSONObject = arrayListCollect.get(i2);
                track.time[i2] = jSONObject.optDouble("time", 0.0d);
                track.easeX[i2] = jSONObject.optInt("easeTypeX", jSONObject.optInt("easeType", 0));
                track.easeY[i2] = jSONObject.optInt("easeTypeY", jSONObject.optInt("easeType", 0));
                if (i == 0) {
                    JSONObject jSONObjectOptJSONObject = jSONObject.optJSONObject("endPosition");
                    track.x[i2] = jSONObjectOptJSONObject == null ? d : jSONObjectOptJSONObject.optDouble("x", d);
                    track.y[i2] = jSONObjectOptJSONObject == null ? d2 : jSONObjectOptJSONObject.optDouble("y", d2);
                } else if (i == 1) {
                    JSONObject jSONObjectOptJSONObject2 = jSONObject.optJSONObject("scale");
                    track.x[i2] = jSONObjectOptJSONObject2 == null ? d : jSONObjectOptJSONObject2.optDouble("x", d);
                    track.y[i2] = jSONObjectOptJSONObject2 == null ? d2 : jSONObjectOptJSONObject2.optDouble("y", d2);
                } else {
                    double dOptDouble = jSONObject.optDouble("rotation", d);
                    track.x[i2] = dOptDouble;
                    track.y[i2] = dOptDouble;
                }
            }
            for(int n=0;n<track.time.length;n++)if(!Double.isFinite(track.time[n])||!Double.isFinite(track.x[n])||!Double.isFinite(track.y[n])||track.easeX[n]<0||track.easeX[n]>14||track.easeY[n]<0||track.easeY[n]>14)throw new IllegalArgumentException(tr("噪域事件数字或缓动类型无效"));
            return track;
        }

        private static Anchors parseAnchors(JSONArray jSONArray, double d, double d2) {
            ArrayList<JSONObject> arrayListCollect = collect(jSONArray);
            sort(arrayListCollect);
            Anchors anchors = new Anchors(arrayListCollect.size(), d, d2);
            for (int i = 0; i < arrayListCollect.size(); i++) {
                JSONObject jSONObject = arrayListCollect.get(i);
                anchors.time[i] = jSONObject.optDouble("time", 0.0d);
                JSONObject jSONObjectOptJSONObject = jSONObject.optJSONObject("anchor");
                anchors.x[i] = jSONObjectOptJSONObject == null ? d : jSONObjectOptJSONObject.optDouble("x", d);
                anchors.y[i] = jSONObjectOptJSONObject == null ? d2 : jSONObjectOptJSONObject.optDouble("y", d2);
            }
            for(int n=0;n<anchors.time.length;n++)if(!Double.isFinite(anchors.time[n])||!Double.isFinite(anchors.x[n])||!Double.isFinite(anchors.y[n]))throw new IllegalArgumentException(tr("噪域锚点无效"));
            return anchors;
        }

        private static ArrayList<JSONObject> collect(JSONArray jSONArray) {
            int length = jSONArray == null ? 0 : jSONArray.length();
            ArrayList<JSONObject> arrayList = new ArrayList<>(length);
            if (jSONArray != null) {
                for (int i = 0; i < length; i++) {
                    JSONObject jSONObjectOptJSONObject = jSONArray.optJSONObject(i);
                    if (jSONObjectOptJSONObject != null) {
                        arrayList.add(jSONObjectOptJSONObject);
                    }
                }
            }
            return arrayList;
        }

        private static void sort(ArrayList<JSONObject> arrayList) {
            for (int i = 1; i < arrayList.size(); i++) {
                JSONObject jSONObject = arrayList.get(i);
                double dOptDouble = jSONObject.optDouble("time", 0.0d);
                int i2 = i - 1;
                while (i2 >= 0 && arrayList.get(i2).optDouble("time", 0.0d) > dOptDouble) {
                    arrayList.set(i2 + 1, arrayList.get(i2));
                    i2--;
                }
                arrayList.set(i2 + 1, jSONObject);
            }
        }

        // Resolve the native transform in authoring percentages. Completed
        // anchor deltas remain in the center after a later key changes anchor.
        double[] center(double t,double aspect){
            Geometry g=geometry(t,aspect);return new double[]{g.x,g.y};
        }
        private Geometry geometry(double t,double aspect){
            long timeBits=Double.doubleToLongBits(t),aspectBits=Double.doubleToLongBits(aspect);
            long hash=(timeBits^Long.rotateLeft(aspectBits,17))*0x9e3779b97f4a7c15L;
            int slot=(int)(hash>>>60);
            Geometry[] table=geometries;
            Geometry cached=table==null?null:table[slot];
            // Every entry is immutable. A concurrent replacement is at worst
            // a miss. Full keys are checked before returning any snapshot.
            if(cached!=null&&cached.time==timeBits&&cached.aspect==aspectBits)return cached;
            synchronized(this){return geometryLocked(t,aspect,slot);}
        }
        private Geometry geometryLocked(double t,double aspect,int slot){
            int at=last(scale.time,t);double x=at<0?centerX:scaledCenterX[at],y=at<0?centerY:scaledCenterY[at];
            double scaleX=scale.valueAt(at,t,true),scaleY=scale.valueAt(at,t,false);
            if(at>=0&&at+1<scale.time.length){
                x=scaleAnchor.x[at]+(x-scaleAnchor.x[at])*ratio(scaleX,scale.x[at]);
                y=scaleAnchor.y[at]+(y-scaleAnchor.y[at])*ratio(scaleY,scale.y[at]);
            }
            at=last(rotate.time,t);
            double rotation=rotate.valueAt(at,t,true);
            if(at>=0&&rotate.time.length>1){
                if(at>0){
                    long aspectBits=Double.doubleToLongBits(aspect);
                    if(rotationPrefixes==null)rotationPrefixes=new RotationPrefix[2];RotationPrefix prefix=null;
                    for(RotationPrefix cached:rotationPrefixes)if(cached!=null&&cached.aspect==aspectBits){prefix=cached;break;}
                    if(prefix==null){prefix=new RotationPrefix(rotate,rotateAnchor,aspect);rotationPrefixes[nextRotationPrefix]=prefix;nextRotationPrefix=(nextRotationPrefix+1)%rotationPrefixes.length;}
                    double metricX=x*aspect,metricY=y;
                    x=(prefix.a[at]*metricX+prefix.b[at]*metricY+prefix.x[at])/aspect;
                    y=prefix.c[at]*metricX+prefix.d[at]*metricY+prefix.y[at];
                }
                if(at+1<rotate.time.length){
                    double theta=Math.toRadians(rotation-rotate.x[at]),cos=Math.cos(theta),sin=Math.sin(theta),ax=rotateAnchor.x[at],ay=rotateAnchor.y[at];
                    double dx=(x-ax)*aspect,dy=y-ay;x=ax+(dx*cos-dy*sin)/aspect;y=ay+dx*sin+dy*cos;
                }
            }
            int moveIndex = last(move.time,t);
            Geometry result=new Geometry(t,aspect,x+move.valueAt(moveIndex,t,true)-centerX,y+move.valueAt(moveIndex,t,false)-centerY,Math.abs(scaleX),Math.abs(scaleY),Math.toRadians(rotation));
            if(geometries==null)geometries=new Geometry[16];
            geometries[slot]=result;
            return result;
        }
        static int last(double[] times,double t){int lo=0,hi=times.length;while(lo<hi){int mid=(lo+hi)>>>1;if(times[mid]<=t)lo=mid+1;else hi=mid;}return lo-1;}
        static double ratio(double value,double previous){return Math.abs(previous)<1e-38?1:value/previous;}
        void edges(double x,double y,double dx,double dy,Geometry g,double aspect,double low,double high,
                   java.util.List<Double> out,boolean both,double[] span) {
            if(g.sx<1e-6||g.sy<1e-6)return;
            // Keep the operations in local() order, including its rounding.
            // A second, eroded footprint uses exactly the same transformed ray.
            double x0=(x-g.x)*aspect,y0=y-g.y,x1=(x+dx-g.x)*aspect,y1=y+dy-g.y;
            double u=centerX+(x0*g.c+y0*g.s)/aspect/g.sx, v=centerY+(-x0*g.s+y0*g.c)/g.sy;
            double du=centerX+(x1*g.c+y1*g.s)/aspect/g.sx-u, dv=centerY+(-x1*g.s+y1*g.c)/g.sy-v;
            span[0]=low;span[1]=high;
            cutFootprint(u,v,du,dv,g,aspect,span,out,TOUCH_RADIUS);
            if(both){
                span[0]=low;span[1]=high;
                cutFootprint(u,v,du,dv,g,aspect,span,out,-TOUCH_RADIUS);
            }
        }
        private void cutFootprint(double u,double v,double du,double dv,Geometry g,double aspect,
                                  double[] span,java.util.List<Double> out,double radius){
            double px=radius/(aspect*g.sx)+1e-8,py=radius/g.sy+1e-8;
            if(minX-px>maxX+px||minY-py>maxY+py)return;
            if(clip(u,du,minX-px,maxX+px,span)&&clip(v,dv,minY-py,maxY+py,span)){
                out.add(span[0]);out.add(span[1]);
            }
        }
        boolean covers(double x,double y,double time,double aspect,double radius) {
            if(time<appear||time>=disappear)return false;
            return contains(geometry(time,aspect),x,y,aspect,radius);
        }
        boolean contains(Geometry g,double x,double y,double aspect,double radius){
            if(g.sx<1e-6||g.sy<1e-6)return false;
            double dx=(x-g.x)*aspect,dy=y-g.y;
            double localX=centerX+(dx*g.c+dy*g.s)/aspect/g.sx;
            double localY=centerY+(-dx*g.s+dy*g.c)/g.sy;
            double px=radius/(aspect*g.sx)+1e-8,py=radius/g.sy+1e-8;
            return localX>=minX-px && localX<=maxX+px && localY>=minY-py && localY<=maxY+py;
        }
        boolean translationOnly(double a,double b){
            return scale.value(a,true)==scale.value(b,true)&&scale.value(a,false)==scale.value(b,false)&&rotate.value(a,true)==rotate.value(b,true);
        }

        boolean sweepBounds(double from, double to, double aspect, double[] box, int out) {
            if(!proofInputsBounded)return false;
            double a = Math.max(from, appear), b = Math.min(to, disappear);
            // Each translation axis is monotone between consecutive Phigros
            // easing keys. A rotation, scale change or interior key needs the
            // exact sweep, since the extrema may lie between the endpoints.
            if (last(move.time, a) != last(move.time, b) || last(scale.time, a) != last(scale.time, b)
                    || last(rotate.time, a) != last(rotate.time, b) || !translationOnly(a, b)) return false;
            Geometry start = geometry(a, aspect), end = geometry(b, aspect);
            double halfX = (maxX - minX) * .5 * start.sx + TOUCH_RADIUS / aspect + 1e-8 * start.sx;
            double halfY = (maxY - minY) * .5 * start.sy + TOUCH_RADIUS + 1e-8 * start.sy;
            double width = Math.abs(start.c) * halfX + Math.abs(start.s) * halfY / aspect;
            double height = Math.abs(start.s) * halfX * aspect + Math.abs(start.c) * halfY;
            // Pathological coordinates can magnify roundoff in the inverse transform.
            double magnitude = Math.max(Math.max(Math.abs(minX),Math.abs(maxX)), Math.max(Math.abs(minY),Math.abs(maxY)));
            double tolerance = 1e-9 * (1 + magnitude) * (1 + Math.max(start.sx, start.sy))
                    * (1 + aspect + 1/aspect);
            box[out] = Math.min(start.x, end.x) - width - tolerance;
            box[out+1] = Math.max(start.x, end.x) + width + tolerance;
            box[out+2] = Math.min(start.y, end.y) - height - tolerance;
            box[out+3] = Math.max(start.y, end.y) + height + tolerance;
            return true;
        }
        double[] local(double x,double y,double time,double aspect){
            Geometry g=geometry(time,aspect);if(g.sx<1e-6||g.sy<1e-6)return null;
            double dx=(x-g.x)*aspect,dy=y-g.y;
            return new double[]{centerX+(dx*g.c+dy*g.s)/aspect/g.sx,centerY+(-dx*g.s+dy*g.c)/g.sy};
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static boolean inside(double d, double d2, double[] dArr, double[] dArr2) {
        int length = dArr.length - 1;
        boolean z = false;
        for (int i = 0; i < dArr.length; i++) {
            if ((dArr2[i] > d2) != (dArr2[length] > d2) && d < (((dArr[length] - dArr[i]) * (d2 - dArr2[i])) / (dArr2[length] - dArr2[i])) + dArr[i]) {
                z = !z;
            }
            length = i;
        }
        return z;
    }

    private static final double[][] EASING_KNOTS = easingKnots();
    private static double[][] easingKnots() {
        double[][] table = new double[15][101];
        for (int type = 0; type < table.length; type++)
            for (int i = 0; i <= 100; i++) table[type][i] = easeRaw(i / 100.0, type);
        return table;
    }
    static double ease(double p,int type){
        if(type==13)return 0;if(type==14)return 1;
        double q=Math.max(0,Math.min(1,p))*100;int k=(int)q;
        if(k>=100)return 1;
        double[] knots = EASING_KNOTS[type];
        return knots[k] + (knots[k+1] - knots[k]) * (q-k);
    }
    private static double easeRaw(double d, int i) {
        if (d <= 0.0d) {
            return 0.0d;
        }
        if (d >= 1.0d) {
            return 1.0d;
        }
        if (i == 13) {
            return 0.0d;
        }
        if (i == 14) {
            return 1.0d;
        }
        if (i <= 0) {
            return d;
        }
        int i2 = i - 1;
        int i3 = (i2 / 3) + 2;
        int i4 = i2 % 3;
        if (i4 == 0) {
            return Math.pow(d, i3);
        }
        if (i4 == 1) {
            return 1.0d - Math.pow(1.0d - d, i3);
        }
        if (d >= 0.5d) {
            return 1.0d - (Math.pow(2.0d - (d * 2.0d), i3) * 0.5d);
        }
        return Math.pow(d * 2.0d, i3) * 0.5d;
    }
}
