package io.github.phiscript.input;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import io.github.phiscript.engine.*;
import java.util.*;

/** Reserve fresh heads first. DRAG checks an occupied judgement strip; FLICK needs movement. */
final class ContactPlanner {
    static final int LIMIT=6;
    private static final int RED_DOWN_MS=20,RED_TAIL_MS=18,RED_SETTLE_MS=34;
    // Start moving by half a 60 Hz frame before the beat. A partial first
    // movement plus the next sample should still belong to this flick.
    private static final int RED_ONSET_LEAD_MS=8;
    private static final int HOLD_FLICK_DOWN_MS=17;
    // Finish a displaced approach outside the flick window, including
    // installation-time delay and a sampling margin. Retain the shorter
    // approach if the long route has no safe head or runs out of fingers.
    private static final int RED_APPROACH_MS=80+ContactVariation.MAX_DELAY_MS+12;
    // The earliest flick starts at hit - 36 ms - half the 48 ms stroke.
    private static final int RED_LEAD_MS=36+48/2;
    // Reserve >=2 frames at Phira's 60 Hz flick sampler so a moving route settles to 0 before swiping.
    private static final float RED_QUIET_WIDTH_PER_MS=.00025f;
    private static final double RED_REVERSE_COS=-.88;
    // Reserve at least one 60 Hz frame for a fresh tap or an occupied drag strip.
    private static final int HEAD_SETTLE_MS=20,DRAG_DWELL_MS=20;
    private static final int DRAG_QUIET_MS=8,HEAD_PAST_MS=18,HEAD_EARLY_MS=220;
    private static final int CHORD_MS=16;
    // Try the short approaches first. System gesture insets can close the
    // final escape at either edge of a dense blue staircase. In that case
    // an earlier, separately reserved DOWN can start before its first Bad
    // window. The arrival and full yellow dwell are still at chart time.
    private static final int[] DRAG_LEADS={DRAG_DWELL_MS,40,32,12,0,64,80,100,128,160,196};
    static float radius(Viewport v){return Math.min(v.getWidth()*.098f,v.getHeight()*.20f);}
    static long hit(Note n){return Math.round(n.getTimeSeconds()*1000);}
    static final class Anchor {
        final Note note;
        final float dx,dy;
        final boolean pin,precise;
        Anchor(Note n,float dx,float dy,boolean pin){this(n,dx,dy,pin,false);}
        Anchor(Note n,float dx,float dy,boolean pin,boolean precise){this.note=n;this.dx=dx;this.dy=dy;this.pin=pin;this.precise=precise;}
        Anchor certified(){return new Anchor(note,dx,dy,pin,true);}
        Anchor(Note n){this(n,0,0,false);}
        Point at(Chart chart,long t,Viewport v,TouchBounds b){
            if(pin)return new Point(b.x(v.getLeft()+v.getWidth()*dx),b.y(v.getTop()+v.getHeight()*dy));
            double seconds=Math.max(0,t)/1000.0;
            Point p=chart.position(note,seconds,v,false);
            if(p==null)throw new IllegalArgumentException(tr("无法计算触点位置"));
            float x=p.getX(),y=p.getY();
            if(dx!=0 || dy!=0){
                Point d=chart.judgeNormal(note,seconds,v);
                double m=Math.hypot(d.getX(),d.getY());
                if(m>1e-7){
                    x+=(d.getY()*dx*radius(v)+d.getX()*dy*v.getHeight())/m;
                    y+=(-d.getX()*dx*radius(v)+d.getY()*dy*v.getHeight())/m;
                }
            }
            if(x<b.left || x>b.right || y<b.top || y>b.bottom){
                Point d=chart.judgeNormal(note,seconds,v);
                double[] span={Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY};
                if(BlockAreaSet.clip(x,d.getX(),b.left,b.right,span) && BlockAreaSet.clip(y,d.getY(),b.top,b.bottom,span)){
                    double nearest=Math.max(span[0],Math.min(0,span[1]));x+=nearest*d.getX();y+=nearest*d.getY();
                }
            }
            return new Point(b.x(x),b.y(y));
        }
    }
    static final class Route {
        final Note head;
        final long start;
        long end,free,pulse=Long.MIN_VALUE;
        // Chart time of the last yellow served by this finger, never a dispatch,
        // dwell or release time. A subsequent flick does not reset this clock.
        long lastDrag=Long.MIN_VALUE,lastFlick=Long.MIN_VALUE;
        // Used to verify that a shorter or stationary route still serves its yellows.
        List<Note> sharedDrags;
        void shareDrag(Note note){
            if(head.getType()==1||head.getType()==2||head.getType()==3){
                if(sharedDrags==null)sharedDrags=new ArrayList<>();
                sharedDrags.add(note);
            }
            uses++;
            lastDrag=hit(note);
        }
        int uses=1;
        boolean flick;
        // A red swipe takes only a few frames of a shared long note. Outside
        // that interval the HOLD still needs its usual clearance from the wall.
        private NavigableMap<Long,Long> swipes;
        void swipe(long beat,long start,long end){
            lastFlick=beat;
            if(head.getType()!=3)return;
            if(swipes==null)swipes=new TreeMap<>();
            swipes.put(start-RED_TAIL_MS,end+RED_TAIL_MS);
        }
        boolean holdBody(long time){
            if(head.getType()!=3 || time<start+HEAD_SETTLE_MS ||
                    time>Math.round(head.getEndSeconds()*1000))return false;
            Map.Entry<Long,Long> pulse=swipes==null?null:swipes.floorEntry(time);
            return pulse==null||time>pulse.getValue();
        }
        final NavigableMap<Long,Anchor> keys=new TreeMap<>();
        Route(Note n,Anchor a,long start,long end){
            head=n;this.start=start;this.end=end;
            if(n.getType()==2)lastDrag=hit(n);
            free=n.getType()==3?end:n.getType()==1?Math.min(end,start+HEAD_SETTLE_MS):start;
            keys.put(start,a);keys.put(free,a);
        }
        Anchor anchor(long t){Map.Entry<Long,Anchor> e=keys.floorEntry(t);return (e==null?keys.firstEntry():e).getValue();}
        Point at(Chart c,long t,Viewport v,TouchBounds b){
            Map.Entry<Long,Anchor> a=keys.floorEntry(t);
            if(a==null)a=keys.firstEntry();
            Map.Entry<Long,Anchor> next=keys.higherEntry(a.getKey());
            if(next==null)return a.getValue().at(c,t,v,b);
            return bridgePoint(a.getValue(),a.getKey(),next.getValue(),next.getKey(),t,c,v,b);
        }
        long boundary(long now,long end){Long k=keys.higherKey(now);return k==null?end:Math.min(k,end);}
        void retain(long t){
            // Freeze an already covered judgement before a later note can change the bridge leading into it.
            if(keys.lastKey()<=t){Anchor current=keys.lastEntry().getValue();keys.put(t,current);free=Math.max(free,t);}
        }
    }
    /** Future TAP/HOLD reservations constrain new contacts and extended bridges. */
    static final class Occupancy {
        final TreeMap<Long,Integer> counts=new TreeMap<>();
        int at(long t){Map.Entry<Long,Integer> e=counts.floorEntry(t);return e==null?0:e.getValue();}
        boolean room(long a,long b,int limit){
            if(a>=b)return true;
            if(at(a)>=limit)return false;
            for(int n:counts.subMap(a,false,b,false).values())if(n>=limit)return false;
            return true;
        }
        void reserve(long a,long b){
            if(a>=b)return;
            counts.put(b,at(b));counts.put(a,at(a));
            for(Map.Entry<Long,Integer> e:counts.subMap(a,true,b,false).entrySet())e.setValue(e.getValue()+1);
        }
    }
    final Chart chart;final Viewport view;final TouchBounds bounds;final GestureProfile profile;
    final List<Route> routes=new ArrayList<>(),live=new ArrayList<>();
    final Occupancy total=new Occupancy(),yellow=new Occupancy();
    final IdentityHashMap<Note,Route> heads=new IdentityHashMap<>();
    final NavigableMap<Long,List<Note>> headTimes=new TreeMap<>();
    final Map<Long,List<Note>> dragTimes=new HashMap<>();
    final List<Note> unresolvedDrags=new ArrayList<>();
    final Map<Long,Boolean> stableChords=new HashMap<>();
    int shared,missed;
    private static final ThreadLocal<long[]> LAST_STATS=new ThreadLocal<>();
    static long[] lastStats(){long[] stats=LAST_STATS.get();return stats==null?new long[6]:stats.clone();}
    private long strokeRequests,strokeComputations,strokeCandidates,bandRequests,bandEvaluations,noiseChecks;
    private long lastRedHit;
    private IdentityHashMap<Note,Map<Span,Anchor[]>> strokeMemo;
    private IdentityHashMap<Note,Map<Long,Band>> bands;
    private static final Anchor[] NO_STROKE=new Anchor[0];
    private static final class Span {
        final long from,to;Span(long from,long to){this.from=from;this.to=to;}
        public int hashCode(){return Long.hashCode(from)*31+Long.hashCode(to);}
        public boolean equals(Object o){return o instanceof Span&&((Span)o).from==from&&((Span)o).to==to;}
    }
    static final class Band {
        final Point center,direction;final double magnitude;
        // Project the touch rectangle onto the normal of this judgement strip.
        // If the entire strip has left the display, a swipe to a corner cannot
        // restore the hold. Keep its last reachable point until the line returns.
        boolean outside(TouchBounds bounds,double halfWidth){
            if(center==null||!(magnitude>1e-7))return true;
            double nx=direction.getY()/magnitude,ny=-direction.getX()/magnitude;
            double cx=(bounds.left+bounds.right)*.5,cy=(bounds.top+bounds.bottom)*.5;
            double radius=(bounds.right-bounds.left)*.5*Math.abs(nx)+(bounds.bottom-bounds.top)*.5*Math.abs(ny);
            return Math.abs((cx-center.getX())*nx+(cy-center.getY())*ny)>radius+halfWidth;
        }
        Band(Point center,Point direction){this.center=center;this.direction=direction;magnitude=direction==null?0:Math.hypot(direction.getX(),direction.getY());}
        double distance(Point p){
            if(center==null||magnitude<1e-7)return Double.POSITIVE_INFINITY;
            return Math.abs((p.getX()-center.getX())*direction.getY()-(p.getY()-center.getY())*direction.getX())/magnitude;
        }
    }
    ContactPlanner(Chart c,Viewport v,TouchBounds b,GestureProfile p){chart=c;view=v;bounds=b;profile=p;}
    static GesturePlan build(Chart c,Viewport v,TouchBounds b,GestureProfile p){
        Boolean prev=TapMod.planning.get();TapMod.planning.set(true);
        ContactPlanner planner=new ContactPlanner(c,v,b,p);try{return planner.schedule();}
        finally{LAST_STATS.set(new long[]{planner.strokeRequests,planner.strokeComputations,planner.strokeCandidates,planner.bandRequests,planner.bandEvaluations,planner.noiseChecks,planner.lastRedHit});if(prev==null)TapMod.planning.remove();else TapMod.planning.set(prev);}
    }
    private boolean noise(long a,long b){return TapMod.avoids(chart) && BlockAreaSet.overlaps(chart,a,b);}
    private static Point bridgePoint(Anchor from,long start,Anchor to,long end,long t,Chart chart,Viewport view,TouchBounds bounds){
        if(t>=end)return to.at(chart,t,view,bounds);
        Point p=from.at(chart,t,view,bounds);
        if(t<=start||from==to)return p;
        Point q=to.at(chart,t,view,bounds);
        float f=(t-start)/(float)(end-start);
        return new Point(p.getX()+(q.getX()-p.getX())*f,p.getY()+(q.getY()-p.getY())*f);
    }
    /** Only sever an inter-note gesture when its own path crosses active noise. */
    private boolean bridgeClear(Anchor from,long start,Anchor to,long end){
        if(!noise(start-TapMod.noiseLookBackMs(),end+TapMod.noiseLookAheadMs()))return true;
        Point p=from.at(chart,start,view,bounds);
        try{
            if(from.pin&&to.pin||start>=end){
                TapMod.segment(chart,view,p,to.at(chart,end,view,bounds),start,end);
                return true;
            }
            for(long t=start;t<end;){
                long next=Math.min(t+8,end);
                Point q=bridgePoint(from,start,to,end,next,chart,view,bounds);
                TapMod.segment(chart,view,p,q,t,next);
                p=q;t=next;
            }
            return true;
        }catch(TapMod.NoSafePoint blocked){return false;}
    }
    private boolean covered(Note n,long t,Point p){
        bandRequests++;Band band=null;Map<Long,Band> memo=null;if(bands!=null){memo=bands.get(n);if(memo==null){memo=new HashMap<>();bands.put(n,memo);}band=memo.get(t);}
        if(band==null){bandEvaluations++;
        double sec=Math.max(0,t)/1000.0;
        Point center=chart.position(n,sec,view,false),d=chart.judgeNormal(n,sec,view);
        band=new Band(center,d);if(memo!=null)memo.put(t,band);}
        Point center=band.center,d=band.direction;if(center==null||d==null)return false;
        return band.magnitude>1e-7 && Math.abs((p.getX()-center.getX())*d.getY()-(p.getY()-center.getY())*d.getX())<=radius(view)*band.magnitude;
    }
    private boolean room(Route r,long a,long b,boolean isYellow){
        return total.room(a,b,10) && (!(isYellow || r!=null && r.head.getType()==2) || yellow.room(a,b,LIMIT));
    }
    private Route create(Note n,Anchor anchor,long start,long end){
        Route r=new Route(n,anchor,start,end);routes.add(r);live.add(r);total.reserve(start,end);
        if(n.getType()==2)yellow.reserve(start,end);return r;
    }
    private void extend(Route r,long end){
        if(end<=r.end)return;
        total.reserve(r.end,end);if(r.head.getType()==2)yellow.reserve(r.end,end);r.end=end;
    }
    private Point actual(Route r,long t){
        Anchor a=r.anchor(t);
        return TapMod.withinBounds(chart,a.note,t/1000.0,view,r.at(chart,t,view,bounds),bounds,null,0,a.note.getType()==3,!a.precise&&a.note.getType()!=4);
    }
    private boolean mobileFlick(Route r,long beat,long start,long end){
        if(r.head.getType()==3||start<Math.max(r.free,r.pulse))return false;
        // Red and yellow clocks are independent. A yellow caught between
        // two reds cannot turn a long pause into a short red-to-red link.
        boolean afterRed=r.lastFlick!=Long.MIN_VALUE;
        boolean afterYellow=r.lastDrag!=Long.MIN_VALUE;
        long previous=afterRed?r.lastFlick:afterYellow?r.lastDrag:hit(r.head);
        if(afterRed||afterYellow){
            if(!profile.connectFlicks)return false;
        }else if(!profile.combineShots)return false;
        return beat>previous&&beat-previous<=profile.gapMs&&room(r,r.end,end,false);
    }
    private boolean mayFlick(long beat,long start,long end){
        for(Route r:live)if(mobileFlick(r,beat,start,end))return true;
        return false;
    }
    private List<TouchEvent> sourceEvents(){
        List<TouchEvent> events=new ArrayList<>();
        PriorityQueue<Long> releases=new PriorityQueue<>();
        for(TouchEvent e:TouchEvent.Companion.forChart(chart)){
            Note n=e.getNote();
            if(n.getType()==1 || n.getType()==3){
                long start=hit(n);
                long end=n.getType()==1?start+48:Math.max(start+1,Math.round(n.getEndSeconds()*1000));
                while(!releases.isEmpty() && releases.peek()<=start)releases.remove();
                // Keep the original HOLD (including native position animation) and a separate
                // DOWN for every head. Use the stacked-hold fallback only under real pressure.
                if(releases.size()>=10)return ChordPlanner.forChart(chart,false,false);
                releases.add(end);
                e=new TouchEvent(n,start,end);
            }
            events.add(e);
        }
        return events;
    }
    private Band band(Note n,long ms){
        double seconds=Math.max(0,ms)/1000.;
        return new Band(chart.position(n,seconds,view,false),chart.judgeNormal(n,seconds,view));
    }
    private int chordRisk(Point point,Band[] own,List<Band[]> other){
        int score=0;
        double width=view.getWidth();
        for(Band[] peer:other){
            boolean overlaps=false,canSteal=false;
            for(int i=0;i<peer.length;i++){
                double distance=peer[i].distance(point);
                if(distance>width*.119+2)continue;
                overlaps=true;
                // All distances within the native .13175-unit core have equal
                // rank. A point near the edge may still prefer its own head
                // when the strips cannot be separated within the touch bounds.
                if(distance<=Math.max(width*.065875,own[i].distance(point))+width*.008)canSteal=true;
            }
            if(overlaps)score++;
            if(canSteal)score+=other.size()+1;
        }
        return score;
    }
    private boolean stableChord(List<Note> notes,long start){
        int count=notes.size();
        if(count>6)return false;
        Point[] original=new Point[count];
        try{
            for(int i=0;i<count;i++){
                Note n=notes.get(i);
                original[i]=TapMod.withinBounds(chart,n,start/1000.,view,new Anchor(n).at(chart,start,view,bounds),bounds);
            }
        }catch(TapMod.NoSafePoint blocked){return false;}
        double width=view.getWidth();
        for(long t=start;t<=start+16;t+=8){
            double[][] ranks=new double[count][count];
            for(int j=0;j<count;j++){
                Band band=band(notes.get(j),t);
                for(int i=0;i<count;i++){
                    double distance=band.distance(original[i]);
                    ranks[i][j]=distance>width*.116?Double.POSITIVE_INFINITY:Math.max(distance,width*.065875);
                }
            }
            int all=(1<<count)-1;
            if(!everyOrderMatches(ranks,all,all,width*.006,new HashSet<Integer>()))return false;
        }
        return true;
    }
    private boolean everyOrderMatches(double[][] ranks,int fingers,int notes,double tolerance,Set<Integer> verified){
        if(fingers==0)return true;
        int key=(fingers<<ranks.length)|notes;
        if(verified.contains(key))return true;
        for(int i=0;i<ranks.length;i++){
            if((fingers&(1<<i))==0)continue;
            double best=Double.POSITIVE_INFINITY;
            for(int j=0;j<ranks.length;j++)if((notes&(1<<j))!=0)best=Math.min(best,ranks[i][j]);
            if(!Double.isFinite(best))return false;
            for(int j=0;j<ranks.length;j++){
                if((notes&(1<<j))!=0 && ranks[i][j]<=best+tolerance &&
                    !everyOrderMatches(ranks,fingers^(1<<i),notes^(1<<j),tolerance,verified))return false;
            }
        }
        verified.add(key);
        return true;
    }
    // A displaced red DOWN must arrive early enough for the velocity
    // tracker to settle before the certified swipe. Never move its endpoints.
    private SpecialEntry flickDown(Anchor goal,long start,long up){
        long down=start-RED_DOWN_MS;
        Point point=goal.at(chart,down,view,bounds);
        SpecialEntry chosen=null;
        if(bridgeClear(goal,down,goal,start)){
            chosen=new SpecialEntry(goal,down,start,point);
            if(chosen.originalRisk==0)return chosen;
        }
        long latest=start-RED_SETTLE_MS;
        long early=Math.min(latest,hit(goal.note)-RED_APPROACH_MS);
        for(long arrival:new long[]{early,latest}){
            if(!bridgeClear(goal,arrival,goal,start))continue;
            for(int lead:new int[]{32,56,88,132}){
                long earlier=arrival-lead;
                if(earlier<0||!room(null,earlier,up,false))break;
                SpecialEntry entry=new SpecialEntry(goal,earlier,arrival,point);
                if(entry.find()==goal&&!bridgeClear(goal,earlier,goal,arrival))continue;
                if(chosen==null||entry.bestRisk<chosen.bestRisk)chosen=entry;
                if(chosen.bestRisk==0)break;
            }
            if(chosen!=null&&chosen.bestRisk==0)break;
        }
        return chosen;
    }
    // A fresh yellow or red contact is also a click. Check moving strips over a
    // complete input frame plus *all* allowed installation-time delays. A
    // portable plan cannot consult judge-line geometry on the receiving device.
    private final class SpecialEntry {
        final Anchor goal;
        final long start,arrival,quietEnd;
        final boolean noiseActive;
        final Point origin;
        final List<Band[]> strips=new ArrayList<>();
        final double clickWidth=view.getWidth()*.119+2;
        final double drift=view.getHeight()*ContactVariation.MAX_DRIFT_PERMILLE/1000.;
        Anchor best;
        long originalRisk,bestRisk;
        double travel=Double.POSITIVE_INFINITY;

