package io.github.phiscript.input;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import io.github.phiscript.engine.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Dense, physical-pixel trajectories. Invalid samples and unsafe connections
 * are explicit; lookup never evaluates a chart or searches a noise region. */
public final class PreparedTrajectory {
    public static final String POLICY="gesture-clearance-v10";
    public static final int VERSION=5,STEP_MS=4,MAX_SAMPLES=2500000,MAX_BYTES=40*1024*1024;
    static final int MAGIC=0x50544731;
    // Device-only flag in the link byte, above the four clearance bits.
    private static final int REST_FLAG=0x20,REST_LEAD_MS=8;
    final IdentityHashMap<TouchEvent,Track> tracks=new IdentityHashMap<>();
    final String settings;final long salt;final Viewport view;final TouchBounds bounds;
    final GestureProfile profile;
    private final PixelAxis horizontal,vertical;
    private final int back=TapMod.noiseLookBackMs(),ahead=TapMod.noiseLookAheadMs();
    private final boolean guarded=TapMod.noiseAvoidanceEnabled();

    /** Preserve fractional clamps exactly at viewport edges. Interior codes
     * are pixel integers. The four edge values are shared by the whole chart. */
    private static final class PixelAxis {
        private static final int MIN=32762,MAX=32763,MIN_PLUS_ONE=32764,MAX_MINUS_ONE=32765;
        final float min,max,minPlusOne,maxMinusOne;

        PixelAxis(float min,float max){
            this.min=min;
            this.max=max;
            minPlusOne=min+1;
            maxMinusOne=max-1;
        }

        char code(float value){
            int rounded=(int)value;
            if(value==rounded&&rounded>=0&&rounded<MIN)return (char)rounded;
            if(value==min)return MIN;
            if(value==max)return MAX;
            if(value==minPlusOne)return MIN_PLUS_ONE;
            if(value==maxMinusOne)return MAX_MINUS_ONE;
            throw new IllegalArgumentException(tr("无障碍坐标超出预计算范围"));
        }

        float coordinate(int code){
            switch(code){
                case MIN:return min;
                case MAX:return max;
                case MIN_PLUS_ONE:return minPlusOne;
                case MAX_MINUS_ONE:return maxMinusOne;
                default:return code>=0&&code<MIN?code:Float.NaN;
            }
        }

        boolean contains(float value){return value>=min&&value<=max;}
    }

    private static final int ALT_Y=0x8000,ALT_CODE=0x7fff,NO_ALTERNATE=0x7fff;
    private static final class Track {
        int start;
        int[] broken,critical;
        float[] x,y;
        char[] aospX,aospY,aospAlternate;
        byte[] connected;
        // Optional proof for the final device geometry, never read from portable input.
        byte[] clearance;
        BitSet restingEnds;
        boolean continuous,flick;

        void allocate(int count){
            x=new float[count];
            y=new float[count];
            connected=new byte[count];
            aospX=new char[count];
            aospY=new char[count];
            aospAlternate=new char[count];
        }

        void index(){broken=new int[x.length];for(int i=1;i<x.length;i++)broken[i]=broken[i-1]+(connected[i]==0?1:0);}
        void keepRun(int first,int last){
            int end=last+1;
            x=Arrays.copyOfRange(x,first,end);
            y=Arrays.copyOfRange(y,first,end);
            connected=Arrays.copyOfRange(connected,first,end);
            connected[0]=0;
            aospX=Arrays.copyOfRange(aospX,first,end);
            aospY=Arrays.copyOfRange(aospY,first,end);
            aospAlternate=Arrays.copyOfRange(aospAlternate,first,end);
            int lo=start+first,hi=start+last;
            int[] retained=new int[critical.length+2];
            int n=0;
            retained[n++]=lo;
            for(int t:critical)if(t>lo&&t<hi)retained[n++]=t;
            retained[n++]=hi;
            critical=Arrays.copyOf(retained,n);
            start=lo;
            index();
        }
        int sample(long at,boolean previous,long previousAt){
            long clamped=Math.max(start,Math.min(start+(long)x.length-1,at));
            int i=(int)(clamped-start);
            if(!Float.isFinite(x[i])||!Float.isFinite(y[i]))throw new TapMod.NoSafePoint(tr("预计算轨迹在此时刻没有安全落点"));
            if(previous&&previousAt<clamped){
                int from=(int)(Math.max(start,previousAt)-start);
                if(broken[i]!=broken[from])throw new TapMod.NoSafePoint(tr("预计算轨迹需在此断开触点后恢复"));
            }
            return i;
        }

        Point at(long at,boolean previous,long previousAt){
            int i=sample(at,previous,previousAt);
            return new Point(x[i],y[i]);
        }

        void prepareAccessibility(int i,PixelAxis horizontal,PixelAxis vertical){
            aospAlternate[i]=NO_ALTERNATE;
            if(!Float.isFinite(x[i]))return;

            // Keep the framework continuation's rounding, clipping and one
            // pixel move order. Both endpoints are stored before any playback.
            float px=GestureChannel.clamp(Math.round(x[i]),horizontal.min,horizontal.max);
            float py=GestureChannel.clamp(Math.round(y[i]),vertical.min,vertical.max);
            aospX[i]=horizontal.code(px);
            aospY[i]=vertical.code(py);
            if(px+1<=horizontal.max)aospAlternate[i]=horizontal.code(px+1);
            else if(px-1>=horizontal.min)aospAlternate[i]=horizontal.code(px-1);
            else if(py+1<=vertical.max)aospAlternate[i]=(char)(ALT_Y|vertical.code(py+1));
            else if(py-1>=vertical.min)aospAlternate[i]=(char)(ALT_Y|vertical.code(py-1));
        }

