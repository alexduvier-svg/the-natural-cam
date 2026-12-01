package br.com.duvier.renonativeraw;
/** Streaming Bayer demosaic, with edge-weighted green and color differences. */
final class BayerRows {
    final byte[] data;
    final int w,h;
    final int[] cfa;
    final float[][] lut=new float[4][65536];
    final float[] gains;
    // 0.1.10 (D4): lens shading gain per CFA position on a 1/8-resolution grid; null keeps the 0.1.9 result.
    float[][] shade;int sw,sh;
    // 0.1.10 (D2): pixels near sensor saturation are neutralized instead of turning magenta after WB.
    boolean clipHighlights;
    // 0.1.11: when true, rgb() stores in lastFrac the highest channel/saturation ratio (before clipping).
    boolean trackSaturation;float lastFrac;
    final int[] posOfColor=new int[3];
    BayerRows(byte[] data,int w,int h,int pattern,float[] black,int white,float[] gains){
        if(w<4||h<4||(long)w*h*2!=data.length||pattern<0||pattern>3)throw new IllegalArgumentException("RAW shape/CFA");
        this.data=data;this.w=w;this.h=h;this.gains=gains;
        int[][] patterns={{0,1,1,2},{1,0,2,1},{1,2,0,1},{2,1,1,0}};
        cfa=patterns[pattern];
        for(int p=3;p>=0;p--){int c=cfa[p];if(c!=1||p<2)posOfColor[c]=p;}
        for(int p=0;p<4;p++){
            if(!Float.isFinite(black[p])||white<=black[p])throw new IllegalArgumentException("black/white");
            float gain=cfa[p]==0?gains[0]:cfa[p]==2?gains[3]:gains[1+p/2];
            if(!Float.isFinite(gain)||gain<=0)throw new IllegalArgumentException("WB");
            for(int i=0;i<65536;i++)lut[p][i]=Math.max(0,i-black[p])/(white-black[p])*gain;
        }
    }
    // Reflect boundaries without changing Bayer phase.
    static int reflect(int x,int n){if(x<0)return -x;if(x>=n)return 2*n-2-x;return x;}
    int color(int x,int y){return cfa[((y&1)<<1)|(x&1)];}
    float value(int x,int y){
        x=reflect(x,w);y=reflect(y,h);int k=(y*w+x)*2,p=((y&1)<<1)|(x&1);
        float v=lut[p][(data[k]&255)|((data[k+1]&255)<<8)];
        return shade==null?v:v*shade[p][(y>>3)*sw+(x>>3)];
    }
    void greenRow(int y,float[] out){
        for(int x=0;x<w;x++){
            float c=value(x,y);
            if(color(x,y)==1){out[x]=c;continue;}
            float l=value(x-1,y),r=value(x+1,y),u=value(x,y-1),d=value(x,y+1);
            float dh=Math.abs(l-r)+.5f*Math.abs(2*c-value(x-2,y)-value(x+2,y));
            float dv=Math.abs(u-d)+.5f*Math.abs(2*c-value(x,y-2)-value(x,y+2));
            float wh=1/(.005f+dh),wv=1/(.005f+dv);
            // Convex blend only: no overshoot or synthetic edge sharpening.
            out[x]=(wh*(l+r)+wv*(u+d))/(2*(wh+wv));
        }
    }
    private float diff(int x,int y,float[] green){return value(x,y)-green[reflect(x,w)];}
    void rgb(int x,int y,float[] prev,float[] mid,float[] next,float[] out){
        int own=color(x,y);float g=mid[x];out[1]=g;
        for(int channel=0;channel<=2;channel+=2){
            if(channel==own){out[channel]=value(x,y);continue;}
            float delta;
            if(own==1){
                if(color(x-1,y)==channel)delta=(diff(x-1,y,mid)+diff(x+1,y,mid))*.5f;
                else delta=(diff(x,y-1,prev)+diff(x,y+1,next))*.5f;
            }else{
                float a=diff(x-1,y-1,prev),b=diff(x+1,y-1,prev),c=diff(x-1,y+1,next),d=diff(x+1,y+1,next);
                float wa=1/(.005f+Math.abs(prev[reflect(x-1,w)]-g)),wb=1/(.005f+Math.abs(prev[reflect(x+1,w)]-g));
                float wc=1/(.005f+Math.abs(next[reflect(x-1,w)]-g)),wd=1/(.005f+Math.abs(next[reflect(x+1,w)]-g));
                delta=(wa*a+wb*b+wc*c+wd*d)/(wa+wb+wc+wd);
            }
            out[channel]=Math.max(0,g+delta);
        }
        if(trackSaturation)lastFrac=frac(x,y,out);
        if(clipHighlights)clip(x,y,out);
    }
    /** Saturation level of each color at (x,y): WB gain times lens shading gain (raw white = 1). */
    float saturation(int color,int x,int y){
        int p=posOfColor[color];float gain=color==0?gains[0]:color==2?gains[3]:gains[1+p/2];
        return shade==null?gain:gain*shade[p][(reflect(y,h)>>3)*sw+(reflect(x,w)>>3)];
    }
    /**
     * D2: when any channel reaches 90-98 % of its own saturation, blend all channels down to the lowest
     * saturation level. A clipped highlight becomes neutral white instead of magenta; colors below 90 %
     * of saturation are untouched. No color is created.
     */
    float frac(int x,int y,float[] out){return Math.max(out[0]/saturation(0,x,y),Math.max(out[1]/saturation(1,x,y),out[2]/saturation(2,x,y)));}
    void clip(int x,int y,float[] out){
        float lr=saturation(0,x,y),lg=saturation(1,x,y),lb=saturation(2,x,y);
        float frac=Math.max(out[0]/lr,Math.max(out[1]/lg,out[2]/lb));
        if(!(frac>.90f))return;
        float t=Math.min(lr,Math.min(lg,lb)),k=Math.min(1,(frac-.90f)/.08f);
        for(int c=0;c<3;c++)out[c]+=(Math.min(out[c],t)-out[c])*k;
    }
    /**
     * D4: builds the per-CFA-position table from a Camera2 lens shading map given as gain(channel,col,row)
     * values in [R, Geven, Godd, B] order, bilinear over the full w x h sensor, sampled every 8 pixels.
     */
    void setShading(float[] grid,int cols,int rows){
        if(cols<2||rows<2||grid==null||grid.length!=cols*rows*4)throw new IllegalArgumentException("shading map");
        sw=(w+7)/8;sh=(h+7)/8;float[][] t=new float[4][sw*sh];
        for(int p=0;p<4;p++){
            int c=cfa[p],ch=c==0?0:c==2?3:(p<2?1:2);
            for(int j=0;j<sh;j++)for(int i=0;i<sw;i++){
                float gx=Math.min(w-1,i*8+4)/(float)(w-1)*(cols-1),gy=Math.min(h-1,j*8+4)/(float)(h-1)*(rows-1);
                int x0=Math.min(cols-2,(int)gx),y0=Math.min(rows-2,(int)gy);float fx=gx-x0,fy=gy-y0;
                float a=grid[((y0*cols)+x0)*4+ch],b=grid[((y0*cols)+x0+1)*4+ch],c2=grid[(((y0+1)*cols)+x0)*4+ch],d=grid[(((y0+1)*cols)+x0+1)*4+ch];
                float v=(a*(1-fx)+b*fx)*(1-fy)+(c2*(1-fx)+d*fx)*fy;
                if(!Float.isFinite(v)||v<=0)throw new IllegalArgumentException("shading gain");
                t[p][j*sw+i]=v;
            }
        }
        shade=t;
    }
    static float chromaStrength(float l){return .72f+.28f*Math.min(1,Math.max(0,l)/.045f);}
    static float toneGain(float l){return 1.10f/(1+.10f*Math.max(0,l));}
    /**
     * 0.1.10 (M4): same soft-knee family as toneGain, f(x)=a*x/(1+(a-1)*x) with a=1.6: 0 stays 0, 1 stays 1,
     * midtones about +0.5 EV, highlights rolled off instead of clipped. Applied as a luminance ratio.
     */
    static final float CURVE_A=1.6f;
    static float curveGain(float l){return CURVE_A/(1+(CURVE_A-1)*Math.max(0,l));}
    /** 0.1.12 "Cor OPPO": chroma gain in linear light, then black point and smoothstep contrast in sRGB. */
    static final float VIVID_CHROMA=1.10f,VIVID_BLACK=.05f,VIVID_CONTRAST=.25f;
    static float vivid(float v){v=Math.max(0,Math.min(1,(v-VIVID_BLACK)/(1-VIVID_BLACK)));return (1-VIVID_CONTRAST)*v+VIVID_CONTRAST*v*v*(3-2*v);}
}
