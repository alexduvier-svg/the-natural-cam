package br.com.duvier.renonativeraw;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.hardware.camera2.*;
import android.hardware.camera2.params.*;
import java.io.IOException;

/** Full-resolution development, independent from and non-destructive to the fused DNG. */
final class RawDevelopFull {
    static Bitmap render(byte[] raw,BurstFusion.Frame f,CameraCharacteristics chars,int rotation,float zoom)throws IOException{
        Integer cfa=chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT);
        ColorSpaceTransform transform=f.result.get(CaptureResult.COLOR_CORRECTION_TRANSFORM);
        RggbChannelVector gains=f.result.get(CaptureResult.COLOR_CORRECTION_GAINS);
        if(cfa==null||cfa<0||cfa>3||transform==null||gains==null)throw new IOException("Matriz de cor ou CFA indisponível.");
        float[] black=f.result.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL);
        if(black==null||black.length!=4){black=new float[4];BlackLevelPattern p=chars.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN);if(p==null)throw new IOException("Black level ausente.");for(int y=0;y<2;y++)for(int x=0;x<2;x++)black[y*2+x]=p.getOffsetForIndex(x,y);}
        Integer white=f.result.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL);if(white==null)white=chars.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL);
        if(white==null||white<=0)throw new IOException("White level ausente.");
        float[] wb={gains.getRed(),gains.getGreenEven(),gains.getGreenOdd(),gains.getBlue()};
        float[] m=new float[9];for(int y=0;y<3;y++)for(int x=0;x<3;x++){m[y*3+x]=transform.getElement(x,y).floatValue();if(!Float.isFinite(m[y*3+x]))throw new IOException("Matriz de cor inválida.");}
        int w=f.width,h=f.height;
        BayerRows src=new BayerRows(raw,w,h,cfa,black,white,wb);
        Rect active=chars.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE);
        if(active==null||active.left<0||active.top<0||active.right>w||active.bottom>h||active.width()<4||active.height()<4)active=new Rect(0,0,w,h);
        int cw=Math.max(1,Math.round(active.width()/Math.max(1,zoom))),ch=Math.max(1,Math.round(active.height()/Math.max(1,zoom)));
        int left=active.left+(active.width()-cw)/2,top=active.top+(active.height()-ch)/2;
        float[] prev=new float[w],mid=new float[w],next=new float[w],rgb=new float[3];
        src.greenRow(BayerRows.reflect(top-1,h),prev);src.greenRow(top,mid);src.greenRow(BayerRows.reflect(top+1,h),next);
        int[] lut=new int[16385];for(int i=0;i<lut.length;i++)lut[i]=RawDevelop.code(i/16384f);
        Bitmap bitmap=Bitmap.createBitmap(cw,ch,Bitmap.Config.ARGB_8888);
        try{
            int[] line=new int[cw];
            for(int yy=0;yy<ch;yy++){
                int y=top+yy;
                for(int xx=0;xx<cw;xx++){
                    int x=left+xx;src.rgb(x,y,prev,mid,next,rgb);
                    float r=m[0]*rgb[0]+m[1]*rgb[1]+m[2]*rgb[2];
                    float g=m[3]*rgb[0]+m[4]*rgb[1]+m[5]*rgb[2];
                    float b=m[6]*rgb[0]+m[7]*rgb[1]+m[8]*rgb[2];
                    float l=Math.max(0,.2126f*r+.7152f*g+.0722f*b);
                    float sat=BayerRows.chromaStrength(l),gain=BayerRows.toneGain(l);
                    r=(l+(r-l)*sat)*gain;g=(l+(g-l)*sat)*gain;b=(l+(b-l)*sat)*gain;
                    line[xx]=0xff000000|(encode(r,lut)<<16)|(encode(g,lut)<<8)|encode(b,lut);
                }
                bitmap.setPixels(line,0,cw,0,yy,cw,1);
                if(yy+1<ch){float[] tmp=prev;prev=mid;mid=next;next=tmp;src.greenRow(BayerRows.reflect(y+2,h),next);}
            }
            // Only the JPEG is filtered; the original fused RAW buffer is untouched.
            ChromaClean.apply(bitmap);
            Matrix rot=new Matrix();rot.postRotate(rotation);
            Bitmap out=Bitmap.createBitmap(bitmap,0,0,cw,ch,rot,true);
            if(out!=bitmap)bitmap.recycle();return out;
        }catch(RuntimeException|OutOfMemoryError ex){bitmap.recycle();throw ex;}
    }
    private static int encode(float x,int[] lut){return lut[Math.round(Math.max(0,Math.min(1,x))*16384)];}
}
