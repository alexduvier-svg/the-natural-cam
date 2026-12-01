package br.com.duvier.renonativeraw;
public class BayerRowsTest {
 public static void main(String[] args){
  int[][] patterns={{0,1,1,2},{1,0,2,1},{1,2,0,1},{2,1,1,0}};
  int[] vals={1000,2000,3000};int w=12,h=10;int checks=0;
  for(int p=0;p<4;p++){
   byte[] raw=new byte[w*h*2];
   for(int y=0;y<h;y++)for(int x=0;x<w;x++){int z=vals[patterns[p][(y%2)*2+x%2]]+64,k=(y*w+x)*2;raw[k]=(byte)z;raw[k+1]=(byte)(z>>>8);}
   BayerRows a=new BayerRows(raw,w,h,p,new float[]{64,64,64,64},4064,new float[]{1,1,1,1});
   float[] prev=new float[w],mid=new float[w],next=new float[w],rgb=new float[3];
   for(int y=0;y<h;y++){a.greenRow(BayerRows.reflect(y-1,h),prev);a.greenRow(y,mid);a.greenRow(BayerRows.reflect(y+1,h),next);
    for(int x=0;x<w;x++){a.rgb(x,y,prev,mid,next,rgb);for(int c=0;c<3;c++){near(rgb[c],vals[c]/4000f);checks++;}}
   }
  }
  near(BayerRows.chromaStrength(0),.72f);near(BayerRows.chromaStrength(.1f),1);checks+=2;
  if(BayerRows.reflect(-2,12)!=2||BayerRows.reflect(12,12)!=10)throw new AssertionError("edge");checks+=2;
  System.out.println(checks+" Bayer synthetic checks passed (4 patterns, borders, color, shadow)");
 }
 static void near(float a,float b){if(!Float.isFinite(a)||Math.abs(a-b)>1e-5)throw new AssertionError(a+" != "+b);}
}