        Point accessibilityEndpoint(long at,boolean continuous,long previousAt,float priorX,float priorY,
                PixelAxis horizontal,PixelAxis vertical){
            int i=sample(at,continuous,previousAt);
            float px=horizontal.coordinate(aospX[i]),py=vertical.coordinate(aospY[i]);
            if(Math.round(priorX)==Math.round(px)&&Math.round(priorY)==Math.round(py)){
                int alternate=aospAlternate[i];
                if(alternate==NO_ALTERNATE)throw new TapMod.NoSafePoint(tr("玩法视口太小，无法续接长键"));
                if((alternate&ALT_Y)==0)px=horizontal.coordinate(alternate);
                else py=vertical.coordinate(alternate&ALT_CODE);
            }
            return new Point(px,py);
        }
        long boundary(long now,long end){int lo=0,hi=critical.length;while(lo<hi){int mid=(lo+hi)>>>1;if(critical[mid]<=now)lo=mid+1;else hi=mid;}return lo==critical.length?end:Math.min(end,critical[lo]);}
    }
    private PreparedTrajectory(GestureProfile p,Viewport v,TouchBounds b,String settings,long salt){
        profile=p;view=v;bounds=b;this.settings=settings;this.salt=salt;
        horizontal=new PixelAxis(b.left,b.right);
        vertical=new PixelAxis(b.top,b.bottom);
    }
    boolean matches(Chart chart,GestureProfile p,Viewport v,TouchBounds b){return profile.equals(p)&&view.equals(v)&&same(bounds,b)&&settings.equals(TapMod.preparationSignature())&&salt==TapMod.preparationSalt(chart);}
    static boolean same(TouchBounds a,TouchBounds b){return a.left==b.left&&a.top==b.top&&a.right==b.right&&a.bottom==b.bottom;}
    Point point(TouchEvent event,long time,Point previous,long previousTime){Track t=tracks.get(event);if(t==null)throw new IllegalStateException(tr("预计算轨迹与手势不匹配"));return t.at(time,previous!=null,previousTime);}
    Point accessibilityEndpoint(TouchEvent event,long time,boolean continuous,long previousAt,float priorX,float priorY){
        Track track=tracks.get(event);
        if(track==null)throw new IllegalStateException(tr("预计算轨迹与手势不匹配"));
        return track.accessibilityEndpoint(time,continuous,previousAt,priorX,priorY,horizontal,vertical);
    }
    long boundary(TouchEvent e,long now,long end){Track t=tracks.get(e);return t==null?end:t.boundary(now,end);}
    // AOSP travels at constant arc speed. Do not stretch a rapid step change
    // across a long quiet span before or after it. A delayed callback that
    // already skipped the step catches up in the first few milliseconds.
    long motionBoundary(TouchEvent e,float x,float y,long now,long end){
        Track t=tracks.get(e);
        if(t==null||end<=now+4||now<t.start)return end;
        int first=(int)(now-t.start),last=(int)Math.min(end-t.start,t.x.length-1L);
        float threshold=view.getHeight()*.08f;
        for(int i=first;i<=last;i++){
            if(Math.abs(t.x[i]-x)>threshold||Math.abs(t.y[i]-y)>threshold)
                return Math.min(end,now+Math.max(4,i-first+2));
        }
        return end;
    }
    // Android traverses a Path at constant speed. A continuation cut just
    // short of a rest can turn the entire pause into motion. Preserve the
    // pause for flick rearming and the next sample of a fast-moving hold.
    // Store only an index into the existing, linked, device-pixel samples.
    static BitSet prepareRestingEnds(float[] x,float[] y,int[] broken,float height,boolean flick,AtomicBoolean cancel){
        BitSet marks=null;
        float min=flick?2f:height*.06f;
        for(int i=0;i+REST_LEAD_MS+4<x.length;i++){
            if((i&511)==0)cancelled(cancel);
            int j=i+REST_LEAD_MS,last=Math.min(j+8,x.length-1);
            if(broken[i]!=broken[last]||!Float.isFinite(x[i])||!Float.isFinite(x[j]))continue;
            float dx=Math.abs(x[j]-x[i]),dy=Math.abs(y[j]-y[i]);
            if(dx<min&&dy<min)continue;
            // Opposite vertical holds should each favour their own DOWN lane.
            if(!flick&&dy>dx&&Math.abs(y[j]-y[0])>Math.abs(y[i]-y[0]))continue;
            boolean rests=true;
            for(int k=j+1;k<=last;k++){
                if(Math.abs(x[k]-x[j])>1||Math.abs(y[k]-y[j])>1){rests=false;break;}
            }
            if(!rests)continue;
            if(marks==null)marks=new BitSet(x.length);
            marks.set(i);
        }
        return marks;
    }
    long restingEndpoint(TouchEvent e,long up){
        Track t=tracks.get(e);
        return t!=null&&t.restingEnds!=null&&up>=t.start&&up-t.start<t.x.length
                &&t.restingEnds.get((int)(up-t.start))?up+REST_LEAD_MS:up;
    }
    boolean continuous(TouchEvent e){Track t=tracks.get(e);return t!=null&&t.continuous;}
    boolean flick(TouchEvent e){Track t=tracks.get(e);return t!=null&&t.flick;}
    private boolean coversCurrentGuard(){
        return guarded&&back>=TapMod.noiseLookBackMs()&&ahead>=TapMod.noiseLookAheadMs();
    }
    boolean certified(TouchEvent e,List<Point> path,long from,long to){
        Track t=tracks.get(e);
        return t!=null&&coversCurrentGuard()
                &&DispatchClearance.covers(t.clearance,t.x,t.y,t.start,from,to,path);
    }
    boolean stationaryTap(TouchEvent event,Point point,long from,long to){
        Track t=tracks.get(event);
        return t!=null && event.getNote().getType()==1 && !t.continuous && stationary(event,point,from,to);
    }
    boolean stationary(TouchEvent event,Point point,long from,long to){
        Track t=tracks.get(event);
        if(t==null||t.flick||!coversCurrentGuard()||from<t.start||to<from||to>=t.start+(long)t.x.length)return false;
        for(int i=(int)(from-t.start);i<=to-t.start;i++){
            if(t.x[i]!=point.getX()||t.y[i]!=point.getY()||(i>from-t.start&&t.connected[i]==0))return false;
        }
        return true;
    }
    public int sampleCount(){int n=0;for(Track t:tracks.values())n+=t.x.length;return n;}
    static PreparedTrajectory prepare(Chart chart,GesturePlan plan,GestureProfile profile,Viewport view,TouchBounds bounds,AtomicBoolean cancel){
        PreparedTrajectory out=new PreparedTrajectory(profile,view,bounds,TapMod.preparationSignature(),TapMod.preparationSalt(chart));
        TouchSafety safety=TouchSafety.forPreparation(bounds);int[] screen={(int)Math.ceil(view.getRight()),(int)Math.ceil(view.getBottom())};int total=0;boolean[] bounded=new boolean[1];
        for(TouchEvent event:plan.events){
            cancelled(cancel);long start=event.getStartMs(),end=event.getEndMs();
            if(start<Integer.MIN_VALUE||end>Integer.MAX_VALUE||end<=start)throw new IllegalArgumentException(tr("谱面轨迹时间超出预计算范围"));
            long count=(end-start+STEP_MS-1)/STEP_MS+1;
            ContactPlanner.Route route=plan.routes.get(event);
            NavigableSet<Long> keys=route==null?Collections.emptyNavigableSet():route.keys.navigableKeySet().subSet(start,true,end,true);
            for(long t:keys)if(t!=end&&(t-start)%STEP_MS!=0)count++;
            long milliseconds=end-start+1;
            if(milliseconds>MAX_SAMPLES-total)throw new IllegalArgumentException(tr("此谱预计算轨迹超过容量，请缩短谱面或减少持续触点"));
            total+=(int)milliseconds;
            Track track=new Track();track.continuous=plan.isContinuous(event);track.flick=plan.hasFlickPath(event);
            track.start=(int)start;
            track.allocate((int)milliseconds);
            int n=(int)count;
            int[] times=new int[n];
            boolean[] critical=new boolean[n];
            Iterator<Long> keyIterator=keys.iterator();long key=keyIterator.hasNext()?keyIterator.next():Long.MAX_VALUE,grid=start;
            // Both inputs are already ordered. Keep every exact route key and
            // every 4ms sample without boxing the dense grid into tree nodes.
            for(int i=0;i<n;i++){
                long t=Math.min(grid,key);times[i]=(int)t;critical[i]=t==start||t==end||t==key;
                if(t==grid)grid=t==end?Long.MAX_VALUE:Math.min(end,t+STEP_MS);
                if(t==key)key=keyIterator.hasNext()?keyIterator.next():Long.MAX_VALUE;
            }
            Point prior=null;long priorAt=start;
            for(int i=0;i<n;i++){int t=times[i];
                cancelled(cancel);Point p=null;boolean connected=false;
                try{bounded[0]=false;p=safety.preparePoint(plan,chart,event,t,view,screen,bounded,prior,priorAt);connected=prior!=null;}
                catch(TapMod.NoSafePoint blocked){
                    if(prior!=null || i==0)System.err.println("Gesture conflict note="+event.getNote().getId()
                            +" timeMs="+t+" reason=no safe connection: "+blocked.getMessage());
                    try{bounded[0]=false;p=safety.preparePoint(plan,chart,event,t,view,screen,bounded,null,t);}
                    catch(TapMod.NoSafePoint noPoint){/* Invalid samples remain explicit. */}
                }
                // preparePoint certifies these exact endpoints and millisecond
                // times via connects -> segment, or proves the entire guarded
                // connection has no active geometry. Fresh fallback stays
                // disconnected; repeating segment adds no safety evidence.
                // Expand the certified coarse segment here. A span with no
                // safe connection has no intermediate coordinates.
                int current=(int)(t-start);
                for(long ms=priorAt+1;ms<t;ms++){
                    int index=(int)(ms-start);
                    if(connected){
                        float progress=(ms-priorAt)/(float)(t-priorAt);
                        track.x[index]=prior.getX()+(p.getX()-prior.getX())*progress;
                        track.y[index]=prior.getY()+(p.getY()-prior.getY())*progress;
                        track.connected[index]=1;
                    }else{
                        track.x[index]=Float.NaN;
                        track.y[index]=Float.NaN;
                    }
                    track.prepareAccessibility(index,out.horizontal,out.vertical);
                }
                track.x[current]=p==null?Float.NaN:p.getX();
                track.y[current]=p==null?Float.NaN:p.getY();
                track.connected[current]=(byte)(connected?1:0);
                track.prepareAccessibility(current,out.horizontal,out.vertical);
                if(i>0&&(!connected||prior==null||p==null)){critical[i-1]=true;critical[i]=true;}
                prior=p;priorAt=t;
            }
            int criticalCount=0;for(boolean mark:critical)if(mark)criticalCount++;track.critical=new int[criticalCount];int at=0;for(int i=0;i<n;i++)if(critical[i])track.critical[at++]=times[i];
            track.index();
            out.tracks.put(event,track);
        }
        cancelled(cancel);return out;
    }
    static void cancelled(AtomicBoolean cancel){if(Thread.currentThread().isInterrupted()||cancel!=null&&cancel.get())throw new IllegalStateException(tr("谱面轨迹预计算已取消"));}

