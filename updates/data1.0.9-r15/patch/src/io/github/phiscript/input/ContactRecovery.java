package io.github.phiscript.input;

import io.github.phiscript.engine.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Import-only. A lift forced by a mask turns a hold continuation into a new click. */
final class ContactRecovery {
    private final Chart chart;
    private final Viewport view;
    private final TouchBounds bounds;
    private final AtomicBoolean cancel;
    private final double headLimit;
    private final TreeMap<Long,List<Note>> heads=new TreeMap<>();

    ContactRecovery(Chart chart,Viewport view,TouchBounds bounds,AtomicBoolean cancel){
        this.chart=chart;this.view=view;this.bounds=bounds;this.cancel=cancel;
        headLimit=view.getWidth()*.119+2;
        for(Note n:chart.getNotes())if(n.getType()==1||n.getType()==3)
            heads.computeIfAbsent(ContactPlanner.hit(n),k->new ArrayList<>()).add(n);
    }
    private ContactPlanner.Band strip(Note note,long when){
        double s=Math.max(0,when)/1000.;
        return new ContactPlanner.Band(chart.position(note,s,view,false),chart.judgeNormal(note,s,view));
    }
    private List<ContactPlanner.Band> upcoming(Note owner,int at){
        List<ContactPlanner.Band> result=new ArrayList<>();
        int delay=ContactVariation.MAX_DELAY_MS;
        for(List<Note> group:heads.subMap((long)at-12,true,(long)at+180+delay,true).values())
            for(Note n:group)if(n!=owner){
                PreparedTrajectory.cancelled(cancel);
                // A malformed chart can have thousands of simultaneous heads.
                // Decline the optional change without dropping any constraints.
                if(result.size()>=512)return null;
                for(int k=0;k<=delay+8;k+=4)result.add(strip(n,(long)at+k));
            }
        return result;
    }
    private boolean clearOfHeads(Point p,List<ContactPlanner.Band> others){
        double drift=view.getHeight()*ContactVariation.MAX_DRIFT_PERMILLE/1000.;
        for(ContactPlanner.Band b:others)
            if(b.magnitude>1e-7&&b.distance(p)<=headLimit+drift*Math.abs(b.direction.getX())/b.magnitude)return false;
        return true;
    }

    // A moving mask can cover the entire normal lane for the lifetime of
    // an isolated tap. Try a short press inside the Perfect window only
    // when there was no valid sample at all. Reserve room for drift,
    // device-pixel rounding and an extra margin around the full touch.
    static final int TAP_MS=16;
    Point[] recoverTap(Note note,int at){
        ContactPlanner.Band lane=strip(note,at);
        if(lane.center==null||!(lane.magnitude>1e-7))return null;
        double nx=lane.direction.getX()/lane.magnitude,ny=lane.direction.getY()/lane.magnitude;
        double escape=TapMod.escapePixels(view);
        double reach=view.getWidth()*.1165-view.getHeight()*ContactVariation.MAX_DRIFT_PERMILLE/1000.*Math.abs(nx);
        List<ContactPlanner.Band> others=upcoming(note,at);
        if(others==null)return null;
        double edge=Math.max(3,view.getHeight()/270.);
        for(int col=0;col<=16;col++){
            PreparedTrajectory.cancelled(cancel);
            double cross=col==0?0:((col&1)==0?-1:1)*((col+1)/2)*reach/8;
            for(int row=0;row<=16;row++){
                double along=row==0?0:((row&1)==0?-1:1)*((row+1)/2)*view.getHeight()*.2;
                Point p=new Point(bounds.x((float)(lane.center.getX()+nx*along+ny*cross)),
                        bounds.y((float)(lane.center.getY()+ny*along-nx*cross)));
                if(lane.distance(p)>reach+.01||!clearOfHeads(p,others)
                        ||Math.hypot(p.getX()-lane.center.getX(),p.getY()-lane.center.getY())>escape)continue;
                if(!TapMod.clearAt(chart,view,p,at/1000.))continue;
                // Keep the press stationary when possible. If a moving wall
                // catches its tail, allow a slow retreat into the opening.
                for(int retreat=0;retreat<=1;retreat++)try{
                    double shift=retreat*Math.copySign(view.getHeight()/108.,cross);
                    Point end=new Point(bounds.x((float)(p.getX()+ny*shift)),bounds.y((float)(p.getY()-nx*shift)));
                    if(Math.hypot(end.getX()-lane.center.getX(),end.getY()-lane.center.getY())>escape)continue;
                    TapMod.segment(chart,view,p,end,at,at+TAP_MS);
                    for(int d=0;d<4;d++){
                        Point guard=new Point((float)(p.getX()+(d==0?edge:d==1?-edge:0)),
                                (float)(p.getY()+(d==2?edge:d==3?-edge:0)));
                        Point endGuard=new Point(end.getX()+(guard.getX()-p.getX()),end.getY()+(guard.getY()-p.getY()));
                        TapMod.segment(chart,view,guard,endGuard,at,at+TAP_MS);
                    }
                    boolean covered=true;
                    for(int k=1;k<=ContactVariation.MAX_DELAY_MS;k++){
                        if(strip(note,at+k).distance(p)>reach+.01){covered=false;break;}
                    }
                    if(covered)return new Point[]{p,end};
                }catch(TapMod.NoSafePoint blocked){/* test the next opening */}
            }
        }
        return null;
    }

