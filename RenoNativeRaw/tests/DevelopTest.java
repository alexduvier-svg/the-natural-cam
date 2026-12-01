package br.com.duvier.renonativeraw;
/** 0.1.10: lens shading (D4), highlight clipping (D2) and tone curve (M4) in the NATURAL development core. */
public class DevelopTest {
 static int checks;
 static final int[][] PAT={{0,1,1,2},{1,0,2,1},{1,2,0,1},{2,1,1,0}};
 public static void main(String[] args){
  shading();highlights();curve();
  System.out.println(checks+" development checks passed (shading map, highlight clip, tone curve, off = 0.1.9)");
 }
 /** RAW where every sensel of color c holds value v[c] (normalized, black 64, white 4064), times a per-pixel factor. */
 static byte[] raw(int pattern,int w,int h,float[] v,float[][] factor){
  byte[] b=new byte[w*h*2];
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){int c=PAT[pattern][(y%2)*2+x%2];float f=factor==null?1:factor[y][x];
   int z=Math.round(64+Math.min(1,v[c]*f)*4000);int k=(y*w+x)*2;b[k]=(byte)z;b[k+1]=(byte)(z>>>8);}
  return b;
 }
 static float[] at(BayerRows a,int x,int y){
  float[] prev=new float[a.w],mid=new float[a.w],next=new float[a.w],rgb=new float[3];
  a.greenRow(BayerRows.reflect(y-1,a.h),prev);a.greenRow(y,mid);a.greenRow(BayerRows.reflect(y+1,a.h),next);a.rgb(x,y,prev,mid,next,rgb);return rgb;
 }
 static void shading(){
  int w=64,h=48;
  for(int pattern=0;pattern<4;pattern++){
   // Map 3x3: 1 in the center, 2 at the corners; red channel twice as strong in the corners.
   int cols=3,rows=3;float[] grid=new float[cols*rows*4];
   for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){boolean corner=(r!=1&&c!=1);for(int ch=0;ch<4;ch++)grid[(r*cols+c)*4+ch]=corner?(ch==0?2.5f:2f):1f;}
   // Vignetted flat grey field: exactly what that map corrects.
   float[][] fac=new float[h][w];
   BayerRows probe=new BayerRows(raw(pattern,w,h,new float[]{.3f,.3f,.3f},null),w,h,pattern,new float[]{64,64,64,64},4064,new float[]{1,1,1,1});
   probe.setShading(grid,cols,rows);
   for(int y=0;y<h;y++)for(int x=0;x<w;x++){int col=probe.color(x,y);fac[y][x]=1/probe.saturation(col,x,y);}
   BayerRows a=new BayerRows(raw(pattern,w,h,new float[]{.3f,.3f,.3f},fac),w,h,pattern,new float[]{64,64,64,64},4064,new float[]{1,1,1,1});
   BayerRows off=new BayerRows(raw(pattern,w,h,new float[]{.3f,.3f,.3f},fac),w,h,pattern,new float[]{64,64,64,64},4064,new float[]{1,1,1,1});
   a.setShading(grid,cols,rows);
   float[] center=at(a,w/2,h/2),corner=at(a,2,2),cornerOff=at(off,2,2);
   for(int c=0;c<3;c++){near(center[c],.3f,.01f);near(corner[c],.3f,.02f);}
   t(cornerOff[1]<.2f); // without the map the corner stays dark (vignetting)
   // Red is corrected with the red channel of the map (2.5x), not green's.
   int rx=-1,ry=-1;for(int y=0;y<2;y++)for(int x=0;x<2;x++)if(PAT[pattern][y*2+x]==0){rx=x;ry=y;}
   t(a.saturation(0,rx,ry)>a.saturation(1,rx,ry)+.05f&&a.saturation(1,rx,ry)>1.5f);
   int cx=w/2-(w/2)%2+rx,cy=h/2-(h/2)%2+ry;near(a.saturation(0,cx,cy),1f,.1f);near(a.saturation(1,cx,cy),1f,.1f);
  }
  BayerRows b=new BayerRows(new byte[8*8*2],8,8,0,new float[]{0,0,0,0},4095,new float[]{1,1,1,1});
  try{b.setShading(new float[5],2,2);t(false);}catch(IllegalArgumentException ok){checks++;}
 }
 static void highlights(){
  int w=24,h=20;float[] gains={2f,1f,1f,1.6f};
  // Blown highlight: green clipped at the sensor, red and blue at 70 % raw -> after WB R=1.4, B=1.12 > G=1.
  float[] v={.7f,1f,.7f};
  BayerRows off=new BayerRows(raw(0,w,h,v,null),w,h,0,new float[]{64,64,64,64},4064,gains);
  float[] m=at(off,10,10);t(m[0]>m[1]+.3f&&m[2]>m[1]+.1f); // the 0.1.9 defect: magenta
  BayerRows on=new BayerRows(raw(0,w,h,v,null),w,h,0,new float[]{64,64,64,64},4064,gains);on.clipHighlights=true;
  float[] n=at(on,10,10);near(n[0],n[1],.005f);near(n[2],n[1],.005f); // neutral white
  // 0.1.11 ficha metric: saturation fraction measured before clipping (>=1 when blown, <0.9 when not).
  BayerRows tr=new BayerRows(raw(0,w,h,v,null),w,h,0,new float[]{64,64,64,64},4064,gains);tr.trackSaturation=true;tr.clipHighlights=true;at(tr,10,10);t(tr.lastFrac>=.97f);
  BayerRows tq=new BayerRows(raw(0,w,h,new float[]{.4f,.5f,.3f},null),w,h,0,new float[]{64,64,64,64},4064,gains);tq.trackSaturation=true;at(tq,10,10);t(tq.lastFrac<.9f);
  // A bright but unclipped red (green 50 %, red 45 % raw) is not touched.
  float[] v2={.45f,.5f,.2f};
  BayerRows r1=new BayerRows(raw(0,w,h,v2,null),w,h,0,new float[]{64,64,64,64},4064,gains),r2=new BayerRows(raw(0,w,h,v2,null),w,h,0,new float[]{64,64,64,64},4064,gains);r2.clipHighlights=true;
  float[] p=at(r1,10,10),q=at(r2,10,10);for(int c=0;c<3;c++)near(q[c],p[c],1e-6f);
  // Partial approach (frac 0.94): blended halfway, never brighter than before.
  float[] v3={.47f,.94f,.4f};
  BayerRows s=new BayerRows(raw(0,w,h,v3,null),w,h,0,new float[]{64,64,64,64},4064,gains);s.clipHighlights=true;
  BayerRows s0=new BayerRows(raw(0,w,h,v3,null),w,h,0,new float[]{64,64,64,64},4064,gains);
  float[] a=at(s,10,10),b=at(s0,10,10);for(int c=0;c<3;c++)t(a[c]<=b[c]+1e-6f);
 }
 static void curve(){
  float prev=-1;
  for(int i=0;i<=1000;i++){float l=i/1000f,f=l*BayerRows.curveGain(l);t(f>=prev);prev=f;}
  near(1*BayerRows.curveGain(1),1,1e-6f);near(0*BayerRows.curveGain(0),0,0);
  float mid=.18f*BayerRows.curveGain(.18f);t(mid>.18f*1.3f&&mid<.18f*1.6f); // about +0.4 to +0.6 EV in midtones
  t(BayerRows.curveGain(.9f)<BayerRows.curveGain(.1f)); // highlights compressed relative to shadows
  near(BayerRows.toneGain(.5f),1.10f/1.05f,1e-6f); // 0.1.9 curve unchanged
  // 0.1.12 Cor OPPO: black point to 0, white stays white, monotonic, shadows darker, midtones close.
  near(BayerRows.vivid(0),0,0);near(BayerRows.vivid(.05f),0,1e-6f);near(BayerRows.vivid(1),1,1e-6f);
  float pv=-1;for(int i=0;i<=255;i++){float v=BayerRows.vivid(i/255f);t(v>=pv);pv=v;}
  t(BayerRows.vivid(.2f)<.2f);t(Math.abs(BayerRows.vivid(.5f)-.5f)<.05f);
 }
 static void near(float a,float b,float tol){if(!Float.isFinite(a)||Math.abs(a-b)>tol)throw new AssertionError(a+" != "+b+" (check "+(checks+1)+")");checks++;}
 static void t(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
}