    /** Bake changes that require original judge lines and grouped-route membership. */
    GesturePlan finishGeometry(Chart chart,GesturePlan raw,AtomicBoolean cancel){
        List<TouchEvent> events=new ArrayList<>(raw.events);
        for(TouchEvent event:events){
            cancelled(cancel);
            Track track=tracks.get(event);
            ContactPlanner.Route route=raw.routes.get(event);
            boolean anchored=(route!=null&&route.uses==1)&&HoldOscillation.stabilize(chart,view,event,
                    track.flick,track.x,track.y,track.connected,track.start,cancel,true);
            if(event.getNote().getType()==1&&!track.continuous&&!track.flick&&TapMod.avoids(chart)
                    &&BlockAreaSet.overlaps(chart,track.start-TapMod.noiseLookBackMs(),event.getEndMs()+TapMod.noiseLookAheadMs())
                    &&Float.isFinite(track.x[0])){
                // Only the head is judged. Store the same contact through UP if its
                // complete lifetime, including timing guards, clears moving noise.
                Point head=new Point(track.x[0],track.y[0]);
                try{
                    TapMod.segment(chart,view,head,head,track.start,event.getEndMs());
                    Arrays.fill(track.x,head.getX());
                    Arrays.fill(track.y,head.getY());
                    Arrays.fill(track.connected,1,track.connected.length,(byte)1);
                    anchored=true;
                }catch(TapMod.NoSafePoint movingEdge){/* Keep the independently checked moving track. */}
            }
            if(anchored){
                for(int k=0;k<track.y.length;k++){
                    if(!Float.isFinite(track.x[k]))track.aospX[k]=track.aospY[k]=0;
                    track.prepareAccessibility(k,horizontal,vertical);
                }
                BitSet boundaries=new BitSet(track.y.length);
                for(int time:track.critical)boundaries.set(time-track.start);
                for(int k=1;k<track.y.length;k++){
                    if(track.connected[k]==0&&(Float.isFinite(track.x[k-1])||Float.isFinite(track.x[k]))){
                        boundaries.set(k-1);boundaries.set(k);
                    }
                }
                track.critical=new int[boundaries.cardinality()];
                int cursor=0;
                for(int k=boundaries.nextSetBit(0);k>=0;k=boundaries.nextSetBit(k+1))track.critical[cursor++]=track.start+k;
                track.index();
            }
        }
        if(TapMod.avoids(chart)){
            protectShortHeads(chart,raw,events,cancel);
            steadyHeads(chart,raw,events,cancel);
            mergeCoveredDrags(chart,raw,events,cancel);
            protectRestarts(chart,raw,events,cancel);
            addHoldHandoffs(chart,events,cancel);
        }
        return GesturePlan.fromPrepared(events,raw.metrics(),this);
    }

    // Releasing and resuming a moving TAP creates a second physical click.
    // For short noisy heads look for one position that can survive the whole
    // contact. Only replace a route when its own strip and all shared drags
    // are still covered. A flick or a necessary escape keeps its motion.
    private void steadyHeads(Chart chart,GesturePlan raw,List<TouchEvent> events,AtomicBoolean cancel){
        IdentityHashMap<Note,ContactPlanner.Route> routes=new IdentityHashMap<>();
        for(ContactPlanner.Route route:raw.routes.values())routes.put(route.head,route);
        Boolean prior=TapMod.planning.get();
        TapMod.planning.set(true);
        try{
            for(TouchEvent e:events){
                Note note=e.getNote();
                if(note.getType()<1 || note.getType()>3)continue;
                Track t=tracks.get(e);
                int last=t.x.length-1;
                if(t.flick||last<16||last>360||note.getType()==3&&last>=160||!Float.isFinite(t.x[0])
                        ||!BlockAreaSet.overlaps(chart,t.start-TapMod.noiseLookBackMs(),e.getEndMs()+TapMod.noiseLookAheadMs()))continue;
                ContactPlanner.Route route=routes.get(note);
                if(route==null||route.flick)continue;
                boolean moves=false;
                for(int j=1;j<=last;j++)if(t.connected[j]==0 || t.x[j]!=t.x[0] || t.y[j]!=t.y[0]){moves=true;break;}
                if(!moves)continue;
                cancelled(cancel);
                double sec=t.start/1000.;
                Point center=chart.position(note,sec,view,false),normal=chart.judgeNormal(note,sec,view);
                if(center==null||normal==null)continue;
                double length=Math.hypot(normal.getX(),normal.getY());
                if(!(length>1e-7))continue;
                double nx=normal.getX()/length,ny=normal.getY()/length;
                double max=TapMod.escapePixels(view),radius=ContactPlanner.radius(view);
                Point head=new Point(t.x[0],t.y[0]);
                if(steadyCandidate(chart,route,head,t,cancel))continue;
                // A DRAG needs the exact guarded DOWN selected by ContactPlanner.
                // Do not move it back under an upcoming TAP just to save a MOVE.
                if(note.getType()==2)continue;
                // Search along the judge normal and within the judgement
                // strip. Try the closest lanes before a wider escape.
                double stride=view.getHeight()/13.5;
                double reach=Math.min(max,Math.hypot(view.getWidth(),view.getHeight()));
                boolean found=false;
                for(int i=0;i<=Math.min(56,2*(int)Math.ceil(reach/stride))&&!found;i++){
                    cancelled(cancel);
                    double along=((i+1)/2)*stride*(i%2==1?1:-1);
                    for(int j=0;j<=12;j++){
                        double across=((j+1)/2)*radius*.16*(j%2==1?1:-1);
                        float x=(float)(center.getX()+along*nx+across*ny);
                        float y=(float)(center.getY()+along*ny-across*nx);
                        if(x!=bounds.x(x)||y!=bounds.y(y)||Math.hypot(x-head.getX(),y-head.getY())>max)continue;
                        Point p=new Point(x,y);
                        if(BlockAreaSet.nearNoise(chart,view,p,sec))continue;
                        if(steadyCandidate(chart,route,p,t,cancel)){found=true;break;}
                    }
                }
            }
        }finally{if(prior==null)TapMod.planning.remove();else TapMod.planning.set(prior);}
    }

    private boolean steadyCandidate(Chart chart,ContactPlanner.Route route,Point p,Track t,AtomicBoolean cancel){
        int last=t.x.length-1;
        for(int j=last+TapMod.noiseLookAheadMs();j>=-TapMod.noiseLookBackMs();j-=4)
            if(BlockAreaSet.touchesNoise(chart,view,p,((long)t.start+j)/1000.))return false;
        cancelled(cancel);
        // Include the entire hold, even where a head was shortened for a gap.
        if(!handoffClear(chart,route.head,p,t.start,t.start+(route.head.getType()==3?last:0),cancel))return false;
        if(route.head.getType()!=3){
            try{TapMod.segment(chart,view,p,p,t.start,(long)t.start+last);}
            catch(TapMod.NoSafePoint blocked){return false;}
        }
        float[] x=t.x,y=t.y;
        t.x=new float[last+1];t.y=new float[last+1];
        Arrays.fill(t.x,p.getX());Arrays.fill(t.y,p.getY());
        if(route.head.getType()==2&&!coversDrag(chart,route.head,t,0,last)
                ||route.uses>1&&!coversSharedDrags(chart,route,t,0,last)){
            t.x=x;t.y=y;return false;
        }
        Arrays.fill(t.connected,1,t.connected.length,(byte)1);
        for(int k=0;k<=last;k++)t.prepareAccessibility(k,horizontal,vertical);
        t.critical=new int[]{t.start,t.start+last};
        t.index();
        return true;
    }

