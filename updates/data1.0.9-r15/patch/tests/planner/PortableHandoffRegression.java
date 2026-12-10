package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.AppSettings;
import io.github.phiscript.assets.SharedChartImport;
import io.github.phiscript.engine.*;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

public final class PortableHandoffRegression {
    private static final Viewport VIEW=new Viewport(0,0,1920,1080);
    private static final TouchBounds FULL=new TouchBounds(0,0,1919,1079);
    private static final GestureProfile PROFILE=GestureProfile.read(null);

    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    private static int handoffs(GesturePlan plan){
        Set<Integer> holds=new HashSet<>();
        int extra=0;
        for(TouchEvent event:plan.events)
            if(event.getNote().getType()==3&&!holds.add(event.getNote().getId()))extra++;
        return extra;
    }
    private static void coverage(Chart chart,GesturePlan plan,Viewport view){
        Set<Integer> ids=new HashSet<>();
        for(TouchEvent event:plan.events)
            if(event.getNote().getType()==3&&ContactPlanner.hit(event.getNote())==84208)ids.add(event.getNote().getId());
        check(ids.size()==2,"missing AT18 holds");
        for(int id:ids)for(long t=87395;t<=87460;t++){
            boolean connected=false;
            for(TouchEvent event:plan.events){
                if(event.getNote().getId()!=id||event.getStartMs()>t-8||event.getEndMs()<t+8)continue;
                try{
                    Point a=plan.preparedPoint(event,t-8,null,t-8);
                    Point b=plan.preparedPoint(event,t+8,a,t-8);
                    TapMod.segment(chart,view,a,b,t-8,t+8);
                    connected=true;break;
                }catch(TapMod.NoSafePoint ignored){}
            }
            check(connected,"disconnected AT18 hold "+id+" at "+t);
        }
    }
    public static void main(String[] args)throws Exception{
        AppSettings.edges=AppSettings.inward=true;
        TapMod.init(new Context());
        byte[] json=Files.readAllBytes(Paths.get(args[0]));
        String text=new String(json,StandardCharsets.UTF_8),key=PreparedChartStore.digest(json);
        Chart chart=SharedChartImport.parseJson(text);
        check(chart.getNotes().size()==2026&&BlockAreaSet.count(chart)==160,"expected Desultory Signals AT18");
        TapMod.begin(chart);
        GesturePlan routes=ContactPlanner.build(chart,VIEW,FULL,PROFILE);
        PreparedTrajectory tracks=PreparedTrajectory.prepare(chart,routes,PROFILE,VIEW,FULL,null);
        GesturePlan geometry=tracks.finishGeometry(chart,routes,null);
        int overlap=handoffs(geometry);
        check(overlap>0,"missing authored overlap");
        byte[] encoded=PreparedTrajectory.encodePortable(geometry,tracks,key);
        PlaybackArchive archive=PlaybackArchive.compile(chart,VIEW,encoded.length);
        Chart timeline=archive.chart();
        GesturePlan installed=PreparedTrajectory.readCloud(timeline,PROFILE,VIEW,FULL,new ByteArrayInputStream(encoded),encoded.length,key,VIEW,FULL,null);
        GesturePlan local=GesturePlan.prepareForImport(chart,PROFILE,VIEW,FULL,null);
        byte[] localBytes=local.encodePrepared(key),installedBytes=installed.encodePrepared(key);
        check(handoffs(installed)==overlap&&handoffs(local)==overlap,"handoff count mismatch");
        check(Arrays.equals(localBytes,installedBytes),"cloud and source device bytes differ");
        GesturePlan reopened=GesturePlan.decodePrepared(timeline,PROFILE,VIEW,FULL,installedBytes,key);
        check(Arrays.equals(installedBytes,reopened.encodePrepared(key)),"double device variation on reopen");
        coverage(timeline,reopened,VIEW);
        Viewport phone=new Viewport(304,0,2560,1440);
        TouchBounds safe=new TouchBounds(304,48,2863,1375);
        GesturePlan projected=PreparedTrajectory.readCloud(timeline,PROFILE,VIEW,FULL,new ByteArrayInputStream(encoded),encoded.length,key,phone,safe,null);
        coverage(timeline,projected,phone);
        System.out.println("PASS AT18 portable/source exact bytes with default variation; "+overlap+
                " overlapping holds, "+installed.events.size()+" events, "+installed.preparedSampleCount()+
                " samples; 132 replay-indexed 16-ms hold windows at reference and phone geometry");
    }
}
