package io.github.phiscript.capture;
import io.github.phiscript.engine.*;
import io.github.phiscript.input.PlaybackTimeline;
import io.github.phiscript.vision.*;
import java.io.*;
import java.util.*;

public final class AlignmentRegression {
    static int checks;
    static final Viewport view=new Viewport(40,60,1000,600);
    static void ok(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
    // The actual prepared-file reader restores the on-screen judge anchors.
    static Chart chart(boolean repeated)throws Exception{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(data);out.writeDouble(.175);out.writeInt(repeated?4:2);
        for(int i=0;i<(repeated?4:2);i++){
            double time=1+(repeated?(i/2)*.12:(i%2)*.5);
            out.writeInt(i+1);out.writeByte(i%2==0?1:4);out.writeDouble(time);out.writeDouble(time);
            out.writeFloat(i%2==0?.35f:.65f);out.writeFloat(.5f);
        }
        return PlaybackTimeline.read(new DataInputStream(new ByteArrayInputStream(data.toByteArray())));
    }
    static VisualScene scene(int t,int i,int mask,boolean jitter,boolean chord){
        double dy=jitter?Math.sin(i*1.7)*.45:0;
        double glitch=jitter && i==5?11:0;
        List<VisualNoteBlob> notes=new ArrayList<>();
        if((mask&1)!=0)notes.add(new VisualNoteBlob(1,390,360-(1000-t)*.25+dy+glitch,0,0,0,.92));
        if((mask&2)!=0)notes.add(new VisualNoteBlob(4,690,360-((chord?1000:1500)-t)*.17-dy,0,0,0,.92));
        if((mask&4)!=0)notes.add(new VisualNoteBlob(2,560,360-(1100-t)*.21,0,0,0,.94));
        if((i&1)==1)Collections.reverse(notes);
        return new VisualScene(1080,720,Collections.singletonList(new VisualJudgeLine(540,360,1,0,950,2)),notes,true);
    }
    static long run(PhigrosCourseClock clock,int step,int mask,boolean jitter,boolean chord){
        long last=-1;
        for(int t=0,i=0;t<770;i++,t+=step+(jitter?(i%6==2?31:i%3):0)){
            long at=20000+t;
            long a=clock.observe(scene(t,i,mask,jitter,chord),at,at+7);
            if(a>=0){
                if(last<0)last=a;
                ok(Math.abs(a-20000)<=26,"wrong epoch "+a+" @"+step);
            }
        }
        return last;
    }
    public static void main(String[] args)throws Exception {
        Chart c=chart(false);
        int worst=0;
        for(int gap:new int[]{6,8,17,33,49,75,100}){
            for(boolean jitter:new boolean[]{false,true}){
                long result=run(new PhigrosCourseClock(c,19350,1080,720,view),gap,7,jitter,false);
                ok(result>=0,"no lock at "+gap+" jitter="+jitter);
                worst=Math.max(worst,(int)Math.abs(result-20000));
                for(int shift:new int[]{-55,55}){
                    long retry=run(PhigrosCourseClock.forRetry(c,20000+shift,1080,720,view),gap,3,jitter,false);
                    ok(retry>=0,"no retry estimate at "+gap+" jitter="+jitter+" shift="+shift);
                }
            }
        }
        ok(run(new PhigrosCourseClock(c,19350,1080,720,view),20,1,false,false)>=0,"long stable solo rejected");
        ok(run(new PhigrosCourseClock(c,19350,1080,720,view),20,2,false,false)<0,"joined mid-song");
        ok(run(PhigrosCourseClock.forRetry(c,20000,1080,720,view),20,1,false,false)<0,"one weak retry anchor");
        ok(run(PhigrosCourseClock.forRetry(c,20200,1080,720,view),20,3,false,false)<0,"unsafe correction over 80 ms");
        ok(run(PhigrosCourseClock.forRetry(chart(true),19940,1080,720,view),20,3,false,true)<0,"ambiguous repeated beat");
        System.out.println("PASS "+checks+" alignment checks, first-chord guard, 6-100 ms frame gaps, pixel jitter, segmentation glitch, extra blobs, bounded retry, ambiguous beats, worst first lock "+worst+" ms");
    }
}