    // Revisit a yellow during the judgement window of a blue head. The
    // planner did not yet know which TAPs could safely stay still. Avoid an
    // extra moving pointer only if every drag on it is served by the same
    // stationary head, through all allowed variations and pixel rounding.
    private void mergeCoveredDrags(Chart chart,GesturePlan raw,List<TouchEvent> events,AtomicBoolean cancel){
        Boolean prior=TapMod.planning.get();
        TapMod.planning.set(true);
        try{
            int left=0;
            List<TouchEvent> redundant=new ArrayList<>();
            for(TouchEvent e:events){
                if(e.getNote().getType()!=2 || e.getEndMs()-e.getStartMs()>240)continue;
                ContactPlanner.Route route=raw.routes.get(e);
                if(route==null||route.flick||route.uses>1&&(route.sharedDrags==null||route.sharedDrags.size()!=route.uses-1))continue;
                long start=e.getStartMs();
                Track drag=tracks.get(e);
                if(stationary(e,new Point(drag.x[0],drag.y[0]),start,e.getEndMs())
                        ||!BlockAreaSet.overlaps(chart,start-TapMod.noiseLookBackMs(),e.getEndMs()+TapMod.noiseLookAheadMs()))continue;
                cancelled(cancel);
                while(left<events.size()&&events.get(left).getStartMs()<start-160)left++;
                for(int i=left;i<events.size();i++){
                    TouchEvent head=events.get(i);
                    if(head.getStartMs()>=e.getEndMs())break;
                    if(head.getNote().getType()!=1||head.getEndMs()-head.getStartMs()>160)continue;
                    // Include a blue tail that already touched the yellow up
                    // to two frames early. Never span a long gap to do so.
                    long hit=ContactPlanner.hit(route.head);
                    if(head.getEndMs()<hit-32||head.getStartMs()<hit-70)continue;
                    Track t=tracks.get(head);
                    if(!Float.isFinite(t.x[0])||!stationary(head,new Point(t.x[0],t.y[0]),t.start,head.getEndMs()))continue;
                    int last=t.x.length-1;
                    if(!coversDrag(chart,route.head,t,0,last,72))continue;
                    boolean complete=true;
                    if(route.sharedDrags!=null)for(Note n:route.sharedDrags)
                        if(!coversDrag(chart,n,t,0,last,72)){complete=false;break;}
                    if(complete){
                        t.continuous=true;
                        redundant.add(e);
                        break;
                    }
                }
            }
            if(!redundant.isEmpty()){
                for(TouchEvent e:redundant)tracks.remove(e);
                events.removeIf(e->!tracks.containsKey(e));
            }
        }finally{if(prior==null)TapMod.planning.remove();else TapMod.planning.set(prior);}
    }

    private void protectRestarts(Chart chart,GesturePlan raw,List<TouchEvent> events,AtomicBoolean cancel){
        ContactRecovery recovery=null;
        ContactPlanner.Occupancy slots=null;
        Boolean previous=TapMod.planning.get();
        TapMod.planning.set(true);
        try{
            for(int pos=0;pos<events.size();pos++){
                cancelled(cancel);
                TouchEvent event=events.get(pos);
                Track t=tracks.get(event);
                if(t.flick||t.broken[t.x.length-1]==0)continue;
                ContactPlanner.Route route=raw.routes.get(event);
                if(event.getNote().getType()==1&&!t.continuous&&route!=null&&route.uses==1){
                    boolean playable=false;
                    for(float v:t.x)if(Float.isFinite(v)){playable=true;break;}
                    if(playable||t.x.length<=ContactRecovery.TAP_MS)continue;
                    if(recovery==null)recovery=new ContactRecovery(chart,view,bounds,cancel);
                    if(slots==null){
                        slots=new ContactPlanner.Occupancy();
                        for(TouchEvent e:events)slots.reserve(e.getStartMs(),e.getEndMs());
                    }
                    for(int k=0;k<=18;k++){
                        int shift=(k%2==1?-1:1)*((k+1)/2)*8;
                        if((long)t.start+shift<0||(long)t.start+shift+ContactRecovery.TAP_MS>Integer.MAX_VALUE)continue;
                        int at=t.start+shift,to=at+ContactRecovery.TAP_MS;
                        if(shift>52||!slots.room(at,to,ContactPlanner.LIMIT))continue;
                        Point[] p=recovery.recoverTap(event.getNote(),at);
                        if(p==null)continue;
                        Track fresh=new Track();
                        fresh.start=at;fresh.critical=new int[]{at,to};
                        fresh.allocate(to-at+1);
                        for(int i=0;i<fresh.x.length;i++){
                            float f=i/(float)ContactRecovery.TAP_MS;
                            fresh.x[i]=p[0].getX()+(p[1].getX()-p[0].getX())*f;
                            fresh.y[i]=p[0].getY()+(p[1].getY()-p[0].getY())*f;
                        }
                        Arrays.fill(fresh.connected,1,fresh.x.length,(byte)1);
                        for(int i=0;i<fresh.x.length;i++)fresh.prepareAccessibility(i,horizontal,vertical);
                        fresh.index();
                        TouchEvent replacement=new TouchEvent(event.getNote(),at,to);
                        tracks.remove(event);tracks.put(replacement,fresh);
                        events.set(pos,replacement);slots.reserve(at,to);
                        break;
                    }
                    continue;
                }
                if(event.getNote().getType()!=3)continue;
                for(int i=48;i<t.x.length;i++){
                    if(t.connected[i]!=0||!Float.isFinite(t.x[i]))continue;
                    int at=t.start+i;
                    boolean shared=false;
                    if(route!=null&&route.sharedDrags!=null)for(Note drag:route.sharedDrags){
                        if(Math.abs(ContactPlanner.hit(drag)-at)<=104){shared=true;break;}
                    }
                    if(shared)continue;
                    // A spent hold tail shorter than one input frame should not
                    // become another DOWN. Use the same rule on both backends.
                    if(t.x.length-i<=16){
                        int cut=i-1;
                        while(cut>=0&&!Float.isFinite(t.x[cut]))cut--;
                        if(cut>=24&&t.x.length-1-cut<=32&&t.broken[cut]==t.broken[cut-20]){
                            t.keepRun(0,cut);
                            TouchEvent replacement=new TouchEvent(event.getNote(),t.start,t.start+cut);
                            tracks.remove(event);tracks.put(replacement,t);
                            events.set(pos,replacement);
                            break;
                        }
                    }
                    if(i+ContactRecovery.REJOIN_MS>=t.x.length||t.broken[i]!=t.broken[i+ContactRecovery.REJOIN_MS])continue;
                    if(recovery==null)recovery=new ContactRecovery(chart,view,bounds,cancel);
                    if(recovery.protectRestart(event.getNote(),at,t.x,t.y,i)){
                        for(int k=i;k<i+ContactRecovery.REJOIN_MS;k++)t.prepareAccessibility(k,horizontal,vertical);
                    }
                }
            }
            if(slots!=null)events.sort((a,b)->{
                int d=Long.compare(a.getStartMs(),b.getStartMs());
                return d!=0?d:Integer.compare(a.getNote().getId(),b.getNote().getId());
            });
        }finally{if(previous==null)TapMod.planning.remove();else TapMod.planning.set(previous);}
    }

