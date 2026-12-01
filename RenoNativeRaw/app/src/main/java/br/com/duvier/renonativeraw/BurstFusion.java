package br.com.duvier.renonativeraw;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.hardware.camera2.*;
import android.media.ExifInterface;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Experimental, conservative translation-only fusion. No AI, sharpening or invented pixels. */
final class BurstFusion {
    /** 0.1.12: fused output is 16-bit (sensor value x 64), keeping the precision of the average for the DNG. */
    static final int SCALE16=64;
    static final class Frame {
        int index,width,height; File raw,jpeg; TotalCaptureResult result;
        float[] thumb; int tw,th; double sharp;
    }
    static final class Result { Frame reference; byte[] bytes; int used; Set<Integer> accepted=new HashSet<>(); String log=""; double meanSamples=1; }
    static final class JpegResult { Bitmap bitmap; int used; String log=""; }
    static final class Shift { int dx,dy; double error, correlation; Shift(int x,int y,double e,double c){dx=x;dy=y;error=e;correlation=c;} }
    static byte[] readBytes(File f)throws IOException{
        if(f.length()>Integer.MAX_VALUE)throw new IOException("Arquivo grande.");
        byte[] b=new byte[(int)f.length()];try(DataInputStream in=new DataInputStream(new FileInputStream(f))){in.readFully(b);}return b;
    }
    /**
     * 0.1.7: frames are copied in memory during the burst and written by a separate thread; this loads one
     * written frame. Thumbnail and sharpness are the 0.1.6 arithmetic on the same bytes (RawThumb).
     * jpeg may be null: in Precision only the first frame carries a JPEG.
     */
    static Frame load(int index,File raw,File jpeg,int width,int height,TotalCaptureResult result)throws IOException {
        Frame f=new Frame();f.index=index;f.width=width;f.height=height;f.result=result;f.raw=raw;f.jpeg=jpeg;
        if(raw.length()!=(long)width*height*2)throw new IOException("RAW gravado incompleto: "+raw.getName());
        f.tw=f.width/8;f.th=f.height/8;f.thumb=RawThumb.rawThumb(readBytes(f.raw),f.width,f.height);
        f.sharp=RawThumb.sharpness(f.thumb,f.tw,f.th);return f;
    }
    private static int get(byte[] a,int p){return (a[p*2]&255)|((a[p*2+1]&255)<<8);}
    private static void put(byte[] a,int p,int v){a[2*p]=(byte)v;a[2*p+1]=(byte)(v>>>8);}
    // Normalized correlation on smoothed thumbnails; reject weak/ambiguous matches.
    private static Shift align(float[] a,float[] b,int w,int h,int radius){
        Shift best=new Shift(0,0,Double.MAX_VALUE,-1);
        int border=radius+3;
        for(int dy=-radius;dy<=radius;dy++)for(int dx=-radius;dx<=radius;dx++){
            double sa=0,sb=0,aa=0,bb=0,ab=0,err=0;int n=0;
            for(int y=border;y<h-border;y+=4)for(int x=border;x<w-border;x+=4){
                double p=a[y*w+x],q=b[(y+dy)*w+x+dx];sa+=p;sb+=q;aa+=p*p;bb+=q*q;ab+=p*q;err+=Math.abs(p-q);n++;
            }
            if(n<50)continue;double va=aa-sa*sa/n,vb=bb-sb*sb/n;
            double c=va>0&&vb>0?(ab-sa*sb/n)/Math.sqrt(va*vb):-1;
            if(c>best.correlation||(c==best.correlation&&Math.abs(dx)+Math.abs(dy)<Math.abs(best.dx)+Math.abs(best.dy)))best=new Shift(dx,dy,err/n,c);
        }return best;
    }
    private static boolean exposureMatches(Frame a,Frame b){
        Integer i=a.result.get(CaptureResult.SENSOR_SENSITIVITY),j=b.result.get(CaptureResult.SENSOR_SENSITIVITY);
        Long t=a.result.get(CaptureResult.SENSOR_EXPOSURE_TIME),u=b.result.get(CaptureResult.SENSOR_EXPOSURE_TIME);
        if(i==null||j==null||t==null||u==null||i<=0||j<=0||t<=0||u<=0)return false;
        Float fa=a.result.get(CaptureResult.LENS_FOCUS_DISTANCE),fb=b.result.get(CaptureResult.LENS_FOCUS_DISTANCE);
        float[] ba=a.result.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL),bb=b.result.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL);
        if(ba!=null&&bb!=null&&ba.length==bb.length)for(int k=0;k<ba.length;k++)if(Math.abs(ba[k]-bb[k])>4)return false;
        return Math.abs(i/(double)j-1)<.06&&Math.abs(t/(double)u-1)<.06&&(fa==null||fb==null||Math.abs(fa-fb)<.06);
    }
    // Refine coarse translation on same Bayer phase (even offsets); block sums suppress shot noise.
    private static Shift refine(byte[] a,byte[] b,int w,int h,Shift c){
        int bx=c.dx*8,by=c.dy*8;Shift best=new Shift(bx,by,Double.MAX_VALUE,c.correlation);
        int margin=80;
        for(int dy=by-6;dy<=by+6;dy+=2)for(int dx=bx-6;dx<=bx+6;dx+=2){
            double e=0;int n=0;
            for(int y=margin;y<h-margin;y+=32)for(int x=margin;x<w-margin;x+=32){
                int s=0,t=0;for(int v=0;v<4;v++)for(int u=0;u<4;u++){s+=get(a,(y+v)*w+x+u);t+=get(b,(y+dy+v)*w+x+dx+u);}
                e+=Math.abs(s-t);n++;
            }
            if(n>0&&e/n<best.error)best=new Shift(dx,dy,e/n,c.correlation);
        }return best;
    }
    private static float[] black(Frame f,CameraCharacteristics chars){
        float[] b=f.result.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL);if(b!=null&&b.length==4)return b;
        android.hardware.camera2.params.BlackLevelPattern p=chars.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN);
        float[] out=new float[4];if(p!=null)for(int y=0;y<2;y++)for(int x=0;x<2;x++)out[y*2+x]=p.getOffsetForIndex(x,y);return out;
    }
    static Result fuseRaw(List<Frame> frames,CameraCharacteristics chars)throws IOException{
        if(frames.isEmpty())throw new IOException("Sem quadros.");
        Frame ref=frames.get(0);
        for(Frame f:frames)if(f.sharp>ref.sharp&&exposureMatches(frames.get(0),f))ref=f;
        Result r=new Result();r.reference=ref;r.used=1;r.accepted.add(ref.index);
        int w=ref.width,h=ref.height,n=w*h;
        byte[] a=readBytes(ref.raw);int[] sum=new int[n];byte[] count=new byte[n];
        for(int p=0;p<n;p++){sum[p]=get(a,p);count[p]=1;}
        float[] black=black(ref,chars);
        Integer white=chars.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL);int max=white==null?65535:white;
        for(Frame f:frames){if(f==ref)continue;
            if(f.width!=w||f.height!=h||!exposureMatches(ref,f)||f.sharp<ref.sharp*.45){r.log+=f.index+":rejeitado(meta/nitidez);";continue;}
            Shift c=align(ref.thumb,f.thumb,ref.tw,ref.th,8);
            if(c.correlation<.91||Math.abs(c.dx)>=8||Math.abs(c.dy)>=8){r.log+=f.index+":rejeitado(alinhamento);";continue;}
            byte[] b=readBytes(f.raw);Shift q=refine(a,b,w,h,c);
            // Local 2x2 mean gating: preserve the reference on moving edges and large changes.
            int xmin=Math.max(0,-q.dx),xmax=Math.min(w,w-q.dx),ymin=Math.max(0,-q.dy),ymax=Math.min(h,h-q.dy);
            xmin=(xmin+1)&~1;ymin=(ymin+1)&~1;
            long included=0;
            for(int y=ymin;y+1<ymax;y+=2)for(int x=xmin;x+1<xmax;x+=2){
                int p=y*w+x,k=(y+q.dy)*w+x+q.dx;
                int s=get(a,p)+get(a,p+1)+get(a,p+w)+get(a,p+w+1);
                int t=get(b,k)+get(b,k+1)+get(b,k+w)+get(b,k+w+1);
                double signal=Math.max(0,s*.25-(black[0]+black[1]+black[2]+black[3])*.25);
                double threshold=Math.max(max*.012,4*Math.sqrt(signal+1));
                if(Math.abs(s-t)*.25>threshold)continue;
                for(int k2=0;k2<4;k2++){int o=(k2/2)*w+k2%2;int av=get(a,p+o),bv=get(b,k+o);if(Math.abs(av-bv)<=threshold*3){sum[p+o]+=bv;count[p+o]++;included++;}}
            }
            if(included==0){r.log+=f.index+":rejeitado(local);";continue;}
            r.used++;r.accepted.add(f.index);r.log+=f.index+":"+q.dx+","+q.dy+" accepted_pixels="+included+";";
        }
        byte[] out=new byte[a.length];long contributions=0;for(int p=0;p<n;p++){int k=count[p]&255;contributions+=k;put(out,p,Math.min(65535,(sum[p]*SCALE16+k/2)/k));}
        r.meanSamples=contributions/(double)n;
        r.bytes=out;return r;
    }

    // 0.1.3: same CFA phase, fractional global translation and blockwise motion gating.
    /**
     * 0.1.14 "Detalhe": tile merge (TileMerge, written from Hasinoff et al. 2016). Same reference choice as the
     * other engines (sharpest frame with the exposure of frame 0); frames with another exposure are skipped.
     * Output 16-bit x64 like the others; meanSamples = effective number of averaged frames.
     */
    static Result fuseTile(List<Frame> frames,CameraCharacteristics chars,double[] noise,TileMerge.Params p)throws IOException{
        if(frames.isEmpty())throw new IOException("Sem quadros.");
        Integer cfaArr=chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT);
        if(cfaArr==null||cfaArr<0||cfaArr>3||noise==null)return fusePrecision(frames,chars);
        int[] cfa=new int[][]{{0,1,1,2},{1,0,2,1},{1,2,0,1},{2,1,1,0}}[cfaArr];
        Frame ref=frames.get(0);
        for(Frame f:frames)if(f.sharp>ref.sharp&&exposureMatches(frames.get(0),f))ref=f;
        int n=frames.size(),w=ref.width,h=ref.height,refIndex=frames.indexOf(ref);
        boolean[] use=new boolean[n];Result r=new Result();r.reference=ref;
        StringBuilder log=new StringBuilder("motor=detalhe_blocos;referencia="+ref.index+";");
        for(int z=0;z<n;z++){Frame f=frames.get(z);use[z]=f==ref||(f.width==w&&f.height==h&&exposureMatches(ref,f));if(use[z])r.accepted.add(f.index);else log.append(f.index).append(":rejeitado(meta);");}
        float[] black=black(ref,chars);float bl=(black[0]+black[1]+black[2]+black[3])/4;
        Integer wl=ref.result.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL);if(wl==null)wl=chars.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL);
        float white=wl==null?1023:wl;
        TileMerge.Frames src=z->{byte[] b=readBytes(frames.get(z).raw);char[] c=new char[w*h];for(int i=0;i<c.length;i++)c[i]=(char)((b[2*i]&255)|((b[2*i+1]&255)<<8));return c;};
        double[] eff=new double[1];
        r.bytes=TileMerge.merge(src,n,w,h,cfa,bl,white,noise,refIndex,use,p,log,eff);
        r.used=r.accepted.size();r.meanSamples=Math.max(1,eff[0]);r.log=log.toString();
        return r;
    }
    static Result fusePrecision(List<Frame> frames,CameraCharacteristics chars)throws IOException{
        if(frames.isEmpty())throw new IOException("Sem quadros.");
        Integer cfa=chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT);
        if(cfa==null||cfa<0||cfa>3){Result fallback=fuseRaw(frames,chars);fallback.log="CFA não Bayer; clássico;"+fallback.log;return fallback;}
        Frame ref=frames.get(0);
        for(Frame f:frames)if(f.sharp>ref.sharp&&exposureMatches(frames.get(0),f))ref=f;
        Result r=new Result();r.reference=ref;r.used=1;r.accepted.add(ref.index);
        int w=ref.width,h=ref.height,n=w*h;
        byte[] a=readBytes(ref.raw);int[] sum=new int[n];byte[] count=new byte[n];
        for(int p=0;p<n;p++){sum[p]=get(a,p);count[p]=1;}
        float[] black=black(ref,chars);Integer wl=ref.result.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL);
        if(wl==null)wl=chars.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL);
        int max=wl==null?65535:wl;
        android.util.Pair<Double,Double>[] noise=ref.result.get(CaptureResult.SENSOR_NOISE_PROFILE);
        double slope=0,offset=0;
        if(noise!=null)for(android.util.Pair<Double,Double> pair:noise){if(pair!=null&&pair.first!=null&&pair.second!=null&&Double.isFinite(pair.first)&&Double.isFinite(pair.second)){slope=Math.max(slope,pair.first);offset=Math.max(offset,pair.second);}}
        boolean modeled=slope>0||offset>0;
        r.log="noise_model="+modeled+";S="+slope+";O="+offset+";";
        for(Frame f:frames){
            if(f==ref)continue;
            if(f.width!=w||f.height!=h||!exposureMatches(ref,f)||f.sharp<ref.sharp*.55){r.log+=f.index+":rejeitado(meta/nitidez);";continue;}
            Shift c=align(ref.thumb,f.thumb,ref.tw,ref.th,8);
            if(c.correlation<.93||Math.abs(c.dx)>=8||Math.abs(c.dy)>=8){r.log+=f.index+":rejeitado(alinhamento);";continue;}
            byte[] b=readBytes(f.raw);Shift q=refine(a,b,w,h,c);
            double center=shiftCost(a,b,w,h,q.dx,q.dy);
            double fx=FusionMath.parabola(shiftCost(a,b,w,h,q.dx-2,q.dy),center,shiftCost(a,b,w,h,q.dx+2,q.dy));
            double fy=FusionMath.parabola(shiftCost(a,b,w,h,q.dx,q.dy-2),center,shiftCost(a,b,w,h,q.dx,q.dy+2));
            double dx=q.dx+fx,dy=q.dy+fy;
            int bx=2*(int)Math.floor(dx/2),by=2*(int)Math.floor(dy/2);
            int wx=(int)Math.round((dx-bx)*128),wy=(int)Math.round((dy-by)*128);
            int xmin=(Math.max(0,-bx)+1)&~1,xmax=Math.min(w,w-bx-2);
            int ymin=(Math.max(0,-by)+1)&~1,ymax=Math.min(h,h-by-2);
            long included=0;
            int[] av=new int[4],bv=new int[4];
            // 4x4 tiles reject coherent local differences before averaging. Reference is never removed.
            for(int y=ymin;y+3<ymax;y+=4)for(int x=xmin;x+3<xmax;x+=4){
                double sa=0,sb=0;int edges=0;
                for(int v=0;v<4;v+=2)for(int u=0;u<4;u+=2){
                    int p=(y+v)*w+x+u,k=p+by*w+bx;
                    for(int t=0;t<4;t++){int o=(t/2)*w+t%2;int aa=get(a,p+o);sa+=aa;sb+=warped(b,k+o,w,wx,wy);}
                }
                double signal=Math.max(0,sa/16-(black[0]+black[1]+black[2]+black[3])*.25);
                double threshold=FusionMath.threshold(signal,max,slope,offset);
                if(Math.abs(sa-sb)/16>threshold)continue;
                // If the tile contains strong reference gradients, accept less interpolation.
                int p0=y*w+x;
                for(int t=0;t<4;t++){int o=(t/2)*w+t%2;edges+=Math.abs(get(a,p0+o)-get(a,p0+o+2))+Math.abs(get(a,p0+o)-get(a,p0+o+2*w));}
                boolean strong=edges/8.0>threshold*2.5;
                for(int v=0;v<4;v+=2)for(int u=0;u<4;u+=2){
                    int p=(y+v)*w+x+u,k=p+by*w+bx;int s=0,t=0;
                    for(int z=0;z<4;z++){int o=(z/2)*w+z%2;av[z]=get(a,p+o);bv[z]=warped(b,k+o,w,wx,wy);s+=av[z];t+=bv[z];}
                    if(Math.abs(s-t)*.25>threshold*(strong?.8:1.5))continue;
                    for(int z=0;z<4;z++){
                        int o=(z/2)*w+z%2;if(Math.abs(av[z]-bv[z])>threshold*(strong?2:4))continue;
                        sum[p+o]+=bv[z];count[p+o]++;included++;
                    }
                }
            }
            if(included==0){r.log+=f.index+":rejeitado(local);";continue;}
            r.used++;r.accepted.add(f.index);
            r.log+=f.index+":"+String.format(java.util.Locale.US,"%.2f,%.2f",dx,dy)+" accepted_pixels="+included+";";
        }
        byte[] out=new byte[a.length];long contributions=0;
        for(int p=0;p<n;p++){int k=count[p]&255;contributions+=k;put(out,p,Math.min(65535,(sum[p]*SCALE16+k/2)/k));}
        r.meanSamples=contributions/(double)n;
        r.log+="mean_samples="+String.format(java.util.Locale.US,"%.2f",r.meanSamples)+";";
        r.bytes=out;return r;
    }
    private static double shiftCost(byte[] a,byte[] b,int w,int h,int dx,int dy){
        double error=0;int n=0;
        for(int y=80;y<h-80;y+=32)for(int x=80;x<w-80;x+=32){
            int s=0,t=0;for(int v=0;v<4;v++)for(int u=0;u<4;u++){s+=get(a,(y+v)*w+x+u);t+=get(b,(y+dy+v)*w+x+dx+u);}
            error+=Math.abs(s-t);n++;
        }return n==0?Double.MAX_VALUE:error/n;
    }
    private static int warped(byte[] b,int k,int w,int wx,int wy){
        if(wx==0&&wy==0)return get(b,k);
        return FusionMath.interpolate(get(b,k),get(b,k+2),get(b,k+2*w),get(b,k+2*w+2),wx,wy);
    }

    private static Bitmap loadJpeg(File file)throws IOException{
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap b=BitmapFactory.decodeFile(file.getPath(),opts);if(b==null)throw new IOException("JPEG inválido.");
        int o=new ExifInterface(file.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL);
        Matrix m=new Matrix();if(o==ExifInterface.ORIENTATION_ROTATE_90)m.postRotate(90);else if(o==ExifInterface.ORIENTATION_ROTATE_180)m.postRotate(180);else if(o==ExifInterface.ORIENTATION_ROTATE_270)m.postRotate(270);
        if(!m.isIdentity()){Bitmap rot=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);if(rot!=b)b.recycle();b=rot;}return b;
    }
    private static int luma(int p){return (77*((p>>>16)&255)+150*((p>>>8)&255)+29*(p&255))>>>8;}
    private static float[] jpegThumb(Bitmap b,int w,int h){int tw=w/8,th=h/8;Bitmap sm=Bitmap.createScaledBitmap(b,tw,th,true);int[] p=new int[tw*th];sm.getPixels(p,0,tw,0,0,tw,th);if(sm!=b)sm.recycle();float[] t=new float[p.length];for(int i=0;i<p.length;i++)t[i]=luma(p[i]);return t;}
    private static long pack(int p){return ((long)((p>>>16)&255)<<24)|((long)((p>>>8)&255)<<12)|(p&255);}
    private static int average(long p,int n){return 0xff000000|((int)((p>>>24)&4095)/n<<16)|((int)((p>>>12)&4095)/n<<8)|((int)(p&4095)/n);}
    static JpegResult fuseJpeg(List<Frame> frames,Frame ref,Set<Integer> accepted)throws IOException{
        JpegResult r=new JpegResult();r.used=1;if(accepted.size()<2)return r;
        Bitmap a=loadJpeg(ref.jpeg);int w=a.getWidth(),h=a.getHeight(),n=w*h;int[] ar=new int[w],br=new int[w];
        long[] sum=new long[n];byte[] count=new byte[n];float[] ta=jpegThumb(a,w,h);
        for(int y=0;y<h;y++){a.getPixels(ar,0,w,0,y,w,1);for(int x=0;x<w;x++){int k=y*w+x;sum[k]=pack(ar[x]);count[k]=1;}}
        for(Frame f:frames){if(f==ref||!accepted.contains(f.index))continue;Bitmap b=loadJpeg(f.jpeg);
            try{
                if(b.getWidth()!=w||b.getHeight()!=h)continue;
                Shift c=align(ta,jpegThumb(b,w,h),w/8,h/8,8);
                if(c.correlation<.94||Math.abs(c.dx)>=8||Math.abs(c.dy)>=8){r.log+=f.index+":rejeitado;";continue;}
                // Refine full resolution using sparse, smoothed luminance samples.
                int dx0=c.dx*8,dy0=c.dy*8,bx=dx0,by=dy0;double best=Double.MAX_VALUE;
                for(int dy=dy0-4;dy<=dy0+4;dy+=2)for(int dx=dx0-4;dx<=dx0+4;dx+=2){
                    double error=0;int samples=0;
                    for(int y=80;y<h-80;y+=64){a.getPixels(ar,0,w,0,y,w,1);b.getPixels(br,0,w,0,y+dy,w,1);
                        for(int x=80;x<w-80;x+=64){error+=Math.abs(luma(ar[x])-luma(br[x+dx]));samples++;}}
                    if(samples>0&&error/samples<best){best=error/samples;bx=dx;by=dy;}
                }
                long included=0;
                for(int y=Math.max(0,-by);y<Math.min(h,h-by);y++){
                    a.getPixels(ar,0,w,0,y,w,1);b.getPixels(br,0,w,0,y+by,w,1);
                    for(int x=Math.max(0,-bx);x<Math.min(w,w-bx);x++){
                        int p=ar[x],q=br[x+bx];int yl=luma(p),yr=luma(q);
                        if(Math.abs(yl-yr)>14+Math.max(yl,yr)/12)continue;
                        int k=y*w+x;sum[k]+=pack(q);count[k]++;included++;
                    }
                }
                if(included>0){r.used++;r.log+=f.index+":"+bx+","+by+" accepted_pixels="+included+";";}
            }finally{b.recycle();}
        }
        if(r.used>1){Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            for(int y=0;y<h;y++){for(int x=0;x<w;x++){int k=y*w+x;ar[x]=average(sum[k],count[k]&255);}out.setPixels(ar,0,w,0,y,w,1);}r.bitmap=out;}
        a.recycle();return r;
    }
}
