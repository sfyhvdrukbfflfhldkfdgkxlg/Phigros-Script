package io.github.phiscript.input;

import java.io.*;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CloudTrackUpdateRegression {
    static byte[] random(int n){
        byte[] data=new byte[n];
        new Random(n).nextBytes(data);
        return data;
    }
    static DataInputStream data(byte[] b){return new DataInputStream(new ByteArrayInputStream(b));}
    static byte[] mask(byte[] old,byte[] replacement)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(bytes);
        out.writeInt(0x50544431);out.writeInt(old.length);out.writeInt(replacement.length);
        for(int i=0;i<replacement.length;i++)out.writeByte(replacement[i]^(i<old.length?old[i]:0));
        return bytes.toByteArray();
    }
    static byte[] read(CloudTrackUpdate in)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] work=new byte[16384];
        if(in.read(work,0,0)!=0)throw new AssertionError();
        out.write(in.read());
        for(int n;(n=in.read(work,7,work.length-10))!=-1;)out.write(work,7,n);
        if(in.read()!=-1||out.size()!=in.length)throw new AssertionError("wrong length");
        return out.toByteArray();
    }
    static void rejects(byte[] base,int size,byte[] delta)throws IOException{
        try{
            read(new CloudTrackUpdate(data(base),size,data(delta),null));
            throw new AssertionError("accepted malformed stream");
        }catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        for(int count:new int[]{128,8193,29998}){
            byte[] base=random(8193),target=random(count),delta=mask(base,target);
            if(!Arrays.equals(target,read(new CloudTrackUpdate(data(base),base.length,data(delta),null))))
                throw new AssertionError("wrong XOR stream");
            for(int d:new int[]{-1,1}){
                rejects(Arrays.copyOf(base,base.length+d),base.length,delta);
                rejects(base,base.length,Arrays.copyOf(delta,delta.length+d));
                rejects(base,base.length+d,delta);
            }
            AtomicBoolean stop=new AtomicBoolean();
            CloudTrackUpdate stream=new CloudTrackUpdate(data(base),base.length,data(delta),stop);
            stream.read();stop.set(true);
            try{stream.read();throw new AssertionError("cancellation");}catch(IllegalStateException expected){}
            delta[0]=0;rejects(base,base.length,delta);
        }
        System.out.println("PASS truncated, mismatched, extended, cancelled and multi-block cloud upgrades");
    }
}