package io.github.phiscript.input;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import io.github.phiscript.engine.Chart;
import io.github.phiscript.engine.Point;
import io.github.phiscript.engine.TouchEvent;
import io.github.phiscript.engine.Viewport;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.io.IOException;

/** Each connected DRAG run is one contact with its own time/position anchors. */
public final class GesturePlan {
    private static final Viewport REFERENCE=new Viewport(0,0,1350,900);
    private static final Map<Chart,Cached> CACHE=new WeakHashMap<>();
    private static final class Cached {
        boolean prepared; final GestureProfile profile;final GesturePlan plan;final Viewport view;final TouchBounds bounds;
        Cached(GestureProfile p,GesturePlan plan,Viewport v,TouchBounds b){profile=p;this.plan=plan;view=v;bounds=b;}
        boolean matches(Chart c,GestureProfile p,Viewport v,TouchBounds b){return profile.equals(p)&&view.equals(v)&&bounds.left==b.left&&bounds.top==b.top&&bounds.right==b.right&&bounds.bottom==b.bottom&&(plan.precomputed==null||plan.precomputed.matches(c,p,v,b));}
    }
    final IdentityHashMap<TouchEvent,ContactPlanner.Route> routes=new IdentityHashMap<>();
    private PreparedTrajectory precomputed;
    public boolean hasPreparedTrajectory(){return precomputed!=null;}
    boolean stationaryTap(TouchEvent event,Point point,long from,long to){
        return precomputed!=null&&precomputed.stationaryTap(event,point,from,to);
    }
    boolean stationary(TouchEvent event,Point point,long from,long to){
        return precomputed!=null&&precomputed.stationary(event,point,from,to);
    }
    boolean certified(TouchEvent event,List<Point> path,long from,long to){
        return precomputed!=null&&precomputed.certified(event,path,from,to);
    }
    public int preparedSampleCount(){return precomputed==null?0:precomputed.sampleCount();}
    public static void discardPrepared(Chart chart){synchronized(CACHE){CACHE.remove(chart);}}
    public static void clearPrepared(){synchronized(CACHE){CACHE.clear();}}
    /** Pure resident lookup; caller reloads current settings before checking. */
    public static GesturePlan cachedPrepared(Chart chart,GestureProfile profile,Viewport viewport,TouchBounds bounds){
        synchronized(CACHE){Cached old=CACHE.get(chart);return old!=null&&old.prepared&&old.plan.precomputed!=null&&old.matches(chart,profile,viewport,bounds)?old.plan:null;}
    }
    Point preparedPoint(TouchEvent event,long time,Point previous,long previousTime){return precomputed==null?null:precomputed.point(event,time,previous,previousTime);}
    Point preparedAccessibilityEndpoint(TouchEvent event,long time,boolean continuous,long previousTime,GestureChannel.Live prior){
        if(precomputed==null)throw new IllegalStateException(tr("谱面轨迹尚未预计算"));
        return precomputed.accessibilityEndpoint(event,time,continuous,previousTime,prior.x,prior.y);
    }
    public byte[] encodePrepared(String fingerprint)throws IOException{if(precomputed==null)throw new IOException(tr("谱面轨迹尚未预计算"));return PreparedTrajectory.encode(this,precomputed,fingerprint);}
    public static GesturePlan decodePrepared(Chart chart,GestureProfile profile,Viewport viewport,TouchBounds bounds,byte[] data,String fingerprint)throws IOException{
        if(data==null)throw new IOException(tr("预计算文件大小无效"));
        return decodePrepared(chart,profile,viewport,bounds,new java.io.ByteArrayInputStream(data),data.length,fingerprint);
    }
    static GesturePlan decodePrepared(Chart chart,GestureProfile profile,Viewport viewport,TouchBounds bounds,java.io.InputStream in,long length,String fingerprint)throws IOException{
        TapMod.reload();
        GesturePlan plan=PreparedTrajectory.readPrepared(chart,profile,viewport,bounds,in,length,fingerprint);
        cache(chart,profile,viewport,bounds,plan,true);
        return plan;
    }
    static GesturePlan fromPrepared(List<TouchEvent> events,int[] metrics,PreparedTrajectory prepared){
        GesturePlan plan=new GesturePlan(events,metrics[0],metrics[1],metrics[2],metrics[3]);
        plan.precomputed=prepared;
        return plan;
    }
    static void cache(Chart chart,GestureProfile profile,Viewport viewport,TouchBounds bounds,GesturePlan plan,boolean ready){
        Cached item=new Cached(profile,plan,viewport,bounds);item.prepared=ready;
        synchronized(CACHE){
            int samples=plan.preparedSampleCount();for(Map.Entry<Chart,Cached> old:CACHE.entrySet())if(old.getKey()!=chart)samples+=old.getValue().plan.preparedSampleCount();
            // Bound all resident chart arrays together, rather than multiplying
            // the per-file cap by the number of imported charts.
            if(CACHE.size()>8||samples>PreparedTrajectory.MAX_SAMPLES)CACHE.clear();CACHE.put(chart,item);
        }
    }
    public static GesturePlan prepareForImport(Chart chart,GestureProfile profile,Viewport viewport,TouchBounds bounds,AtomicBoolean cancel){
        if(Thread.currentThread().isInterrupted()||cancel!=null&&cancel.get())throw new IllegalStateException(tr("谱面轨迹预计算已取消"));
        TapMod.reload();synchronized(CACHE){Cached old=CACHE.get(chart);if(old!=null&&old.matches(chart,profile,viewport,bounds)&&old.plan.precomputed!=null){old.prepared=true;return old.plan;}}
        AtomicBoolean previousStop=TapMod.preparationStop.get();if(cancel==null)TapMod.preparationStop.remove();else TapMod.preparationStop.set(cancel);
        try{
            TapMod.begin(chart);
            GesturePlan routed=ContactPlanner.build(chart,viewport,bounds,profile);
            PreparedTrajectory tracks=PreparedTrajectory.prepare(chart,routed,profile,viewport,bounds,cancel);
            GesturePlan plan=tracks.finishDevice(chart,routed.events,routed.metrics(),cancel,routed);
            cache(chart,profile,viewport,bounds,plan,true);
            return plan;
        }
        finally{if(previousStop==null)TapMod.preparationStop.remove();else TapMod.preparationStop.set(previousStop);}
    }
    static GesturePlan routed(List<ContactPlanner.Route> all,int covered,int omitted){
        List<TouchEvent> events=new ArrayList<>();
        IdentityHashMap<TouchEvent,ContactPlanner.Route> paths=new IdentityHashMap<>();int groups=0,notes=0;
        for(ContactPlanner.Route r:all){
            TouchEvent e=new TouchEvent(r.head,r.start,r.end);events.add(e);paths.put(e,r);
            if(r.uses>1){groups++;notes+=r.uses;}
        }
        events.sort((a,b)->{int t=Long.compare(a.getStartMs(),b.getStartMs());return t!=0?t:Integer.compare(a.getNote().getId(),b.getNote().getId());});
        GesturePlan out=new GesturePlan(events,groups,notes,covered,omitted);
        out.routes.putAll(paths);return out;
    }
    static final int METRIC_COUNT=4;
    public final List<TouchEvent> events;
    public final int connectedGroups,connectedNotes,coveredDrags,unavailableNotes;
    private GesturePlan(List<TouchEvent> events,int groups,int notes,int covered,int omitted){
        this.events=java.util.Collections.unmodifiableList(events);
        connectedGroups=groups;connectedNotes=notes;coveredDrags=covered;unavailableNotes=omitted;
    }
    int[] metrics(){return new int[]{connectedGroups,connectedNotes,coveredDrags,unavailableNotes};}
    static TouchBounds bounds(Viewport v){return new TouchBounds(v.getLeft(),v.getTop(),Math.nextDown(v.getRight()),Math.nextDown(v.getBottom()));}
    public static GesturePlan obtain(Chart c,GestureProfile p){return obtain(c,p,REFERENCE,bounds(REFERENCE),false);}
    static GesturePlan obtain(Chart c,GestureProfile p,Viewport view,TouchBounds b,boolean prepare){
        synchronized(CACHE){Cached old=CACHE.get(c);if(!prepare&&old!=null&&old.matches(c,p,view,b))return old.plan;}
        GesturePlan plan=ContactPlanner.build(c,view,b,p);
        Cached cache=new Cached(p,plan,view,b);cache.prepared=prepare;
        synchronized(CACHE){if(CACHE.size()>8)CACHE.clear();CACHE.put(c,cache);}return plan;
    }
    public static void preflight(Chart c){
        forPlayback(c,GestureProfile.read(TouchService.Companion.getCurrent()));
    }
    public static void preflight(Chart c,TouchService service,Viewport v){
        int[] screen=ChartMultiTouchPlayer.dimensions(service);
        PreparedChartStore.ensureForPlayback(c,service,v,TouchSafety.read(service,screen[0],screen[1],v).bounds);
    }
    public static GesturePlan forPlayback(Chart c,GestureProfile p){return forPlayback(c,p,REFERENCE,bounds(REFERENCE));}
    static GesturePlan forPlayback(Chart c,GestureProfile p,Viewport v,TouchBounds b){
        return PreparedChartStore.loadForPlayback(c,p,v,b);
    }
    // R15's UnifiedGesturePlanner still calls this factory. Imported charts use
    // ContactPlanner exclusively, so only allocate legacy paths on that call.
    private IdentityHashMap<TouchEvent,UnifiedGesturePlanner.Contact> mixed;
    static GesturePlan mixed(List<TouchEvent> events,IdentityHashMap<TouchEvent,UnifiedGesturePlanner.Contact> paths,int groups,int notes,int covered){
        GesturePlan plan=new GesturePlan(events,groups,notes,covered,0);
        plan.mixed=paths;
        return plan;
    }
    private UnifiedGesturePlanner.Contact legacy(TouchEvent event){return mixed==null?null:mixed.get(event);}
    public long nextBoundary(TouchEvent event,long now,long end){
        if(precomputed!=null)return precomputed.boundary(event,now,end);
        ContactPlanner.Route route=routes.get(event);
        if(route!=null)return route.boundary(now,end);
        UnifiedGesturePlanner.Contact path=legacy(event);
        if(path==null)return end;
        int lo=0,hi=path.legs.size();
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            if(path.legs.get(mid).to<=now)lo=mid+1;else hi=mid;
        }
        if(lo==path.legs.size())return end;
        UnifiedGesturePlanner.Leg leg=path.legs.get(lo);
        return Math.min(end,leg.from>now&&leg.from>event.getStartMs()?leg.from:leg.to);
    }
    long restingEndpoint(TouchEvent e,long up){
        return precomputed==null?up:precomputed.restingEndpoint(e,up);
    }
    long motionBoundary(TouchEvent event,GestureChannel.Live live,long now,long end){
        return precomputed==null?end:precomputed.motionBoundary(event,live.x,live.y,now,end);
    }
    public boolean isContinuous(TouchEvent event){
        if(precomputed!=null)return precomputed.continuous(event);
        ContactPlanner.Route route=routes.get(event);
        int type=event.getNote().getType();
        return type==2||type==3||route!=null&&route.uses>1||legacy(event)!=null;
    }
    public boolean hasFlickPath(TouchEvent event){
        if(precomputed!=null)return precomputed.flick(event);
        ContactPlanner.Route route=routes.get(event);
        if(route!=null)return route.flick;
        UnifiedGesturePlanner.Contact path=legacy(event);
        return path!=null&&path.flick;
    }
    public Point point(Chart chart,TouchEvent contact,long time,Viewport viewport,int[] screen,boolean[] bounded){
        return point(chart,contact,time,viewport,screen,bounded,new TouchBounds(Math.max(0,viewport.getLeft()),Math.max(0,viewport.getTop()),Math.min(screen[0]-1,Math.nextDown(viewport.getRight())),Math.min(screen[1]-1,Math.nextDown(viewport.getBottom()))));
    }
    public Point point(Chart chart,TouchEvent contact,long time,Viewport viewport,int[] screen,boolean[] bounded,TouchBounds bounds){
        if(precomputed!=null)return precomputed.point(contact,time,null,time);
        ContactPlanner.Route route=routes.get(contact);if(route!=null)return route.at(chart,time,viewport,bounds);
        UnifiedGesturePlanner.Contact path=legacy(contact);
        if(path!=null)return path.point(chart,time,viewport,bounds,bounded);
        return ChartMultiTouchPlayer.point(chart,contact,time,viewport,screen,bounded);
    }
}