    // A broken tap tail is another physical DOWN. In a dense passage the
    // second press can take the next TAP/HOLD before its own finger arrives.
    // Select one already-certified span. Never join points across a hazard.
    private void protectShortHeads(Chart chart,GesturePlan raw,List<TouchEvent> events,AtomicBoolean cancel){
        boolean changed=false;
        Boolean prior=TapMod.planning.get();
        TapMod.planning.set(true);
        try{
            for(int i=0;i<events.size();i++){
                cancelled(cancel);
                TouchEvent e=events.get(i);
                int type=e.getNote().getType();
                if(type!=1&&type!=3)continue;
                Track track=tracks.get(e);
                int end=track.x.length-1;
                if(track.flick||end>=160||track.broken[end]==0)continue;
                ContactPlanner.Route route=raw.routes.get(e);
                if(route==null)continue;
                int best=-1,until=-1;
                for(int lo=0;lo<end&&lo<=20;){
                    if(!Float.isFinite(track.x[lo])){lo++;continue;}
                    int hi=lo;
                    while(hi<end&&track.connected[hi+1]!=0)hi++;
                    int duration=hi-lo;
                    boolean enough=duration>=16&&(type==1||duration>=20&&end-hi<=40);
                    if(enough&&route.uses>1&&(lo!=0||track.start+hi<route.free)){
                        enough=coversSharedDrags(chart,route,track,lo,hi);
                    }
                    if(enough&&(best<0||duration>until-best)&&
                            withinHead(chart,e.getNote(),track,lo)){
                        best=lo;until=hi;
                        if(lo==0)break;
                    }
                    lo=hi+1;
                }
                if(best<0)continue;
                track.keepRun(best,until);
                TouchEvent replacement=new TouchEvent(e.getNote(),track.start,track.start+track.x.length-1);
                tracks.remove(e);
                tracks.put(replacement,track);
                events.set(i,replacement);
                changed|=best!=0;
            }
        }finally{if(prior==null)TapMod.planning.remove();else TapMod.planning.set(prior);}
        if(changed)events.sort((a,b)->{
            int d=Long.compare(a.getStartMs(),b.getStartMs());
            return d!=0?d:Integer.compare(a.getNote().getId(),b.getNote().getId());
        });
    }

    // A forced UP can divide the nominal yellow dwell. One run can
    // replace it only if every shared yellow has an uninterrupted 60 Hz
    // frame in its strip for *every* permitted delay, drift and pixel rounding.
    // Keep the original route for any other use, including a flick.
    private boolean coversSharedDrags(Chart chart,ContactPlanner.Route route,Track track,int down,int up){
        if(up-down<17||route.flick||route.sharedDrags==null||route.sharedDrags.size()!=route.uses-1)return false;
        for(Note drag:route.sharedDrags)if(!coversDrag(chart,drag,track,down,up))return false;
        return true;
    }
    private boolean coversDrag(Chart chart,Note drag,Track track,int down,int up){
        return coversDrag(chart,drag,track,down,up,60);
    }
    private boolean coversDrag(Chart chart,Note drag,Track track,int down,int up,int window){
        double inset=view.getHeight()*ContactVariation.MAX_DRIFT_PERMILLE/1000.+2;
        double limit=ContactPlanner.radius(view)-inset;
        if(!(limit>0))return false;
        long hit=ContactPlanner.hit(drag);
        int run=0;
        for(int j=down;j<up&&run<17;j++){
            long t=(long)track.start+j;
            if(t<hit-window||t+ContactVariation.MAX_DELAY_MS>hit+window){run=0;continue;}
            boolean valid=true;
            for(int delay=0;delay<=ContactVariation.MAX_DELAY_MS;delay++){
                double sec=(t+delay)/1000.;
                Point center=chart.position(drag,sec,view,false),normal=chart.judgeNormal(drag,sec,view);
                if(center==null||normal==null){valid=false;break;}
                double m=Math.hypot(normal.getX(),normal.getY());
                double error=Math.abs((track.x[j]-center.getX())*normal.getY()
                        -(track.y[j]-center.getY())*normal.getX());
                if(!(m>1e-7&&error<=limit*m)){valid=false;break;}
            }
            run=valid?run+1:0;
        }
        return run>=17;
    }

    private boolean withinHead(Chart chart,Note note,Track track,int index){
        double sec=(track.start+index)/1000.;
        Point center=chart.position(note,sec,view,false),normal=chart.judgeNormal(note,sec,view);
        if(center==null||normal==null)return false;
        double m=Math.hypot(normal.getX(),normal.getY());
        return m>1e-7&&Math.abs((track.x[index]-center.getX())*normal.getY()
                -(track.y[index]-center.getY())*normal.getX())<=(ContactPlanner.radius(view)+.01)*m;
    }

    /** Commit device-specific timing and vertical translation once, after routing. */
    GesturePlan finishDevice(Chart chart,List<TouchEvent> input,int[] metrics,AtomicBoolean cancel,GesturePlan raw){
        if(raw!=null)input=finishGeometry(chart,raw,cancel).events;
        ContactVariation variation=TapMod.contactVariation();
        long seed=ContactVariation.chartSeed(chart);
        NavigableSet<Long> starts=new TreeSet<>();
        for(TouchEvent event:input)starts.add(event.getStartMs());
        List<TouchEvent> output=new ArrayList<>(input.size());
        for(int i=0;i<input.size();){
            cancelled(cancel);
            int end=i+1;
            while(end<input.size()&&input.get(end).getStartMs()==input.get(i).getStartMs())end++;
            List<TouchEvent> group=input.subList(i,end);
            int delay=variation.delay(seed,group,starts);
            float[] offsets=new float[group.size()];
            // If one chord member cannot move safely in time, preserve the whole chord's onset.
            if(!planVariation(chart,variation,seed,group,delay,offsets,cancel)){
                delay=0;
                planVariation(chart,variation,seed,group,0,offsets,cancel);
            }
            for(int j=0;j<group.size();j++){
                TouchEvent before=group.get(j);
                Track track=tracks.remove(before);
                TouchEvent event=delay==0?before:new TouchEvent(before.getNote(),before.getStartMs()+delay,before.getEndMs()+delay);
                tracks.put(event,track);
                track.start+=delay;
                for(int k=0;k<track.critical.length;k++)track.critical[k]+=delay;
                float dy=offsets[j];
                if(dy!=0)for(int k=0;k<track.y.length;k++)track.y[k]=bounds.y(track.y[k]+dy);
                if(dy!=0){
                    for(int k=0;k<track.y.length;k++){
                        if(!Float.isFinite(track.x[k]))track.aospX[k]=track.aospY[k]=0;
                        track.prepareAccessibility(k,horizontal,vertical);
                    }
                }
                track.clearance=DispatchClearance.prepare(chart,view,track.start,track.x,track.y,
                        event.getNote().getType()==3&&track.x.length>160,cancel);
                if(track.flick||event.getNote().getType()==3)
                    track.restingEnds=prepareRestingEnds(track.x,track.y,track.broken,view.getHeight(),track.flick,cancel);
                output.add(event);
            }
            i=end;
        }
        return GesturePlan.fromPrepared(output,metrics,this);
    }

    // A moving mask can close a gap and force the old finger UP. For an isolated
    // hold, overlap a fresh finger in the next safe gap before releasing the old
    // one. The judge accepts any held finger in the lane. Both backends consume
    // these ordinary archived touches without planning during playback.
    private void addHoldHandoffs(Chart chart,List<TouchEvent> events,AtomicBoolean cancel){
        TreeSet<Long> heads=new TreeSet<>();
        for(Note note:chart.getNotes())if(note.getType()==1||note.getType()==3)heads.add(ContactPlanner.hit(note));
        ContactPlanner.Occupancy fingers=new ContactPlanner.Occupancy();
        for(TouchEvent event:events)fingers.reserve(event.getStartMs(),event.getEndMs());
        List<TouchEvent> handoffs=new ArrayList<>();
        int samples=sampleCount();
        Boolean planning=TapMod.planning.get();
        TapMod.planning.set(true);
        try{
            for(TouchEvent event:events){
                if(event.getNote().getType()!=3 || event.getEndMs()-event.getStartMs()<160)continue;
                Track track=tracks.get(event);
                if(track.flick||track.broken[track.broken.length-1]==0)continue;
                for(int i=48;i+48<track.x.length;i++){
                    if(track.connected[i]!=0||!Float.isFinite(track.x[i-1]))continue;
                    int next=i;
                    while(next<track.x.length&&!Float.isFinite(track.x[next]))next++;
                    if(next+48>=track.x.length)break;
                    cancelled(cancel);
                    int from=track.start+i-48,to=track.start+next+48;
                    // Longer gaps may have no playable interval at all. Reserve
                    // capacity for all ordinary heads and keep extra DOWNs clear
                    // of click/hold judgement windows, including random delay.
                    Long nearby=heads.ceiling((long)from-240);
                    if(next-i<=32 && (nearby==null||nearby>from+240)
                            && samples+to-from+1<=MAX_SAMPLES && events.size()+handoffs.size()<100000
                            && fingers.room(from,to,ContactPlanner.LIMIT)){
                        Point point=new Point(track.x[next],track.y[next]);
                        if(handoffClear(chart,event.getNote(),point,from,to,cancel)){
                            TouchEvent overlap=new TouchEvent(event.getNote(),from,to);
                            Track stable=new Track();
                            stable.start=from;stable.continuous=true;stable.critical=new int[]{from,to};
                            int count=to-from+1;
                            stable.allocate(count);
                            Arrays.fill(stable.x,point.getX());Arrays.fill(stable.y,point.getY());
                            Arrays.fill(stable.connected,1,count,(byte)1);
                            for(int j=0;j<count;j++)stable.prepareAccessibility(j,horizontal,vertical);
                            stable.index();
                            tracks.put(overlap,stable);handoffs.add(overlap);
                            fingers.reserve(from,to);samples+=count;
                            next+=48;
                        }
                    }
                    i=next;
                }
            }
        }finally{if(planning==null)TapMod.planning.remove();else TapMod.planning.set(planning);}
        if(!handoffs.isEmpty()){
            events.addAll(handoffs);
            events.sort((left, right) -> {
                int byTime = Long.compare(left.getStartMs(), right.getStartMs());
                return byTime != 0 ? byTime : Integer.compare(left.getNote().getId(), right.getNote().getId());
            });
        }
    }