        SpecialEntry(Anchor goal,long start,long arrival,Point origin){
            this.goal=best=goal;
            this.start=start;
            this.arrival=arrival;
            this.origin=origin;
            quietEnd=Math.min(start+DRAG_QUIET_MS,arrival);
            noiseActive=noise(start-TapMod.noiseLookBackMs(),arrival+DRAG_DWELL_MS+TapMod.noiseLookAheadMs());
            int window=ContactVariation.MAX_DELAY_MS+16;
            for(List<Note> notes:headTimes.subMap(start-HEAD_PAST_MS,true,start+HEAD_EARLY_MS+ContactVariation.MAX_DELAY_MS,true).values()){
                for(Note n:notes){
                    Band[] strip=new Band[1+window/PreparedTrajectory.STEP_MS];
                    for(int i=0;i<strip.length;i++)strip[i]=band(n,start+i*PreparedTrajectory.STEP_MS);
                    strips.add(strip);
                }
            }
            originalRisk=bestRisk=risk(origin);
        }
        double margin(Band pose){
            return clickWidth+(pose.magnitude>1e-7?drift*Math.abs(pose.direction.getX())/pose.magnitude:0);
        }
        long risk(Point point){
            // Prioritize the actual DOWN, then the number of exposed heads,
            // then exposure duration. Each field fits the 100k chart limit.
            long score=0;
            for(Band[] strip:strips){
                if(strip[0].distance(point)<=clickWidth)score+=1L<<40;
                boolean exposed=false;
                for(Band pose:strip){
                    if(pose.distance(point)>margin(pose))continue;
                    if(!exposed){score+=1L<<20;exposed=true;}
                    score++;
                }
            }
            return score;
        }
        void tryPoint(double x,double y){
            TapMod.checkPlanningCancelled();
            Point p=new Point(bounds.x((float)x),bounds.y((float)y));
            double distance=Math.hypot(p.getX()-origin.getX(),p.getY()-origin.getY());
            // A stationary alternative in the same lane has no approach
            // motion. Only cap the distance of an actual swipe.
            if(!Double.isFinite(distance)||distance<.01||start!=arrival&&distance>view.getWidth()*.40
                    ||bestRisk==0&&distance>=travel)return;
            long cost=risk(p);
            if(cost>=originalRisk||cost>bestRisk||cost==bestRisk&&distance>=travel)return;
            if(noiseActive && (!TapMod.clearAt(chart,view,p,start/1000.)
                    || BlockAreaSet.nearNoise(chart,view,p,start/1000.)))return;
            Anchor fixed=pixel(goal.note,p).certified();
            if(start==arrival){
                // With no room for a lead-in, the adjusted point itself has
                // to cover the entire yellow dwell. Never move the blue head.
                for(long t=start;t<=start+DRAG_DWELL_MS;t++)
                    if(!covered(goal.note,t,p))return;
                if(!bridgeClear(fixed,start,fixed,start+DRAG_DWELL_MS))return;
            }else if(!bridgeClear(fixed,start,fixed,quietEnd)||!bridgeClear(fixed,quietEnd,goal,arrival))return;
            best=fixed;bestRisk=cost;travel=distance;
        }
        Anchor find(){
            if(originalRisk==0)return goal;
            // Project onto each side of a competing strip. The nearest legal
            // boundary is usually much closer than a full-lane swipe.
            // A legal opening can start beyond a neighbouring strip that
            // doesn't itself cover the origin. Include both of its boundaries.
            int tested=0;
            for(Band[] strip:strips){
                Band last=null;
                if(tested++>=64)break;
                for(Band pose:strip){
                    if(pose.center==null||!(pose.magnitude>1e-7))continue;
                    if(last!=null&&pose.center.equals(last.center)&&pose.direction.equals(last.direction))continue;
                    last=pose;
                    double dx=pose.direction.getY()/pose.magnitude,dy=-pose.direction.getX()/pose.magnitude;
                    double relative=(origin.getX()-pose.center.getX())*dx+(origin.getY()-pose.center.getY())*dy;
                    double safe=margin(pose)+3;
                    for(int side=-1;side<=1;side+=2){
                        double d=side*safe-relative;
                        tryPoint(origin.getX()+dx*d,origin.getY()+dy*d);
                    }
                }
            }
            if(bestRisk==0)return best;
            // Intersecting or clipped strips may require a diagonal approach.
            Point normal=chart.judgeNormal(goal.note,Math.max(0,start)/1000.,view);
            double m=Math.hypot(normal.getX(),normal.getY());
            if(!(m>1e-7))return best;
            double nx=normal.getX()/m,ny=normal.getY()/m;
            if(start==arrival){
                // In a dense mask the best opening may lie on the far side
                // of the screen. Search from the lane itself, not the escape
                // already selected for the nominal yellow position.
                Point center=band(goal.note,arrival).center;
                if(center!=null)for(int i=1;i<=12;i++){
                    double a=view.getHeight()*i/12.;
                    tryPoint(center.getX()+nx*a,center.getY()+ny*a);
                    tryPoint(center.getX()-nx*a,center.getY()-ny*a);
                }
                if(bestRisk==0)return best;
            }
            for(float along:new float[]{0,-.18f,.18f,-.36f,.36f,-.56f,.56f,-.8f,.8f,-1,1})
                for(float across:new float[]{0,-.85f,.85f,-1.4f,1.4f,-1.7f,1.7f,-2.5f,2.5f,-3.5f,3.5f}){
                    double a=along*view.getHeight(),b=across*radius(view);
                    tryPoint(origin.getX()+nx*a+ny*b,origin.getY()+ny*a-nx*b);
                }
            return best;
        }
    }
    private SpecialEntry dragDown(Anchor goal,long arrival,long until){
        SpecialEntry chosen=null;
        for(int lead:DRAG_LEADS){
            // Only reserve a longer approach if every shorter entry risks
            // an immediate click. A far future HOLD must not take this DOWN.
            if(lead>100&&chosen!=null&&chosen.bestRisk<(1L<<40))break;
            long start=arrival-lead;
            if((lead!=0&&start<0)||!room(null,start,until+1,true))continue;
            try{
                Point original=goal.at(chart,start,view,bounds);
                Point point=TapMod.withinBounds(chart,goal.note,start/1000.,view,original,bounds,null,0,false,!goal.precise);
                SpecialEntry option=new SpecialEntry(goal,start,arrival,point);
                Anchor down=option.find();
                if(down==goal&&!bridgeClear(goal,start,goal,arrival))continue;
                if(chosen==null||option.bestRisk<chosen.bestRisk)chosen=option;
                if(chosen.bestRisk==0)break;
            }catch(TapMod.NoSafePoint blocked){ /* Keep the original judgement and try another lead. */ }
        }
        return chosen;
    }
    private Anchor distinctHead(Note n,long start,Point nominal){
        List<Note> chord=headTimes.get(start);
        if(chord==null||chord.size()<2)return null;
        // Preserve a complete, order-independent native chord. Moving a HOLD
        // sideways for extra head clearance can steer its tail into moving noise.
        if(stableChords.computeIfAbsent(start,ignored->chord.stream().anyMatch(head->head.getType()==3)&&stableChord(chord,start)))return null;
        List<Band[]> other=new ArrayList<>();
        for(Note peer:chord)if(peer!=n){
            other.add(new Band[]{band(peer,start),band(peer,start+8),band(peer,start+16)});
        }
        Band[] own={band(n,start),band(n,start+8),band(n,start+16)};
        int initial=chordRisk(nominal,own,other);
        if(initial==0)return null;
        int bestCount=initial;double shortest=Double.POSITIVE_INFINITY;
        Anchor best=null;
        for(float normal:new float[]{0,.16f,-.16f,.34f,-.34f,.55f,-.55f,.8f,-.8f})
        for(float lateral:new float[]{0,.45f,-.45f,.84f,-.84f}){
            TapMod.checkPlanningCancelled();
            Anchor proposal=new Anchor(n,lateral,normal,false);
            Point p=proposal.at(chart,start,view,bounds);
            if(chordRisk(p,own,other)>=initial)continue;
            try{p=TapMod.withinBounds(chart,n,start/1000.,view,p,bounds);}
            catch(TapMod.NoSafePoint blocked){continue;}
            boolean accepts=true;
            for(Band strip:own)if(strip.distance(p)>radius(view)){accepts=false;break;}
            if(!accepts)continue;
            int count=chordRisk(p,own,other);
            double travel=Math.hypot(p.getX()-nominal.getX(),p.getY()-nominal.getY());
            if(count>=initial || count>bestCount || (count==bestCount && travel>=shortest))continue;
            // A HOLD retains its original moving judgement axis. The tap only
            // needs this unique, stationary DOWN and can release on the same spot.
            Anchor candidate=n.getType()==3?proposal:pixel(n,p);
            if(n.getType()==1){
                try{TapMod.segment(chart,view,p,p,start,start+48);}
                catch(TapMod.NoSafePoint movingNoise){continue;}
            }
            best=candidate.certified();bestCount=count;shortest=travel;
        }
        return best;
    }
    private Anchor catchChordDrag(Note tap,long start,Anchor head){
        List<Note> drags=dragTimes.get(start);
        if(tap.getType()!=1 || drags==null || headTimes.get(start).size()!=1)return head;
        Point original=head.at(chart,start,view,bounds);
        Band own=band(tap,start);
        Band endOfHead=band(tap,start+HEAD_SETTLE_MS);
        List<Band[]> strips=new ArrayList<>();
        for(Note drag:drags)strips.add(new Band[]{band(drag,start),band(drag,start+10),band(drag,start+20)});
        Anchor best=head;int bestCount=0;double bestHeadError=Double.POSITIVE_INFINITY,shortest=Double.POSITIVE_INFINITY;
        for(float normal:new float[]{0,.12f,-.12f,.24f,-.24f,.36f,-.36f,.52f,-.52f,.75f,-.75f,1,-1})
        for(float lateral:new float[]{0,.4f,-.4f,.72f,-.72f,.92f,-.92f,1.12f,-1.12f}){
            Point p;
            if(normal==0&&lateral==0)p=original;
            else {
                double nx=own.direction.getX()/own.magnitude,ny=own.direction.getY()/own.magnitude;
                p=new Point(bounds.x((float)(original.getX()+nx*normal*view.getHeight()+ny*lateral*radius(view))),
                    bounds.y((float)(original.getY()+ny*normal*view.getHeight()-nx*lateral*radius(view))));
            }
            // Keep the shared DOWN inside the native click strip even when the
            // centre of that strip is forbidden by a noise area.
            // A shared DOWN still has to win the click in the narrower Phigros
            // judgement preset. Preserve a central margin across the input frame.
            double error=Math.max(own.distance(p),endOfHead.distance(p));
            if(error>radius(view))continue;
            int count=0;
            for(Band[] strip:strips)if(strip[0].distance(p)<radius(view)*.88 && strip[1].distance(p)<radius(view)*.88 && strip[2].distance(p)<radius(view)*.88)count++;
            double travel=Math.hypot(p.getX()-original.getX(),p.getY()-original.getY());
            if(count==0 || count<bestCount || count==bestCount&&
                    (error>bestHeadError+.5 || Math.abs(error-bestHeadError)<=.5&&travel>=shortest))continue;
            try{TapMod.segment(chart,view,p,p,start,start+48);}
            catch(TapMod.NoSafePoint blocked){continue;}
            best=pixel(tap,p).certified();bestCount=count;bestHeadError=error;shortest=travel;
            if(error<.5&&travel==0&&count==strips.size())return best;
        }
        return best;
    }
    private Anchor headAnchor(TouchEvent e){
        Note n=e.getNote();
        Anchor follow=new Anchor(n);
        long start=e.getStartMs();
        try{
            Point down=TapMod.withinBounds(chart,n,start/1000.0,view,follow.at(chart,start,view,bounds),bounds);
            Anchor distinct=distinctHead(n,start,down);
            if(distinct!=null)return distinct;
            if(n.getType()!=1)return follow;
            TapMod.segment(chart,view,down,down,start,e.getEndMs());
            return catchChordDrag(n,start,pixel(n,down));
        }catch(TapMod.NoSafePoint movingNoise){return follow;}
    }
    // Track only the transverse part of a shake. Keep the current height
    // whenever possible, even if the visible line itself is far off screen.
    private Point retainLane(Note note,long ms,Point fixed,Point raw){
        Band lane=band(note,ms);
        if(lane.center==null||!(lane.magnitude>1e-7))return raw;
        double dx=lane.direction.getY()/lane.magnitude,dy=-lane.direction.getX()/lane.magnitude;
        double lateral=(fixed.getX()-lane.center.getX())*dx+(fixed.getY()-lane.center.getY())*dy;
        if(Math.abs(lateral)<=radius(view)||lane.outside(bounds,view.getWidth()*.119))return fixed;
        double shift=Math.copySign(radius(view)*.66,lateral)-lateral;
        Point next=new Point(bounds.x((float)(fixed.getX()+dx*shift)),bounds.y((float)(fixed.getY()+dy*shift)));
        return lane.distance(next)<=radius(view)?next:raw;
    }

