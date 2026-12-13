package io.github.phiscript.input;

import io.github.phiscript.engine.BlockAreaSet;
import io.github.phiscript.engine.Chart;
import io.github.phiscript.engine.Point;
import io.github.phiscript.engine.Viewport;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Optional device-only safety bounds. Each nonzero cell proves an entire
 * square clear from one chart millisecond through the next, including both
 * clock guards and Android pixel rounding. Unproven cells use the exact sweep. */
final class DispatchClearance {
    static final int HOLD_LEAD_MS=18;
    private static final int[] RADII={0,2,6,16,40};
    private static final int LEADING=8;
    private DispatchClearance(){}

    static boolean valid(int code){
        return code==0 || code>0 && code<16 && (code&7)>0 && (code&7)<RADII.length;
    }

    static byte[] prepare(Chart chart,Viewport view,int start,float[] x,float[] y,boolean hold,AtomicBoolean cancel){
        int back=TapMod.noiseLookBackMs(),ahead=TapMod.noiseLookAheadMs();
        if(!TapMod.avoids(chart)||!BlockAreaSet.overlaps(chart,(long)start-back,(long)start+x.length+ahead))return null;
        byte[] out=new byte[x.length];
        for(int from=0;from<x.length;from+=24){
            PreparedTrajectory.cancelled(cancel);
            int end=Math.min(from+24,x.length);
            if(!BlockAreaSet.overlaps(chart,(long)start+from-back,(long)start+end+ahead))continue;
            if(!fill(chart,view,start,x,y,hold,from,end,back,ahead,out)){
                // Narrow passages may only be provable over part of the block.
                for(int i=from;i<end;i+=6)fill(chart,view,start,x,y,hold,i,Math.min(i+6,end),back,ahead,out);
            }
        }
        return out;
    }

    private static boolean fill(Chart chart,Viewport view,int start,float[] x,float[] y,boolean hold,
            int from,int end,int back,int ahead,byte[] out){
        int lead=hold?HOLD_LEAD_MS:0;
        int k=Math.min(from+lead,x.length-1);
        float minX=x[k],minY=y[k],maxX=x[k],maxY=y[k];
        for(int j=from;j<end;j++){
            int pos=Math.min(j+lead,x.length-1);
            if(!Float.isFinite(x[j])||!Float.isFinite(x[pos]))return false;
            minX=Math.min(minX,x[pos]);maxX=Math.max(maxX,x[pos]);
            minY=Math.min(minY,y[pos]);maxY=Math.max(maxY,y[pos]);
        }
        double lo=((long)start+from-back)/1000.,hi=((long)start+end+ahead)/1000.;
        // Start with a modest region for common short moves. Subdivide a
        // changing path if a wider window would reach the moving wall.
        for(int level=4;level>=1;level--){
            int r=RADII[level];
            if(!BlockAreaSet.mayTouchPath(chart,view,
                    new Point(Math.nextDown(minX-r),Math.nextDown(minY-r)),
                    new Point(Math.nextUp(maxX+r),Math.nextUp(maxY+r)),lo,hi)){
                Arrays.fill(out,from,end,(byte)(level|(hold?LEADING:0)));
                return true;
            }
        }
        return false;
    }

    static boolean covers(byte[] cells,float[] x,float[] y,int start,long from,long to,List<Point> path){
        if(cells==null||from<start||to<from||to>=(long)start+x.length||path.isEmpty())return false;
        float minX=Float.POSITIVE_INFINITY,minY=Float.POSITIVE_INFINITY;
        float maxX=Float.NEGATIVE_INFINITY,maxY=Float.NEGATIVE_INFINITY;
        for(int i=0;i<path.size();i++){
            Point p=path.get(i);
            minX=Math.min(minX,p.getX());maxX=Math.max(maxX,p.getX());
            minY=Math.min(minY,p.getY());maxY=Math.max(maxY,p.getY());
        }
        // Check all vertices for every interval. Convexity then covers the
        // Android arc independent of how it apportions the wall duration.
        for(int i=(int)(from-start);i<=(int)(to-start);i++){
            int code=cells[i];
            if(code==0)return false;
            int j=(code&LEADING)==0?i:Math.min(x.length-1,i+HOLD_LEAD_MS);
            double r=RADII[code&7];
            if(!(minX>=x[j]-r && maxX<=x[j]+r && minY>=y[j]-r && maxY<=y[j]+r))return false;
        }
        return true;
    }
}