    private boolean handoffClear(Chart chart,Note note,Point point,int from,int to,AtomicBoolean cancel){
        // Certify the overlap against the original moving judge line. A
        // candidate safe inside a mask opening can still miss a rotating lane.
        for(long t=from;t<=to;t++){
            cancelled(cancel);
            double seconds=t/1000.;
            Point center=chart.position(note,seconds,view,false),normal=chart.judgeNormal(note,seconds,view);
            if(center==null||normal==null)return false;
            double length=Math.hypot(normal.getX(),normal.getY());
            double lateral=Math.abs((point.getX()-center.getX())*normal.getY()-(point.getY()-center.getY())*normal.getX());
            if(length<=0||!(lateral<=length*ContactPlanner.radius(view)))return false;
        }
        try{TapMod.segment(chart,view,point,point,from,to);return true;}
        catch(TapMod.NoSafePoint blocked){return false;}
    }

    private boolean planVariation(Chart chart,ContactVariation variation,long seed,List<TouchEvent> group,
                                  int delay,float[] offsets,AtomicBoolean cancel){
        for(int i=0;i<group.size();i++){
            TouchEvent event=group.get(i);
            Track track=tracks.get(event);
            float dy=variation.drift(seed,event,track.y,view,bounds);
            if((delay!=0||dy!=0)&&TapMod.avoids(chart)&&!track.flick&&Float.isFinite(track.x[0])){
                double head=track.start/1000.0;
                // Keep the chosen gap center at its certified chart time. A chord
                // falls back together if one member needs its original timing.
                if(BlockAreaSet.largeCoverage(chart,view,head)){
                    if(delay!=0)return false;
                    dy=0;
                }else if(dy!=0&&BlockAreaSet.nearNoise(chart,view,
                        new Point(track.x[0],bounds.y(track.y[0]+dy)),(track.start+delay)/1000.0)){
                    dy=0;
                }
            }
            if(!ContactVariation.safe(chart,view,track.start,track.x,track.y,track.connected,delay,dy,cancel)){
                if(dy==0||!ContactVariation.safe(chart,view,track.start,track.x,track.y,track.connected,delay,0,cancel))return false;
                dy=0;
            }
            offsets[i]=dy;
        }
        return true;
    }

    private static final int SAMPLE_BYTES=15;
    private static final int SAMPLES_PER_BLOCK=1024;

    private static void readSamples(DataInputStream in,int count,Track output,PixelAxis horizontal,PixelAxis vertical,ByteBuffer block,boolean portable)throws IOException{
        boolean previousFinite=false;
        int linkedThrough=-1;
        for(int i=0;i<count;i++){
            if(i%SAMPLES_PER_BLOCK==0){
                if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException(tr("已取消触点缓存检查"));
                int size=Math.min(SAMPLES_PER_BLOCK,count-i)*SAMPLE_BYTES;
                in.readFully(block.array(),0,size);
                ((java.nio.Buffer)block).rewind();
            }
            float x=block.getFloat(),y=block.getFloat();
            int flags=block.get()&255,connection=flags&1,clearance=(flags&~REST_FLAG)>>>1;
            boolean rest=(flags&REST_FLAG)!=0;
            char aospX=block.getChar(),aospY=block.getChar(),alternate=block.getChar();
            boolean finite=Float.isFinite(x)&&Float.isFinite(y);
            if(Float.isFinite(x)!=Float.isFinite(y)||Float.isInfinite(x)||Float.isInfinite(y)||
                    finite&&(!horizontal.contains(x)||!vertical.contains(y))||
                    !DispatchClearance.valid(clearance)||clearance!=0&&(portable||!finite)
                    ||rest&&(portable||!finite||i+REST_LEAD_MS+4>=count)
                    ||connection==0&&i<=linkedThrough
                    ||connection==1&&(i==0||!finite||!previousFinite))
                throw new IOException(tr("预计算坐标损坏"));
            if(rest)linkedThrough=i+REST_LEAD_MS+4;

            if(finite){
                float px=horizontal.coordinate(aospX),py=vertical.coordinate(aospY);
                if(!horizontal.contains(px)||!vertical.contains(py))throw new IOException(tr("预计算坐标损坏"));
                if(alternate!=NO_ALTERNATE){
                    PixelAxis axis=(alternate&ALT_Y)==0?horizontal:vertical;
                    float base=(alternate&ALT_Y)==0?px:py;
                    float next=axis.coordinate(alternate&ALT_CODE);
                    if(!axis.contains(next)||(next!=base+1&&next!=base-1))throw new IOException(tr("预计算坐标损坏"));
                }
            }else if(aospX!=0||aospY!=0||alternate!=NO_ALTERNATE){
                throw new IOException(tr("预计算坐标损坏"));
            }

            if(output!=null){
                output.x[i]=x;
                output.y[i]=y;
                output.connected[i]=(byte)connection;
                if(rest){
                    if(output.restingEnds==null)output.restingEnds=new BitSet(count);
                    output.restingEnds.set(i);
                }
                if(clearance!=0){
                    if(output.clearance==null)output.clearance=new byte[count];
                    output.clearance[i]=(byte)clearance;
                }
                output.aospX[i]=aospX;
                output.aospY[i]=aospY;
                output.aospAlternate[i]=alternate;
            }
            previousFinite=finite;
        }
    }

    private static void writeBoundaries(ByteBuffer out,Track track){
        int first=out.position();
        ((java.nio.Buffer)out).position(first+(track.x.length+7)/8);
        for(int time:track.critical){
            int offset=time-track.start;
            int index=first+(offset>>>3);
            out.put(index,(byte)(out.get(index)|(1<<(offset&7))));
        }
    }

    private static void readBoundaries(DataInputStream in,int count,Track output)throws IOException{
        byte[] bits=new byte[(count+7)/8];
        in.readFully(bits);
        int finalBit=(count-1)&7;
        int tail=bits[bits.length-1]&255;
        if((bits[0]&1)==0||(tail&(1<<finalBit))==0||(tail>>(finalBit+1))!=0)
            throw new IOException(tr("预计算边界损坏"));
        if(output==null)return;

        int size=0;
        for(byte value:bits)size+=Integer.bitCount(value&255);
        output.critical=new int[size];
        int cursor=0;
        for(int i=0;i<bits.length;i++){
            for(int marks=bits[i]&255;marks!=0;marks&=marks-1){
                int offset=(i<<3)+Integer.numberOfTrailingZeros(marks);
                output.critical[cursor++]=output.start+offset;
            }
        }
    }

