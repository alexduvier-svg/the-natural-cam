package br.com.duvier.renonativeraw;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 0.1.12: writes the fused Bayer image as a 16-bit CFA DNG (DNG 1.4, little endian, one strip), with the same tag
 * set Android's DngCreator writes (checked tag by tag against a Reno MAX.dng). The difference is the scale:
 * BlackLevel/WhiteLevel can be 16-bit, so the average of 16 frames keeps its extra precision instead of being
 * rounded back to the sensor's 10 bits. Pure Java for synthetic tests.
 */
final class DngWriter {
    /** Everything the DNG needs; matrices are row-major 3x3, CFA colors 0=R 1=G 2=B in [row0col0,row0col1,row1col0,row1col1]. */
    static final class Info {
        int width,height,orientation=1,iso;
        int[] cfa;float[] black;int white;
        double[] colorMatrix1,colorMatrix2,calibration1,calibration2,forwardMatrix1,forwardMatrix2;
        int illuminant1=21,illuminant2=17;
        double[] asShotNeutral;
        double[] noiseProfile; // S,O per color plane R,G,B (normalized signal), may be null
        double exposureSeconds,fNumber,focalLength;
        String make="",model="",uniqueModel="",software="",description="",dateTime="";
        byte[] opcodeList2; // big-endian opcode list (GainMaps), may be null
        int cropOriginX=8,cropOriginY=8,cropWidth,cropHeight;
        int[] activeArea; // top,left,bottom,right
    }
    private static final class Tag{final int id,type,count;final byte[] data;Tag(int id,int type,int count,byte[] data){this.id=id;this.type=type;this.count=count;this.data=data;}}
    private static final int BYTE=1,ASCII=2,SHORT=3,LONG=4,RATIONAL=5,UNDEF=7,SRATIONAL=10,DOUBLE=12;

