package br.com.duvier.renonativeraw;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.hardware.camera2.*;
import android.hardware.camera2.params.*;
import java.io.IOException;
import java.util.Locale;

/** Full-resolution development, independent from and non-destructive to the fused DNG. */
final class RawDevelopFull {
    static Bitmap render(byte[] raw,BurstFusion.Frame f,CameraCharacteristics chars,int rotation,float zoom)throws IOException{
        return render(raw,f,chars,rotation,zoom,new DevelopOptions("0.1.9","",false,false,false));
    }
    static Bitmap render(byte[] raw,BurstFusion.Frame f,CameraCharacteristics chars,int rotation,float zoom,DevelopOptions o)throws IOException{return render(raw,f,chars,rotation,zoom,o,1);}
    /** scale: 1 for sensor-scale RAW, BurstFusion.SCALE16 for the 16-bit fused RAW (0.1.12). */
    static Bitmap render(byte[] raw,BurstFusion.Frame f,CameraCharacteristics chars,int rotation,float zoom,DevelopOptions o,int scale)throws IOException{
        Integer cfa=chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT);
        ColorSpaceTransform transform=f.result.get(CaptureResult.COLOR_CORRECTION_TRANSFORM);
        RggbChannelVector gains=f.result.get(CaptureResult.COLOR_CORRECTION_GAINS);
        if(cfa==null||cfa<0||cfa>3||transform==null||gains==null)throw new IOException("Matriz de cor ou CFA indisponível.");
        float[] black=f.result.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL);
        if(black==null||black.length!=4){black=new float[4];BlackLevelPattern p=chars.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN);if(p==null)throw new IOException("Black level ausente.");for(int y=0;y<2;y++)for(int x=0;x<2;x++)black[y*2+x]=p.getOffsetForIndex(x,y);}
        Integer white=f.result.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL);if(white==null)white=chars.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL);
        if(white==null||white<=0)throw new IOException("White level ausente.");
        for(int i=0;i<4;i++)black[i]*=scale;white=white*scale;
        float[] wb={gains.getRed(),gains.getGreenEven(),gains.getGreenOdd(),gains.getBlue()};
        float[] m=new float[9];for(int y=0;y<3;y++)for(int x=0;x<3;x++){m[y*3+x]=transform.getElement(x,y).floatValue();if(!Float.isFinite(m[y*3+x]))throw new IOException("Matriz de cor inválida.");}
        int w=f.width,h=f.height;
        BayerRows src=new BayerRows(raw,w,h,cfa,black,white,wb);
        StringBuilder log=new StringBuilder();
        if(o.shading){
            // D4: the HAL's own lens shading map for this capture (the DNG carries the same map as a GainMap).
            LensShadingMap map=f.result.get(CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP);
            if(map==null)log.append("sombra=sem_mapa;");
            else{
                int cols=map.getColumnCount(),rows=map.getRowCount();float[] grid=new float[cols*rows*4];float lo=Float.MAX_VALUE,hi=0;
                for(int r=0;r<rows;r++)for(int c=0;c<cols;c++)for(int ch=0;ch<4;ch++){float g=map.getGainFactor(ch,c,r);grid[(r*cols+c)*4+ch]=g;lo=Math.min(lo,g);hi=Math.max(hi,g);}
                src.setShading(grid,cols,rows);
                log.append(String.format(Locale.US,"sombra=mapa_%dx%d_ganho_%.2f-%.2f;",cols,rows,lo,hi));
            }
        }
        src.clipHighlights=o.clip;src.trackSaturation=true;
        Rect active=chars.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE);
        if(active==null||active.left<0||active.top<0||active.right>w||active.bottom>h||active.width()<4||active.height()<4)active=new Rect(0,0,w,h);
        int cw=Math.max(1,Math.round(active.width()/Math.max(1,zoom))),ch=Math.max(1,Math.round(active.height()/Math.max(1,zoom)));
        int left=active.left+(active.width()-cw)/2,top=active.top+(active.height()-ch)/2;
        float[] prev=new float[w],mid=new float[w],next=new float[w],rgb=new float[3];
        src.greenRow(BayerRows.reflect(top-1,h),prev);src.greenRow(top,mid);src.greenRow(BayerRows.reflect(top+1,h),next);
        int[] lut=new int[16385];for(int i=0;i<lut.length;i++){int c=RawDevelop.code(i/16384f);lut[i]=o.vivid?Math.round(255*BayerRows.vivid(c/255f)):c;}
        Bitmap bitmap=Bitmap.createBitmap(cw,ch,Bitmap.Config.ARGB_8888);
        // Diagnostics (no effect on pixels): bright magenta pixels, corner vs center brightness.
        long magenta=0,saturated=0;double centerSum=0,cornerSum=0;long centerN=0,cornerN=0;
        int bx=Math.max(1,cw/20),by=Math.max(1,ch/20);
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
                    float sat=BayerRows.chromaStrength(l)*(o.vivid?BayerRows.VIVID_CHROMA:1f),gain=o.curve?BayerRows.curveGain(l):BayerRows.toneGain(l);
                    r=(l+(r-l)*sat)*gain;g=(l+(g-l)*sat)*gain;b=(l+(b-l)*sat)*gain;
                    int R=encode(r,lut),G=encode(g,lut),B=encode(b,lut);
                    line[xx]=0xff000000|(R<<16)|(G<<8)|B;
                    if(src.lastFrac>=.97f){saturated++;if(Math.min(R,B)-G>10)magenta++;}
                    if(Math.abs(xx-cw/2)<bx&&Math.abs(yy-ch/2)<by){centerSum+=G;centerN++;}
                    else if(xx<bx&&yy<by){cornerSum+=G;cornerN++;}
                }
                bitmap.setPixels(line,0,cw,0,yy,cw,1);
                if(yy+1<ch){float[] tmp=prev;prev=mid;mid=next;next=tmp;src.greenRow(BayerRows.reflect(y+2,h),next);}
            }
            log.append("realce=").append(o.clip?"neutro":"0.1.9").append(";curva=").append(o.curve?"a"+BayerRows.CURVE_A:"0.1.9").append(";cor=").append(o.vivid?"oppo":"natural")
               .append(";satur_px=").append(saturated).append(";magenta_satur_px=").append(magenta)
               .append(String.format(Locale.US,";G_centro=%.1f;G_canto=%.1f",centerN==0?0:centerSum/centerN,cornerN==0?0:cornerSum/cornerN));
            o.log=log.toString();
            // Only the JPEG is filtered; the original fused RAW buffer is untouched.
            ChromaClean.apply(bitmap);
            if(o.nr!=Finish.NR_OFF||o.sharpen!=Finish.SHARP_OFF){
                // 0.1.11: JPEG finishing (noise cleaning, sharpening) chosen in Ajustes.
                final Bitmap base=bitmap;final Bitmap fin=Bitmap.createBitmap(cw,ch,Bitmap.Config.ARGB_8888);
                final int fw=cw;
                try{o.log+=";"+Finish.apply((y,r)->base.getPixels(r,0,fw,0,y,fw,1),(y,r)->fin.setPixels(r,0,fw,0,y,fw,1),cw,ch,o.nr,o.sharpen);}
                catch(RuntimeException|OutOfMemoryError ex){fin.recycle();throw ex;}
                base.recycle();bitmap=fin;
            }else o.log+=";limpeza=desligada;nitidez=nao";
            Matrix rot=new Matrix();rot.postRotate(rotation);
            Bitmap out=Bitmap.createBitmap(bitmap,0,0,cw,ch,rot,true);
            if(out!=bitmap)bitmap.recycle();return out;
        }catch(RuntimeException|OutOfMemoryError ex){bitmap.recycle();throw ex;}
    }
    private static int encode(float x,int[] lut){return lut[Math.round(Math.max(0,Math.min(1,x))*16384)];}
}