    /** The checksum follows the track body in the same stream. */
    private static final class TrackBody extends FilterInputStream {
        int remaining;
        TrackBody(InputStream in,int length){super(in);remaining=length;}
        @Override public int read()throws IOException{
            if(remaining==0)return -1;
            int value=super.read();
            if(value<0)throw new EOFException();
            remaining--;
            return value;
        }
        @Override public int read(byte[] bytes,int offset,int length)throws IOException{
            if(length==0)return 0;
            if(remaining==0)return -1;
            int n=super.read(bytes,offset,Math.min(length,remaining));
            if(n<0)throw new EOFException();
            remaining-=n;
            return n;
        }
    }

    /** Import verification uses the same decoder, without retaining sample arrays. */
    public static void inspectPrepared(InputStream source,long length,GestureProfile profile,Viewport view,TouchBounds bounds,String fingerprint)throws IOException{
        readPrepared(null,profile,view,bounds,source,length,fingerprint);
    }
    static GesturePlan readPrepared(Chart chart,GestureProfile profile,Viewport view,TouchBounds bounds,InputStream source,long length,String fingerprint)throws IOException{
        return readPrepared(chart,profile,view,bounds,source,length,fingerprint,null,null,null,false);
    }
    static GesturePlan inspectPortable(Chart chart,InputStream source,long length,GestureProfile profile,Viewport view,TouchBounds bounds,String fingerprint)throws IOException{
        return readPrepared(chart,profile,view,bounds,source,length,fingerprint,null,null,null,true);
    }
    /** The archive has already routed each touch. Convert its reference pixels once during the download. */
    static GesturePlan readCloud(Chart chart,GestureProfile profile,Viewport reference,TouchBounds referenceBounds,InputStream source,long length,String fingerprint,Viewport view,TouchBounds bounds,AtomicBoolean cancel)throws IOException{
        return readPrepared(chart,profile,reference,referenceBounds,source,length,fingerprint,view,bounds,cancel,true);
    }
    private static GesturePlan readPrepared(Chart chart,GestureProfile profile,Viewport view,TouchBounds bounds,InputStream source,long length,String fingerprint,Viewport destination,TouchBounds destinationBounds,AtomicBoolean cancel,boolean portable)throws IOException{
        if(length<64||length>MAX_BYTES)throw new IOException(tr("预计算文件大小无效"));
        BufferedInputStream buffered=new BufferedInputStream(source,16384);
        TrackBody body=new TrackBody(buffered,(int)length-32);
        MessageDigest hash;
        try{hash=MessageDigest.getInstance("SHA-256");}catch(java.security.NoSuchAlgorithmException error){throw new IOException(error);}
        DataInputStream in=new DataInputStream(new java.security.DigestInputStream(body,hash));

        if(in.readInt()!=MAGIC||in.readInt()!=VERSION||!in.readUTF().equals(fingerprint))throw new IOException(tr("谱面预计算版本或指纹不匹配"));
        String settings=in.readUTF();
        long salt=in.readLong();
        String deviceSettings=TapMod.preparationSignature();
        String expected=portable?PreparedChartStore.PORTABLE_SETTINGS:deviceSettings;
        if(!expected.equals(settings))throw new IOException(tr("触控设置已改变，需要重新预计算"));
        ByteArrayOutputStream geometry=new ByteArrayOutputStream();
        writeGeometry(new DataOutputStream(geometry),profile,view,bounds);
        byte[] actual=new byte[geometry.size()];
        in.readFully(actual);
        if(!Arrays.equals(geometry.toByteArray(),actual))throw new IOException(tr("预计算屏幕设置不匹配"));
        int[] metrics=new int[GesturePlan.METRIC_COUNT];
        for(int i=0;i<metrics.length;i++){
            metrics[i]=in.readInt();
            if(metrics[i]<0||metrics[i]>10000000)throw new IOException(tr("预计算统计损坏"));
        }
        if(portable && metrics[3]!=0)throw new IOException(tr("预计算统计损坏"));
        int count=in.readInt();
        if(count<0||count>100000||26L*count>body.remaining)throw new IOException(tr("预计算触点数量无效"));
        Map<Integer,Note> notes=new HashMap<>();
        if(chart!=null)for(Note note:chart.getNotes()){
            if(notes.put(note.getId(),note)!=null)throw new IOException(tr("谱面音符编号不唯一"));
        }
        PreparedTrajectory prepared=new PreparedTrajectory(profile,destination==null?view:destination,
                destination==null?bounds:destinationBounds,deviceSettings,salt);
        PixelAxis inputX=new PixelAxis(bounds.left,bounds.right),inputY=new PixelAxis(bounds.top,bounds.bottom);
        List<TouchEvent> events=new ArrayList<>();
        ByteBuffer block=ByteBuffer.allocate(SAMPLES_PER_BLOCK*SAMPLE_BYTES);
        long lastStart=Long.MIN_VALUE;
        int total=0,lastId=Integer.MIN_VALUE;
        boolean revalidate=destination!=null && (!view.equals(destination)
                ||TapMod.noiseLookBackMs()!=4||TapMod.noiseLookAheadMs()!=12);
        boolean project=destination!=null && (revalidate||!same(bounds,destinationBounds));
        int emptyTracks=0;
        for(int n=0;n<count;n++){
            int id=in.readInt();
            long start=in.readLong(),end=in.readLong();
            if(start<Integer.MIN_VALUE||end>Integer.MAX_VALUE||end<=start||start<lastStart||start==lastStart&&id<lastId)
                throw new IOException(tr("预计算时间顺序损坏"));
            lastStart=start;
            lastId=id;
            int continuous=in.readUnsignedByte(),flick=in.readUnsignedByte(),samples=in.readInt();
            if(continuous>1||flick>1||samples!=end-start+1||samples>MAX_SAMPLES-total)
                throw new IOException(tr("预计算采样数量无效"));
            if((long)SAMPLE_BYTES*samples+(samples+7)/8>body.remaining)throw new EOFException();
            total+=samples;
            Track track=null;
            if(chart!=null){
                Note note=notes.get(id);
                if(note==null)throw new IOException(tr("预计算音符已改变"));
                TouchEvent event=new TouchEvent(note,start,end);
                track=new Track();
                track.continuous=continuous==1;
                track.flick=flick==1;
                track.start=(int)start;
                track.allocate(samples);
                events.add(event);
                prepared.tracks.put(event,track);
            }
            readSamples(in,samples,track,inputX,inputY,block,portable);
            readBoundaries(in,samples,track);
            if(project&&!prepared.mapCloudTrack(track,chart,view,revalidate,cancel))emptyTracks++;
            if(track!=null)track.index();
        }
        if(body.remaining!=0)throw new IOException(tr("预计算文件含多余数据"));
        byte[] footer=new byte[32];
        new DataInputStream(buffered).readFully(footer);
        if(buffered.read()!=-1||!MessageDigest.isEqual(hash.digest(),footer))throw new IOException(tr("预计算文件校验失败"));
        if(chart==null)return null;
        if(count>0&&emptyTracks==count)throw new IOException(io.github.phiscript.root.UiDesign.words(
                "本机触控边界内没有可用的云端手势，请在 Swordalt 谱库按本机设置准备这张谱面。",
                "No cloud gesture fits your touch bounds. Prepare this chart locally in the Swordalt library."));
        TapMod.preparationSalt(chart,salt);
        if(destination!=null)return prepared.finishDevice(chart,events,metrics,cancel,null);
        return GesturePlan.fromPrepared(events,metrics,prepared);
    }
    private boolean mapCloudTrack(Track track,Chart chart,Viewport source,boolean revalidate,AtomicBoolean cancel)throws IOException{
        float scaleX=view.getWidth()/source.getWidth(),scaleY=view.getHeight()/source.getHeight();
        // The cloud planner already chose the side of each obstacle. When the
        // only change is uniform scaling, moving an otherwise clear sample by a
        // second soft margin can cut across a hole and manufacture a new DOWN.
        // Always recheck the hard footprint, rounded pixels and incoming leg.
        boolean newGeometry=(double)view.getWidth()*source.getHeight()!=(double)view.getHeight()*source.getWidth()
                ||TapMod.noiseLookBackMs()!=4||TapMod.noiseLookAheadMs()!=12;
        boolean hasNoise=TapMod.avoids(chart)&&BlockAreaSet.overlaps(chart,
                (long)track.start-1-TapMod.noiseLookBackMs(),
                (long)track.start+track.x.length-1+TapMod.noiseLookAheadMs());
        boolean previousClipped=false;
        boolean playable=false;
        Point previous=null;
        for(int i=0;i<track.x.length;i++){
            if((i&255)==0)cancelled(cancel);
            if(!Float.isFinite(track.x[i])){previous=null;previousClipped=false;continue;}
            float x=view.getLeft()+(track.x[i]-source.getLeft())*scaleX;
            float y=view.getTop()+(track.y[i]-source.getTop())*scaleY;
            track.x[i]=bounds.x(x);track.y[i]=bounds.y(y);
            boolean clipped=track.x[i]!=x||track.y[i]!=y;
            if(hasNoise){
                Point current=new Point(track.x[i],track.y[i]);
                long time=(long)track.start+i;
                // Clipping at a system inset changes the certified segment. Do not publish a
                // modified contact across a noise region, even if both endpoints remain clear.
                // Unchanged positions in the same viewport have already passed
                // the timing and path checks. Rebuild pixel codes for new bounds,
                // but only revisit geometry when a coordinate actually moved.
                if((revalidate||clipped||previousClipped)&&BlockAreaSet.overlaps(chart,time-1-TapMod.noiseLookBackMs(),time+TapMod.noiseLookAheadMs())){
                    Point authored=current;
                    boolean safe=TapMod.clearAt(chart,view,current,time/1000.0);
                    if(!safe || (clipped||newGeometry) && !track.flick && BlockAreaSet.nearNoise(chart,view,current,time/1000.0)){
                        current=nearbyCloudPoint(chart,current,time,safe);
                    }
                    if(current==null){
                        track.x[i]=track.y[i]=Float.NaN;
                        track.aospX[i]=track.aospY[i]=0;
                        track.aospAlternate[i]=NO_ALTERNATE;
                        track.connected[i]=0;
                        previous=null;previousClipped=false;
                        continue;
                    }
                    if(track.connected[i]!=0&&previous!=null){
                        try{TapMod.segment(chart,view,previous,current,time-1,time);}
                        catch(TapMod.NoSafePoint blocked){
                            Point linked=!clipped&&!newGeometry?connectedPixel(chart,previous,authored,time):null;
                            if(linked!=null)current=linked;
                            else if(safe && authored!=current){
                                try{
                                    TapMod.segment(chart,view,previous,authored,time-1,time);
                                    current=authored;
                                }catch(TapMod.NoSafePoint disconnected){track.connected[i]=0;}
                            }else track.connected[i]=0;
                        }
                    }
                    track.x[i]=current.getX();
                    track.y[i]=current.getY();
                }
                if(previous==null)track.connected[i]=0;
                previous=current;previousClipped=clipped||track.x[i]!=x||track.y[i]!=y;
            }
            track.prepareAccessibility(i,horizontal,vertical);
            playable=true;
        }
        return playable;
    }