    static final int REJOIN_MS=24;
    boolean protectRestart(Note note,int at,float[] x,float[] y,int index){
        List<ContactPlanner.Band> others=upcoming(note,at);
        Point down=new Point(x[index],y[index]);
        if(others==null||others.isEmpty()||clearOfHeads(down,others))return false;
        ContactPlanner.Band lane=strip(note,at);
        if(lane.center==null||!(lane.magnitude>1e-7))return false;
        double nx=lane.direction.getX()/lane.magnitude,ny=lane.direction.getY()/lane.magnitude;
        double stride=Math.max(4,view.getHeight()/64.),max=Math.min(TapMod.escapePixels(view),view.getWidth()*.32);
        float headX=bounds.x(lane.center.getX()),headY=bounds.y(lane.center.getY());
        for(int m=1;m*stride<=max;m++){
            PreparedTrajectory.cancelled(cancel);
            for(int side=-1;side<=1;side+=2){
                double step=side*stride*m;
                Point p=new Point(bounds.x((float)(down.getX()+nx*step)),bounds.y((float)(down.getY()+ny*step)));
                if(Math.hypot(p.getX()-headX,p.getY()-headY)>TapMod.escapePixels(view)
                        ||lane.distance(p)>ContactPlanner.radius(view)||!clearOfHeads(p,others)
                        ||BlockAreaSet.nearNoise(chart,view,p,at/1000.))continue;
                // Keep the first eight milliseconds still, then rejoin the
                // existing contact. Commit only if every new link is clear.
                Point[] path=new Point[REJOIN_MS+1];
                Point last=p;
                boolean safe=true;
                try{
                    for(int k=0;k<=REJOIN_MS;k++){
                        float factor=Math.max(0,k-8)/16f;
                        Point next=k==REJOIN_MS?new Point(x[index+k],y[index+k]):
                            new Point(p.getX()+(x[index+k]-p.getX())*factor,p.getY()+(y[index+k]-p.getY())*factor);
                        if(strip(note,at+k).distance(next)>ContactPlanner.radius(view)
                                ||k<9&&BlockAreaSet.nearNoise(chart,view,next,(at+k)/1000.)){
                            safe=false;break;
                        }
                        TapMod.segment(chart,view,last,next,at+Math.max(0,k-1),at+k);
                        path[k]=next;last=next;
                    }
                }catch(TapMod.NoSafePoint blocked){safe=false;}
                if(!safe)continue;
                for(int k=0;k<REJOIN_MS;k++){
                    x[index+k]=path[k].getX();y[index+k]=path[k].getY();
                }
                return true;
            }
        }
        return false;
    }
}