    // Sample the original line before scheduling shared contacts. A locked key is
    // also visible to the drag matcher and to the flick approach/return checks.
    private void stabilizeHold(Route route){
        long duration=route.end-route.start;
        if(duration<8)return;
        if(duration>PreparedTrajectory.MAX_SAMPLES)throw new IllegalArgumentException("HOLD exceeds trajectory capacity");
        Anchor follow=route.keys.lastEntry().getValue();
        long previousTime=route.start;
        Point prior=follow.at(chart,previousTime,view,bounds);
        Anchor locked=null;
        long lastFast=Long.MIN_VALUE;
        double lastDx=0,lastDy=0;
        long lastMotion=route.start;
        double scale=view.getHeight();
        boolean noisy=TapMod.avoids(chart);
        while(previousTime<route.end){
            TapMod.checkPlanningCancelled();
            long now=Math.min(route.end,previousTime+PreparedTrajectory.STEP_MS);
            Point raw=follow.at(chart,now,view,bounds);
            double dx=raw.getX()-prior.getX(),dy=raw.getY()-prior.getY();
            double speed=Math.hypot(dx,dy)/(scale*(now-previousTime));
            boolean reverse=now-lastMotion<=96 && speed>.0012 &&
                    dx*lastDx+dy*lastDy<-.70*Math.hypot(dx,dy)*Math.hypot(lastDx,lastDy);
            if(speed>.0012){lastDx=dx;lastDy=dy;lastMotion=now;}
            if(speed>.0026||reverse){
                lastFast=now;
                if(locked==null){
                    Point before=route.at(chart,previousTime,view,bounds);
                    // A shake lock is only a preference. It must not carry the
                    // precise flag reserved for a separately judged head or flick.
                    locked=pixel(route.head,before);
                    long boundary=Math.max(route.start,previousTime-1);
                    Anchor moving=route.anchor(boundary);
                    route.keys.tailMap(previousTime,true).clear();
                    if(boundary<previousTime)route.keys.put(boundary,moving);
                    route.keys.put(previousTime,locked);
                }
            }
            if(locked!=null){
                Point fixed=locked.at(chart,now,view,bounds);
                if(speed>.0011)lastFast=now;
                boolean guarded=noisy&&noise(previousTime-TapMod.noiseLookBackMs(),now+TapMod.noiseLookAheadMs());
                if(guarded||now-lastFast<96 && route.end-now>HEAD_SETTLE_MS){
                    try{
                        // A rotating lane may no longer contain the stationary
                        // point. Start the search from the lane in that case.
                        // Don't chase a rapidly departing line across the
                        // screen just before UP. Still certify the whole tail.
                        Point goal=route.end-now<=HEAD_SETTLE_MS?fixed:guarded
                                ?(covered(route.head,now,fixed)?fixed:raw):retainLane(route.head,now,fixed,raw);
                        Point safe=guarded?TapMod.withinBounds(chart,route.head,now/1000.,view,goal,bounds,
                                fixed,previousTime,true,true):goal;
                        if(Math.hypot(safe.getX()-fixed.getX(),safe.getY()-fixed.getY())>.01){
                            route.keys.put(previousTime,locked);
                            locked=pixel(route.head,safe);
                            route.keys.put(now,locked);
                            fixed=safe;
                        }
                    }catch(TapMod.NoSafePoint blocked){
                        // Never keep aiming at an obstructed lock. The sample
                        // pass can now follow the line, using its actual previous
                        // safe endpoint or an explicit release if disconnected.
                        route.keys.put(previousTime,locked);
                        route.keys.put(now,follow);
                        locked=null;
                    }
                }
                if(locked!=null && route.end-now>HEAD_SETTLE_MS && now-lastFast>=96 && !covered(route.head,now,fixed)
                        && (guarded||!band(route.head,now).outside(bounds,view.getWidth()*.119))){
                    long resume=Math.min(route.end,now+Math.max(32L,
                            Math.round(Math.hypot(raw.getX()-fixed.getX(),raw.getY()-fixed.getY())/(scale*.002))));
                    // A slow return to the raw line may stay outside the rotating
                    // strip for hundreds of milliseconds. Limit that return only
                    // when the proposed interpolation loses the held lane.
                    if(resume-now>32&&!noise(now-TapMod.noiseLookBackMs(),resume+TapMod.noiseLookAheadMs())){
                        for(long t=now+16;t<resume;t+=8){
                            Point p=bridgePoint(locked,now,follow,resume,t,chart,view,bounds);
                            if(!covered(route.head,t,p)){resume=now+24;break;}
                        }
                    }
                    if(resume>now && bridgeClear(locked,now,follow,resume)){
                        route.keys.put(now,locked);
                        route.keys.put(resume,follow);
                        locked=null;
                    }
                }
            }
            prior=raw;
            previousTime=now;
        }
        route.keys.put(route.end,locked==null?follow:locked);
    }

