package br.com.duvier.renonativeraw;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.hardware.camera2.*;
import android.hardware.camera2.params.*;
import java.io.IOException;

/** Conservative half-resolution Bayer render. No synthetic detail. */
final class RawDevelop {
    static int sample(byte[] b,int p){return (b[p*2]&255)|((b[p*2+1]&255)<<8);}
    static float clip(float x){return Math.max(0,Math.min(1,x));}
    static int code(float v){v=clip(v);return Math.round(255*(v<=.0031308f?12.92f*v:(float)(1.055*Math.pow(v,1/2.4)-.055)));}
    static Bitmap render(byte[] raw,BurstFusion.Frame f,CameraCharacteristics chars,int rotation,float zoom)throws IOException{return render(raw,f,chars,rotation,zoom,1);}
    static Bitmap render(byte[] raw,BurstFusion.Frame f,CameraCharacteristics chars,int rotation,float zoom,int scale)throws IOException{
        Integer cfa=chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT);
        ColorSpaceTransform transform=f.result.get(CaptureResult.COLOR_CORRECTION_TRANSFORM);
        RggbChannelVector gains=f.result.get(CaptureResult.COLOR_CORRECTION_GAINS);
        if(cfa==null||cfa<0||cfa>3||transform==null||gains==null)throw new IOException("Matriz de cor ou CFA não disponível.");
        float[] black=f.result.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL);
        if(black==null||black.length!=4){black=new float[4];BlackLevelPattern p=chars.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN);if(p==null)throw new IOException("Black level ausente.");for(int y=0;y<2;y++)for(int x=0;x<2;x++)black[y*2+x]=p.getOffsetForIndex(x,y);}
        Integer white=f.result.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL);if(white==null)white=chars.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL);
        if(white==null||white<=0)throw new IOException("White level ausente.");
        for(int i=0;i<4;i++)black[i]*=scale;white=white*scale;
        int[] color;
        switch(cfa){case 0:color=new int[]{0,1,1,2};break;case 1:color=new int[]{1,0,2,1};break;case 2:color=new int[]{1,2,0,1};break;default:color=new int[]{2,1,1,0};}
        float[] gain={gains.getRed(),gains.getGreenEven(),gains.getGreenOdd(),gains.getBlue()};
        float[] matrix=new float[9];for(int y=0;y<3;y++)for(int x=0;x<3;x++){matrix[y*3+x]=transform.getElement(x,y).floatValue();if(!Float.isFinite(matrix[y*3+x]))throw new IOException("Matriz de cor inválida.");}
        for(float g:gain)if(!Float.isFinite(g)||g<=0)throw new IOException("Ganho WB inválido.");
        int w=f.width,h=f.height,ow=w/2,oh=h/2;
        Bitmap bmp=Bitmap.createBitmap(ow,oh,Bitmap.Config.ARGB_8888);
        int[] line=new int[ow];float[] rgb=new float[3];
        for(int y=0;y<oh;y++){
            for(int x=0;x<ow;x++){
                rgb[0]=rgb[1]=rgb[2]=0;
                int p=2*y*w+2*x;
                for(int i=0;i<4;i++){
                    int k=p+(i/2)*w+i%2;
                    float v=Math.max(0,(sample(raw,k)-black[i])/Math.max(1,white-black[i]));
                    int c=color[i];v*=c==0?gain[0]:c==2?gain[3]:(i<2?gain[1]:gain[2])*.5f;
                    rgb[c]+=v;
                }
                float r=matrix[0]*rgb[0]+matrix[1]*rgb[1]+matrix[2]*rgb[2];
                float g=matrix[3]*rgb[0]+matrix[4]*rgb[1]+matrix[5]*rgb[2];
                float b=matrix[6]*rgb[0]+matrix[7]*rgb[1]+matrix[8]*rgb[2];
                // Mild desaturation of near-black chroma only; no spatial blur or sharpening.
                float l=Math.max(0,.2126f*r+.7152f*g+.0722f*b);
                float saturation=.55f+.45f*Math.min(1,l/.035f);
                r=l+(r-l)*saturation;g=l+(g-l)*saturation;b=l+(b-l)*saturation;
                float k=1.10f/(1+.10f*l);
                line[x]=0xff000000|(code(r*k)<<16)|(code(g*k)<<8)|code(b*k);
            }bmp.setPixels(line,0,ow,0,y,ow,1);
        }
        // RAW is full sensor: apply crop only to the developed JPEG.
        int cw=Math.max(1,Math.round(ow/Math.max(1,zoom))),ch=Math.max(1,Math.round(oh/Math.max(1,zoom)));
        Matrix m=new Matrix();m.postRotate(rotation);
        Bitmap out=Bitmap.createBitmap(bmp,(ow-cw)/2,(oh-ch)/2,cw,ch,m,true);
        if(out!=bmp)bmp.recycle();return out;
    }
}
