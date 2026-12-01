package br.com.duvier.renonativeraw;
import java.io.*;
import java.nio.*;
import java.util.Random;
/** 0.1.7: the in-memory RAW copy must be byte-identical to what 0.1.6 wrote to disk, so fusion input is unchanged. */
public class RawPackTest {
 public static void main(String[] args)throws Exception{
  int checks=0;Random rnd=new Random(17);
  int[][] cases={{64,48,128,2,0},{64,48,160,2,6},{30,20,60,2,0},{32,16,128,4,4},{4096/16,3072/16,4096/16*2+96,2,0}};
  for(int[] c:cases){
   int w=c[0],h=c[1],row=c[2],pix=c[3],start=c[4];
   ByteBuffer plane=ByteBuffer.allocate(start+row*h+16);
   for(int i=0;i<plane.capacity();i++)plane.put(i,(byte)rnd.nextInt(256));
   plane.position(start);
   byte[] legacy=legacy(plane,row,pix,w,h);
   byte[] now=new byte[w*h*2];RawPack.pack(plane,row,pix,w,h,now);
   if(!java.util.Arrays.equals(legacy,now))throw new AssertionError("bytes differ "+w+"x"+h+" row="+row+" pix="+pix);checks++;
   if(plane.position()!=start)throw new AssertionError("source position moved");checks++;
   // Fusion reference choice: identical bytes -> identical thumbnail and sharpness.
   if(w%8==0&&h%8==0){
    float[] a=RawThumb.rawThumb(legacy,w,h),b=RawThumb.rawThumb(now,w,h);
    if(!java.util.Arrays.equals(a,b)||RawThumb.sharpness(a,w/8,h/8)!=RawThumb.sharpness(b,w/8,h/8))throw new AssertionError("thumb");checks++;
   }
  }
  // Values are little-endian 16-bit sensels, as DngCreator/fusion read them.
  ByteBuffer one=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);one.putShort(0,(short)1023);one.putShort(2,(short)4095);one.putShort(4,(short)64);one.putShort(6,(short)0);
  byte[] d=new byte[8];RawPack.pack(one,4,2,2,2,d);
  if(((d[2]&255)|((d[3]&255)<<8))!=4095||((d[0]&255)|((d[1]&255)<<8))!=1023)throw new AssertionError("endian");checks++;
  try{RawPack.pack(one,2,2,2,2,d);throw new AssertionError("stride accepted");}catch(IllegalArgumentException ok){checks++;}
  try{RawPack.pack(one,4,2,2,2,new byte[6]);throw new AssertionError("shape accepted");}catch(IllegalArgumentException ok){checks++;}
  // Flat field: thumbnail mean equals the value and sharpness is zero; a vertical edge raises it.
  int w=64,h=64;byte[] flat=new byte[w*h*2];for(int p=0;p<w*h;p++){flat[2*p]=(byte)200;}
  float[] t=RawThumb.rawThumb(flat,w,h);for(float v:t)if(v!=200)throw new AssertionError("flat thumb");checks++;
  if(RawThumb.sharpness(t,8,8)!=0)throw new AssertionError("flat sharp");checks++;
  byte[] edge=flat.clone();for(int y=0;y<h;y++)for(int x=w/2;x<w;x++){int p=y*w+x;edge[2*p]=(byte)(1000&255);edge[2*p+1]=(byte)(1000>>>8);}
  if(!(RawThumb.sharpness(RawThumb.rawThumb(edge,w,h),8,8)>0))throw new AssertionError("edge sharp");checks++;
  System.out.println(checks+" RAW pack checks passed (byte-identical to 0.1.6 store, strides, endian, thumbnail)");
 }
 /** Exact packing loop of BurstFusion.store() in 0.1.6, writing to a stream as it did to the cache file. */
 static byte[] legacy(ByteBuffer src,int row,int pixel,int width,int height)throws IOException{
  ByteBuffer b=src.duplicate().order(ByteOrder.LITTLE_ENDIAN);int start=b.position();
  byte[] packed=new byte[width*2];ByteArrayOutputStream out=new ByteArrayOutputStream();
  for(int y=0;y<height;y++){
   int pos=start+y*row;
   if(pixel==2){b.position(pos);b.get(packed);}else for(int x=0;x<width;x++){short v=b.getShort(pos+x*pixel);packed[2*x]=(byte)v;packed[2*x+1]=(byte)(v>>>8);}
   out.write(packed);
  }
  return out.toByteArray();
 }
}
