package io.github.phiscript.vision;

import io.github.phiscript.input.*;
import java.util.*;

public final class VisualRegression {
    static int checks;
    static void ok(boolean b,String reason){checks++;if(!b)throw new AssertionError(reason);}
    static VisualNoteBlob note(int kind,double x,double y,double rail){
        return new VisualNoteBlob(kind,x,y,0,0,rail,1);
    }
    static VisualScene scene(VisualNoteBlob... blobs){
        return new VisualScene(960,540,Collections.singletonList(new VisualJudgeLine(480,270,1,0,880,2)),Arrays.asList(blobs),true);
    }
    static void pixels(){
        VisualPixelDetector detector=new VisualPixelDetector();
        for(int color:new int[]{0xff30d5ff,0xffffd340,0xffff5070}){
            int[] p=new int[320*180];Set<Long> ids=new HashSet<>();
            AdaptiveVisualTracker tracker=new AdaptiveVisualTracker();
            for(int i=0;i<22;i++){
                Arrays.fill(p,0xff101010);
                for(int y=100;y<103;y++)Arrays.fill(p,y*320+20,y*320+300,-1);
                int top=40+i*3;
                for(int y=top;y<top+5;y++)Arrays.fill(p,y*320+100,y*320+124,color);
                VisualScene s=detector.detect(p,320,180,0,0,320,180);
                for(VisualTouch t:tracker.observe(s,1000+i*8,1003+i*8,0)){
                    ids.add(t.getId());
                    ok(t.getKind()==(color==0xff30d5ff?VisualTouchKind.TAP:color==0xffffd340?VisualTouchKind.DRAG:VisualTouchKind.FLICK),"pixel kind");
                }
            }
            ok(ids.size()==1,"pixel detector to touch count="+ids.size()+" color="+color);
        }
    }
    public static void main(String[] args){
        int oldHits=0,hits=0,total=0,maxError=0;
        for(int hz:new int[]{20,30,60,90,120,144,165}){
            for(int kind:new int[]{1,2,4})for(int phase=0;phase<10;phase++){
                AdaptiveVisualTracker tracker=new AdaptiveVisualTracker();VisualNoteTracker prior=new VisualNoteTracker();
                Set<Long> ids=new HashSet<>();boolean oldHit=false;int first=-1;
                for(int i=0;i*1000/hz<350;i++){
                    int ms=(int)Math.round(i*1000.0/hz);
                    long at=1000+ms;
                    VisualScene v=scene(note(kind,360,Math.rint(270-(220+phase-ms)*.65),0));
                    if(!prior.observe(v,at,at+5,0).isEmpty())oldHit=true;
                    for(VisualTouch t:tracker.observe(v,at,at+5,0)){
                        if(first<0)first=ms+5;
                        ids.add(t.getId());
                        ok(Math.abs(t.getY()-.5)<.001 && Math.abs(t.getX()-.375)<.001,"projection");
                        if(kind==4)ok(t.getFlickDy()<0,"wrong flick direction");
                    }
                }
                total++;if(oldHit)oldHits++;if(ids.size()==1)hits++;
                ok(ids.size()==1,"hz="+hz+",kind="+kind+",phase="+phase+" got "+ids.size());
                int error=Math.abs(first-220-phase);
                ok(error<=Math.ceil(500.0/hz)+6,"timing error "+error+" @ "+hz);
                maxError=Math.max(maxError,error);
            }
        }
        AdaptiveVisualTracker t=new AdaptiveVisualTracker();Set<Long> ids=new HashSet<>();
        for(int i=0;i<20;i++){
            VisualNoteBlob a=note(1,300,190+i*6,0),b=note(1,311,190+i*6,0),ghost=note(1,300.4,190+i*6+.4,0);
            for(VisualTouch v:t.observe(i%2==0?scene(a,b,ghost):scene(b,a,ghost),1000+i*8,1000+i*8,0))ids.add(v.getId());
        }
        ok(ids.size()==2,"double or duplicate count "+ids.size());
        t.reset();long id=-1;
        for(int i=0;i<=40;i++){
            List<VisualTouch> touches=t.observe(scene(note(3,230,110+i*7,70)),2000+i*7,2000+i*7,0);
            if(i>=13 && i<=32){
                ok(touches.size()==1 && touches.get(0).getKind()==VisualTouchKind.HOLD,"hold gap "+i);
                if(id<0)id=touches.get(0).getId();
                ok(touches.get(0).getId()==id && !ids.contains(id),"hold ID changed or was reused");
            }
            if(i>=34)ok(touches.isEmpty(),"late hold release");
        }
        t.reset();
        for(int i=0;i<25;i++){
            long at=3000+16*i;
            ok(t.observe(scene(note(1,300,270+(i%2),0)),at,at,0).isEmpty(),"stationary flicker");
            ok(t.observe(scene(note(1,300,270,0)),at,at,0).isEmpty(),"duplicate frame");
        }
        ok(t.observe(scene(note(1,300,270,0)),3500,3700,0).isEmpty(),"stale");
        ok(t.observe(scene(note(1,300,270,0)),3500,3400,0).isEmpty(),"future");
        for(int i=0;i<=6;i++){
            double a=.52,dx=Math.cos(a),dy=Math.sin(a),d=60-10*i;
            int flip=i%2==0?1:-1;
            VisualScene rotated=new VisualScene(960,540,Collections.singletonList(new VisualJudgeLine(480,270,dx*flip,dy*flip,700,2)),
                    Collections.singletonList(note(4,480+dy*d,270-dx*d,0)),true);
            List<VisualTouch> touches=t.observe(rotated,4000+i*16,4000+i*16,0);
            if(i==6)ok(touches.size()==1 && Math.abs(touches.get(0).getX()-.5)<.001 && touches.get(0).getFlickDy()<0,"rotated line");
        }
        pixels();
        System.out.println("PASS "+checks+" synthetic visual checks, 20-165 Hz, old="+oldHits+"/"+total+", adaptive="+hits+"/"+total+", max error "+maxError+" ms, chords, ghosts, holds, real pixel detector and rotated lines");
    }
}
