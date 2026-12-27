package io.github.phiscript.vision;

/** Short, allocation-free least-squares fit of distance to a judge line vs
 * capture time. All times are relative to the newest frame to avoid precision
 * loss with long uptimes. The slope is pixels per millisecond. */
public final class MotionWindow {
    private final long[] times=new long[24];
    private final double[] distances=new double[24];
    private int count;
    private long span;
    private double slope,atEnd,rms,drop;
    public int size(){return count;}
    public long span(){return span;}
    public double slope(){return slope;}
    public double distance(){return atEnd;}
    public double rms(){return rms;}
    public double drop(){return drop;}
    public void clear(){count=0;span=0;slope=atEnd=rms=drop=0;}

    public void add(long time,double distance,int horizon,double noise){
        if(count>0 && times[count-1]>=time)return;
        int remove=count==times.length?1:0;
        while(remove<count && time-times[remove]>horizon)remove++;
        if(remove>0){
            count-=remove;
            System.arraycopy(times,remove,times,0,count);
            System.arraycopy(distances,remove,distances,0,count);
        }
        times[count]=time;distances[count++]=distance;
        span=time-times[0];drop=distances[0]-distance;
        if(count==1){atEnd=distance;slope=rms=0;return;}
        int worst=fit(time,-1);
        // Suppress one segmentation glitch only when there are enough
        // remaining observations and it is isolated from their trend.
        if(count>=6 && rms>noise*.55){
            double residual=Math.abs(distances[worst]-atEnd-slope*(times[worst]-time));
            if(residual>noise*1.5 && residual>=rms*1.6)fit(time,worst);
        }
    }

    private int fit(long time,int skip){
        double sx=0,sy=0,sxx=0,sxy=0;
        int n=count-(skip<0?0:1);
        for(int i=0;i<count;i++)if(i!=skip){
            double x=times[i]-time,y=distances[i];
            sx+=x;sy+=y;sxx+=x*x;sxy+=x*y;
        }
        slope=(sxy-sx*sy/n)/(sxx-sx*sx/n);
        atEnd=(sy-slope*sx)/n;
        double squared=0,largest=-1;
        int worst=0;
        for(int i=0;i<count;i++)if(i!=skip){
            double error=distances[i]-atEnd-slope*(times[i]-time);
            squared+=error*error;
            if(Math.abs(error)>largest){largest=Math.abs(error);worst=i;}
        }
        rms=Math.sqrt(squared/n);
        return worst;
    }
}
