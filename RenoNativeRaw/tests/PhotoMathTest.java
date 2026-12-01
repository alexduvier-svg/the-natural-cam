package br.com.duvier.renonativeraw;
public class PhotoMathTest {
 public static void main(String[] args){
  int w=64,h=64;int[] flat=new int[w*h],edge=new int[w*h],blur=new int[w*h];
  java.util.Arrays.fill(flat,0xff606060);
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){int a=x<32?48:180,b=Math.max(48,Math.min(180,48+(x-24)*8));edge[y*w+x]=gray(a);blur[y*w+x]=gray(b);}
  if(PhotoMath.focusScore(flat,w,h)!=0)throw new AssertionError("flat");
  if(PhotoMath.focusScore(edge,w,h)<=PhotoMath.focusScore(blur,w,h))throw new AssertionError("sharp");
  if(PhotoMath.chooseFocus(new double[]{1,1.01,1.04},1)!=1)throw new AssertionError("stable");
  if(PhotoMath.chooseFocus(new double[]{1,1.01,1.3},1)!=2)throw new AssertionError("peak");
  int c=0xff503840,n=0xff404040;int q=PhotoMath.clean(c,n,n,n,n);
  if(Math.abs(PhotoMath.y(c)-PhotoMath.y(q))>1)throw new AssertionError("luma");
  if(Math.abs(((q>>>16)&255)-(q&255))>=Math.abs(((c>>>16)&255)-(c&255)))throw new AssertionError("chroma");
  if(PhotoMath.clean(n,n,n,n,n)!=n)throw new AssertionError("neutral");
  if(PhotoMath.clean(n,0xffe0e0e0,0xffe0e0e0,0xffe0e0e0,0xffe0e0e0)!=n)throw new AssertionError("edge");
  System.out.println("8 synthetic focus/chroma checks passed");
 }
 static int gray(int v){return 0xff000000|(v<<16)|(v<<8)|v;}
}
