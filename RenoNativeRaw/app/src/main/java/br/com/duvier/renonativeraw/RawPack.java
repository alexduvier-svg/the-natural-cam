package br.com.duvier.renonativeraw;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 0.1.7 (D1): copies a RAW_SENSOR plane into a tightly packed little-endian buffer, in memory.
 * Same byte layout as BurstFusion.store() in 0.1.6 wrote to disk (proved by RawPackTest).
 */
final class RawPack {
    private RawPack(){}
    static void pack(ByteBuffer plane,int rowStride,int pixelStride,int w,int h,byte[] dst){
        if(w<=0||h<=0||dst==null||dst.length!=w*h*2)throw new IllegalArgumentException("RAW shape");
        if(pixelStride<2||rowStride<w*pixelStride)throw new IllegalArgumentException("RAW stride");
        ByteBuffer b=plane.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int start=b.position(),row=w*2;
        for(int y=0;y<h;y++){
            int pos=start+y*rowStride,o=y*row;
            if(pixelStride==2){b.position(pos);b.get(dst,o,row);}
            else for(int x=0;x<w;x++){short v=b.getShort(pos+x*pixelStride);dst[o+2*x]=(byte)v;dst[o+2*x+1]=(byte)(v>>>8);}
        }
    }
}
