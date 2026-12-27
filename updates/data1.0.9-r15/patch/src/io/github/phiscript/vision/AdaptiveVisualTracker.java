package io.github.phiscript.vision;

import io.github.phiscript.input.VisualTouch;
import io.github.phiscript.input.VisualTouchKind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Image-only note tracking. A visible contact keeps its ID across frames,
 * including short occlusions. No chart, game clock or screen tap is needed. */
public final class AdaptiveVisualTracker {
    private static final int MAX=128;
    private final ArrayList<Track> tracks=new ArrayList<>();
    private final VisualNoteBlob[] notes=new VisualNoteBlob[MAX];
    private final int[] candidate=new int[MAX],owner=new int[MAX];
    private final double[] errors=new double[MAX];
    private final boolean[] used=new boolean[MAX];
    private long nextId=1,last=-1;
    private double interval;
    private int width,height;

    private static final class Track {
        final long id;
        final int kind;
        final MotionWindow motion=new MotionWindow();
        long seenAt=-1,firedAt=-1;
        double nx,ny,x,y,vx,vy,head,tail;
        VisualJudgeLine line;
        boolean startedAway,ended;
        Track(long id,int kind){this.id=id;this.kind=kind;}
    }
    public void reset(){tracks.clear();last=-1;interval=0;width=height=0;}

    public List<VisualTouch> observe(VisualScene scene,long at,long now,int lead){
        if(at<0 || at>now || now-at>180 || !valid(scene)){
            reset();return Collections.emptyList();
        }
        if(at<=last)return Collections.emptyList();
        if(width!=scene.getWidth() || height!=scene.getHeight() || (last>=0 && at-last>180))reset();
        width=scene.getWidth();height=scene.getHeight();
        if(last>=0){
            long gap=at-last;
            if(gap<=85)interval=interval==0?gap:interval*.75+gap*.25;
        }
        last=at;
        for(int i=tracks.size()-1;i>=0;i--){
            Track t=tracks.get(i);
            if(t.ended || at-t.seenAt>180)tracks.remove(i);
        }
        int n=collect(scene),existing=tracks.size();
        Arrays.fill(used,0,n,false);
        // Resolve competing associations by prediction error first. Two
        // passes let neighbours claim a second choice without sharing a blob.
        for(int round=0;round<2;round++){
            Arrays.fill(owner,0,n,-1);
            Arrays.fill(errors,0,n,Double.POSITIVE_INFINITY);
            for(int i=0;i<existing;i++){
                Track t=tracks.get(i);
                if(t.seenAt==at)continue;
                int best=-1;
                double score=Double.POSITIVE_INFINITY;
                for(int j=0;j<n;j++)if(!used[j] && t.kind==notes[j].getKind()){
                    double cost=cost(t,notes[j],scene.getLines().get(notes[j].getLineIndex()),at);
                    if(cost<score){best=j;score=cost;}
                }
                candidate[i]=best;
                if(best>=0 && score<errors[best]){errors[best]=score;owner[best]=i;}
            }
            boolean conflict=false;
            for(int i=0;i<existing;i++){
                Track t=tracks.get(i);
                if(t.seenAt==at)continue;
                int j=candidate[i];
                if(j<0)continue;
                if(owner[j]!=i){conflict=true;continue;}
                used[j]=true;
                update(t,notes[j],scene.getLines().get(notes[j].getLineIndex()),at);
            }
            if(!conflict)break;
        }
        for(int j=0;j<n && tracks.size()<MAX;j++)if(!used[j]){
            Track t=new Track(nextId++,notes[j].getKind());
            update(t,notes[j],scene.getLines().get(notes[j].getLineIndex()),at);
            tracks.add(t);
        }
        Arrays.fill(notes,0,n,null);
        int prediction=Math.max(-80,Math.min(120,lead+(int)Math.round(Math.min(22,interval*.48))));
        ArrayList<VisualTouch> result=null;
        for(int i=0;i<tracks.size();i++){
            Track t=tracks.get(i);
            if(t.ended || now-t.seenAt>180)continue;
            double threshold=Math.max(1.6,t.line.getThickness()*.7);
            if(t.firedAt<0 && at==t.seenAt && t.startedAway && approaching(t,threshold,now-at+prediction))
                t.firedAt=now;
            if(t.firedAt<0)continue;
            if(t.kind==3){
                if(at-t.seenAt>90 || t.tail<=threshold || now-t.firedAt>60000){t.ended=true;continue;}
            }else if(now-t.firedAt>100)continue;
            if(at!=t.seenAt && !visible(t,scene))continue;
            // Project onto the measured line. Extrapolate tangent motion only
            // for the capture age, never for a full predicted note interval.
            double age=Math.min(60,now-t.seenAt);
            double x=t.x+t.vx*age,y=t.y+t.vy*age;
            double d=(x-t.line.getX())*t.nx+(y-t.line.getY())*t.ny;
            float px=(float)((x-d*t.nx)/width),py=(float)((y-d*t.ny)/height);
            if(!(px>=.005f && px<=.995f && py>=.005f && py<=.995f))continue;
            VisualTouchKind kind=t.kind==1?VisualTouchKind.TAP:t.kind==2?VisualTouchKind.DRAG:
                    t.kind==3?VisualTouchKind.HOLD:VisualTouchKind.FLICK;
            if(result==null)result=new ArrayList<>();
            result.add(new VisualTouch(t.id,kind,px,py,(float)(t.nx*.06*height/width),(float)(t.ny*.06)));
        }
        return result==null?Collections.emptyList():result;
    }

