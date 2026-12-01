package br.com.duvier.renonativeraw;
import java.util.Random;
/** 0.1.14 candidate: tile merge (FFT, alignment, robust frequency merge). */
public class TileMergeTest {
 static int checks;
 public static void main(String[] args){
  // FFT round trip.
  Random r=new Random(1);float[] re=new float[256],im=new float[256],r0=new float[256];
  for(int i=0;i<256;i++){re[i]=r.nextFloat();r0[i]=re[i];}
  TileMerge.fft2(re,im,false);t(Math.abs(re[0]-sum(r0))<1e-3);TileMerge.fft2(re,im,true);
  for(int i=0;i<256;i++)t(Math.abs(re[i]-r0[i])<1e-4&&Math.abs(im[i])<1e-4);
  // Window: shifted copies at 50 % overlap sum to 1.
  for(int i=0;i<8;i++)t(Math.abs(TileMerge.WIN[i]+TileMerge.WIN[i+8]-1)<1e-6);
  // Alignment finds a known shift of a textured grey image, including per tile.
  int gw=256,gh=192;float[] a=texture(gw,gh,0,0,new Random(2)),b=texture(gw,gh,-6,10,new Random(2));
  TileMerge.Params p=new TileMerge.Params();int[] g=new int[2];int[][] off=TileMerge.align(a,b,gw,gh,p,g);
  t(g[0]==-6&&g[1]==10);int ok=0;for(int[] o:off)if(o[0]==-6&&o[1]==10)ok++;t(ok>off.length*0.9);
  // Merge of identical noiseless frames returns the reference.
  int pw=64,ph=48;float[] base=texture(pw,ph,0,0,new Random(3));float[][] same={base,base.clone(),base.clone()};
  int[][][] zero=new int[3][][];for(int z=1;z<3;z++)zero[z]=new int[((pw+15)/16)*((ph+15)/16)][2];
  float[] m=TileMerge.mergePlane(same,0,pw,ph,zero,16,1e-4,1e-6,8);double err=0;for(int i=0;i<m.length;i++)err=Math.max(err,Math.abs(m[i]-base[i]));t(err<1e-4);
  // Noisy aligned frames: noise drops close to 1/sqrt(N), detail kept.
  int N=8;float[][] noisy=new float[N][];Random nr=new Random(4);double S=0,O=4e-4;
  for(int z=0;z<N;z++){noisy[z]=new float[pw*ph];for(int i=0;i<pw*ph;i++)noisy[z][i]=base[i]+(float)(nr.nextGaussian()*Math.sqrt(O));}
  int[][][] offs=new int[N][][];for(int z=1;z<N;z++)offs[z]=new int[((pw+15)/16)*((ph+15)/16)][2];
  float[] mm=TileMerge.mergePlane(noisy,0,pw,ph,offs,16,S,O,8);
  double e0=rms(noisy[0],base),e1=rms(mm,base);t(e1<e0*.55);
  // A frame with a different scene (moved object) is mostly rejected: result stays near the reference.
  float[][] mix=new float[N][];for(int z=0;z<N;z++)mix[z]=noisy[z].clone();
  for(int z=1;z<N;z++)for(int i=0;i<pw*ph;i++)mix[z][i]+=.5f; // gross mismatch
  float[] mx=TileMerge.mergePlane(mix,0,pw,ph,offs,16,S,O,8);t(rms(mx,base)<.15);
  System.out.println(checks+" tile merge checks passed (FFT, window, alignment, identity, noise drop, mismatch rejection)");
 }
 /** Non-periodic texture: smoothed random field (same seed = same scene), shifted by (dy,dx). */
 static float[] texture(int w,int h,int dy,int dx,Random r){
  int W=w+64,H=h+64;float[] n=new float[W*H];for(int i=0;i<n.length;i++)n[i]=r.nextFloat();
  float[] s=new float[W*H];
  for(int y=2;y<H-2;y++)for(int x=2;x<W-2;x++){float v=0;for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++)v+=n[(y+j)*W+x+i];s[y*W+x]=v/25;}
  float[] a=new float[w*h];
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){int X=x-dx+32,Y=y-dy+32;a[y*w+x]=.2f+.6f*s[Y*W+X];}
  return a;
 }
 static double sum(float[] a){double s=0;for(float v:a)s+=v;return s;}
 static double rms(float[] a,float[] b){double s=0;for(int i=0;i<a.length;i++){double d=a[i]-b[i];s+=d*d;}return Math.sqrt(s/a.length);}
 static void t(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
}
