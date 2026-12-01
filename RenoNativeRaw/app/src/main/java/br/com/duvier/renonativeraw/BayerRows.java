package br.com.duvier.renonativeraw;
/** Streaming Bayer demosaic, with edge-weighted green and color differences. */
final class BayerRows {
    final byte[] data;
    final int w,h;
    final int[] cfa;
    final float[][] lut=new float[4][65536];
    final float[] gains;
    BayerRows(byte[] data,int w,int h,int pattern,float[] black,int white,float[] gains){
        if(w<4||h<4||(long)w*h*2!=data.length||pattern<0||pattern>3)throw new IllegalArgumentException("RAW shape/CFA");
        this.data=data;this.w=w;this.h=h;this.gains=gains;
        int[][] patterns={{0,1,1,2},{1,0,2,1},{1,2,0,1},{2,1,1,0}};
        cfa=patterns[pattern];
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
        x=reflect(x,w);y=reflect(y,h);int k=(y*w+x)*2;
        return lut[((y&1)<<1)|(x&1)][(data[k]&255)|((data[k+1]&255)<<8)];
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
    }
    static float chromaStrength(float l){return .72f+.28f*Math.min(1,Math.max(0,l)/.045f);}
    static float toneGain(float l){return 1.10f/(1+.10f*Math.max(0,l));}
}