    private GesturePlan schedule(){
        List<TouchEvent> events=sourceEvents();
        events.sort((a,b)->{int t=Long.compare(hit(a.getNote()),hit(b.getNote()));return t!=0?t:Integer.compare(a.getNote().getId(),b.getNote().getId());});
        for(TouchEvent event:events){
            Note n=event.getNote();
            if(n.getType()==1 || n.getType()==3)headTimes.computeIfAbsent(hit(n),ignored->new ArrayList<>()).add(n);
            if(n.getType()==2)dragTimes.computeIfAbsent(hit(n),ignored->new ArrayList<>()).add(n);
        }
        for(TouchEvent e:events){
            Note n=e.getNote();if(n.getType()!=1 && n.getType()!=3)continue;
            Anchor head=headAnchor(e);
            Route r=new Route(n,head,e.getStartMs(),e.getEndMs());
            if(n.getType()==3 && head.precise && r.end-r.start>HEAD_SETTLE_MS+32){
                long settled=r.start+HEAD_SETTLE_MS,returnAt=settled+32;
                Anchor follow=new Anchor(n);
                if(bridgeClear(head,settled,follow,returnAt)){
                    r.keys.put(settled,head);
                    r.keys.put(returnAt,follow);
                    r.keys.put(r.end,follow);
                }
            }
            if(n.getType()==3)stabilizeHold(r);
            heads.put(n,r);routes.add(r);total.reserve(r.start,r.end);
        }
        for(int at=0;at<events.size();){
            TapMod.checkPlanningCancelled();
            long t=hit(events.get(at).getNote());int end=at+1;
            while(end<events.size()&&hit(events.get(end).getNote())==t)end++;
            live.removeIf(r->t-r.end>profile.gapMs+RED_LEAD_MS);
            for(int i=at;i<end;i++){Route r=heads.get(events.get(i).getNote());if(r!=null)live.add(r);}
            ArrayList<Note> drags=new ArrayList<>();
            for(int i=at;i<end;i++){
                Note n=events.get(i).getNote();
                if(n.getType()==4)red(n,t);
                if(n.getType()==2)drags.add(n);
            }
            // Coalesce adjacent drag-only frames without crossing a new head or flick.
            long frame=t;
            while(!drags.isEmpty() && end<events.size()){
                Note next=events.get(end).getNote();
                if(next.getType()!=2 || hit(next)-t>CHORD_MS)break;
                frame=hit(next);
                drags.add(next);
                end++;
            }
            if(!drags.isEmpty())drags(drags,frame);
            at=end;
        }
        // All successful assignments are final. An early rescue may use free
        // capacity or an unchanged hold, without moving a previously judged key.
        for(Note note:unresolvedDrags){
            if(!earlyDrag(note))conflict(note,"no safe drag contact in judgement window");
        }
        return GesturePlan.routed(routes,shared,missed);
    }
    private Anchor pixel(Note n,Point p) {
        return new Anchor(n,(p.getX()-view.getLeft())/view.getWidth(),(p.getY()-view.getTop())/view.getHeight(),true);
    }
    private Anchor[] stroke(Anchor base,Note red,long start,long end){
        strokeRequests++;TapMod.checkPlanningCancelled();Map<Span,Anchor[]> memo=null;Span span=null;
        if(strokeMemo!=null&&!base.pin&&base.dx==0&&base.dy==0){memo=strokeMemo.get(base.note);if(memo==null){memo=new HashMap<>();strokeMemo.put(base.note,memo);}span=new Span(start,end);Anchor[] old=memo.get(span);if(old!=null)return old==NO_STROKE?null:old;}
        strokeComputations++;Anchor[] result=computeStroke(base,red,start,end);if(memo!=null)memo.put(span,result==null?NO_STROKE:result);return result;
    }
    private Anchor[] computeStroke(Anchor base,Note red,long start,long end){
        return computeStrokeOrdered(base,red,start,end,0f,0f,false);
    }
    /** Distance from o along unit direction (dx, dy) before clipping bounds. */
    private double headroom(Point o,float dx,float dy){
        double h=Double.POSITIVE_INFINITY;
        if(dx>1e-4f)h=Math.min(h,(bounds.right-o.getX())/dx);
        else if(dx<-1e-4f)h=Math.min(h,(bounds.left-o.getX())/dx);
        if(dy>1e-4f)h=Math.min(h,(bounds.bottom-o.getY())/dy);
        else if(dy<-1e-4f)h=Math.min(h,(bounds.top-o.getY())/dy);
        return Math.max(0,h);
    }
    private Anchor[] computeStrokeOrdered(Anchor base,Note red,long start,long end,float prefX,float prefY,boolean orient){
        Point raw=base.at(chart,start,view,bounds),origin;
        try{origin=TapMod.withinBounds(chart,base.note,start/1000.0,view,raw,bounds,null,0,false,true);}
        catch(TapMod.NoSafePoint blocked){return null;}
        Point n=chart.judgeNormal(base.note,Math.max(0,start)/1000.0,view);
        float length=(float)Math.hypot(n.getX(),n.getY());
        if(length<.001f)return null;
        float nx=n.getX()/length,ny=n.getY()/length;
        float[][] directions={{nx,ny},{-nx,-ny},{ny,-nx},{-ny,nx}};
        if(orient){
            Arrays.sort(directions,(u,v)->Double.compare(v[0]*prefX+v[1]*prefY,u[0]*prefX+u[1]*prefY));
        }else if(headroom(origin,nx,ny)<view.getHeight()*.16 && headroom(origin,-nx,-ny)>headroom(origin,nx,ny)){
            directions=new float[][]{{-nx,-ny},{nx,ny},{ny,-nx},{-ny,nx}};
        }
        // Construct the swipe at the escaped position. Projecting two blocked endpoints
        // independently can collapse a red note to a zero-length stationary touch.
        for(float size:new float[]{.115f,.095f,.065f,.045f})for(float[] d:directions){
            float dx=d[0]*view.getHeight()*size,dy=d[1]*view.getHeight()*size;
            for(float center:new float[]{0,.5f,1}){
                TapMod.checkPlanningCancelled();strokeCandidates++;
                Point a=new Point(bounds.x(origin.getX()-dx*center),bounds.y(origin.getY()-dy*center));
                Point b=new Point(bounds.x(a.getX()+dx),bounds.y(a.getY()+dy));
                double distance=Math.hypot(b.getX()-a.getX(),b.getY()-a.getY());
                // Phira Pro uses a two-unit-wide world and tests speed on the second MOVE.
                // Leave room above its 1.14 units/s threshold after integer pixel rounding.
                if(distance<Math.hypot(dx,dy)*.88 || distance<view.getWidth()*.00065*(end-start)+1)continue;
                if(!clearStroke(base.note,red,a,b,start,end))continue;
                return new Anchor[]{pixel(base.note,a),pixel(base.note,b)};
            }
        }
        return null;
    }
    /** Recheck in temporal order even when reusing a swipe backwards:
     * a moving judge line or mask can invalidate just one direction. */
    private boolean clearStroke(Note base,Note red,Point a,Point b,long start,long end){
        boolean noiseActive=noise(start-TapMod.noiseLookBackMs(),end+TapMod.noiseLookAheadMs());
        Point[] samples=noiseActive?new Point[9]:null;
        for(int step=0;step<=8;step++){
            float f=step/8f;
            long t=start+Math.round((end-start)*f);
            Point sample=new Point(a.getX()+(b.getX()-a.getX())*f,a.getY()+(b.getY()-a.getY())*f);
            if(!covered(red,t,sample)||base!=red&&!covered(base,t,sample))return false;
            if(noiseActive)samples[step]=sample;
        }
        if(!noiseActive)return true;
        for(int step=0;step<=8;step++){
            noiseChecks++;
            long t=start+Math.round((end-start)*(step/8f));
            if(!TapMod.clearAt(chart,view,samples[step],t/1000.0))return false;
        }
        try{TapMod.segment(chart,view,a,b,start,end);return true;}
        catch(TapMod.NoSafePoint blocked){return false;}
    }
    private void red(Note n,long hit){
        lastRedHit=hit;
        strokeMemo=new IdentityHashMap<>();bands=new IdentityHashMap<>();try{redCandidates(n,hit);}finally{strokeMemo=null;bands=null;}
    }
    private static void placeStroke(Route route,Anchor[] stroke,long beat,long start,long end){
        Anchor from=stroke[0],to=stroke[1];
        long middle=start+(end-start)/2;
        float f=(middle-start)/(float)(end-start);
        route.keys.put(start,from);
        route.keys.put(middle,new Anchor(from.note,from.dx+(to.dx-from.dx)*f,from.dy+(to.dy-from.dy)*f,true));
        route.keys.put(end,to);
        route.swipe(beat,start,end);
        route.flick=true;
    }
    private boolean redQuietWindow(Route r,long preTime,Anchor preAnchor,long start,Point pStart){
        long winStart=Math.max(r.start,start-RED_SETTLE_MS);
        double quietPx=view.getWidth()*RED_QUIET_WIDTH_PER_MS;
        Point prevPt=pStart;long prevT=start;
        if(preTime>winStart){
            Point aPt=preAnchor.at(chart,preTime,view,bounds);
            if(Math.hypot(prevPt.getX()-aPt.getX(),prevPt.getY()-aPt.getY())>quietPx*Math.max(1,prevT-preTime))return false;
            prevPt=aPt;prevT=preTime;
            NavigableMap<Long,Anchor> sub=r.keys.subMap(winStart,false,preTime,false);
            for(Long kt:sub.descendingKeySet()){
                Point pt=r.keys.get(kt).at(chart,kt,view,bounds);
                if(Math.hypot(prevPt.getX()-pt.getX(),prevPt.getY()-pt.getY())>quietPx*Math.max(1,prevT-kt))return false;
                prevPt=pt;prevT=kt;
            }
            Point wPt=r.at(chart,winStart,view,bounds);
            return Math.hypot(prevPt.getX()-wPt.getX(),prevPt.getY()-wPt.getY())<=quietPx*Math.max(1,prevT-winStart);
        }
        float f=preTime==start?1f:(winStart-preTime)/(float)(start-preTime);
        Point linePt=preAnchor.at(chart,winStart,view,bounds);
        Point aPt=new Point(linePt.getX()+(pStart.getX()-linePt.getX())*f,linePt.getY()+(pStart.getY()-linePt.getY())*f);
        return Math.hypot(pStart.getX()-aPt.getX(),pStart.getY()-aPt.getY())<=quietPx*Math.max(1,start-winStart);
    }
    private double[] approachVector(long preTime,Anchor preAnchor,long start,Point pStart){
        long tLook=Math.max(preTime,start-RED_SETTLE_MS);
        if(tLook>=start)return new double[]{0,0};
        float f=preTime==start?1f:(tLook-preTime)/(float)(start-preTime);
        Point lp=preAnchor.at(chart,tLook,view,bounds);
        Point aPt=preTime==tLook?lp:new Point(lp.getX()+(pStart.getX()-lp.getX())*f,lp.getY()+(pStart.getY()-lp.getY())*f);
        return new double[]{pStart.getX()-aPt.getX(),pStart.getY()-aPt.getY()};
    }
    private boolean reverseEnough(double vx,double vy,Anchor[] stroke,long start,long end){
        double vLen=Math.hypot(vx,vy);
        if(vLen<1e-3)return true;
        Point a=stroke[0].at(chart,start,view,bounds),b=stroke[1].at(chart,end,view,bounds);
        double sx=b.getX()-a.getX(),sy=b.getY()-a.getY(),sLen=Math.hypot(sx,sy);
        if(sLen<1e-3)return false;
        return (vx*sx+vy*sy)/(vLen*sLen)<=RED_REVERSE_COS;
    }
    private boolean canSettleAt(Anchor preAnchor,long preTime,long earliestBridge,Anchor target,Point targetPt,long arrive,long start,Note holdNote){
        if(arrive<=earliestBridge)return false;
        Point from=preAnchor.at(chart,preTime,view,bounds);
        double dist=Math.hypot(targetPt.getX()-from.getX(),targetPt.getY()-from.getY());
        long moveGap=arrive-earliestBridge;
        if(holdNote==null?dist>dragReach(moveGap):
                moveGap<ChordPlanner.CHUNK_MS && dist>Math.max(1,moveGap*view.getHeight()*.006))return false;
        if(!bridgeClear(preAnchor,preTime,target,arrive))return false;
        if(!bridgeClear(target,arrive,target,start))return false;
        try{TapMod.segment(chart,view,targetPt,targetPt,arrive,start);}
        catch(TapMod.NoSafePoint blocked){return false;}
        if(holdNote!=null){
            for(int s=0;s<=4;s++){
                long t=arrive+Math.round((start-arrive)*(s/4f));
                if(!covered(holdNote,t,targetPt))return false;
            }
        }
        return true;
    }
    private boolean bridgeSpeedOk(Point from,Point to,long gap,boolean hold){
        double distance=Math.hypot(to.getX()-from.getX(),to.getY()-from.getY());
        if(hold)return gap>=ChordPlanner.CHUNK_MS||distance<=Math.max(1,gap*view.getHeight()*.006);
        // This limit is for the approach only. Never shorten the actual swipe.
        return gap==0?distance<.01:gap>0&&distance<=dragReach(gap);
    }
    private long tryStrokeContinuation(Route r,Anchor base,Anchor preAnchor,long preTime,long bridgeFromTime,Anchor settlePreAnchor,long settlePreTime,long earliestBridge,Anchor[] candStroke,long start,long end,Note holdNote){
        Point to=candStroke[0].at(chart,start,view,bounds);
        Point bridgePt=preAnchor.at(chart,bridgeFromTime,view,bounds);
        if(!bridgeSpeedOk(bridgePt,to,start-bridgeFromTime,holdNote!=null)
                || !bridgeClear(preAnchor,preTime,candStroke[0],start)
                || (holdNote!=null && !bridgeClear(candStroke[1],end,base,end+RED_TAIL_MS)))return Long.MIN_VALUE;
        if(redQuietWindow(r,preTime,preAnchor,start,to))return -1L;
        long arrive=start-RED_SETTLE_MS;
        if(canSettleAt(settlePreAnchor,settlePreTime,earliestBridge,candStroke[0],to,arrive,start,holdNote))return arrive;
        // A tiny reverse bridge may fall entirely between two input samples.
        // Until the previous swipe has settled, require reversal of the swipe
        // itself as well as any approach the sampler might actually observe.
        boolean recent=holdNote==null&&r.lastFlick!=Long.MIN_VALUE&&start-r.pulse<RED_SETTLE_MS;
        if(recent){
            Map.Entry<Long,Anchor> prev=r.keys.lowerEntry(r.pulse);
            if(prev==null)return Long.MIN_VALUE;
            Point p=prev.getValue().at(chart,prev.getKey(),view,bounds);
            Point q=r.at(chart,r.pulse,view,bounds);
            if(!reverseEnough(q.getX()-p.getX(),q.getY()-p.getY(),candStroke,start,end))return Long.MIN_VALUE;
        }
        double[] v=approachVector(preTime,preAnchor,start,to);
        if(!recent&&holdNote==null&&r.lastFlick!=Long.MIN_VALUE&&Math.hypot(v[0],v[1])<1e-3)
            return Long.MIN_VALUE;
        return reverseEnough(v[0],v[1],candStroke,start,end)?-1L:Long.MIN_VALUE;
    }
    /** Ensure a continuing route resets velocity before swiping or strongly reverses incoming motion. */
    private long resolveContinuation(Route r,Anchor base,Anchor preAnchor,long preTime,long bridgeFromTime,Anchor settlePreAnchor,long settlePreTime,long earliestBridge,Anchor[] stroke,long start,long end,Note holdNote,Note red,Anchor[][] chosenOut){
        if(holdNote==null&&r.lastFlick!=Long.MIN_VALUE){
            Point from=preAnchor.at(chart,bridgeFromTime,view,bounds);
            Point a=stroke[0].at(chart,start,view,bounds),b=stroke[1].at(chart,end,view,bounds);
            double da=Math.hypot(a.getX()-from.getX(),a.getY()-from.getY());
            double db=Math.hypot(b.getX()-from.getX(),b.getY()-from.getY());
            boolean backwards=db<da;
            Point nearest=backwards?b:a;
            // Offset variation can shift two otherwise identical strokes a few
            // pixels apart. Stay at the last endpoint, preserving the full new
            // stroke vector, if the translated swipe still fits the judge band.
            if(preAnchor.pin&&preAnchor.note.getType()==4
                    &&bridgeSpeedOk(from,nearest,start-bridgeFromTime,false)){
                Point far=backwards?a:b;
                float dx=far.getX()-nearest.getX(),dy=far.getY()-nearest.getY();
                // Within the same band, reverse from the existing endpoint
                // instead of inserting a sub-frame jog to the default origin.
                for(int direction=1;direction>=-1;direction-=2){
                    if(direction<0&&start-r.pulse>=RED_SETTLE_MS)break;
                    Point finish=new Point(from.getX()+direction*dx,from.getY()+direction*dy);
                    if(bounds.x(finish.getX())!=finish.getX()||bounds.y(finish.getY())!=finish.getY())continue;
                    Anchor[] linked={pixel(red,from),pixel(red,finish)};
                    Point dest=linked[1].at(chart,end,view,bounds);
                    if(!clearStroke(red,red,from,dest,start,end))continue;
                    long link=tryStrokeContinuation(r,base,preAnchor,preTime,bridgeFromTime,
                            settlePreAnchor,settlePreTime,earliestBridge,linked,start,end,null);
                    if(link!=Long.MIN_VALUE){chosenOut[0]=linked;return link;}
                }
            }
            if(backwards&&bridgeSpeedOk(from,b,start-bridgeFromTime,false)&&clearStroke(red,red,b,a,start,end)){
                Anchor[] back={stroke[1],stroke[0]};
                long link=tryStrokeContinuation(r,base,preAnchor,preTime,bridgeFromTime,settlePreAnchor,settlePreTime,earliestBridge,back,start,end,null);
                if(link!=Long.MIN_VALUE){chosenOut[0]=back;return link;}
            }
        }
        long direct=tryStrokeContinuation(r,base,preAnchor,preTime,bridgeFromTime,settlePreAnchor,settlePreTime,earliestBridge,stroke,start,end,holdNote);
        if(direct!=Long.MIN_VALUE){chosenOut[0]=stroke;return direct;}
        // Without a stationary dwell, align candidate directions opposite incoming motion so FlickTracker re-arms.
        double[] v=approachVector(preTime,preAnchor,start,stroke[0].at(chart,start,view,bounds));
        double vl=Math.hypot(v[0],v[1]);
        if(vl<1e-3)return Long.MIN_VALUE;
        Anchor[] rev=computeStrokeOrdered(base,red,start,end,(float)(-v[0]/vl),(float)(-v[1]/vl),true);
        if(rev==null)return Long.MIN_VALUE;
        long reversed=tryStrokeContinuation(r,base,preAnchor,preTime,bridgeFromTime,settlePreAnchor,settlePreTime,earliestBridge,rev,start,end,holdNote);
        if(reversed!=Long.MIN_VALUE)chosenOut[0]=rev;
        return reversed;
    }
    private List<Route> mobileFlickRoutes(long beat,long start,long up,final Point targetPt){
        List<Route> cands=new ArrayList<>();
        for(Route r:live)if(mobileFlick(r,beat,start,up))cands.add(r);
        cands.sort((a,b)->{
            long fa=Math.max(a.free,a.pulse),fb=Math.max(b.free,b.pulse);
            long ia=Math.max(0,start-a.end),ib=Math.max(0,start-b.end);
            int c=Long.compare(ia,ib);
            if(c!=0)return c;
            Point pa=a.at(chart,fa,view,bounds),pb=b.at(chart,fb,view,bounds);
            return Double.compare(Math.hypot(pa.getX()-targetPt.getX(),pa.getY()-targetPt.getY()),
                    Math.hypot(pb.getX()-targetPt.getX(),pb.getY()-targetPt.getY()));
        });
        return cands;
    }
    private boolean holdFlick(Note red,long time){
        for(Route route:live){
            if(route.head.getType()!=3 || time<route.start || time>Math.round(route.head.getEndSeconds()*1000))continue;
            Point contact=route.at(chart,time,view,bounds);
            if(!covered(red,time,contact)||!covered(route.head,time,contact))continue;
            // A simultaneous hold needs one full 60 Hz sample before motion.
            // Waiting 20 ms can put the first fast sample after the next two
            // frames. Preserve the head and verify the complete shared stroke.
            long firstMotion=route.start+(time==route.start?HOLD_FLICK_DOWN_MS:RED_DOWN_MS);
            for(int duration:new int[]{40,32,24}){
                long start=Math.min(Math.max(time-duration/2,firstMotion),route.end-duration);
                long end=start+duration;
                if(start<firstMotion || start<=route.pulse || Math.abs(start+duration/2-time)>44)continue;
                long approach=Math.max(route.start,Math.max(route.pulse,start-RED_TAIL_MS));
                long back=Math.min(route.end,end+RED_TAIL_MS);
                Anchor base=route.anchor(start);
                Anchor exit=route.anchor(back);
                Anchor[] proposed=stroke(base,red,start,end);
                if(proposed==null)continue;
                Anchor[][] chosen=new Anchor[1][];
                Anchor before=route.anchor(approach);
                long settle=resolveContinuation(route,base,before,approach,approach,before,approach,
                        approach,proposed,start,end,route.head,red,chosen);
                if(settle==Long.MIN_VALUE)continue;
                if(back>end && !bridgeClear(chosen[0][1],end,exit,back))continue;
                // A HOLD can end on the exact flick beat. A frame sampled
                // just after that beat must still see the swipe. Reserve the
                // extra contact only if the endpoint stays safe and in range.
                long release=Math.max(route.end,time+RED_TAIL_MS);
                if(release>route.end){
                    Anchor tail=chosen[0][1];
                    if(end!=route.end||!room(route,route.end,release,false)
                            ||!bridgeClear(tail,end,tail,release))continue;
                    Point last=tail.at(chart,end,view,bounds);
                    boolean inBand=true;
                    for(long at=end;at<release;at++)if(!covered(red,at,last)){inBand=false;break;}
                    if(!inBand)continue;
                }
                if(start==firstMotion && !route.keys.firstEntry().getValue().precise){
                    // Protect the original down. A tap head cannot migrate before it settles.
                    Point down=route.at(chart,route.start,view,bounds);
                    Point first=chosen[0][0].at(chart,start,view,bounds);
                    if(Math.hypot(first.getX()-down.getX(),first.getY()-down.getY())>radius(view)*.35)continue;
                }
                route.keys.subMap(approach,false,back,true).clear();
                route.keys.put(approach,before);
                placeStroke(route,chosen[0],time,start,end);
                if(back>end)route.keys.put(back,exit);
                if(release>route.end){
                    extend(route,release);
                    route.keys.put(release,chosen[0][1]);
                    back=release;
                }
                route.pulse=back;
                route.uses++;
                return true;
            }
        }
        return false;
    }

