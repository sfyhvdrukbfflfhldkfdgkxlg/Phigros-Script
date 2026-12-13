package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.AppSettings;
import io.github.phiscript.engine.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Device proofs must cover every submitted vertex and guard, or fall back to a sweep. */
public final class DispatchClearanceRegression {
    private static final Viewport V=new Viewport(0,0,1000,600);
    private static final TouchBounds B=new TouchBounds(0,0,999,599);
    private static final GestureProfile PROFILE=GestureProfile.read(null);
    private static final String ID=PreparedChartStore.digest(new byte[]{12,18});
    private static int checks;
    private static void require(boolean yes,String why){
        checks++;
        if(!yes)throw new AssertionError(why);
    }
    private static Chart fixture()throws Exception{
        Chart c=Chart.Companion.fromNative$app_debug(Collections.singletonList(
            new Note(1,3,.100,.700,.2,1,0,true,0)),0,(note,t,v)->new Point(200,300),(note,t,v)->new Point(0,1));
        JSONObject zone=new JSONObject().put("bottomLeftPercentage",new JSONObject().put("x",.55).put("y",.03))
                .put("topRightPercentage",new JSONObject().put("x",.90).put("y",.97))
                .put("appearTime",.05).put("enableTime",.05).put("disableTime",.75).put("disappearTime",.75);
        BlockAreaSet.capture(new JSONObject().put("blockAreaList",new JSONArray().put(zone)));
        BlockAreaSet.bind(c);
        return c;
    }
    private static void checkPath(GesturePlan g)throws Exception{
        TouchEvent e=g.events.get(0);
        long t=e.getStartMs()+120;
        Point p=g.preparedPoint(e,t,null,t);
        List<Point> path=Arrays.asList(p,new Point(p.getX()+1,p.getY()));
        require(g.certified(e,path,t,t+17),"stationary nudge did not survive serialization");
        require(!g.certified(e,Arrays.asList(p,new Point(700,300),p),t,t+8),"unverified excursion");
        require(!g.certified(e,Collections.emptyList(),t,t+8),"empty path");
        require(!g.certified(e,path,t+1,t),"reverse interval");
        require(!g.certified(e,path,t,e.getEndMs()+1),"beyond the release");
        require(!g.certified(e,path,e.getStartMs()-1,t),"before entry");
        require(!g.certified(e,Collections.singletonList(new Point(Float.NaN,0)),t,t+8),"NaN vertex");
    }
    private static void checkRests()throws Exception{
        float[] x=new float[90],y=new float[90];int[] breaks=new int[90];
        Arrays.fill(x,150);Arrays.fill(y,170);
        Arrays.fill(x,30,90,460);
        BitSet marks=PreparedTrajectory.prepareRestingEnds(x,y,breaks,600,false,null);
        require(marks!=null&&marks.get(22)&&!marks.get(21)&&!marks.get(30),"wrong approach to a short rest");
        Arrays.fill(breaks,30,90,1);
        require(PreparedTrajectory.prepareRestingEnds(x,y,breaks,600,false,null)==null,"anticipated a pointer lift");
        Arrays.fill(breaks,0);
        Arrays.fill(x,150);
        Arrays.fill(y,30,60,450);
        marks=PreparedTrajectory.prepareRestingEnds(x,y,breaks,600,false,null);
        require(marks!=null&&!marks.get(22)&&marks.get(52),"vertical holds must favour the original lane");
        require(PreparedTrajectory.prepareRestingEnds(x,y,breaks,600,true,null).get(22),"flick rest was incorrectly pinned");
        for(int i=0;i<x.length;i++)x[i]=100+3*i;
        require(PreparedTrajectory.prepareRestingEnds(x,y,breaks,600,true,null)==null,"continuous motion treated as a rest");

        Chart chart=Chart.Companion.fromNative$app_debug(Collections.singletonList(
                new Note(12,4,.300,.300,.25,1,0,true,0)),0,(n,t,v)->new Point(480,310),(n,t,v)->new Point(0,1));
        GesturePlan original=GesturePlan.prepareForImport(chart,PROFILE,V,B,null);
        byte[] bytes=original.encodePrepared(ID);
        GesturePlan.discardPrepared(chart);
        GesturePlan restored=GesturePlan.decodePrepared(chart,PROFILE,V,B,bytes,ID);
        int saved=0;
        for(int i=0;i<original.events.size();i++){
            TouchEvent e=original.events.get(i),other=restored.events.get(i);
            for(long t=e.getStartMs();t<=e.getEndMs();t++){
                long target=original.restingEndpoint(e,t);
                require(target==restored.restingEndpoint(other,t)&&target>=t&&target<=e.getEndMs(),"lost device rest index");
                if(target>t)saved++;
            }
        }
        require(saved>0,"flick fixture needs a saved rest");
    }
    public static void main(String[] args)throws Exception{
        AppSettings.values.clear();
        AppSettings.values.put("tap_noise_avoid","true");
        AppSettings.values.put("tap_screen_drift_permille","0");
        AppSettings.values.put("tap_random_delay_ms","0");
        TapMod.init(new Context());
        checkRests();
        Chart c=fixture();
        GesturePlan g=GesturePlan.prepareForImport(c,PROFILE,V,B,null);
        checkPath(g);
        byte[] bytes=g.encodePrepared(ID);
        GesturePlan.discardPrepared(c);
        GesturePlan restored=GesturePlan.decodePrepared(c,PROFILE,V,B,bytes,ID);
        checkPath(restored);
        require(Arrays.equals(bytes,restored.encodePrepared(ID)),"changed device proof after decoding");
        TapMod.begin(c);
        GesturePlan raw=ContactPlanner.build(c,V,B,PROFILE);
        PreparedTrajectory tr=PreparedTrajectory.prepare(c,raw,PROFILE,V,B,null);
        byte[] data=PreparedTrajectory.encodePortable(tr.finishGeometry(c,raw,null),tr,ID);
        Chart offline=PlaybackArchive.compile(c,V,data.length).chart();
        GesturePlan portable=PreparedTrajectory.inspectPortable(offline,new ByteArrayInputStream(data),data.length,PROFILE,V,B,ID);
        TouchEvent e=portable.events.get(0);
        require(!portable.certified(e,Collections.singletonList(new Point(200,300)),225,235),"trusted portable proof");
        GesturePlan device=PreparedTrajectory.readCloud(offline,PROFILE,V,B,new ByteArrayInputStream(data),data.length,ID,V,B,null);
        checkPath(device);
        float[] x=new float[160],y=new float[160];
        Arrays.fill(x,700);Arrays.fill(y,300);
        byte[] unsafe=DispatchClearance.prepare(c,V,200,x,y,false,null);
        for(byte code:unsafe)require(code==0,"covered point received a proof");
        require(!DispatchClearance.valid(15)&&!DispatchClearance.valid(5)&&!DispatchClearance.valid(8),"invalid code accepted");
        e=restored.events.get(0);
        Point still=restored.preparedPoint(e,225,null,225);
        require(restored.stationary(e,still,225,235),"fixture must exercise a certified stationary contact");
        AppSettings.values.put("tap_noise_clock_guard_ms","24");
        TapMod.reload();
        require(!restored.stationary(e,still,225,235),"stationary shortcut reused a weaker timing guard");
        require(!restored.certified(e,Collections.singletonList(new Point(200,300)),225,235),"reused weaker timing guard");
        AppSettings.values.put("tap_noise_avoid","false");
        TapMod.reload();
        GesturePlan unguarded=GesturePlan.prepareForImport(c,PROFILE,V,B,null);
        TouchEvent unprotected=unguarded.events.get(0);
        Point rawPoint=unguarded.preparedPoint(unprotected,225,null,225);
        AppSettings.values.put("tap_noise_avoid","true");
        TapMod.reload();
        require(!unguarded.stationary(unprotected,rawPoint,225,235),"unguarded stationary contact reused after enabling avoidance");
        System.out.println("PASS "+checks+" device bounds, timing, round trip and portable isolation checks");
    }
}