    // A different display can round a valid sub-pixel contact towards an
    // obstacle. Try neighbouring device pixels before splitting the finger.
    // Each trial must pass both the float/pixel footprint and the entire leg.
    private Point connectedPixel(Chart chart,Point prior,Point authored,long time){
        float x=authored.getX(),y=authored.getY();
        for(int ring=0;ring<=3;ring++){
            for(int i=0;i<(ring==0?1:8);i++){
                double angle=i*Math.PI/4;
                Point candidate=new Point(bounds.x(Math.round(x+ring*Math.cos(angle))),
                        bounds.y(Math.round(y+ring*Math.sin(angle))));
                try{
                    TapMod.segment(chart,view,prior,candidate,time-1,time);
                    return candidate;
                }catch(TapMod.NoSafePoint crossing){/* Try the other side of this pixel. */}
            }
        }
        return null;
    }

    // Portable cloud archives contain routed contacts but no moving judge-line normals.
    // Keep repairs local to the authored contact and certify continuity separately.
    private Point nearbyCloudPoint(Chart chart,Point origin,long time,boolean originSafe){
        float step=Math.max(1f,view.getHeight()/216f);
        Point fallback=originSafe?origin:null;
        // The cloud timeline lacks the judge-line normal. Limit the correction to
        // 3.3% of the play height, independently of orientation and display size.
        for(int ring=1;ring<=7;ring++){
            for(int direction=0;direction<8;direction++){
                double angle=direction*Math.PI/4;
                Point trial=new Point(bounds.x(origin.getX()+(float)Math.cos(angle)*step*ring),
                        bounds.y(origin.getY()+(float)Math.sin(angle)*step*ring));
                if(!TapMod.clearAt(chart,view,trial,time/1000.0))continue;
                if(!BlockAreaSet.nearNoise(chart,view,trial,time/1000.0))return trial;
                if(fallback==null)fallback=trial;
            }
        }
        return fallback;
    }
    static byte[] encode(GesturePlan plan,PreparedTrajectory p,String fingerprint)throws IOException{
        return encode(plan,p,fingerprint,p.settings);
    }
    static byte[] encodePortable(GesturePlan plan,PreparedTrajectory p,String fingerprint)throws IOException{
        return encode(plan,p,fingerprint,PreparedChartStore.PORTABLE_SETTINGS);
    }
    private static byte[] encode(GesturePlan plan,PreparedTrajectory p,String fingerprint,String settings)throws IOException{
        if(fingerprint==null||fingerprint.isEmpty()||fingerprint.length()>512)throw new IOException(tr("谱面指纹无效"));
        ByteArrayOutputStream header=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(header);
        out.writeInt(MAGIC);out.writeInt(VERSION);out.writeUTF(fingerprint);out.writeUTF(settings);out.writeLong(p.salt);
        writeGeometry(out,p.profile,p.view,p.bounds);
        for(int metric:plan.metrics())out.writeInt(metric);
        out.writeInt(plan.events.size());
        long length=header.size()+32L;
        for(Track track:p.tracks.values()){
            int count=track.x.length;
            length+=26+(long)SAMPLE_BYTES*count+(count+7)/8;
        }
        if(length>MAX_BYTES)throw new IOException(tr("预计算文件超过容量"));
        // Use one exact-size buffer for the potentially large millisecond table.
        // ByteBuffer's default big-endian layout matches DataInputStream.
        ByteBuffer encoded=ByteBuffer.allocate((int)length);
        encoded.put(header.toByteArray());
        boolean device=!settings.equals(PreparedChartStore.PORTABLE_SETTINGS);
        for(TouchEvent e:plan.events){
            Track t=p.tracks.get(e);
            encoded.putInt(e.getNote().getId()).putLong(e.getStartMs()).putLong(e.getEndMs());
            encoded.put((byte)(t.continuous?1:0)).put((byte)(t.flick?1:0)).putInt(t.x.length);
            for(int i=0;i<t.x.length;i++){
                int flags=t.connected[i];
                if(device && t.clearance!=null)flags|=t.clearance[i]<<1;
                if(device && t.restingEnds!=null&&t.restingEnds.get(i))flags|=REST_FLAG;
                encoded.putFloat(t.x[i]).putFloat(t.y[i]).put((byte)flags);
                encoded.putChar(t.aospX[i]).putChar(t.aospY[i]).putChar(t.aospAlternate[i]);
            }
            writeBoundaries(encoded,t);
        }
        encoded.put(digest(encoded.array(),encoded.position()));
        return encoded.array();
    }
    private static byte[] digest(byte[] data,int length)throws IOException{
        try{MessageDigest sha=MessageDigest.getInstance("SHA-256");sha.update(data,0,length);return sha.digest();}
        catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
    private static void writeGeometry(DataOutputStream out,GestureProfile p,Viewport v,TouchBounds b)throws IOException{
        out.writeBoolean(p.connectDrags);out.writeBoolean(p.catchDrags);out.writeBoolean(p.connectFlicks);out.writeBoolean(p.combineShots);out.writeInt(p.gapMs);out.writeFloat(p.distance);
        for(float f:new float[]{v.getLeft(),v.getTop(),v.getWidth(),v.getHeight(),b.left,b.top,b.right,b.bottom})out.writeFloat(f);
    }
}