    private void redCandidates(Note n,long hit){
        if(holdFlick(n,hit))return;
        // Prefer a timely continuing finger. A late reuse must not beat a fresh
        // contact that can start and move during the actual judgement window.
        for(int[] delays:new int[][]{{6,0,12,-12,24,-24},{36,-36}})
        for(int[] durations:new int[][]{{40,48},{32,24}})
        for(int pass=0;pass<3;pass++)for(int delay:delays)for(int duration:durations){
            TapMod.checkPlanningCancelled();
            long start=hit+delay-duration/2,end=start+duration;
            // Prefer a timely link, then a new finger. Keep late links as a
            // fallback for a full screen or a blocked new DOWN.
            boolean fresh=pass==1;
            if(!fresh&&(pass==2)!=(start>hit-RED_ONSET_LEAD_MS))continue;
            long down=start-RED_DOWN_MS,up=end+RED_TAIL_MS;
            // If no route meets mobile's time/capacity/noise prerequisites,
            // every possible own-note stroke would be discarded immediately.
            // Skip that whole search, retaining the same later fresh attempts.
            if(!fresh&&!mayFlick(hit,start,up)||fresh&&!room(null,down,up,false))continue;
            Anchor base=new Anchor(n);Anchor[] stroke=stroke(base,n,start,end);
            if(stroke==null)continue;
            if(!fresh){
                Point defaultTo=stroke[0].at(chart,start,view,bounds);
                Anchor[][] out=new Anchor[1][];
                for(Route cand:mobileFlickRoutes(hit,start,up,defaultTo)){
                    long free=Math.max(cand.free,cand.pulse),preT=cand.keys.lastKey();
                    Anchor preA=cand.keys.lastEntry().getValue();
                    long settle=resolveContinuation(cand,base,preA,preT,free,preA,preT,free,stroke,start,end,null,n,out);
                    if(settle==Long.MIN_VALUE)continue;
                    extend(cand,up);cand.uses++;
                    if(settle>=0)cand.keys.put(settle,out[0][0]);
                    placeStroke(cand,out[0],hit,start,end);cand.free=end;cand.pulse=end;return;
                }
                continue;
            }
            SpecialEntry entry=flickDown(stroke[0],start,up);
            if(entry==null)continue;
            Route r=create(n,entry.best,entry.start,up);
            if(entry.best!=stroke[0]){
                r.keys.put(entry.quietEnd,entry.best);
                r.keys.put(entry.arrival,stroke[0]);
            }
            placeStroke(r,stroke,hit,start,end);r.free=end;r.pulse=end;return;
        }
        conflict(n,"no legal flick path or free contact");
    }
    private static final double IMPOSSIBLE=1e8;
    private static final class DragChoice {
        final Anchor arrival;
        final Route route;
        final long dwellEnd;
        final double cost;
        DragChoice(Anchor arrival,Route route,long dwellEnd,double cost){
            this.arrival=arrival;this.route=route;this.dwellEnd=dwellEnd;this.cost=cost;
        }
    }
    private double keyWidth(){
        // The native core is .13175 units wide in each direction in a 2-unit viewport.
        return Math.min(view.getWidth()*.13175,2*radius(view));
    }
    private DragChoice stationary(Note note,Route route,long time){
        long last=Math.min(time+DRAG_DWELL_MS,route.end-1);
        long first=last-DRAG_DWELL_MS;
        if(first<route.start || first<hit(note)-40 || last<time-16)return null;
        try{
            Point previous=null;
            double worst=0;
            for(long t=first;t<=last;t+=5){
                Point p=actual(route,t);
                double error=band(note,t).distance(p);
                if(error>radius(view))return null;
                if(previous!=null && noise(t-5-TapMod.noiseLookBackMs(),t+TapMod.noiseLookAheadMs()))
                    TapMod.segment(chart,view,previous,p,t-5,t);
                previous=p;
                worst=Math.max(worst,error);
            }
            return new DragChoice(null,route,last,(route.head.getType()==3?0:10)+worst/radius(view));
        }catch(TapMod.NoSafePoint blocked){return null;}
    }
    private Anchor dragArrival(Note note,long t){
        Anchor goal=new Anchor(note);
        try{
            Point p=TapMod.withinBounds(chart,note,t/1000.,view,goal.at(chart,t,view,bounds),bounds);
            if(!covered(note,t,p))return null;
            if(covered(note,t+10,p) && covered(note,t+20,p)){
                try{
                    TapMod.segment(chart,view,p,p,t,t+20);
                    return pixel(note,p).certified();
                }catch(TapMod.NoSafePoint moving){ /* Follow a moving safe strip. */ }
            }
            if(bridgeClear(goal,t,goal,t+DRAG_DWELL_MS))return goal;
        }catch(TapMod.NoSafePoint blocked){ /* Try a later judgement sample. */ }
        return null;
    }
    private boolean acceptsDrag(Route route,long noteTime){
        // A HOLD is already down independently. Never extend or reposition it for a drag.
        if(route.head.getType()==3)return profile.catchDrags&&noteTime<=Math.round(route.head.getEndSeconds()*1000);
        if(route.lastDrag!=Long.MIN_VALUE){
            long gap=noteTime-route.lastDrag;
            return profile.connectDrags && gap>=0 && gap<=profile.gapMs;
        }
        // A still-active tap or flick can cover a chord. Once released, do not
        // revive it from a distant beat to avoid a new DOWN.
        long previous=route.lastFlick!=Long.MIN_VALUE?route.lastFlick:hit(route.head);
        return noteTime<=route.end || profile.combineShots && noteTime-previous<=profile.gapMs;
    }
    private double dragReach(long available){
        return Math.min(Math.min(view.getHeight()*profile.distance,keyWidth()*1.45),
                view.getHeight()*.003*Math.max(1,available));
    }


