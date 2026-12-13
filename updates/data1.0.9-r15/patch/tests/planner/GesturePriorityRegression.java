package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.AppSettings;
import io.github.phiscript.engine.*;
import java.io.ByteArrayInputStream;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Compare protected HOLD and fresh DRAG samples after serialization, including AOSP rounding. */
public final class GesturePriorityRegression {
    private static final Viewport VIEW=new Viewport(0,0,1600,900);
    private static final TouchBounds BOUNDS=new TouchBounds(0,0,1599,899);
    private static final GestureProfile PROFILE=GestureProfile.read(null);
    private static final String KEY=PreparedChartStore.digest(new byte[]{9,6});

    private static Note note(int id,int kind,int ms,int tail,double x){
        return new Note(id,kind,ms/1000.,tail/1000.,x,1,0,true,0);
    }
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static JSONObject point(double x,double y)throws Exception{
        return new JSONObject().put("x",x).put("y",y);
    }
    private static void block(Chart chart,int l,int t,int r,int b,int lo,int hi)throws Exception{
        JSONObject area=new JSONObject().put("bottomLeftPercentage",point(l/1600.,1-b/900.))
                .put("topRightPercentage",point(r/1600.,1-t/900.))
                .put("enableTime",lo/1000.).put("disableTime",hi/1000.);
        BlockAreaSet.capture(new JSONObject().put("blockAreaList",new JSONArray().put(area)));
        BlockAreaSet.bind(chart);
    }
    private static void config(boolean enabled){
        AppSettings.edges=AppSettings.inward=true;
        AppSettings.values.clear();
        AppSettings.values.put("tapmod_enabled",Boolean.toString(enabled));
        AppSettings.values.put("tap_random_delay_ms","20");
        AppSettings.values.put("tap_screen_drift_permille","12");
        AppSettings.values.put("tap_noise_avoid","true");
        TapMod.init(new Context());
    }
    private static GesturePlan cached(Chart c)throws Exception{
        GesturePlan ready=GesturePlan.prepareForImport(c,PROFILE,VIEW,BOUNDS,null);
        byte[] bytes=ready.encodePrepared(KEY);
        GesturePlan.discardPrepared(c);
        return GesturePlan.decodePrepared(c,PROFILE,VIEW,BOUNDS,bytes,KEY);
    }
    private static GesturePlan cloud(Chart c)throws Exception{
        TapMod.begin(c);
        GesturePlan raw=ContactPlanner.build(c,VIEW,BOUNDS,PROFILE);
        PreparedTrajectory tracks=PreparedTrajectory.prepare(c,raw,PROFILE,VIEW,BOUNDS,null);
        byte[] data=PreparedTrajectory.encodePortable(tracks.finishGeometry(c,raw,null),tracks,KEY);
        Chart playback=PlaybackArchive.compile(c,VIEW,data.length).chart();
        return PreparedTrajectory.readCloud(playback,PROFILE,VIEW,BOUNDS,new ByteArrayInputStream(data),
                data.length,KEY,VIEW,BOUNDS,null);
    }
    private static TouchEvent head(GesturePlan g,int id){
        for(TouchEvent event:g.events)if(event.getNote().getId()==id)return event;
        throw new AssertionError("missing contact "+id);
    }
    private static void noisyHold()throws Exception{
        config(false);
        Note h=note(1,3,200,900,.5);
        Chart c=Chart.Companion.fromNative$app_debug(Collections.singletonList(h),0,
                (n,t,v)->new Point(800,t<.3?240:680),(n,t,v)->new Point(0,1));
        // The anchor clears the hard footprint by a few pixels but violates the safety margin.
        block(c,690,155,910,221,440,610);
        GesturePlan g=cached(c);
        TouchEvent hold=head(g,1);
        Point prev=null;
        for(int ms=200;ms<=900;ms++){
            Point p=g.preparedPoint(hold,ms,prev,ms-1);
            if(ms==365)check(Math.abs(p.getY()-240)<1,"lost lock outside the noise window");
            if(ms>=440&&ms<610){
                check(!BlockAreaSet.nearNoise(c,VIEW,p,ms/1000.),"vertical lock suppressed noise clearance at "+ms);
                check(TapMod.clearAt(c,VIEW,p,ms/1000.),"hold hit an obstacle");
            }
            if(prev!=null)TapMod.segment(c,VIEW,prev,p,ms-1,ms);
            prev=p;
        }
    }
    private static void yellow(boolean animated,boolean importedCloud,boolean varied)throws Exception{
        config(varied||importedCloud);
        Note drag=note(1,2,500,500,.50),tap=note(2,1,604,604,.50);
        Chart c=Chart.Companion.fromNative$app_debug(Arrays.asList(drag,tap),0,
                (n,t,v)->new Point(n==tap&&animated&&Math.abs(t-.5)>.0041?1220:800,450),
                (n,t,v)->new Point(0,1));
        GesturePlan g=importedCloud?cloud(c):cached(c);
        check(g.unavailableNotes==0 && g.events.size()==2,"lost tap or drag");
        TouchEvent down=head(g,1),blue=head(g,2);
        long start=down.getStartMs();
        check(blue.getStartMs()>=604&&blue.getStartMs()<=624,"shifted blue head");
        for(int dt=0;dt<=8;dt++){
            Point p=g.preparedPoint(down,start+dt,null,start);
            Point aosp=g.preparedAccessibilityEndpoint(down,start+dt,false,start,new GestureChannel.Live(null,-1,-1));
            for(Point q:new Point[]{p,aosp}){
                check(Math.abs(q.getX()-800)>VIEW.getWidth()*.119,"yellow entered tap strip at DOWN+"+dt);
                if(animated)check(Math.abs(q.getX()-1220)>VIEW.getWidth()*.119,"yellow entered moving tap strip");
            }
        }
        for(long ms=down.getEndMs()-21;ms<down.getEndMs();ms++)
            check(Math.abs(g.preparedPoint(down,ms,null,ms).getX()-800)<=ContactPlanner.radius(VIEW),"lost yellow dwell");
    }
    private static void closeBlue(int delay,boolean enabled,boolean across,boolean shared)throws Exception{
        config(false);
        Note drag=note(1,2,500,500,.50),tap=note(2,1,500+delay,500+delay,.5);
        Chart c=Chart.Companion.fromNative$app_debug(Arrays.asList(drag,tap),0,
                (n,t,v)->new Point(n==drag&&across?360:800,450),(n,t,v)->new Point(0,1));
        GestureProfile profile=new GestureProfile(true,70,.12f,true,true,enabled);
        GesturePlan plan=GesturePlan.prepareForImport(c,profile,VIEW,BOUNDS,null);
        check(plan.events.size()==(shared?1:2)&&plan.unavailableNotes==0,"wrong near-blue assignment at "+delay);
        TouchEvent blue=head(plan,2);
        check(blue.getStartMs()==500+delay,"advanced upcoming tap to catch a drag");
        for(long t=blue.getStartMs();t<=blue.getStartMs()+20;t++)
            check(plan.preparedPoint(blue,t,null,t).equals(new Point(800,450)),"changed blue dwell");
        if(!shared){
            TouchEvent own=head(plan,1);
            Point p=plan.preparedPoint(own,own.getStartMs(),null,own.getStartMs());
            check(Math.abs(p.getX()-800)>VIEW.getWidth()*.119,"fresh yellow risks stealing blue");
        }
    }
    private static void quiet()throws Exception{
        config(false);
        Note drag=note(1,2,500,500,.5),tap=note(2,1,750,750,.5);
        Chart c=Chart.Companion.fromNative$app_debug(Arrays.asList(drag,tap),0,(n,t,v)->new Point(800,450),(n,t,v)->new Point(0,1));
        GesturePlan plan=cached(c);
        TouchEvent e=head(plan,1);
        for(long i=e.getStartMs();i<=e.getEndMs();i++)
            check(plan.preparedPoint(e,i,null,i).equals(new Point(800,450)),"irrelevant blue moved a yellow");
    }
    private static void insetStaircase()throws Exception{
        config(true);
        Viewport v=PreparedChartStore.CLOUD_VIEW;
        TouchBounds b=PreparedChartStore.CLOUD_BOUNDS;
        List<Note> notes=new ArrayList<>();
        notes.add(note(1,2,1000,1000,2./7));
        notes.add(note(2,2,1037,1037,1./7));
        for(int i=0;i<6;i++)notes.add(note(i+3,1,1037+i*36,1037+i*36,(6-i)/7.));
        Chart c=Chart.Companion.fromNative$app_debug(notes,0,
                (n,t,view)->new Point((float)((n.getId()<3?3-n.getId():9-n.getId())*view.getWidth()/7.),900),
                (n,t,view)->new Point(0,1));
        TapMod.begin(c);
        GesturePlan routes=ContactPlanner.build(c,v,b,PROFILE);
        PreparedTrajectory tracks=PreparedTrajectory.prepare(c,routes,PROFILE,v,b,null);
        byte[] bytes=PreparedTrajectory.encodePortable(tracks.finishGeometry(c,routes,null),tracks,KEY);
        for(TouchBounds dest:new TouchBounds[]{b,new TouchBounds(20,24,1899,1047)}){
            GesturePlan g=PreparedTrajectory.readCloud(PlaybackArchive.compile(c,v,bytes.length).chart(),PROFILE,v,b,
                    new ByteArrayInputStream(bytes),bytes.length,KEY,v,dest,null);
            for(int id=1;id<=2;id++){
                TouchEvent e=head(g,id);
                long start=e.getStartMs();
                Point p=g.preparedPoint(e,start,null,start);
                check(p.getX()>=b.left&&p.getX()<=b.right,"outside planned edge");
                for(int i=2;i<notes.size();i++){
                    Note blue=notes.get(i);
                    long delta=ContactPlanner.hit(blue)-start;
                    if(delta<-18||delta>220)continue;
                    Point center=c.position(blue,start/1000.,v,false);
                    check(Math.abs(center.getX()-p.getX())>v.getWidth()*.119,"guarded staircase stole blue "+blue.getId());
                }
                for(long t=e.getEndMs()-20;t<e.getEndMs();t++){
                    double x=(3-id)*v.getWidth()/7.;
                    check(Math.abs(g.preparedPoint(e,t,null,t).getX()-x)<ContactPlanner.radius(v),"staircase lost drag");
                }
            }
        }
    }