    private static ByteBuffer le(int n){return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);}
    private static Tag shorts(int id,int... v){ByteBuffer b=le(2*v.length);for(int x:v)b.putShort((short)x);return new Tag(id,SHORT,v.length,b.array());}
    private static Tag longs(int id,long... v){ByteBuffer b=le(4*v.length);for(long x:v)b.putInt((int)x);return new Tag(id,LONG,v.length,b.array());}
    private static Tag bytes(int id,int type,int... v){byte[] a=new byte[v.length];for(int i=0;i<v.length;i++)a[i]=(byte)v[i];return new Tag(id,type,v.length,a);}
    private static Tag ascii(int id,String s){byte[] a=(s+"\0").getBytes(StandardCharsets.US_ASCII);return new Tag(id,ASCII,a.length,a);}
    /** Unsigned rationals with a fixed denominator. */
    private static Tag rationals(int id,int den,double... v){ByteBuffer b=le(8*v.length);for(double x:v){b.putInt((int)Math.round(Math.max(0,x)*den));b.putInt(den);}return new Tag(id,RATIONAL,v.length,b.array());}
    private static Tag rational(int id,long num,long den){ByteBuffer b=le(8);b.putInt((int)num);b.putInt((int)den);return new Tag(id,RATIONAL,1,b.array());}
    private static Tag srationals(int id,int den,double... v){ByteBuffer b=le(8*v.length);for(double x:v){b.putInt((int)Math.round(x*den));b.putInt(den);}return new Tag(id,SRATIONAL,v.length,b.array());}
    private static Tag doubles(int id,double... v){ByteBuffer b=le(8*v.length);for(double x:v)b.putDouble(x);return new Tag(id,DOUBLE,v.length,b.array());}

    /** data: w*h little-endian 16-bit sensels. */
    static void write(OutputStream out,Info in,byte[] data)throws IOException{
        if(in.width<2||in.height<2||data.length!=in.width*in.height*2)throw new IllegalArgumentException("DNG shape");
        if(in.cfa==null||in.cfa.length!=4||in.black==null||in.black.length!=4||in.white<=0||in.white>65535)throw new IllegalArgumentException("DNG levels/CFA");
        if(in.colorMatrix1==null||in.colorMatrix1.length!=9||in.asShotNeutral==null||in.asShotNeutral.length!=3)throw new IllegalArgumentException("DNG color");
        List<Tag> t=new ArrayList<>();
        t.add(longs(254,0));t.add(longs(256,in.width));t.add(longs(257,in.height));t.add(shorts(258,16));t.add(shorts(259,1));t.add(shorts(262,32803));
        if(!in.description.isEmpty())t.add(ascii(270,in.description));
        t.add(ascii(271,in.make));t.add(ascii(272,in.model));
        t.add(longs(273,0)); // strip offset, patched below
        t.add(shorts(274,in.orientation));t.add(shorts(277,1));t.add(longs(278,in.height));t.add(longs(279,(long)in.width*in.height*2));
        t.add(rational(282,72,1));t.add(rational(283,72,1));t.add(shorts(284,1));t.add(shorts(296,2));
        t.add(ascii(305,in.software));t.add(ascii(306,in.dateTime));
        t.add(shorts(33421,2,2));t.add(ascii(33432,""));t.add(bytes(33422,BYTE,in.cfa));
        if(in.exposureSeconds>0)t.add(rational(33434,Math.round(in.exposureSeconds*1e9),1000000000L));
        if(in.fNumber>0)t.add(rationals(33437,100,in.fNumber));
        if(in.iso>0)t.add(shorts(34855,Math.min(65535,in.iso)));
        t.add(ascii(36867,in.dateTime));
        if(in.focalLength>0)t.add(rationals(37386,100,in.focalLength));
        t.add(bytes(37398,BYTE,1,0,0,0));
        t.add(bytes(50706,BYTE,1,4,0,0));t.add(bytes(50707,BYTE,1,1,0,0));t.add(ascii(50708,in.uniqueModel));
        t.add(bytes(50710,BYTE,0,1,2));t.add(shorts(50711,1));t.add(shorts(50713,2,2));
        t.add(rationals(50714,100,in.black[0],in.black[1],in.black[2],in.black[3]));
        t.add(longs(50717,in.white));
        t.add(rationals(50718,1,1,1));
        int cw=in.cropWidth>0?in.cropWidth:in.width-2*in.cropOriginX,ch=in.cropHeight>0?in.cropHeight:in.height-2*in.cropOriginY;
        t.add(longs(50719,in.cropOriginX,in.cropOriginY));t.add(longs(50720,cw,ch));
        t.add(srationals(50721,10000,in.colorMatrix1));
        if(in.colorMatrix2!=null)t.add(srationals(50722,10000,in.colorMatrix2));
        t.add(srationals(50723,65536,in.calibration1!=null?in.calibration1:identity()));
        if(in.colorMatrix2!=null)t.add(srationals(50724,65536,in.calibration2!=null?in.calibration2:identity()));
        t.add(rationals(50728,1000000,in.asShotNeutral));
        t.add(srationals(50730,100,0));
        t.add(shorts(50778,in.illuminant1));if(in.colorMatrix2!=null)t.add(shorts(50779,in.illuminant2));
        int[] aa=in.activeArea!=null?in.activeArea:new int[]{0,0,in.height,in.width};
        t.add(longs(50829,aa[0],aa[1],aa[2],aa[3]));
        if(in.forwardMatrix1!=null)t.add(srationals(50964,65536,in.forwardMatrix1));
        if(in.forwardMatrix2!=null&&in.colorMatrix2!=null)t.add(srationals(50965,65536,in.forwardMatrix2));
        if(in.opcodeList2!=null)t.add(new Tag(51009,UNDEF,in.opcodeList2.length,in.opcodeList2));
        if(in.noiseProfile!=null&&in.noiseProfile.length==6)t.add(doubles(51041,in.noiseProfile));
        t.sort(Comparator.comparingInt(x->x.id));
        // Layout: header(8) | IFD0 | out-of-line values (word aligned) | image strip.
        int n=t.size(),ifdSize=2+12*n+4,extraStart=8+ifdSize;
        ByteArrayOutputStream extra=new ByteArrayOutputStream();
        int[] valueOffset=new int[n];
        for(int i=0;i<n;i++){Tag x=t.get(i);if(x.data.length>4){if((extraStart+extra.size())%2!=0)extra.write(0);valueOffset[i]=extraStart+extra.size();extra.write(x.data);}}
        if((extraStart+extra.size())%2!=0)extra.write(0);
        int stripOffset=extraStart+extra.size();
        ByteBuffer head=le(8+ifdSize);
        head.put((byte)'I').put((byte)'I').putShort((short)42).putInt(8);
        head.putShort((short)n);
        for(int i=0;i<n;i++){
            Tag x=t.get(i);head.putShort((short)x.id).putShort((short)x.type).putInt(x.count);
            if(x.id==273){head.putInt(stripOffset);continue;}
            if(x.data.length>4)head.putInt(valueOffset[i]);
            else{byte[] v=new byte[4];System.arraycopy(x.data,0,v,0,x.data.length);head.put(v);}
        }
        head.putInt(0);
        out.write(head.array());extra.writeTo(out);out.write(data);
    }
    static double[] identity(){return new double[]{1,0,0,0,1,0,0,0,1};}

    /**
     * Opcode list 2 with one GainMap per CFA color, like DngCreator: order R, G(even row), G(odd row), B, each at the
     * CFA position of its color (top/left 0 or 1, pitch 2), map normalized over the whole image.
     * gains: rows*cols*4 values in [R, Geven, Godd, B] order (Camera2 LensShadingMap layout).
     */
    static byte[] gainMaps(float[] gains,int cols,int rows,int[] cfa,int width,int height){
        if(gains==null||gains.length!=rows*cols*4||cols<2||rows<2)throw new IllegalArgumentException("shading map");
        int[][] pos=new int[4][];
        for(int p=0;p<4;p++){int c=cfa[p];int ch=c==0?0:c==2?3:(p<2?1:2);pos[ch]=new int[]{p/2,p%2};}
        int param=76+4*rows*cols;
        ByteBuffer b=ByteBuffer.allocate(4+4*(16+param)).order(ByteOrder.BIG_ENDIAN);
        b.putInt(4);
        for(int ch=0;ch<4;ch++){
            b.putInt(9).putInt(0x01030000).putInt(1).putInt(param);
            b.putInt(pos[ch][0]).putInt(pos[ch][1]).putInt(height).putInt(width);
            b.putInt(0).putInt(1).putInt(2).putInt(2).putInt(rows).putInt(cols);
            b.putDouble(1.0/(rows-1)).putDouble(1.0/(cols-1)).putDouble(0).putDouble(0).putInt(1);
            for(int r=0;r<rows;r++)for(int c=0;c<cols;c++)b.putFloat(gains[(r*cols+c)*4+ch]);
        }
        return b.array();
    }
}