    // A short yellow run may just miss the centre of its last lane. Only
    // when every new DOWN risks a blue, try a point inside that lane using
    // the same speed, distance, time and noise limits as a normal bridge.
    private DragChoice continueYellow(Anchor goal,List<Route> candidates,int active,long t,long until){
        if(!profile.connectDrags)return null;
        DragChoice best=null;
        Point to=goal.at(chart,t,view,bounds);
        for(int j=0;j<active;j++){
            Route route=candidates.get(j);
            if(route.head.getType()!=2||route.flick||!acceptsDrag(route,hit(goal.note)))continue;
            long free=Math.max(route.free,route.pulse);
            if(free>=t)continue;
            Point from=route.at(chart,free,view,bounds);
            double dx=to.getX()-from.getX(),dy=to.getY()-from.getY(),distance=Math.hypot(dx,dy);
            double reach=dragReach(t-free)-.5;
            if(reach<=0||distance<=reach||distance-reach>radius(view)*.9)continue;
            Point p=new Point((float)(from.getX()+dx*reach/distance),(float)(from.getY()+dy*reach/distance));
            boolean valid=true;
            for(long at=t;at<=until;at++){
                Band strip=band(goal.note,at);
                if(strip.distance(p)>radius(view)*.9 || TapMod.avoids(chart)
                        && BlockAreaSet.nearNoise(chart,view,p,at/1000.)){
                    valid=false;break;
                }
            }
            if(!valid)continue;
            Anchor target=pixel(goal.note,p).certified();
            if(!bridgeClear(target,t,target,until))continue;
            DragChoice extension=moving(target,route,t,until);
            if(extension!=null&&(best==null||extension.cost<best.cost))best=extension;
        }
        return best;
    }
    private DragChoice moving(Anchor arrival,Route route,long t,long until){
        if(arrival==null || route.head.getType()==3)return null;
        long free=Math.max(route.free,route.pulse);
        if(t<free || !room(route,route.end,until+1,true))return null;
        Point from=route.at(chart,free,view,bounds),to=arrival.at(chart,t,view,bounds);
        Anchor previous=route.keys.lastEntry().getValue();
        if(route.lastFlick!=Long.MIN_VALUE&&previous.pin&&previous.note.getType()==4){
            // A nearby yellow can sit on the outgoing swipe's endpoint.
            // Avoid a rapid return to the judge line just to reach its center.
            boolean covers=true;
            for(long at=t;at<=until;at++){
                if(!covered(arrival.note,at,from)){covers=false;break;}
            }
            if(covers&&bridgeClear(previous,route.keys.lastKey(),previous,until))
                return new DragChoice(pixel(arrival.note,from).certified(),route,until,19);
        }
        double distance=Math.hypot(to.getX()-from.getX(),to.getY()-from.getY());
        if(distance>dragReach(t-free))return null;
        if(!bridgeClear(route.keys.lastEntry().getValue(),route.keys.lastKey(),arrival,t))return null;
        double cost=20+distance/keyWidth()+Math.max(0,t-route.end)/160.;
        return new DragChoice(arrival,route,until,cost);
    }

