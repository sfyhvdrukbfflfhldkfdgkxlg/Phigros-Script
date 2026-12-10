package io.github.phiscript.input;

import android.content.Context;
import io.github.phiscript.engine.*;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

public final class PlannerVersionRegression {
    static final Viewport VIEW=new Viewport(0,0,1920,1080);
    static final TouchBounds BOUNDS=new TouchBounds(0,0,1919,1079);
    static final GestureProfile PROFILE=GestureProfile.read(null);
    static final String ID=PreparedChartStore.digest(new byte[]{42});
    static Chart chart(){
        return Chart.Companion.fromNative$app_debug(Arrays.asList(
                new Note(1,3,.2,.95,.45,1,0,true,0),new Note(2,4,.5,.5,.45,1,0,true,0)),
                0,(n,t,v)->new Point(900,430),(n,t,v)->new Point(0,1));
    }
    public static void main(String[] args)throws Exception{
        io.github.phiscript.AppSettings.edges=true;
        io.github.phiscript.AppSettings.inward=true;
        TapMod.init(new Context());
        if(PreparedChartStore.PORTABLE_SETTINGS.equals(TapMod.preparationSignature())
                ||!PreparedChartStore.PORTABLE_SETTINGS.equals(TapMod.baseSignature()+"|portable1"))
            throw new AssertionError("host settings "+TapMod.preparationSignature());
        byte[] a=GesturePlan.prepareForImport(chart(),PROFILE,VIEW,BOUNDS,null).encodePrepared(ID);
        byte[] b=GesturePlan.prepareForImport(chart(),PROFILE,VIEW,BOUNDS,null).encodePrepared(ID);
        if(!Arrays.equals(a,b))throw new AssertionError("non-deterministic trajectory");
        if(ByteBuffer.wrap(a).getInt(4)!=4)throw new AssertionError("cache version");
        GesturePlan.decodePrepared(chart(),PROFILE,VIEW,BOUNDS,a,ID);
        ByteBuffer.wrap(a).putInt(4,3);
        try{
            GesturePlan.decodePrepared(chart(),PROFILE,VIEW,BOUNDS,a,ID);
            throw new AssertionError("v3 accepted");
        }catch(IOException expected){ }
        System.out.println("PASS deterministic v4 round trip and v3 rejection");
    }
}
