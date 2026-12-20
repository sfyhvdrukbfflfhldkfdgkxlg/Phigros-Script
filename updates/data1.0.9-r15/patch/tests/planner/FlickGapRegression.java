package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.AppSettings;
import io.github.phiscript.engine.*;
import io.github.phiscript.root.InputBackend;
import io.github.phiscript.root.RootClient;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import kotlin.Unit;

public final class FlickGapRegression {
    private static final Viewport VIEW = new Viewport(0,0,1920,1080);
    private static final TouchBounds BOUNDS = new TouchBounds(0,0,1919,1079);
    private static final GestureProfile DEFAULT = GestureProfile.read(null);
    private static final String HASH = PreparedChartStore.digest(new byte[]{10,4});

    private static Note note(int id,int type,int ms,int end,double x) {
        return new Note(id,type,ms/1000.,end/1000.,x,1,0,true,0);
    }
    private static Note red(int id,int ms) {return note(id,4,ms,ms,.5);}
    private static Chart chart(Note... notes) {
        return Chart.Companion.fromNative$app_debug(Arrays.asList(notes),0,
                (n,t,v)->new Point((float)(v.getWidth()*n.getPositionX()),540),
                (n,t,v)->new Point(0,1));
    }
    private static void check(boolean ok,String message) {
        if(!ok)throw new AssertionError(message);
    }
    private static GesturePlan plan(GestureProfile p,int count,Note... notes) {
        GesturePlan result=ContactPlanner.build(chart(notes),VIEW,BOUNDS,p);
        check(result.unavailableNotes==0,"missed flick");
        check(result.events.size()==count,"gap="+p.gapMs+" last="+ContactPlanner.hit(notes[notes.length-1])
                +" expected "+count+" contacts, got "+result.events.size());
        return result;
    }
    private static void assertSplit(GesturePlan result){
        check(result.events.size()==2&&result.unavailableNotes==0,"lost a physical DOWN on reload");
        TouchEvent first=result.events.get(0),last=result.events.get(1);
        check(first.getNote().getId()==1&&last.getNote().getId()==3,"wrong red heads");
        check(first.getEndMs()<last.getStartMs(),"long idle bridge");
    }
    private static void verifyReversal(){
        Chart c=chart(red(1,300),red(2,370),red(3,440));
        GesturePlan p=ContactPlanner.build(c,VIEW,BOUNDS,DEFAULT);
        check(p.events.size()==1&&p.unavailableNotes==0,"dense run split");
        ContactPlanner.Route route=p.routes.get(p.events.get(0));
        double prior=0;
        for(int time:new int[]{300,370,440}){
            double dy=route.at(c,time+26,VIEW,BOUNDS).getY()-route.at(c,time-14,VIEW,BOUNDS).getY();
            check(Math.abs(dy)>95,"lost swipe velocity");
            check(prior==0||prior*dy<0,"same direction without rearming");
            prior=dy;
        }
    }
    private static void subframeBridge(){
        // The previous swipe ends at y=664.2. Moving back six pixels
        // between 60 Hz samples must not count as a full direction reset.
        Chart c=Chart.Companion.fromNative$app_debug(Arrays.asList(red(1,300),red(2,348)),0,
                (n,t,v)->new Point(960,n.getId()==1?540:658),(n,t,v)->new Point(0,1));
        GesturePlan p=ContactPlanner.build(c,VIEW,BOUNDS,DEFAULT);
        check(p.unavailableNotes==0,"dense staggered red omitted");
        check(p.events.size()==1,"safe reversal should keep the same touch");
        ContactPlanner.Route route=p.routes.get(p.events.get(0));
        for(int fps:new int[]{60,90,120,144,240})for(int phase=0;phase<8;phase++){
            int changes=0,sign=0;
            Point prev=null;
            for(int frame=0;;frame++){
                long at=route.start+Math.round((frame+phase/8.)*1000/fps);
                if(at>=route.end)break;
                Point now=route.at(c,at,VIEW,BOUNDS);
                if(prev!=null){
                    double dy=now.getY()-prev.getY();
                    if(Math.abs(dy)>1.1*1000/fps&&sign*dy<=0){
                        changes++;
                        sign=dy>0?1:-1;
                    }
                }
                prev=now;
            }
            check(changes==2,"short bridge hid a swipe at "+fps+" Hz phase "+phase);
        }
    }
    private static void lateLink(){
        // The second origin is reachable by a late bridge, but waiting for
        // that bridge would push the first observed MOVE into the next beat.
        Chart c=Chart.Companion.fromNative$app_debug(Arrays.asList(red(1,300),red(2,348)),0,
                (n,t,v)->new Point(960,n.getId()==1?540:610),(n,t,v)->new Point(0,1));
        GesturePlan p=ContactPlanner.build(c,VIEW,BOUNDS,DEFAULT);
        check(p.unavailableNotes==0&&p.events.size()==2,"late continuation won over a timely new DOWN");
        TouchEvent second=p.events.get(1);
        check(second.getNote().getId()==2&&second.getStartMs()<=320,"new flick has no time to accelerate");
    }
    private static void blueGuard(){
        Note blue=note(2,1,430,430,.5);
        Chart c=chart(red(1,300),blue);
        GesturePlan plan=ContactPlanner.build(c,VIEW,BOUNDS,DEFAULT);
        check(plan.events.size()==2&&plan.unavailableNotes==0,"blue and red merged");
        TouchEvent red=plan.events.get(0),tap=plan.events.get(1);
        check(tap.getNote()==blue&&tap.getStartMs()==430,"blue moved");
        ContactPlanner.Route r=plan.routes.get(red);
        long down=red.getStartMs();
        Point p=r.at(c,down,VIEW,BOUNDS);
        check(down<430-220-ContactVariation.MAX_DELAY_MS||Math.abs(p.getX()-960)>VIEW.getWidth()*.119+2,
                "fresh red DOWN may steal blue");
        check(r.at(c,252,VIEW,BOUNDS).equals(r.at(c,286,VIEW,BOUNDS)),"missing pre-swipe settle");
        check(Math.abs(r.at(c,326,VIEW,BOUNDS).getY()-r.at(c,286,VIEW,BOUNDS).getY())>95,"guard collapsed swipe");
    }
    private static void earlyApproach(){
        // Keep a nearly simultaneous blue's actual DOWN, and finish moving
        // the displaced finger before it can count as a premature swipe.
        Note blue=note(2,1,310,310,.5);
        Chart c=chart(red(1,300),blue);
        GesturePlan plan=ContactPlanner.build(c,VIEW,BOUNDS,DEFAULT);
        check(plan.events.size()==2&&plan.unavailableNotes==0,"displaced red lost its blue");
        TouchEvent lead=plan.events.get(0);
        ContactPlanner.Route r=plan.routes.get(lead);
        check(lead.getNote().getType()==4&&plan.events.get(1).getStartMs()==310,"early lead moved blue");
        check(lead.getStartMs()<=200,"approach inside the flick window");
        Point settled=r.at(c,286,VIEW,BOUNDS);
        for(long t=300-80-ContactVariation.MAX_DELAY_MS;t<286;t++){
            Point p=r.at(c,t,VIEW,BOUNDS);
            check(Math.hypot(p.getX()-settled.getX(),p.getY()-settled.getY())<1,"approach may trigger early");
        }
        check(Math.abs(r.at(c,326,VIEW,BOUNDS).getY()-settled.getY())>95,"lost actual swipe");
    }
    private static void simultaneousHoldFlick(){
        Chart c=chart(note(1,3,300,940,.5),red(2,300));
        GesturePlan p=ContactPlanner.build(c,VIEW,BOUNDS,DEFAULT);
        check(p.events.size()==1&&p.unavailableNotes==0,"hold head needs one shared swipe");
        TouchEvent e=p.events.get(0);
        check(e.getNote().getType()==3&&e.getStartMs()==300&&e.getEndMs()>=940,"hold head changed");
        ContactPlanner.Route r=p.routes.get(e);
        Point down=r.at(c,300,VIEW,BOUNDS);
        for(long t=300;t<317;t++)check(down.equals(r.at(c,t,VIEW,BOUNDS)),"hold moved before a full sample");
        for(int fps:new int[]{60,90,120,144,240})for(int phase=0;phase<64;phase++){
            Point prev=down;
            long last=300;
            boolean moved=false;
            for(int i=0;;i++){
                long at=300+Math.round((i+phase/64.)*1000/fps);
                if(at==last)continue;
                if(at>340)break;
                Point next=r.at(c,at,VIEW,BOUNDS);
                double distance=Math.hypot(Math.round(next.getX())-Math.round(prev.getX()),
                        Math.round(next.getY())-Math.round(prev.getY()));
                if(distance>=Math.max(2,1.1*(at-last)))moved=true;
                prev=next;
                last=at;
            }
            check(moved,"late HOLD + FLICK at "+fps+" Hz phase "+phase);
        }
    }
    private static void roundTrip() throws Exception {
        Chart c=chart(red(1,300),red(2,370),red(3,505));
        GesturePlan g=GesturePlan.prepareForImport(c,DEFAULT,VIEW,BOUNDS,null);
        assertSplit(g);
        byte[] bytes=g.encodePrepared(HASH);
        GesturePlan.discardPrepared(c);
        assertSplit(GesturePlan.decodePrepared(c,DEFAULT,VIEW,BOUNDS,bytes,HASH));
        GesturePlan raw=ContactPlanner.build(c,VIEW,BOUNDS,DEFAULT);
        PreparedTrajectory trajectory=PreparedTrajectory.prepare(c,raw,DEFAULT,VIEW,BOUNDS,null);
        byte[] cloud=PreparedTrajectory.encodePortable(trajectory.finishGeometry(c,raw,null),trajectory,HASH);
        assertSplit(PreparedTrajectory.readCloud(c,DEFAULT,VIEW,BOUNDS,new java.io.ByteArrayInputStream(cloud),
                cloud.length,HASH,VIEW,BOUNDS,null));
    }
    private static void dispatch(boolean root) throws Exception {
        AppSettings.smart=AppSettings.catchDrags=AppSettings.flicks=AppSettings.combos=true;
        AppSettings.edges=AppSettings.inward=false;
        AppSettings.values.put("tapmod_enabled","false");
        TapMod.init(new Context());
        Viewport view=new Viewport(0,0,1000,600);
        TouchBounds bounds=new TouchBounds(0,0,999,599);
        Chart c=chart(red(1,300),red(2,370),red(3,505));
        GesturePlan g=GesturePlan.prepareForImport(c,DEFAULT,view,bounds,null);
        GesturePlan.decodePrepared(c,DEFAULT,view,bounds,g.encodePrepared(HASH),HASH);
        TouchService service=new TouchService();
        android.os.SystemClock.now=100000;
        InputBackend.rootEnabled=root;
        try {
            ChartMultiTouchPlayer.play(service,c,100000,view,new AtomicBoolean(),s->Unit.INSTANCE,
                    new AtomicBoolean(),new AtomicBoolean());
            List<long[]> heads=root?RootClient.last.heads:service.downs;
            check(heads.size()==2,"expected two physical DOWNs, root="+root+", got "+heads.size());
            check(heads.get(1)[1]-heads.get(0)[1]>=110,"new DOWN arrived during first chain");
            check(root?RootClient.last.active.isEmpty():service.roots.isEmpty(),"unreleased contact");
        } finally {InputBackend.rootEnabled=false;}
    }
    public static void main(String[] args)throws Exception{
        AppSettings.edges=AppSettings.inward=true;
        TapMod.init(new Context());
        check(DEFAULT.gapMs==70,"unexpected cloud gap");
        for(int ms:new int[]{50,60,70,100,300}){
            GestureProfile p=new GestureProfile(true,ms,.12f,true,true,true);
            plan(p,1,red(1,300),red(2,300+ms));
            plan(p,2,red(1,300),red(2,301+ms));
        }
        plan(DEFAULT,2,red(1,300),red(2,300));
        plan(DEFAULT,2,red(1,300),red(2,900));
        plan(DEFAULT,2,red(1,300),note(2,4,365,365,.92));
        plan(new GestureProfile(true,70,.01f,true,true,true),2,red(1,300),note(2,4,370,370,.53));
        plan(new GestureProfile(true,70,.12f,true,false,true),2,red(1,300),red(2,365));
        plan(DEFAULT,2,note(1,2,300,300,.5),red(2,371));
        plan(DEFAULT,2,red(1,300),note(2,2,350,350,.5),red(3,400));
        plan(new GestureProfile(true,70,.12f,true,true,false),2,note(1,1,300,300,.5),red(2,360));
        verifyReversal();
        subframeBridge();
        lateLink();
        blueGuard();
        earlyApproach();
        simultaneousHoldFlick();
        roundTrip();
        dispatch(false);
        dispatch(true);
        System.out.println("PASS flick chart gaps, rearming, motion, blue protection, reload and both dispatch backends");
    }
}