    // Rectangular shortest augmenting paths. The extra per-note columns model
    // a fresh finger or a deferred hit, so an inflexible row can displace a
    // flexible row from its sole legal held contact.
    private static int[] assign(DragChoice[][] choices){
        int rows=choices.length,cols=choices[0].length;
        double[] u=new double[rows+1],v=new double[cols+1];
        int[] matched=new int[cols+1],via=new int[cols+1];
        for(int row=1;row<=rows;row++){
            TapMod.checkPlanningCancelled();
            matched[0]=row;
            double[] min=new double[cols+1];
            Arrays.fill(min,Double.POSITIVE_INFINITY);
            boolean[] used=new boolean[cols+1];
            int column=0;
            do{
                used[column]=true;
                int i=matched[column],next=0;
                double delta=Double.POSITIVE_INFINITY;
                for(int j=1;j<=cols;j++)if(!used[j]){
                    DragChoice option=choices[i-1][j-1];
                    double cost=(option==null?IMPOSSIBLE:option.cost)-u[i]-v[j];
                    if(cost<min[j]){min[j]=cost;via[j]=column;}
                    if(min[j]<delta){delta=min[j];next=j;}
                }
                for(int j=0;j<=cols;j++){
                    if(used[j]){u[matched[j]]+=delta;v[j]-=delta;}
                    else min[j]-=delta;
                }
                column=next;
            }while(matched[column]!=0);
            do{
                int prior=via[column];
                matched[column]=matched[prior];
                column=prior;
            }while(column!=0);
        }
        int[] assigned=new int[rows];
        for(int j=1;j<=cols;j++)if(matched[j]>0)assigned[matched[j]-1]=j-1;
        return assigned;
    }
    private void drags(List<Note> pending,long hit){
        for(int delay:new int[]{0,20,40,60}){
            long t=hit+delay,until=t+DRAG_DWELL_MS;
            // No more than ten simultaneous contacts. Avoid allocating a matrix
            // proportional to the square of a malformed chart's entire note count.
            List<Route> candidates=new ArrayList<>();
            // This is only a coarse filter. The batch may span 16 ms and be
            // retried later, so apply the exact cutoff to each original note.
            for(Route r:live)if(r.end>=hit-CHORD_MS-profile.gapMs)candidates.add(r);
            // Let the upcoming blue DOWN catch a same-lane yellow within
            // this input frame. Never move, extend or advance that blue.
            int active=candidates.size();
            if(delay==0&&profile.combineShots)
                for(List<Note> group:headTimes.subMap(hit,false,hit+CHORD_MS,true).values())
                    for(Note n:group)if(n.getType()==1)candidates.add(heads.get(n));
            int count=Math.min(32,pending.size()),existing=candidates.size();
            DragChoice[][] cost=new DragChoice[count][existing+count];
            for(int i=0;i<count;i++){
                Note note=pending.get(i);
                long noteTime=hit(note);
                Anchor goal=dragArrival(note,t);
                for(int j=0;j<existing;j++){
                    Route route=candidates.get(j);
                    if(!acceptsDrag(route,noteTime))continue;
                    if(j>=active){
                        if(route.start>noteTime && route.start-noteTime<=CHORD_MS)
                            cost[i][j]=stationary(note,route,route.start);
                        continue;
                    }
                    DragChoice choice=stationary(note,route,t);
                    cost[i][j]=choice!=null?choice:moving(goal,route,t,until);
                }
                if(goal!=null)cost[i][existing+i]=new DragChoice(goal,null,until,40);
            }
            int[] assignment=assign(cost);
            List<Note> next=new ArrayList<>();
            Map<Route,Note> taken=new LinkedHashMap<>();
            for(int i=0;i<count;i++){
                Note note=pending.get(i);
                DragChoice choice=cost[i][assignment[i]];
                if(choice!=null && choice.arrival==null){
                    choice.route.retain(choice.dwellEnd);
                    choice.route.shareDrag(note);
                    shared++;
                    taken.put(choice.route,note);
                }
            }
            for(int i=0;i<count;i++){
                Note note=pending.get(i);
                DragChoice choice=cost[i][assignment[i]];
                if(choice!=null && choice.arrival==null)continue;
                // Two close strips may share an already pressed hold if no
                // second stationary finger could serve this row.
                Route same=null;
                for(Map.Entry<Route,Note> pair:taken.entrySet()){
                    Route route=pair.getKey();
                    if(route.head.getType()!=3)continue;
                    Point a=band(pair.getValue(),t).center,b=band(note,t).center;
                    if(a!=null && b!=null && Math.hypot(a.getX()-b.getX(),a.getY()-b.getY())<keyWidth()
                            && stationary(note,route,t)!=null){same=route;break;}
                }
                if(same!=null){same.shareDrag(note);shared++;continue;}
                if(choice==null){next.add(note);continue;}
                Route route=choice.route;
                Anchor arrival=choice.arrival;
                if(route==null){
                    SpecialEntry entry=dragDown(arrival,t,until);
                    boolean exposed=count==1&&(entry==null||entry.bestRisk>0);
                    DragChoice extension=exposed?continueYellow(arrival,candidates,active,t,until):null;
                    if(extension!=null){
                        route=extension.route;
                        arrival=extension.arrival;
                    }else{
                        if(entry==null){next.add(note);continue;}
                        route=create(note,entry.best,entry.start,until+1);
                        if(entry.start==t)arrival=entry.best;
                        else if(entry.best!=arrival)route.keys.put(entry.quietEnd,entry.best);
                    }
                }
                if(route.head!=note){
                    if(!room(route,route.end,until+1,true)){next.add(note);continue;}
                    if(route.head.getType()!=2)yellow.reserve(route.end,until+1);
                    extend(route,until+1);
                    route.shareDrag(note);
                }
                route.keys.put(t,arrival);
                route.keys.put(until,arrival);
                route.lastDrag=hit(note);
                route.free=until;
            }
            next.addAll(pending.subList(count,pending.size()));
            pending=next;
            if(pending.isEmpty())return;
        }
        unresolvedDrags.addAll(pending);
    }

