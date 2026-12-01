package br.com.duvier.renonativeraw;
/** 0.1.9: tap-to-focus mapping (view -> sensor, AF region, contrast ROI) and region contrast score. */
public class TapFocusTest {
 static int checks;
 public static void main(String[] args){
  // Sensor orientation 90 (Reno tele): portrait top-left is sensor bottom-left... check all corners and center.
  eq(TapMap.toSensor(.5f,.5f,90),.5f,.5f);
  eq(TapMap.toSensor(0,0,90),0,1);   // view top-left
  eq(TapMap.toSensor(1,0,90),0,0);   // view top-right
  eq(TapMap.toSensor(0,1,90),1,1);   // view bottom-left
  eq(TapMap.toSensor(.25f,.1f,0),.25f,.1f);
  eq(TapMap.toSensor(.25f,.1f,180),.75f,.9f);
  eq(TapMap.toSensor(.25f,.1f,270),.9f,.25f);
  eq(TapMap.toSensor(Float.NaN,2,90),1,.5f);
  // Rotating back: 90 then 270 mapping of the sensor point returns the view point.
  float[] s=TapMap.toSensor(.3f,.7f,90);float[] back=TapMap.toSensor(s[0],s[1],270);eq(back,.3f,.7f);
  // AF region stays inside the active array and keeps its size at the edges.
  int[] r=TapMap.region(.5f,.5f,4096,3072,.125f);t(r[0]==1856&&r[1]==1344&&r[2]==2240&&r[3]==1728);
  r=TapMap.region(0,0,4096,3072,.125f);t(r[0]==0&&r[1]==0&&r[2]==384&&r[3]==384);
  r=TapMap.region(1,1,4096,3072,.125f);t(r[2]==4096&&r[3]==3072&&r[2]-r[0]==384);
  // Contrast ROI: centered tap reproduces the 0.1.6 center ROI.
  int[] q=TapMap.roi(.5f,.5f,192,256);t(q[0]==48&&q[1]==64&&q[2]==144&&q[3]==192);
  q=TapMap.roi(0,1,192,256);t(q[0]==0&&q[3]==256&&q[2]-q[0]==96);
  // Region score: centered ROI equals the original center score bit for bit.
  int w=192,h=256;int[] img=new int[w*h];java.util.Random rnd=new java.util.Random(5);
  for(int i=0;i<img.length;i++){int g=60+rnd.nextInt(80);img[i]=0xff000000|(g<<16)|(g<<8)|g;}
  t(PhotoMath.focusScoreAdaptive(img,w,h,1000)==PhotoMath.focusScoreAdaptiveRoi(img,w,h,1000,48,64,144,192));
  // A sharp checkerboard only in the top-left corner: the tapped ROI sees it, the center does not.
  int[] flat=new int[w*h];for(int i=0;i<flat.length;i++)flat[i]=0xff808080;
  for(int y=0;y<64;y++)for(int x=0;x<48;x++){int g=((x/4+y/4)&1)==0?30:220;flat[y*w+x]=0xff000000|(g<<16)|(g<<8)|g;}
  double center=PhotoMath.focusScoreAdaptive(flat,w,h,1000);
  int[] tl=TapMap.roi(.1f,.1f,w,h);double corner=PhotoMath.focusScoreAdaptiveRoi(flat,w,h,1000,tl[0],tl[1],tl[2],tl[3]);
  t(center==0&&corner>0.01);
  t(Double.isNaN(PhotoMath.focusScoreAdaptiveRoi(flat,w,h,1000,0,0,5,5)));
  System.out.println(checks+" tap focus checks passed (orientation, AF region, ROI, region score)");
 }
 static void eq(float[] a,float x,float y){if(Math.abs(a[0]-x)>1e-6||Math.abs(a[1]-y)>1e-6)throw new AssertionError(a[0]+","+a[1]+" != "+x+","+y);checks++;}
 static void t(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
}
