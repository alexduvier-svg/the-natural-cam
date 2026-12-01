package br.com.duvier.renonativeraw;
import java.util.Random;
/** 0.1.12: light RAW cleaning per CFA plane, following the sensor noise model. */
public class BayerDenoiseTest {
 static int checks;
 static final int[] CFA={2,1,1,0};
 static final double[] NOISE={6.7e-4,3.4e-7,1.2e-3,3.0e-7,1.1e-3,4.6e-7};
 public static void main(String[] args){
  int w=96,h=72;float black=4096,white=65472;
  // Off = identity.
  byte[] a=field(w,h,new float[]{.3f,.3f,.3f},null,1,new Random(1)),b=a.clone();
  BayerDenoise.apply(b,w,h,CFA,black,white,NOISE,1,BayerDenoise.OFF);t(java.util.Arrays.equals(a,b));
  // Flat noisy field (single-frame noise): noise drops, mean stays, per plane.
  byte[] f=field(w,h,new float[]{.2f,.3f,.15f},null,1,new Random(2)),g=f.clone();
  BayerDenoise.apply(g,w,h,CFA,black,white,NOISE,1,BayerDenoise.LIGHT);
  for(int p=0;p<4;p++){double[] s0=stats(f,w,h,p,black,white),s1=stats(g,w,h,p,black,white);
   t(Math.abs(s1[0]-s0[0])<.002);t(s1[1]<s0[1]*.85);t(s1[1]>s0[1]*.3);} // lighter, not wiped out
  // Planes do not mix: a field with very different R, G, B keeps each plane's level.
  for(int p=0;p<4;p++){double m=stats(g,w,h,p,black,white)[0];int c=CFA[p];t(Math.abs(m-new float[]{.2f,.3f,.15f}[c])<.01);}
  // Edges survive: a step of 0.25 -> 0.5 keeps its contrast.
  float[][] step=new float[h][w];for(int y=0;y<h;y++)for(int x=0;x<w;x++)step[y][x]=x<w/2?1f:2f;
  byte[] e=field(w,h,new float[]{.25f,.25f,.25f},step,1,new Random(3)),e2=e.clone();
  BayerDenoise.apply(e2,w,h,CFA,black,white,NOISE,1,BayerDenoise.LIGHT);
  t(edge(e2,w,h,black,white)>.97*edge(e,w,h,black,white));
  // After averaging 16 frames the model expects 4x less noise, so the same field is touched much less.
  byte[] q=f.clone();BayerDenoise.apply(q,w,h,CFA,black,white,NOISE,16,BayerDenoise.LIGHT);
  t(diff(q,f)<diff(g,f)*.5);
  try{BayerDenoise.apply(new byte[10],w,h,CFA,black,white,NOISE,1,BayerDenoise.LIGHT);t(false);}catch(IllegalArgumentException ok){checks++;}
  System.out.println(checks+" RAW cleaning checks passed (off=identity, per-plane noise drop, mean kept, planes separate, edges, frame-aware)");
 }
 static byte[] field(int w,int h,float[] v,float[][] fac,int frames,Random r){
  byte[] d=new byte[w*h*2];
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){int c=CFA[(y%2)*2+x%2];double s=v[c]*(fac==null?1:fac[y][x]);
   double sigma=Math.sqrt(NOISE[2*c]*s+NOISE[2*c+1])/Math.sqrt(frames);double val=s+r.nextGaussian()*sigma;
   int z=(int)Math.round(4096+Math.max(0,Math.min(1,val))*(65472-4096));int k=(y*w+x)*2;d[k]=(byte)z;d[k+1]=(byte)(z>>>8);}
  return d;
 }
 static int get(byte[] d,int w,int x,int y){int k=(y*w+x)*2;return (d[k]&255)|((d[k+1]&255)<<8);}
 static double[] stats(byte[] d,int w,int h,int p,float black,float white){double s=0,s2=0;int n=0;
  for(int y=p/2+4;y<h-4;y+=2)for(int x=p%2+4;x<w-4;x+=2){double v=(get(d,w,x,y)-black)/(white-black);s+=v;s2+=v*v;n++;}
  double m=s/n;return new double[]{m,Math.sqrt(Math.max(0,s2/n-m*m))};}
 static double edge(byte[] d,int w,int h,float black,float white){double l=0,r=0;int n=0;for(int y=4;y<h-4;y++){for(int x=w/2-14;x<w/2-6;x++)l+=get(d,w,x,y);for(int x=w/2+6;x<w/2+14;x++)r+=get(d,w,x,y);n+=8;}return (r-l)/n/(white-black);}
 static double diff(byte[] a,byte[] b){double s=0;for(int i=0;i<a.length;i+=2){int x=(a[i]&255)|((a[i+1]&255)<<8),y=(b[i]&255)|((b[i+1]&255)<<8);s+=Math.abs(x-y);}return s;}
 static void t(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
}
