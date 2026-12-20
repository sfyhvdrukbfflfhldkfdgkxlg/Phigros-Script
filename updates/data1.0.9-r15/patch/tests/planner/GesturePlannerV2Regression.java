package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.engine.*;
import java.util.Arrays;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONObject;

public final class GesturePlannerV2Regression {
    private static final Viewport VIEW = new Viewport(0, 0, 1600, 900);
    private static final TouchBounds BOUNDS = new TouchBounds(0, 0, 1599, 899);
    private static final GestureProfile PROFILE = new GestureProfile(true, 70, .12f, true, true, true);

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
    private static Note note(int id, int kind, int ms, int tail, double x) {
        return new Note(id, kind, ms / 1000., tail / 1000., x, 1, 0, true, 0);
    }
    private static Chart chart(Note... notes) {
        return Chart.Companion.fromNative$app_debug(Arrays.asList(notes), 0,
                (n,t,v) -> new Point((float)(v.getWidth()*n.getPositionX()), 380),
                (n,t,v) -> new Point(0,1));
    }
    private static GesturePlan build(Chart c) {
        GesturePlan plan = ContactPlanner.build(c, VIEW, BOUNDS, PROFILE);
        check(plan.unavailableNotes == 0, "unserved note");
        return plan;
    }
    private static void flickAt(int when) {
        Note hold=note(1,3,200,900,.5);
        Chart c=chart(hold,note(2,4,when,when,.5));
        GesturePlan plan=build(c);
        check(plan.events.size()==1,"shared flick split at "+when);
        TouchEvent e=plan.events.get(0);
        ContactPlanner.Route r=plan.routes.get(e);
        long release=when==900?918:900;
        check(e.getNote()==hold && r.flick && e.getStartMs()==200 && e.getEndMs()==release,"hold/flick lifetime");
        check(Math.round(hold.getEndSeconds()*1000)==900,"extended the chart note");
        if(when==900)check(r.at(c,900,VIEW,BOUNDS).equals(r.at(c,917,VIEW,BOUNDS)),"moving after hold tail");
        float lo=1000,hi=0;
        for(long ms=Math.max(200,when-65); ms<=Math.min(900,when+65); ms++){
            Point p=r.at(c,ms,VIEW,BOUNDS);
            lo=Math.min(lo,p.getY());hi=Math.max(hi,p.getY());
            check(Math.abs(p.getX()-800)<=ContactPlanner.radius(VIEW),"flick out of strip");
        }
        check(hi-lo>=36,"flick has no motion at "+when);
    }
    private static void drags(){
        Note h=note(1,3,100,900,.4);
        check(build(chart(h,note(2,2,300,300,.44))).events.size()==1,"drag should use hold");
        Chart c=chart(h,note(2,3,100,900,.54),note(3,2,400,400,.47),note(4,2,410,410,.34));
        GesturePlan plan=build(c);
        check(plan.events.size()==2,"global match created extra down");
        for(TouchEvent e:plan.events)check(plan.routes.get(e).uses==2,"one route stole both drags");
        for(int w:new int[]{800,1600,2560}){
            Viewport view=new Viewport(0,0,w,w*9/16);
            Chart parallel=chart(note(1,2,500,500,.4),note(2,2,507,507,.54));
            GesturePlan far=ContactPlanner.build(parallel,view,GesturePlan.bounds(view),PROFILE);
            check(far.events.size()==2 && far.unavailableNotes==0,"parallel drag collapsed at "+w);
        }
        check(build(chart(note(1,2,210,210,.1),note(2,2,280,280,.9))).events.size()==2,"screen-wide bridge");
    }
    private static void lock(boolean noisy) throws Exception {
        Note h=note(1,3,100,850,.5);
        Chart c=Chart.Companion.fromNative$app_debug(Collections.singletonList(h),0,
                (n,t,v)->new Point(800,t<.3?(float)(250+200*t):780),
                (n,t,v)->new Point(0,1));
        if(noisy){
            JSONObject area=new JSONObject()
                    .put("bottomLeftPercentage",new JSONObject().put("x",.46).put("y",.60))
                    .put("topRightPercentage",new JSONObject().put("x",.54).put("y",.72))
                    .put("enableTime",.46).put("disableTime",.60);
            BlockAreaSet.capture(new JSONObject().put("blockAreaList",new JSONArray().put(area)));
            BlockAreaSet.bind(c);
        }
        GesturePlan plan=build(c);
        ContactPlanner.Route r=plan.routes.get(plan.events.get(0));
        Point before=r.at(c,296,VIEW,BOUNDS);
        check(Math.abs(before.getY()-309.2)<1,"lost last pre-jump position "+before);
        check(Math.abs(r.at(c,340,VIEW,BOUNDS).getY()-before.getY())<1,"jump followed");
        Point last=r.at(c,800,VIEW,BOUNDS);
        if(!noisy)check(Math.abs(last.getY()-before.getY())<1,"caught up unnecessarily");
        else{
            Point escape=r.at(c,520,VIEW,BOUNDS);
            check(TapMod.clearAt(c,VIEW,escape,.520),"locked into noise");
            check(Math.hypot(escape.getX()-last.getX(),escape.getY()-last.getY())<2,"snapped back after escape");
            PreparedTrajectory track=PreparedTrajectory.prepare(c,plan,PROFILE,VIEW,BOUNDS,null);
            Point previous=null;
            for(int t=100;t<=850;t++){
                Point p=track.point(plan.events.get(0),t,previous,t-1);
                check(TapMod.clearAt(c,VIEW,p,t/1000.),"unsafe connection at "+t);
                previous=p;
            }
        }
    }
    private static void disappearingDrag(){
        Note n=note(1,2,400,400,.5);
        Chart c=Chart.Companion.fromNative$app_debug(Collections.singletonList(n),0,
                (note,t,v)->new Point(t<.400?800:3200,500),(note,t,v)->new Point(0,1));
        GesturePlan plan=build(c);
        check(plan.events.size()==1,"missing pre-teleport contact");
        TouchEvent e=plan.events.get(0);
        check(e.getStartMs()>=360 && e.getEndMs()+TapMod.contactVariation().maxDelay<400,
                "early hold extends past its legal window");
        check(e.getEndMs()-e.getStartMs()>=20,"insufficient early dwell");
        for(long ms=e.getStartMs();ms<=e.getEndMs();ms++){
            Point p=plan.routes.get(e).at(c,ms,VIEW,BOUNDS);
            check(Math.abs(p.getX()-800)<=ContactPlanner.radius(VIEW),"early drag outside strip");
        }
    }
    public static void main(String[] args) throws Exception {
        io.github.phiscript.AppSettings.edges=true;
        io.github.phiscript.AppSettings.inward=true;
        TapMod.init(new Context());
        drags();
        disappearingDrag();
        for(int t:new int[]{200,510,900})flickAt(t);
        Note h=note(1,3,200,900,.5);
        check(build(chart(h,note(2,4,940,940,.5))).events.size()==2,"flick after tail reused hold");
        check(build(chart(h,note(2,4,500,500,.1))).events.size()==2,"distant flick reused hold");
        io.github.phiscript.AppSettings.values.put("tapmod_enabled","false");
        TapMod.reload();
        lock(false);
        lock(true);
        System.out.println("PASS global drag, width, hold flick at head/middle/tail, separate flicks, lock and noise continuity");
    }
}
