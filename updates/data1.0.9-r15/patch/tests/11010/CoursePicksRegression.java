package io.github.phiscript.root;
import io.github.phiscript.assets.ChartLocation;
import java.util.Map;

public final class CoursePicksRegression {
    public static void main(String[] args) {
        ChartLocation a=new ChartLocation("id","AT","bundle","a");
        ChartLocation b=new ChartLocation("id","IN","bundle","b");
        ChartLocation c=new ChartLocation("song","IN","bundle","c");
        Map<String,ChartLocation> entries=CourseSetup.unique(new ChartLocation[]{a,a,b});
        if(entries.size()!=2 || entries.values().iterator().next()!=a)throw new AssertionError("repeated difficulty");
        if(CourseSetup.unique(new ChartLocation[]{a,b,c}).size()!=3)throw new AssertionError("lost difficulty");
        try{CourseSetup.unique(new ChartLocation[]{a,null,b});throw new AssertionError("incomplete picks");}
        catch(IllegalArgumentException expected){}
        System.out.println("PASS course picks, selectable difficulties, preparation order, repeats fetched once and incomplete selections blocked");
    }
}
