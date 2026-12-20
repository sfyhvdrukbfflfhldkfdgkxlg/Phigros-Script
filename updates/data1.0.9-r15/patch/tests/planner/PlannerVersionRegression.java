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
        if(ByteBuffer.wrap(a).getInt(4)!=5)throw new AssertionError("cache version");
        GesturePlan.decodePrepared(chart(),PROFILE,VIEW,BOUNDS,a,ID);
        int start=10+ID.length()+2;
        String policy="gesture-clearance-v10";
        if(!new String(b,start,policy.length(),"US-ASCII").equals(policy))throw new AssertionError("wrong planner policy");
        // v9 has a one-byte shorter writeUTF header payload.
        int tail=start+policy.length();
        b[tail-2]='9';
        System.arraycopy(b,tail,b,tail-1,b.length-tail);
        b=Arrays.copyOf(b,b.length-1);
        ByteBuffer header=ByteBuffer.wrap(b);
        header.putShort(start-2,(short)(header.getShort(start-2)-1));
        java.security.MessageDigest sha=java.security.MessageDigest.getInstance("SHA-256");
        sha.update(b,0,b.length-32);
        System.arraycopy(sha.digest(),0,b,b.length-32,32);
        try{
            GesturePlan.decodePrepared(chart(),PROFILE,VIEW,BOUNDS,b,ID);
            throw new AssertionError("accepted stale v9 policy with a valid checksum");
        }catch(IOException expected){ }
        ByteBuffer.wrap(a).putInt(4,4);
        try{
            GesturePlan.decodePrepared(chart(),PROFILE,VIEW,BOUNDS,a,ID);
            throw new AssertionError("v4 accepted");
        }catch(IOException expected){ }
        System.out.println("PASS deterministic v5 round trip, stale v9 policy and v4 rejection");
    }
}
