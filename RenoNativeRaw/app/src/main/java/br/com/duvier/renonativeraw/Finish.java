package br.com.duvier.renonativeraw;

import java.util.Arrays;
import java.util.Locale;

/**
 * 0.1.11: JPEG finishing for NATURAL only (decision of 01/12/2026: the DNG stays untouched, the JPEG may be
 * cleaned and sharpened, each optional). Works on luminance in sRGB 8-bit, streaming row by row:
 *  - noise: edge-preserving 5x5 bilateral whose range is set by the noise measured in the image itself;
 *  - sharpening: small-radius unsharp mask with a noise threshold, clamped to the local 3x3 min/max so it
 *    never creates halos. Chroma is kept: the luminance change is added equally to R, G and B.
 * Pure Java for synthetic tests.
 */
final class Finish {
    static final int NR_OFF=0,NR_LIGHT=1,NR_STRONG=2;
    interface Rows{void get(int y,int[] argb);}
    interface Sink{void put(int y,int[] argb);}
    private Finish(){}

    static float luma(int p){return .299f*((p>>>16)&255)+.587f*((p>>>8)&255)+.114f*(p&255);}

    /**
     * Noise (standard deviation of luminance) from the flattest 20 % of 8x8 blocks sampled on a grid. For white
     * noise, Y minus its 3x3 mean has 0.943 times the noise deviation, which is corrected here.
     */
    static float estimateNoise(Rows src,int w,int h){
        if(w<16||h<16)return .5f;
        int step=Math.max(24,Math.min(w,h)/40);
        float[] stds=new float[(w/step+1)*(h/step+1)];int n=0;
        int[][] rows=new int[10][w];float[][] y=new float[10][w];
        for(int by=1;by+9<h;by+=step){
            for(int r=0;r<10;r++){src.get(by-1+r,rows[r]);for(int x=0;x<w;x++)y[r][x]=luma(rows[r][x]);}
            for(int bx=1;bx+9<w;bx+=step){
                double s=0,s2=0;
                for(int r=1;r<9;r++)for(int x=bx;x<bx+8;x++){
                    float m=0;for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++)m+=y[r+dy][x+dx];
                    float d=y[r][x]-m/9;s+=d;s2+=d*d;
                }
                double mean=s/64,var=Math.max(0,s2/64-mean*mean);stds[n++]=(float)Math.sqrt(var);
            }
        }
        if(n==0)return .5f;
        float[] a=Arrays.copyOf(stds,n);Arrays.sort(a);
        return Math.max(.3f,a[Math.max(0,(int)(n*.2f))]/.943f);
    }

    /** Applies the finishing; returns a short log for the ficha. With nr==NR_OFF and !sharpen the output equals the input. */
    static final int SHARP_OFF=0,SHARP_NORMAL=1,SHARP_STRONG=2;
    static String apply(Rows src,Sink dst,int w,int h,int nr,int sharpenLevel){
        boolean sharpen=sharpenLevel!=SHARP_OFF;
        int[] row=new int[w];
        if(nr==NR_OFF&&!sharpen){for(int y=0;y<h;y++){src.get(y,row);dst.put(y,row);}return "limpeza=desligada;nitidez=nao";}
        float sigma=estimateNoise(src,w,h);
        // Bilateral: spatial sigma 1.2 px, range sigma 2x (light) or 3x (strong) the measured noise.
        float rangeSigma=sigma*(nr==NR_STRONG?3f:2f),mix=nr==NR_STRONG?1f:nr==NR_LIGHT?.65f:0f;
        float[] ws=new float[25];for(int dy=-2;dy<=2;dy++)for(int dx=-2;dx<=2;dx++)ws[(dy+2)*5+dx+2]=(float)Math.exp(-(dx*dx+dy*dy)/(2*1.2*1.2));
        float[] wr=new float[1025];for(int i=0;i<wr.length;i++){float d=i/4f;wr[i]=(float)Math.exp(-d*d/(2*rangeSigma*rangeSigma));}
        // Residual noise after cleaning sets the sharpening threshold, so grain is not amplified.
        float residual=sigma*(nr==NR_STRONG?.35f:nr==NR_LIGHT?.6f:1f),threshold=residual,amount=sharpenLevel==SHARP_STRONG?4.0f:AMOUNT,overshoot=sharpenLevel==SHARP_STRONG?.20f:OVERSHOOT;
        Ring orig=new Ring(src,w,h,10);
        float[][] dn=new float[8][];int[] dnTag={-9,-9,-9,-9,-9,-9,-9,-9};
        float[][] five=new float[5][];
        for(int s=0;s<h;s++){
            for(int i=0;i<5;i++)five[i]=dnRow(BayerRowsReflect.r(s-2+i,h),orig,dn,dnTag,w,h,nr,ws,wr,mix);
            float[] a=five[1],b=five[2],c=five[3];
            float[] y0=orig.y(s);int[] rgb=orig.rgb(s);
            for(int x=0;x<w;x++){
                int xl=x>0?x-1:1,xr=x<w-1?x+1:w-2;
                float v=b[x];
                if(sharpen){
                    // 5x5 binomial blur (sigma ~1 px): a usual capture-sharpening radius.
                    float bl=0;
                    for(int i=0;i<5;i++){float[] L=five[i];float rs=0;
                        for(int k=-2;k<=2;k++){int xx=x+k;xx=xx<0?-xx:xx>=w?2*w-2-xx:xx;rs+=L[xx]*BIN[k+2];}
                        bl+=rs*BIN[i];}
                    bl/=256f;
                    float d=v-bl,ad=Math.abs(d);
                    d=ad<=threshold?0:Math.signum(d)*(ad-threshold);
                    float lo=Math.min(Math.min(Math.min(a[xl],a[x]),Math.min(a[xr],b[xl])),Math.min(Math.min(b[xr],c[xl]),Math.min(c[x],c[xr])));
                    float hi=Math.max(Math.max(Math.max(a[xl],a[x]),Math.max(a[xr],b[xl])),Math.max(Math.max(b[xr],c[xl]),Math.max(c[x],c[xr])));
                    lo=Math.min(lo,v);hi=Math.max(hi,v);
                    // Allowed overshoot: 10 % of the local 3x3 range, invisible as a halo at 100 %.
                    float slack=(hi-lo)*overshoot;
                    v=Math.max(lo-slack,Math.min(hi+slack,v+amount*d));
                }
                int delta=Math.round(v-y0[x]),p=rgb[x];
                int r=clamp(((p>>>16)&255)+delta),g=clamp(((p>>>8)&255)+delta),bb=clamp((p&255)+delta);
                row[x]=(p&0xff000000)|(r<<16)|(g<<8)|bb;
            }
            dst.put(s,row);
        }
        return String.format(Locale.US,"ruido_sigma=%.2f;limpeza=%s;nitidez=%s",sigma,nr==NR_STRONG?"forte":nr==NR_LIGHT?"leve":"desligada",sharpenLevel==SHARP_STRONG?"forte":sharpen?"sim":"nao");
    }
    static float AMOUNT=2.5f,OVERSHOOT=.10f;
    private static final float[] BIN={1,4,6,4,1};
    private static int clamp(int v){return v<0?0:v>255?255:v;}
    private static float[] dnRow(int r,Ring orig,float[][] dn,int[] tag,int w,int h,int nr,float[] ws,float[] wr,float mix){
        int k=r&7;if(tag[k]==r)return dn[k];
        float[] out=dn[k]==null?new float[w]:dn[k];
        float[] c=orig.y(r);
        if(nr==NR_OFF){System.arraycopy(c,0,out,0,w);}
        else{
            float[][] n=new float[5][];for(int i=0;i<5;i++)n[i]=orig.y(BayerRowsReflect.r(r-2+i,h));
            for(int x=0;x<w;x++){
                float v=c[x],sum=0,wsum=0;
                for(int dy=0;dy<5;dy++){float[] line=n[dy];
                    for(int dx=-2;dx<=2;dx++){int xx=x+dx;xx=xx<0?-xx:xx>=w?2*w-2-xx:xx;float q=line[xx];
                        int di=(int)(Math.abs(q-v)*4);float wt=ws[dy*5+dx+2]*(di<1025?wr[di]:0);sum+=wt*q;wsum+=wt;}}
                out[x]=v+mix*(sum/wsum-v);
            }
        }
        dn[k]=out;tag[k]=r;return out;
    }
    /** Small cache of source rows (ARGB and luminance) keyed by row index. */
    private static final class Ring{
        final Rows src;final int w,h,n;final int[][] rgb;final float[][] y;final int[] tag;
        Ring(Rows src,int w,int h,int n){this.src=src;this.w=w;this.h=h;this.n=n;rgb=new int[n][w];y=new float[n][w];tag=new int[n];Arrays.fill(tag,-1);}
        private int load(int r){int k=r%n;if(tag[k]!=r){src.get(r,rgb[k]);for(int x=0;x<w;x++)y[k][x]=luma(rgb[k][x]);tag[k]=r;}return k;}
        float[] y(int r){return y[load(r)];}
        int[] rgb(int r){return rgb[load(r)];}
    }
    private static final class BayerRowsReflect{static int r(int y,int h){if(y<0)return -y;if(y>=h)return 2*h-2-y;return y;}}
}
