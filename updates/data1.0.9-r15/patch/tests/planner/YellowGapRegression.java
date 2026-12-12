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

public final class YellowGapRegression {
    private static final Viewport VIEW = new Viewport(0,0,1920,1080);
    private static final TouchBounds BOUNDS = new TouchBounds(0,0,1919,1079);
    private static final GestureProfile DEFAULT = GestureProfile.read(null);
    private static final String HASH = PreparedChartStore.digest(new byte[]{8,5});

    private static Note note(int id,int type,int ms,int end,double x) {
        return new Note(id,type,ms/1000.,end/1000.,x,1,0,true,0);
    }
    private static Note yellow(int id,int ms) {return note(id,2,ms,ms,.5);}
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
        check(result.unavailableNotes==0,"missed yellow");
        check(result.events.size()==count,"gap="+p.gapMs+" last="+ContactPlanner.hit(notes[notes.length-1])
                +" expected "+count+" contacts, got "+result.events.size());
        return result;
    }
    private static void assertSplit(GesturePlan result) {
        check(result.events.size()==2 && result.unavailableNotes==0,"lost fresh DOWN on reload");
        TouchEvent first=result.events.get(0),last=result.events.get(1);
        check(first.getNote().getId()==1 && last.getNote().getId()==3,"wrong contact heads");
        check(first.getEndMs()<last.getStartMs(),"idle bridge remained");
        check(last.getStartMs()<=441 && last.getEndMs()>=461,"second run lost dwell");
    }
    private static void roundTrip() throws Exception {
        Chart c=chart(yellow(1,300),yellow(2,370),yellow(3,441));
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
        Chart c=chart(yellow(1,300),yellow(2,370),yellow(3,441));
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
    public static void main(String[] args)throws Exception {
        AppSettings.edges=true;
        AppSettings.inward=true;
        TapMod.init(new Context());
        check(DEFAULT.gapMs==70,"unexpected cloud profile");
        for(int ms:new int[]{20,35,70,100,300}){
            GestureProfile p=new GestureProfile(true,ms,.12f,true,true,true);
            plan(p,1,yellow(1,300),yellow(2,300+ms));
            plan(p,2,yellow(1,300),yellow(2,301+ms));
        }
        plan(DEFAULT,1,yellow(1,300),yellow(2,369),yellow(3,438),yellow(4,508));
        plan(DEFAULT,2,yellow(1,300),yellow(2,1000));
        plan(DEFAULT,2,yellow(1,300),note(2,2,371,371,.52));
        plan(DEFAULT,2,yellow(1,300),note(2,4,410,410,.5),yellow(3,470));
        plan(DEFAULT,1,note(1,3,200,1300,.5),yellow(2,300),yellow(3,1000));
        plan(DEFAULT,2,note(1,1,300,300,.5),yellow(2,300),yellow(3,371));
        plan(new GestureProfile(false,70,.12f,true,true,true),2,yellow(1,300),yellow(2,350));
        plan(new GestureProfile(true,70,.12f,false,true,true),2,note(1,3,200,1300,.5),yellow(2,300));
        // A shared 16 ms assignment window must not move either note's cutoff.
        plan(DEFAULT,2,yellow(1,300),yellow(2,370),note(3,2,380,380,.85));
        plan(DEFAULT,3,yellow(1,300),note(2,2,310,310,.85),yellow(3,371));
        // Independent, dense columns must each release instead of being pinned for an entire section.
        Note[] dense=new Note[18];
        for(int i=0;i<dense.length;i++)dense[i]=note(i+1,2,300+30*i,300+30*i,(i%6+.5)/6);
        plan(DEFAULT,18,dense);
        roundTrip();
        dispatch(false);
        dispatch(true);
        System.out.println("PASS yellow re-press at gap+1, exact boundary, mixed and dense runs, hold, device and portable reload");
    }
}