    private static void sharedTail(boolean moves)throws Exception{
        config(false);
        Note tap=note(1,1,1000,1000,.5),yellow=note(2,2,1034,1034,.5),next=note(3,1,1136,1136,.5);
        // Author a shared contact, then force a break in the sampled track.
        Chart c=Chart.Companion.fromNative$app_debug(Arrays.asList(tap,yellow,next),0,
                (n,t,v)->new Point(n.getId()==2&&moves&&t<1.024?1200:800,450),(n,t,v)->new Point(0,1));
        TapMod.begin(c);
        GesturePlan raw=ContactPlanner.build(c,VIEW,BOUNDS,PROFILE);
        TouchEvent down=head(raw,1);
        ContactPlanner.Route route=raw.routes.get(down);
        check(route.uses==2,"missing shared drag in fixture");
        block(c,-10,-10,1610,910,1034,1037);
        TapMod.begin(c);
        PreparedTrajectory tracks=PreparedTrajectory.prepare(c,raw,PROFILE,VIEW,BOUNDS,null);
        GesturePlan g=tracks.finishGeometry(c,raw,null);
        TouchEvent out=head(g,1);
        check(out.getStartMs()==1000&&out.getEndMs()>=1017,"lost tap prefix");
        check((out.getEndMs()>=1038)==moves,"shared tail moves="+moves+" end="+out.getEndMs()+" free="+route.free);
    }

