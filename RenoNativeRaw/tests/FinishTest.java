package br.com.duvier.renonativeraw;
import java.util.Random;
/** 0.1.11: JPEG finishing (noise cleaning, sharpening). The DNG never goes through this code. */
public class FinishTest {
 static int checks;
 public static void main(String[] args){
  int w=160,h=120;
  // Off = identity, bit for bit.
  int[] img=scene(w,h,3f,new Random(1));int[] out=run(img,w,h,Finish.NR_OFF,false);t(java.util.Arrays.equals(img,out));
  // Noise estimate on a flat field with known noise.
  int[] flat=flat(w,h,120,3f,new Random(2));float est=Finish.estimateNoise(rows(flat,w),w,h);t(est>2.2f&&est<3.8f);
  int[] flat6=flat(w,h,120,6f,new Random(3));float est6=Finish.estimateNoise(rows(flat6,w),w,h);t(est6>est*1.5f);
  // Cleaning lowers noise on a flat field and keeps the mean.
  double s0=std(flat,w,h),m0=mean(flat,w,h);
  int[] light=run(flat,w,h,Finish.NR_LIGHT,false),strong=run(flat,w,h,Finish.NR_STRONG,false);
  double sl=std(light,w,h),ss=std(strong,w,h);
  t(sl<s0*.75);t(ss<s0*.5);t(ss<sl);t(Math.abs(mean(light,w,h)-m0)<.5);t(Math.abs(mean(strong,w,h)-m0)<.5);
  // Cleaning keeps a strong edge (step 60 -> 180 with noise 3): edge contrast stays above 95 %.
  int[] step=stepImg(w,h,60,180,3f,new Random(4));int[] cs=run(step,w,h,Finish.NR_STRONG,false);
  t(edge(cs,w,h)>.95*edge(step,w,h));
  // Sharpening: steeper edge, no halo beyond the original range, flat noise barely amplified.
  int[] soft=blurStep(w,h,60,180);int[] sh=run(soft,w,h,Finish.NR_OFF,true);
  t(acutance(sh,w,h)>acutance(soft,w,h)*1.12);
  // Strong sharpening is stronger than normal, still bounded (20 % of the local range).
  int[] st=run(soft,w,h,Finish.NR_OFF,Finish.SHARP_STRONG);t(acutance(st,w,h)>acutance(sh,w,h)*1.05);int[] mm3=minmax(st,w,h),ms=minmax(soft,w,h);t(mm3[0]>=ms[0]-30&&mm3[1]<=ms[1]+30);
  int[] mm=minmax(soft,w,h),mm2=minmax(sh,w,h);t(mm2[0]>=mm[0]&&mm2[1]<=mm[1]);
  // Sharpening alone adds at most 25 % to flat noise; with light cleaning the result is below the original.
  t(std(run(flat,w,h,Finish.NR_OFF,true),w,h)<s0*1.25);t(std(run(flat,w,h,Finish.NR_LIGHT,true),w,h)<s0*.8);
  // Chroma kept: R-G and B-G differences unchanged away from clipping.
  int[] col=colored(w,h,new Random(5));int[] cc=run(col,w,h,Finish.NR_STRONG,true);
  int bad=0;for(int i=0;i<col.length;i++){int a=col[i],b=cc[i];if(((a>>>16)&255)-((a>>>8)&255)!=((b>>>16)&255)-((b>>>8)&255)||(a&255)-((a>>>8)&255)!=(b&255)-((b>>>8)&255))bad++;}
  t(bad==0);
  System.out.println(checks+" finishing checks passed (off=identity, noise estimate, cleaning, edges, sharpening without halos, chroma kept)");
 }
 static int[] run(int[] img,int w,int h,int nr,boolean sharpen){return run(img,w,h,nr,sharpen?Finish.SHARP_NORMAL:Finish.SHARP_OFF);}
 static int[] run(int[] img,int w,int h,int nr,int sharpen){int[] out=new int[w*h];Finish.apply(rows(img,w),(y,r)->System.arraycopy(r,0,out,y*w,w),w,h,nr,sharpen);return out;}
 static Finish.Rows rows(int[] img,int w){return (y,r)->System.arraycopy(img,y*w,r,0,w);}
 static int px(int v){v=Math.max(0,Math.min(255,v));return 0xff000000|(v<<16)|(v<<8)|v;}
 static int[] flat(int w,int h,int v,float s,Random r){int[] a=new int[w*h];for(int i=0;i<a.length;i++)a[i]=px(Math.round(v+(float)r.nextGaussian()*s));return a;}
 static int[] scene(int w,int h,float s,Random r){int[] a=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++)a[y*w+x]=px(Math.round((x<w/2?70:170)+(y%20<10?10:0)+(float)r.nextGaussian()*s));return a;}
 static int[] stepImg(int w,int h,int lo,int hi,float s,Random r){int[] a=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++)a[y*w+x]=px(Math.round((x<w/2?lo:hi)+(float)r.nextGaussian()*s));return a;}
 static int[] blurStep(int w,int h,int lo,int hi){int[] a=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++){double t=1/(1+Math.exp(-(x-w/2+.5)/1.5));a[y*w+x]=px((int)Math.round(lo+(hi-lo)*t));}return a;}
 static int[] colored(int w,int h,Random r){int[] a=new int[w*h];for(int i=0;i<a.length;i++){int g=90+(int)(r.nextGaussian()*4)+(i%w<w/2?0:50);a[i]=0xff000000|((g+30)<<16)|(g<<8)|(g-25);}return a;}
 static double mean(int[] a,int w,int h){double s=0;int n=0;for(int y=4;y<h-4;y++)for(int x=4;x<w-4;x++){s+=a[y*w+x]&255;n++;}return s/n;}
 static double std(int[] a,int w,int h){double m=mean(a,w,h),s=0;int n=0;for(int y=4;y<h-4;y++)for(int x=4;x<w-4;x++){double d=(a[y*w+x]&255)-m;s+=d*d;n++;}return Math.sqrt(s/n);}
 static double edge(int[] a,int w,int h){double l=0,r=0;int n=0;for(int y=4;y<h-4;y++){for(int x=w/2-12;x<w/2-4;x++)l+=a[y*w+x]&255;for(int x=w/2+4;x<w/2+12;x++)r+=a[y*w+x]&255;n+=8;}return (r-l)/n;}
 /** Acutance: energy of the horizontal gradient across the edge. */
 static double acutance(int[] a,int w,int h){double s=0;for(int y=4;y<h-4;y++)for(int x=w/2-10;x<w/2+10;x++){double d=(a[y*w+x+1]&255)-(a[y*w+x]&255);s+=d*d;}return s;}
 static int[] minmax(int[] a,int w,int h){int lo=255,hi=0;for(int y=0;y<h;y++)for(int x=0;x<w;x++){int v=a[y*w+x]&255;lo=Math.min(lo,v);hi=Math.max(hi,v);}return new int[]{lo,hi};}
 static void t(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
}
