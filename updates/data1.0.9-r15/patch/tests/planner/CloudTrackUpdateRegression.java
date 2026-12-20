package io.github.phiscript.input;

import java.io.*;
import java.nio.ByteBuffer;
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
        out.writeInt(0x50544432);out.writeInt(old.length);out.writeInt(replacement.length);
        int length=Math.min(old.length-41,replacement.length-40);
        System.arraycopy(old,41,replacement,13,length);
        out.writeInt(0);out.writeInt(-13);out.write(replacement,0,13);
        out.writeInt(41);out.writeInt(length);
        out.writeInt(0);out.writeInt(-(replacement.length-length-13));
        out.write(replacement,13+length,replacement.length-length-13);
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
        for(int count:new int[]{128,8193,29998,65536}){
            byte[] base=random(29998),target=random(count),delta=mask(base,target);
            if(!Arrays.equals(target,read(new CloudTrackUpdate(data(base),base.length,data(delta),null))))
                throw new AssertionError("wrong reconstructed stream");
            for(int[] field:new int[][]{{12,-1},{12,base.length+1},{16,0},{16,Integer.MIN_VALUE},
                                       {16,count+1},{33,base.length},{37,base.length},{37,0}}){
                byte[] bad=delta.clone();
                ByteBuffer.wrap(bad).putInt(field[0],field[1]);
                rejects(base,base.length,bad);
            }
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
        System.out.println("PASS PTD2 literal, skip, copy, truncation, invalid ranges, trailing bytes and cancellation");
    }
}