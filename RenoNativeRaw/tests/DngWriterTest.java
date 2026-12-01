package br.com.duvier.renonativeraw;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
/** 0.1.12: own 16-bit DNG writer, read back with an independent minimal TIFF reader. */
public class DngWriterTest {
 static int checks;
 public static void main(String[] args)throws Exception{
  int w=16,h=12;byte[] data=new byte[w*h*2];
  for(int i=0;i<w*h;i++){int v=4096+i*97;data[2*i]=(byte)v;data[2*i+1]=(byte)(v>>>8);}
  DngWriter.Info in=new DngWriter.Info();
  in.width=w;in.height=h;in.cfa=new int[]{2,1,1,0};in.black=new float[]{4096,4096,4096,4096};in.white=65472;in.orientation=6;in.iso=2000;
  in.colorMatrix1=new double[]{.8706,-.1816,-.0954,-.3709,1.3,.1218,-.099,.322,.5495};in.colorMatrix2=new double[]{1.1583,-.3832,-.0279,-.3631,1.4147,.2128,-.0196,.2521,.7538};
  in.forwardMatrix1=new double[]{.6731,.195,.096,.2762,.8182,-.0944,.0217,-.2325,1.036};in.forwardMatrix2=in.forwardMatrix1.clone();
  in.asShotNeutral=new double[]{.598830,1,.618357};in.noiseProfile=new double[]{6.7e-4,3.4e-7,1.2e-3,3.0e-7,1.1e-3,4.6e-7};
  in.exposureSeconds=.019999201;in.fNumber=2.8;in.focalLength=12.19;in.make="OPPO";in.model="CPH2863";in.uniqueModel="CPH2863-OPPO-OPPO";in.software="test";in.dateTime="2026:12:01 09:46:06";in.description="fusion 16 frames";
  in.cropWidth=w-16<1?w:w-16;in.cropOriginX=0;in.cropOriginY=0;in.cropWidth=w;in.cropHeight=h;
  float[] g=new float[3*3*4];for(int i=0;i<g.length;i++)g[i]=1+i*.01f;
  in.opcodeList2=DngWriter.gainMaps(g,3,3,in.cfa,w,h);
  ByteArrayOutputStream bo=new ByteArrayOutputStream();DngWriter.write(bo,in,data);byte[] f=bo.toByteArray();
  ByteBuffer b=ByteBuffer.wrap(f).order(ByteOrder.LITTLE_ENDIAN);
  t(f[0]=='I'&&f[1]=='I'&&b.getShort(2)==42&&b.getInt(4)==8);
  int n=b.getShort(8)&0xffff;Map<Integer,int[]> tags=new LinkedHashMap<>();int prev=-1;
  for(int i=0;i<n;i++){int o=10+12*i;int id=b.getShort(o)&0xffff,type=b.getShort(o+2),cnt=b.getInt(o+4),val=b.getInt(o+8);t(id>prev);prev=id;tags.put(id,new int[]{type,cnt,val,o+8});}
  t(b.getInt(10+12*n)==0); // single IFD
  // Required DNG tags, with the 16-bit scale.
  for(int id:new int[]{254,256,257,258,259,262,273,277,278,279,33421,33422,50706,50708,50714,50717,50721,50728,50829,51009,51041})t(tags.containsKey(id));
  t(tags.get(256)[2]==w&&tags.get(257)[2]==h&&(tags.get(258)[2]&0xffff)==16&&(tags.get(262)[2]&0xffff)==32803);
  t(tags.get(50717)[2]==65472);
  int[] bl=tags.get(50714);for(int k=0;k<4;k++)t(b.getInt(bl[2]+8*k)/(double)b.getInt(bl[2]+8*k+4)==4096.0);
  // Every out-of-line value starts on a word boundary and lies inside the file.
  for(int[] v:tags.values()){int size=v[1]*new int[]{0,1,1,2,4,8,1,1,2,4,8,4,8}[v[0]];if(size>4){t(v[2]%2==0);t(v[2]+size<=f.length);}}
  // Image data round trip.
  int so=tags.get(273)[2];t(so%2==0&&tags.get(279)[2]==w*h*2&&so+w*h*2==f.length);
  t(Arrays.equals(Arrays.copyOfRange(f,so,so+w*h*2),data));
  // CFA pattern, orientation, neutral and color matrix values.
  t(f[tags.get(33422)[3]]==2&&f[tags.get(33422)[3]+3]==0);
  t((tags.get(274)[2]&0xffff)==6);
  int[] an=tags.get(50728);t(Math.abs(b.getInt(an[2]+8)/(double)b.getInt(an[2]+12)-1)<1e-9);
  int[] cm=tags.get(50721);t(Math.abs(b.getInt(cm[2]+8*4)/(double)b.getInt(cm[2]+8*4+4)-1.3)<1e-4&&b.getInt(cm[2]+8)<0);
  int[] np=tags.get(51041);t(Math.abs(b.getDouble(np[2])-6.7e-4)<1e-12);
  // GainMap opcode list (big endian): 4 maps in the order R, Geven, Godd, B at their CFA positions (BGGR here).
  int[] op=tags.get(51009);ByteBuffer o=ByteBuffer.wrap(f,op[2],op[1]).slice().order(ByteOrder.BIG_ENDIAN);
  t(o.getInt(0)==4);int pos=4;int[][] expect={{1,1},{0,1},{1,0},{0,0}};
  for(int k=0;k<4;k++){t(o.getInt(pos)==9&&o.getInt(pos+4)==0x01030000);int nb=o.getInt(pos+12);int p=pos+16;
   t(o.getInt(p)==expect[k][0]&&o.getInt(p+4)==expect[k][1]&&o.getInt(p+8)==h&&o.getInt(p+12)==w&&o.getInt(p+24)==2&&o.getInt(p+32)==3&&o.getInt(p+36)==3);
   t(Math.abs(o.getDouble(p+40)-.5)<1e-12&&Math.abs(o.getFloat(p+76)-g[k])<1e-6&&Math.abs(o.getFloat(p+80)-g[4+k])<1e-6);
   pos+=16+nb;}
  t(pos==op[1]);
  // Invalid input is refused.
  try{DngWriter.write(new ByteArrayOutputStream(),in,new byte[10]);t(false);}catch(IllegalArgumentException ok){checks++;}
  System.out.println(checks+" DNG writer checks passed (tags, 16-bit levels, alignment, data, color, noise, gain maps)");
 }
 static void t(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
}