    private boolean earlyDrag(Note note){
        long hit=hit(note);
        int delay=TapMod.contactVariation().maxDelay;
        // The early half of the existing +/-40 ms dwell window can survive a
        // disappearing line even when all on-time and later positions lie offscreen.
        for(long end=hit-1-delay;end-DRAG_DWELL_MS>=hit-40;end--){
            TapMod.checkPlanningCancelled();
            long start=end-DRAG_DWELL_MS;
            if(start<0)break;
            if(profile.catchDrags)for(Route hold:routes){
                if(hold.head.getType()!=3 || hold.start>start || hold.end<=end+delay || hold.flick)continue;
                try{
                    Point previous=null;
                    boolean valid=true;
                    for(long t=start;t<=end+delay;t++){
                        Point point=actual(hold,t);
                        if(!covered(note,t,point) || !TapMod.clearAt(chart,view,point,t/1000.)){
                            valid=false;break;
                        }
                        if(previous!=null)TapMod.segment(chart,view,previous,point,t-1,t);
                        previous=point;
                    }
                    if(valid){shared++;return true;}
                }catch(TapMod.NoSafePoint blocked){ /* Check another contact. */ }
            }
            if(!room(null,start,end+1,true))continue;
            try{
                Point point=TapMod.withinBounds(chart,note,start/1000.,view,new Anchor(note).at(chart,start,view,bounds),bounds);
                boolean valid=true;
                for(long t=start;t<=end+delay;t++){
                    if(!covered(note,t,point) || !TapMod.clearAt(chart,view,point,t/1000.)){
                        valid=false;break;
                    }
                }
                if(!valid)continue;
                TapMod.segment(chart,view,point,point,start,end+delay);
                // A drag DOWN must not win a nearby tap or hold head.
                for(List<Note> heads:headTimes.subMap(start-18,true,start+delay+220,true).values()){
                    for(Note head:heads){
                        if(covered(head,start,point)||covered(head,start+delay,point)){valid=false;break;}
                    }
                    if(!valid)break;
                }
                if(!valid)continue;
                Anchor anchor=pixel(note,point).certified();
                Route route=create(note,anchor,start,end);
                route.free=end;
                return true;
            }catch(TapMod.NoSafePoint blocked){ /* Check an earlier full dwell. */ }
        }
        return false;
    }
    private void conflict(Note note,String reason){
        missed++;
        System.err.println("Gesture conflict note="+note.getId()+" timeMs="+hit(note)+" reason="+reason);
    }
}