    private boolean approaching(Track t,double threshold,long lead){
        MotionWindow m=t.motion;
        double speed=-m.slope();
        if(m.span()<5 || speed<=height*.00005 || speed>height*.012)return false;
        if(m.size()==2){
            if(m.span()>100 || m.drop()<Math.max(5,height*.009) || speed<=height*.00015)return false;
        }else if(m.span()<12 || m.drop()<Math.max(2,height*.004))return false;
        if(m.rms()>Math.max(2,height*.009) || Math.abs(m.distance()-t.head)>Math.max(4,height*.015))return false;
        double distance=m.distance()-speed*lead;
        return distance<=threshold && distance>=-Math.max(4,speed*80);
    }

    private double cost(Track t,VisualNoteBlob note,VisualJudgeLine line,long at){
        if(!compatible(t,line))return Double.POSITIVE_INFINITY;
        long dt=at-t.seenAt;
        double x=note.getX()-t.x-t.vx*dt,y=note.getY()-t.y-t.vy*dt;
        double along=x*t.ny-y*t.nx;
        double cap=Math.max(18,height*(t.motion.size()==1?.40:.16)+Math.hypot(t.vx,t.vy)*dt*.4);
        if(x*x+y*y>cap*cap || Math.abs(along)>Math.max(22,height*.10))return Double.POSITIVE_INFINITY;
        if(t.firedAt>=0 && t.kind!=3){
            double d=(note.getX()-line.getX())*t.nx+(note.getY()-line.getY())*t.ny;
            // A new same-lane note must be allowed its own press.
            if(d>t.head+Math.max(6,height*.015))return Double.POSITIVE_INFINITY;
        }
        return x*x+y*y+along*along*1.5;
    }

    private void update(Track t,VisualNoteBlob b,VisualJudgeLine line,long at){
        double nx=-line.getDy(),ny=line.getDx();
        double x=b.getX(),y=b.getY(),d=(x-line.getX())*nx+(y-line.getY())*ny;
        if(t.line==null?d<0:t.nx*nx+t.ny*ny<0){nx=-nx;ny=-ny;d=-d;}
        double half=Math.abs(b.getExtentX()*nx+b.getExtentY()*ny);
        if(t.seenAt<0)t.startedAway=d-half>Math.max(5,line.getThickness()*2);
        else{
            double dt=at-t.seenAt;
            double vx=(x-t.x)/dt,vy=(y-t.y)/dt;
            double mix=t.motion.size()<2?1:Math.min(.84,dt/(dt+12));
            t.vx+=(vx-t.vx)*mix;t.vy+=(vy-t.vy)*mix;
            if(Math.abs(d-half-t.head)>height*.012*dt+3){
                t.motion.clear();
                if(t.firedAt>=0)t.ended=true;
            }
        }
        t.line=line;t.seenAt=at;t.x=x;t.y=y;t.nx=nx;t.ny=ny;
        t.head=d-half;t.tail=d+half;
        t.motion.add(at,t.head,115,Math.max(.8,height*.0025));
    }

    private int collect(VisualScene scene){
        int count=0;
        double same=Math.max(1.5,height*.0035);
        outer:for(VisualNoteBlob b:scene.getNotes()){
            if(b.getLineIndex()<0 || b.getLineIndex()>=scene.getLines().size() || b.getKind()<1 || b.getKind()>4
                    || !(b.getConfidence()>=.80 && b.getConfidence()<=1)
                    || !(b.getX()>=0 && b.getX()<=width && b.getY()>=0 && b.getY()<=height)
                    || !Double.isFinite(b.getExtentX()) || !Double.isFinite(b.getExtentY())
                    || (b.getKind()!=3 && (b.getExtentX()!=0 || b.getExtentY()!=0)))continue;
            for(int i=0;i<count;i++){
                VisualNoteBlob a=notes[i];
                if(a.getKind()==b.getKind() && a.getLineIndex()==b.getLineIndex()
                        && Math.abs(a.getX()-b.getX())<=same && Math.abs(a.getY()-b.getY())<=same){
                    if(b.getConfidence()>a.getConfidence())notes[i]=b;
                    continue outer;
                }
            }
            notes[count++]=b;
        }
        return count;
    }
    private boolean visible(Track t,VisualScene scene){
        for(VisualJudgeLine l:scene.getLines())if(compatible(t,l))return true;
        return false;
    }
    private boolean compatible(Track t,VisualJudgeLine l){
        return Math.abs(t.ny*l.getDx()-t.nx*l.getDy())>.96 &&
                Math.hypot(t.line.getX()-l.getX(),t.line.getY()-l.getY())<=Math.max(15,width*.15);
    }
    private static boolean valid(VisualScene scene){
        if(!scene.getReliable() || scene.getWidth()<=scene.getHeight() || scene.getWidth()<32
                || scene.getHeight()<16 || scene.getWidth()>1920 || scene.getNotes().size()>MAX
                || scene.getLines().isEmpty() || scene.getLines().size()>12)return false;
        for(VisualJudgeLine l:scene.getLines()){
            if(!Double.isFinite(l.getX()) || !Double.isFinite(l.getY())
                    || !(Math.abs(Math.hypot(l.getDx(),l.getDy())-1)<.01)
                    || !(l.getLength()>=20 && Double.isFinite(l.getLength()))
                    || !(l.getThickness()>=.1 && l.getThickness()<=20))return false;
        }
        return true;
    }
}