    private static void horizontalPan()throws Exception{
        config(false);
        Note hold=note(20,3,200,900,.5);
        Chart c=Chart.Companion.fromNative$app_debug(Collections.singletonList(hold),0,
                (n,t,v)->new Point((float)(920-Math.min(420,Math.max(0,(t-.3)*1100))),
                        ((int)(t*1000)/17)%2==0?95:805),(n,t,v)->new Point(0,1));
        GesturePlan g=cached(c);
        TouchEvent h=head(g,20);
        for(int ms=300;ms<=880;ms++){
            Point p=g.preparedPoint(h,ms,null,ms);
            check(Math.abs(p.getX()-c.position(hold,ms/1000.,VIEW,false).getX())<VIEW.getWidth()*.114,
                    "vertical shake froze a transverse lane shift at "+ms);
        }
    }
    private static void brokenTail(int kind)throws Exception{
        config(false);
        Note first=note(1,kind,1000,kind==1?1000:1068,.5),next=note(2,1,1136,1136,.5);
        Chart c=Chart.Companion.fromNative$app_debug(Arrays.asList(first,next),0,
                (n,t,v)->new Point(800,450),(n,t,v)->new Point(0,1));
        int edge=kind==1?1034:1042;
        block(c,-10,-10,1610,910,edge,edge+3);
        GesturePlan g=cached(c);
        TouchEvent a=head(g,1);
        check(a.getStartMs()==1000&&a.getEndMs()>=1016&&a.getEndMs()<edge,"short tail rearmed the tap");
        check(head(g,2).getStartMs()==1136,"moved the next tap");
        Point prev=null;
        for(long t=a.getStartMs();t<=a.getEndMs();t++){
            prev=g.preparedPoint(a,t,prev,t-1);
            check(TapMod.clearAt(c,VIEW,prev,t/1000.),"unsafe prefix");
        }
    }
    private static void rotatingEdge()throws Exception{
        config(false);
        Note hold=note(1,3,990,1040,.75);
        Chart c=Chart.Companion.fromNative$app_debug(Collections.singletonList(hold),0,
                (n,t,v)->new Point(1200,450),(n,t,v)->new Point(0,1));
        JSONObject blade=new JSONObject().put("bottomLeftPercentage",point(.12,.499))
                .put("topRightPercentage",point(.88,.501)).put("enableTime",0).put("disableTime",2)
                .put("rotateEvents",new JSONArray()
                        .put(new JSONObject().put("time",.98).put("rotation",-126).put("anchor",point(.5,.5)))
                        .put(new JSONObject().put("time",1.02).put("rotation",114).put("anchor",point(.5,.5))));
        Point fixed=new Point(1200,450);
        JSONArray areas=new JSONArray().put(blade);
        // A short sweep at 1001 ms was missed by the old two-ms sample grid.
        for(int pass=0;pass<2;pass++){
            if(pass==1)for(int i=0;i<2050;i++)areas.put(new JSONObject()
                    .put("bottomLeftPercentage",point(.02,.02)).put("topRightPercentage",point(.05,.05))
                    .put("enableTime",3+i*.01).put("disableTime",3.001+i*.01));
            BlockAreaSet.capture(new JSONObject().put("blockAreaList",areas));
            BlockAreaSet.bind(c);
            check(BlockAreaSet.touchesNoise(c,VIEW,fixed,1.001),"bad rotation fixture");
            check(!BlockAreaSet.touchesNoise(c,VIEW,fixed,1.000)
                    &&!BlockAreaSet.touchesNoise(c,VIEW,fixed,1.002),"sweep must fit between even ticks");
            try{
                TapMod.segment(c,VIEW,fixed,fixed,1000,1004);
                throw new AssertionError("rotating edge crossed a stationary hold at an odd tick");
            }catch(TapMod.NoSafePoint expected){}
        }
    }
    private static void restartFixture()throws Exception{
        config(false);
        Note h=note(7,3,200,960,.5),tap=note(8,1,580,580,.5);
        Chart c=Chart.Companion.fromNative$app_debug(Arrays.asList(h,tap),0,
                (n,t,v)->new Point(800,450),(n,t,v)->n.getType()==3?new Point(1,0):new Point(0,1));
        // A left excursion would miss the mask check. The straight restart
        // would claim the upcoming blue. Only the right opening serves both.
        block(c,0,0,690,900,400,700);
        float[] x=new float[25],y=new float[25];
        Arrays.fill(x,800);Arrays.fill(y,450);
        ContactRecovery planner=new ContactRecovery(c,VIEW,BOUNDS,null);
        check(planner.protectRestart(h,500,x,y,0),"no safe re-entry");
        check(x[0]-800>VIEW.getWidth()*.119+2&&x[8]==x[0]&&x[24]==800,
                "did not preserve click clearance and the rejoin point");
        for(int i=0;i<x.length;i++)check(y[i]==450&&TapMod.clearAt(c,VIEW,new Point(x[i],y[i]),.500+i/1000.),
                "re-entry lost its own strip or crossed the mask");
        Arrays.fill(x,800);
        block(c,0,0,1600,900,400,700);
        check(!planner.protectRestart(h,500,x,y,0),"impossible re-entry");
        for(float v:x)check(v==800,"failed search partly overwrote the original hold");
    }
    private static void recoverContacts()throws Exception{
        TapMod.planning.set(true);
        try{restartFixture();}finally{TapMod.planning.remove();}
        Note isolated=note(9,1,1000,1000,.4);
        Chart covered=Chart.Companion.fromNative$app_debug(Collections.singletonList(isolated),0,
                (n,t,v)->new Point(620,400),(n,t,v)->new Point(0,1));
        block(covered,0,0,1600,900,984,1100);
        for(GesturePlan g:new GesturePlan[]{cached(covered),cloud(covered)}){
            TouchEvent e=head(g,9);
            check(e.getStartMs()>=928&&e.getEndMs()+TapMod.noiseLookAheadMs()<984,"tap missed its only guarded opening");
            Point previous=null;
            for(long t=e.getStartMs();t<=e.getEndMs();t++){
                Point p=g.preparedPoint(e,t,previous,t-1);
                check(TapMod.clearAt(covered,VIEW,p,t/1000.),"retimed tap entered active noise");
                previous=p;
            }
        }
        check(new ContactPlanner.Band(new Point(3200,-900),new Point(1,0)).outside(BOUNDS,190),"unreachable strip");
        check(!new ContactPlanner.Band(new Point(3200,450),new Point(1,0)).outside(BOUNDS,190),"reachable strip with offscreen center");
    }
    public static void main(String[] args)throws Exception{
        if(args.length==0||args[0].equals("recover"))recoverContacts();
        if(args.length==0||args[0].equals("rotation"))rotatingEdge();
        if(args.length==0||args[0].equals("hold")){
            noisyHold();horizontalPan();brokenTail(1);brokenTail(3);
            sharedTail(false);sharedTail(true);
        }
        if(args.length==0||args[0].equals("yellow")){
            yellow(false,false,false);
            yellow(true,false,true);
            yellow(true,true,true);
            closeBlue(9,true,false,true);
            closeBlue(16,true,false,true);
            closeBlue(17,true,false,false);
            closeBlue(9,false,false,false);
            closeBlue(9,true,true,false);
            insetStaircase();
            quiet();
        }
        System.out.println("PASS guarded holds, fresh yellow touch separation, moving blue heads, device and cloud samples");
    }
}
