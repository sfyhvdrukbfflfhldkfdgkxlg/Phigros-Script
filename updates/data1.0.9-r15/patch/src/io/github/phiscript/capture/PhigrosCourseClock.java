package io.github.phiscript.capture;

import io.github.phiscript.engine.*;
import io.github.phiscript.vision.*;
import java.util.*;

/** Align a prepared timeline to observed line crossings. Only hypotheses
 * supported by a chart note are scored. The first chord is mandatory when
 * starting a course, while retry correction must stay near the supplied seed. */
public final class PhigrosCourseClock {
    private static final int MAX_CROSSINGS=12;
    private final Chart chart;
    private final List<Note> notes;
    private final long hudAt;
    private final int width,height;
    private final Viewport physical;
    private int sceneWidth,sceneHeight;
    private Viewport view;
    private long last=-1,epoch=-1,initialSeed=-1,firstVote=-1,min,max;
    private int votes;
    private final long[] estimates=new long[12];
    private final int[] used=new int[MAX_CROSSINGS];
    private final double[] offsets=new double[MAX_CROSSINGS];
    private final long[] hypotheses=new long[192];
    private final Map<Integer,Point> anchors=new LinkedHashMap<Integer,Point>(64,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Integer,Point> entry){return size()>256;}
    };
    private List<Sample> previous=Collections.emptyList();
    private static final class Sample {
        int kind;
        double x,y,d,nx,ny,lx,ly;
        MotionWindow motion;
        double startLine;
    }
    private static final class Crossing {
        final int kind;
        final double x,y,at;
        final boolean strong;
        Crossing(Sample s,double at,boolean strong){
            this.kind=s.kind;this.at=at;this.strong=strong;
            x=s.x-s.nx*s.d;y=s.y-s.ny*s.d;
        }
    }
    private static final class Fit {
        final int count;
        final double error;
        final long epoch;
        Fit(int count,double error,long epoch){this.count=count;this.error=error;this.epoch=epoch;}
    }

    public PhigrosCourseClock(Chart chart,long hudAt,int width,int height,Viewport viewport){
        this.chart=chart;notes=chart.getNotes();this.hudAt=hudAt;
        this.width=width;this.height=height;physical=viewport;
    }

    /** Only for optional refinement of a running, already scheduled retry.
     * A failed observation cannot move the clock or start any new touch. */
    public static PhigrosCourseClock forRetry(Chart chart,long expected,int width,int height,Viewport viewport){
        if(expected<0)throw new IllegalArgumentException("Invalid retry time");
        PhigrosCourseClock clock=new PhigrosCourseClock(chart,expected,width,height,viewport);
        clock.initialSeed=clock.epoch=expected;
        return clock;
    }

    public long observe(VisualScene scene,long at,long now){
        if(at<0 || at<=last || at>now || now-at>250)return -1;
        long gap=last<0?0:at-last;last=at;
        if(!scene.getReliable() || scene.getWidth()<=scene.getHeight() || scene.getHeight()<16 ||
                scene.getNotes().size()>128 || scene.getLines().isEmpty() || scene.getLines().size()>12){
            previous=Collections.emptyList();reset();return -1;
        }
        if(gap>250 || sceneWidth!=scene.getWidth() || sceneHeight!=scene.getHeight()){
            previous=Collections.emptyList();reset();
        }
        if(sceneWidth!=scene.getWidth() || sceneHeight!=scene.getHeight()){
            sceneWidth=scene.getWidth();sceneHeight=scene.getHeight();
            view=new Viewport(physical.getLeft()*sceneWidth/width,physical.getTop()*sceneHeight/height,
                    physical.getWidth()*sceneWidth/width,physical.getHeight()*sceneHeight/height);
            anchors.clear();
        }
        List<Sample> samples=new ArrayList<>(scene.getNotes().size());
        List<Crossing> crossings=new ArrayList<>();
        boolean[] matched=new boolean[previous.size()];
        for(VisualNoteBlob note:scene.getNotes()){
            if(!(note.getConfidence()>=.8 && note.getConfidence()<=1)
                    || note.getLineIndex()<0 || note.getLineIndex()>=scene.getLines().size())continue;
            VisualJudgeLine line=scene.getLines().get(note.getLineIndex());
            Sample s=sample(note,line);
            if(s==null)continue;
            int index=-1;double best=sceneHeight*.32;
            for(int i=0;i<previous.size();i++)if(!matched[i]){
                Sample p=previous.get(i);
                if(p.kind!=s.kind || p.nx*s.nx+p.ny*s.ny<.997)continue;
                double shift=(s.lx-p.lx)*p.nx+(s.ly-p.ly)*p.ny;
                if(Math.abs(shift)>sceneHeight*.012)continue;
                double along=(s.x-p.x)*s.ny-(s.y-p.y)*s.nx;
                if(Math.abs(along)>sceneHeight*.065)continue;
                double delta=s.d-p.d-p.motion.slope()*gap;
                double distance=Math.hypot(along*2,delta);
                if(distance<best){best=distance;index=i;}
            }
            double coordinate=s.lx*s.nx+s.ly*s.ny;
            if(index>=0){
                matched[index]=true;Sample p=previous.get(index);
                if(Math.abs(coordinate-p.startLine)<sceneHeight*.018){
                    s.motion=p.motion;s.startLine=p.startLine;
                }
            }
            if(s.motion==null){s.motion=new MotionWindow();s.startLine=coordinate;}
            MotionWindow m=s.motion;
            double noise=Math.max(.8,sceneHeight*.002);
            m.add(at,s.d,340,noise);
            samples.add(s);
            double speed=-m.slope();
            if(m.size()<3 || m.span()<55 || speed<=sceneHeight*.00008 || speed>=sceneHeight*.010
                    || m.drop()<noise*3 || m.rms()>noise*1.45 || Math.abs(m.distance()-s.d)>noise*2.5)continue;
            double until=m.distance()/speed;
            double uncertainty=m.rms()*(1+until/m.span())/speed;
            if(until<65 || until>1600 || uncertainty>65)continue;
            crossings.add(new Crossing(s,at+until,m.span()>=120 && until<=950 && uncertainty<=24));
        }
        previous=samples;
        if(crossings.isEmpty()){if(firstVote>=0 && at-firstVote>300)reset();return -1;}
        crossings.sort((a,b)->Double.compare(a.at,b.at));
        if(crossings.size()>MAX_CROSSINGS)crossings=crossings.subList(0,MAX_CROSSINGS);
        Fit fit=choose(crossings);
        if(fit==null){reset();return -1;}
        long winner=fit.epoch;
        if(firstVote<0 || at-firstVote>900 || Math.abs(winner-min)>26 || Math.abs(winner-max)>26){
            firstVote=at;votes=0;min=max=winner;
        }
        if(votes==estimates.length){
            System.arraycopy(estimates,1,estimates,0,votes-1);votes--;
        }
        estimates[votes++]=winner;
        min=Math.min(min,winner);max=Math.max(max,winner);
        if(votes>=3 && at-firstVote>=70){
            Arrays.sort(estimates,0,votes);
            epoch=(estimates[(votes-1)/2]+estimates[votes/2])/2;
            reset();return epoch;
        }
        return -1;
    }

    private Sample sample(VisualNoteBlob b,VisualJudgeLine line){
        if(!(Math.abs(Math.hypot(line.getDx(),line.getDy())-1)<.01)
                || !(b.getX()>=0 && b.getX()<=sceneWidth && b.getY()>=0 && b.getY()<=sceneHeight)
                || !Double.isFinite(line.getX()) || !Double.isFinite(line.getY()))return null;
        Sample s=new Sample();
        s.kind=b.getKind();s.x=b.getX();s.y=b.getY();s.nx=-line.getDy();s.ny=line.getDx();
        s.lx=line.getX();s.ly=line.getY();
        double signed=(s.x-s.lx)*s.nx+(s.y-s.ly)*s.ny;
        if(signed<0){s.nx=-s.nx;s.ny=-s.ny;}
        s.d=Math.abs(signed);
        if(s.kind==3){
            double projection=b.getExtentX()*s.nx+b.getExtentY()*s.ny;
            if(!Double.isFinite(projection) || Math.abs(projection)>=s.d)return null;
            double sign=projection<0?-1:1;
            s.x-=sign*b.getExtentX();s.y-=sign*b.getExtentY();s.d-=Math.abs(projection);
        }
        return s;
    }

    private Fit choose(List<Crossing> observations){
        boolean startup=epoch<0;
        long low=startup?hudAt-1000:epoch-80,high=startup?hudAt+8000:epoch+80;
        if(initialSeed>=0){low=Math.max(low,initialSeed-80);high=Math.min(high,initialSeed+80);}
        int n=0;
        for(Crossing c:observations){
            double begin=startup?chart.getFirstNoteSeconds():(c.at-high)/1000;
            double end=startup?begin+.040:(c.at-low)/1000;
            int start=lowerBound(begin-.001);
            // An implausibly dense time range is ambiguous. Refuse to spend
            // an unbounded amount of the capture interval scoring it.
            for(int i=start;i<notes.size() && notes.get(i).getTimeSeconds()<=end+.001;i++){
                if(i-start>=96)return null;
                if(notes.get(i).getType()!=c.kind || separation(c,i)>.06)continue;
                long guess=Math.round(c.at-notes.get(i).getTimeSeconds()*1000);
                if(guess<0 || guess<low || guess>high)continue;
                int j=0;while(j<n && Math.abs(guess-hypotheses[j])>3)j++;
                if(j==n){
                    if(n==hypotheses.length)return null;
                    hypotheses[n++]=guess;
                }
            }
        }
        Fit best=null,other=null;
        for(int i=0;i<n;i++){
            Fit f=score(observations,hypotheses[i],startup);
            if(f==null || f.epoch<low || f.epoch>high)continue;
            if(best==null || better(f,best)){
                if(best!=null && Math.abs(best.epoch-f.epoch)>60)other=best;
                best=f;
            }else if(Math.abs(best.epoch-f.epoch)>60 && (other==null || better(f,other)))other=f;
        }
        if(best==null || (other!=null && Math.abs(other.epoch-best.epoch)>60
                && other.count==best.count && other.error<=best.error+8))return null;
        // A startup fit that would put the first scheduled head in the past
        // cannot be used to join a song already in progress.
        if(startup && best.epoch+chart.getFirstNoteSeconds()*1000<=last+45)return null;
        return best;
    }
    private static boolean better(Fit a,Fit b){return a.count>b.count || a.count==b.count && a.error<b.error;}

    private Fit score(List<Crossing> observed,long candidate,boolean startup){
        int count=0;boolean first=false,strong=false;
        double total=0;
        for(Crossing c:observed){
            double time=(c.at-candidate)/1000;
            int chosen=-1;double best=Double.POSITIVE_INFINITY;
            int from=lowerBound(time-.065);
            for(int i=from;i<notes.size() && notes.get(i).getTimeSeconds()<=time+.065;i++){
                if(i-from>=96)return null;
                Note note=notes.get(i);
                if(note.getType()!=c.kind)continue;
                int j=0;while(j<count && used[j]!=i)j++;
                if(j<count)continue;
                double distance=separation(c,i);
                if(distance>.06)continue;
                double cost=Math.abs(note.getTimeSeconds()-time)*1000+distance*250;
                if(cost<best){best=cost;chosen=i;}
            }
            if(chosen<0)continue;
            Note note=notes.get(chosen);used[count]=chosen;
            offsets[count++]=c.at-note.getTimeSeconds()*1000;
            total+=best;
            if(note.getTimeSeconds()<=chart.getFirstNoteSeconds()+.04)first=true;
            if(c.strong)strong=true;
        }
        // Ignore a minority of unrelated color blobs. A lone note needs
        // longer motion evidence, and it may never redirect a normal retry.
        if(count==0 || count*3<observed.size()*2 || total>count*30 || (startup && !first)
                || (count==1 && (!strong || initialSeed>=0)))return null;
        Arrays.sort(offsets,0,count);
        long origin=Math.round((offsets[(count-1)/2]+offsets[count/2])*.5);
        return new Fit(count,total/count,origin);
    }

    private int lowerBound(double time){
        int left=0,right=notes.size();
        while(left<right){
            int center=(left+right)>>>1;
            if(notes.get(center).getTimeSeconds()<time)left=center+1;
            else right=center;
        }
        return left;
    }
    private double separation(Crossing c,int index){
        Point p=anchors.get(index);
        if(p==null && !anchors.containsKey(index)){
            Note note=notes.get(index);p=chart.position(note,note.getTimeSeconds(),view,true);
            anchors.put(index,p);
        }
        if(p==null || !Float.isFinite(p.getX()) || !Float.isFinite(p.getY()))return Double.POSITIVE_INFINITY;
        return Math.hypot(p.getX()-c.x,p.getY()-c.y)/sceneHeight;
    }
    private void reset(){firstVote=-1;votes=0;}
}
