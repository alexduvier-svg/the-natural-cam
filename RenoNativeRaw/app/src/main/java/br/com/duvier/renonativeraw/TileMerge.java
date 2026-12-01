package br.com.duvier.renonativeraw;

import java.util.Locale;

/**
 * Burst merge by tiles, written from scratch from the published description of the method (Hasinoff et al.,
 * "Burst photography for high dynamic range and low-light imaging on mobile cameras", SIGGRAPH Asia 2016):
 *  1. alignment on a half-resolution grey image (one value per 2x2 Bayer block): a coarse global search, then
 *     per-tile refinement, always in whole grey pixels = 2 sensor pixels, so the Bayer phase is kept and no
 *     frame is ever interpolated (0.1.12's bilinear sub-pixel warp averaged 16 slightly blurred frames);
 *  2. merge of each CFA plane separately, in 16x16 tiles with 50 % overlap and a raised-cosine window: in the
 *     frequency domain each alternate frame is pulled towards the reference by A = |D|^2 / (|D|^2 + c*sigma^2),
 *     so where a frame disagrees with the reference by more than the noise explains (misalignment, motion,
 *     sub-pixel offset) the reference is kept, and where they agree the noise is averaged out.
 * No code from other implementations was used. Pure Java so it can be tested on the PC with real bursts.
 */
final class TileMerge {
    static final int TILE=16,STEP=8;
    /** Same x64 output scale as BurstFusion.SCALE16 (kept here so this class stays pure Java). */
    static final int SCALE16=64;
    static final class Params{double c=8;int globalRadius=40;int tileRadius=2;int alignTile=16;}
    static final class Result{float[] plane0,plane1,plane2,plane3;String log;int[][] offsets;}

    /** Normalized grey (mean of each 2x2 block) of a 16-bit Bayer frame. */
    static float[] grey(char[] raw,int w,int h,float black,float white){
        int gw=w/2,gh=h/2;float[] g=new float[gw*gh];float s=1f/(4*(white-black));
        for(int y=0;y<gh;y++){int r0=2*y*w,r1=r0+w;for(int x=0;x<gw;x++){int c=2*x;g[y*gw+x]=(raw[r0+c]+raw[r0+c+1]+raw[r1+c]+raw[r1+c+1]-4*black)*s;}}
        return g;
    }
    static float[] down2(float[] a,int w,int h){int w2=w/2,h2=h/2;float[] o=new float[w2*h2];for(int y=0;y<h2;y++)for(int x=0;x<w2;x++){int i=2*y*w+2*x;o[y*w2+x]=(a[i]+a[i+1]+a[i+w]+a[i+w+1])*.25f;}return o;}

    /** Mean absolute difference of a block of b displaced by (dy,dx) against a; Float.MAX when out of range. */
    static float cost(float[] a,float[] b,int w,int h,int y0,int x0,int bh,int bw,int dy,int dx,int step){
        if(y0+dy<0||x0+dx<0||y0+dy+bh>h||x0+dx+bw>w||y0<0||x0<0||y0+bh>h||x0+bw>w)return Float.MAX_VALUE;
        double s=0;int n=0;
        for(int y=y0;y<y0+bh;y+=step){int ra=y*w,rb=(y+dy)*w+dx;for(int x=x0;x<x0+bw;x+=step){s+=Math.abs(a[ra+x]-b[rb+x]);n++;}}
        return (float)(s/n);
    }

    /**
     * Per-tile integer offsets (in grey pixels) that bring frame b onto reference a. Returns [tilesY*tilesX][2]
     * with dy,dx, after a global search at 1/8 resolution and per-tile refinement at 1/2 and full grey resolution.
     */
    static int[][] align(float[] a,float[] b,int gw,int gh,Params p,int[] globalOut){
        float[] a2=down2(a,gw,gh),b2=down2(b,gw,gh);int w2=gw/2,h2=gh/2;
        float[] a4=down2(a2,w2,h2),b4=down2(b2,w2,h2);int w4=w2/2,h4=h2/2;
        // Global: exhaustive search at grey/4 (1/8 of the sensor), central 80 % of the frame.
        int r4=Math.max(1,p.globalRadius/4),my=h4/10,mx=w4/10;
        float best=Float.MAX_VALUE;int gy=0,gx=0;
        for(int dy=-r4;dy<=r4;dy++)for(int dx=-r4;dx<=r4;dx++){float c=cost(a4,b4,w4,h4,my+r4,mx+r4,h4-2*my-2*r4,w4-2*mx-2*r4,dy,dx,1);if(c<best){best=c;gy=dy;gx=dx;}}
        // Refine the global offset at grey/2 and full grey (+-2 each).
        int[] g={gy*2,gx*2};
        g=refineGlobal(a2,b2,w2,h2,g);g[0]*=2;g[1]*=2;
        g=refineGlobal(a,b,gw,gh,g);
        if(globalOut!=null){globalOut[0]=g[0];globalOut[1]=g[1];}
        // Per tile: at grey/2 (tile 8, +-tileRadius) then at full grey (tile 16, +-tileRadius).
        int T=p.alignTile,ty=(gh+T-1)/T,tx=(gw+T-1)/T;int[][] off=new int[ty*tx][2];
        for(int j=0;j<ty;j++)for(int i=0;i<tx;i++){
            int y0=j*T,x0=i*T,bh=Math.min(T,gh-y0),bw=Math.min(T,gw-x0);
            int cy=g[0]/2,cx=g[1]/2;float bc=Float.MAX_VALUE;int by=cy,bx=cx;
            for(int dy=-p.tileRadius;dy<=p.tileRadius;dy++)for(int dx=-p.tileRadius;dx<=p.tileRadius;dx++){
                float c=cost(a2,b2,w2,h2,y0/2,x0/2,Math.max(1,bh/2),Math.max(1,bw/2),cy+dy,cx+dx,1);if(c<bc){bc=c;by=cy+dy;bx=cx+dx;}}
            cy=by*2;cx=bx*2;bc=Float.MAX_VALUE;by=cy;bx=cx;
            for(int dy=-p.tileRadius;dy<=p.tileRadius;dy++)for(int dx=-p.tileRadius;dx<=p.tileRadius;dx++){
                float c=cost(a,b,gw,gh,y0,x0,bh,bw,cy+dy,cx+dx,1);if(c<bc){bc=c;by=cy+dy;bx=cx+dx;}}
            if(bc==Float.MAX_VALUE){by=g[0];bx=g[1];}
            off[j*tx+i][0]=by;off[j*tx+i][1]=bx;
        }
        return off;
    }
    private static int[] refineGlobal(float[] a,float[] b,int w,int h,int[] g){
        int my=h/10,mx=w/10,r=2;float best=Float.MAX_VALUE;int by=g[0],bx=g[1];
        int step=Math.max(1,Math.min(w,h)/256);
        for(int dy=-r;dy<=r;dy++)for(int dx=-r;dx<=r;dx++){
            int oy=g[0]+dy,ox=g[1]+dx,m=Math.max(Math.abs(oy),Math.abs(ox))+1;
            float c=cost(a,b,w,h,my+m,mx+m,h-2*my-2*m,w-2*mx-2*m,oy,ox,step);if(c<best){best=c;by=oy;bx=ox;}}
        return new int[]{by,bx};
    }

    // ---- 16-point FFT (radix 2), complex in place ----
    private static final float[] COS=new float[TILE],SIN=new float[TILE];private static final int[] REV=new int[TILE];
    static{for(int k=0;k<TILE;k++){COS[k]=(float)Math.cos(2*Math.PI*k/TILE);SIN[k]=(float)Math.sin(2*Math.PI*k/TILE);int r=0;for(int b=0;b<4;b++)if((k&(1<<b))!=0)r|=1<<(3-b);REV[k]=r;}}
    static void fft16(float[] re,float[] im,int off,int stride,boolean inverse){
        for(int i=0;i<TILE;i++){int j=REV[i];if(j>i){int a=off+i*stride,b=off+j*stride;float t=re[a];re[a]=re[b];re[b]=t;t=im[a];im[a]=im[b];im[b]=t;}}
        for(int size=2;size<=TILE;size<<=1){int half=size/2,step=TILE/size;
            for(int s=0;s<TILE;s+=size)for(int k=0;k<half;k++){
                float wr=COS[k*step],wi=inverse?SIN[k*step]:-SIN[k*step];
                int a=off+(s+k)*stride,b=off+(s+k+half)*stride;
                float xr=re[b]*wr-im[b]*wi,xi=re[b]*wi+im[b]*wr;
                re[b]=re[a]-xr;im[b]=im[a]-xi;re[a]+=xr;im[a]+=xi;}}
    }
    static void fft2(float[] re,float[] im,boolean inverse){
        for(int r=0;r<TILE;r++)fft16(re,im,r*TILE,1,inverse);
        for(int c=0;c<TILE;c++)fft16(re,im,c,TILE,inverse);
        if(inverse){float s=1f/(TILE*TILE);for(int i=0;i<re.length;i++){re[i]*=s;im[i]*=s;}}
    }

    /** Raised-cosine window; with 50 % overlap the shifted copies sum to 1. */
    static final float[] WIN=new float[TILE];
    static{for(int n=0;n<TILE;n++)WIN[n]=(float)(.5-.5*Math.cos(2*Math.PI*(n+.5)/TILE));}

    /** Source of whole frames (sensor-scale 16-bit Bayer); on the phone each call reads the frame from its file. */
    interface Frames{char[] raw(int z)throws java.io.IOException;}

    /** Float planes (tests): quantized to 16-bit with scale 60000 so the same code path is used. */
    static float[] mergePlane(float[][] planes,int ref,int pw,int ph,int[][][] offsets,int alignTile,double S,double O,double c){
        char[][] q=new char[planes.length][];
        for(int z=0;z<planes.length;z++){q[z]=new char[pw*ph];for(int i=0;i<pw*ph;i++)q[z][i]=(char)Math.max(0,Math.min(65535,Math.round(planes[z][i]*60000)));}
        return mergePlane(q,0,60000,ref,pw,ph,offsets,alignTile,S,O,c,null);
    }
    /**
     * Merges one CFA plane. planes[z] are 16-bit plane images (value = black + signal*scale), offsets[z] the per-tile
     * alignment of frame z (grey pixels = plane pixels). noise S,O for one frame on a [0,1] signal. Returns the
     * normalized merged plane. stats (may be null): [sum of noise-variance ratio, count] to estimate the effective
     * number of averaged frames (the merge keeps the reference where frames disagree, so it is below N).
     */
    static float[] mergePlane(char[][] planes,float black,float scale,int ref,int pw,int ph,int[][][] offsets,int alignTile,double S,double O,double c,double[] stats){
        float[] acc=new float[pw*ph],wsum=new float[pw*ph];
        float[] rr=new float[TILE*TILE],ri=new float[TILE*TILE],ar=new float[TILE*TILE],ai=new float[TILE*TILE],mr=new float[TILE*TILE],mi=new float[TILE*TILE];
        float[] wref=new float[TILE*TILE],wsq=new float[TILE*TILE];
        double win2=0;for(int y=0;y<TILE;y++)for(int x=0;x<TILE;x++){double v=WIN[y]*WIN[x];win2+=v*v;}
        int atx=(pw+alignTile-1)/alignTile;int n=planes.length;float inv=1f/scale;
        char[] refP=planes[ref];
        int used=1;for(int z=0;z<n;z++)if(z!=ref&&offsets[z]!=null)used++;
        for(int y0=-STEP;y0<ph;y0+=STEP)for(int x0=-STEP;x0<pw;x0+=STEP){
            double mean=0;
            for(int y=0;y<TILE;y++)for(int x=0;x<TILE;x++){float v=(at(refP,pw,ph,y0+y,x0+x)-black)*inv;mean+=v;rr[y*TILE+x]=v*WIN[y]*WIN[x];ri[y*TILE+x]=0;}
            mean/=TILE*TILE;
            fft2(rr,ri,false);
            double sigma2=Math.max(1e-12,S*Math.max(0,mean)+O)*win2,cs=c*sigma2;
            System.arraycopy(rr,0,mr,0,rr.length);System.arraycopy(ri,0,mi,0,ri.length);
            java.util.Arrays.fill(wref,1f);java.util.Arrays.fill(wsq,0f);
            int cy=Math.max(0,Math.min(ph-1,y0+TILE/2)),cx=Math.max(0,Math.min(pw-1,x0+TILE/2));
            int tIndex=(cy/alignTile)*atx+(cx/alignTile);
            for(int z=0;z<n;z++){if(z==ref||offsets[z]==null)continue;
                int dy=offsets[z][tIndex][0],dx=offsets[z][tIndex][1];char[] P=planes[z];
                for(int y=0;y<TILE;y++)for(int x=0;x<TILE;x++){ar[y*TILE+x]=(at(P,pw,ph,y0+y+dy,x0+x+dx)-black)*inv*WIN[y]*WIN[x];ai[y*TILE+x]=0;}
                fft2(ar,ai,false);
                for(int k=0;k<TILE*TILE;k++){
                    float dr=rr[k]-ar[k],di=ri[k]-ai[k];double d2=dr*dr+di*di;float A=(float)(d2/(d2+cs));
                    mr[k]+=ar[k]+A*dr;mi[k]+=ai[k]+A*di;
                    wref[k]+=A;wsq[k]+=(1-A)*(1-A);
                }
            }
            if(stats!=null){double r=0;for(int k=0;k<TILE*TILE;k++)r+=(wref[k]*wref[k]+wsq[k])/((double)used*used);stats[0]+=r/(TILE*TILE);stats[1]++;}
            for(int k=0;k<TILE*TILE;k++){mr[k]/=used;mi[k]/=used;}
            fft2(mr,mi,true);
            for(int y=0;y<TILE;y++){int yy=y0+y;if(yy<0||yy>=ph)continue;
                for(int x=0;x<TILE;x++){int xx=x0+x;if(xx<0||xx>=pw)continue;
                    acc[yy*pw+xx]+=mr[y*TILE+x];wsum[yy*pw+xx]+=WIN[y]*WIN[x];}}
        }
        for(int i=0;i<acc.length;i++)acc[i]=wsum[i]>1e-6f?acc[i]/wsum[i]:(refP[i]-black)*inv;
        return acc;
    }
    private static char at(char[] p,int w,int h,int y,int x){y=y<0?-y:y>=h?2*h-2-y:y;x=x<0?-x:x>=w?2*w-2-x:x;y=Math.max(0,Math.min(h-1,y));x=Math.max(0,Math.min(w-1,x));return p[y*w+x];}

    static char[] plane(char[] f,int w,int h,int pos){int gw=w/2,gh=h/2,oy=pos/2,ox=pos%2;char[] pl=new char[gw*gh];for(int y=0;y<gh;y++){int r=(2*y+oy)*w+ox;for(int x=0;x<gw;x++)pl[y*gw+x]=f[r+2*x];}return pl;}

    /** Whole frames in memory (PC lab). */
    static byte[] merge(char[][] frames,int w,int h,int[] cfa,float black,float white,double[] noise,int ref,Params p,StringBuilder log){
        try{return merge(z->frames[z],frames.length,w,h,cfa,black,white,noise,ref,null,p,log,null);}catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
    /**
     * Streaming merge (phone): alignment one frame at a time against the reference grey, then one CFA plane at a
     * time with only that plane of every frame in memory (16-bit), so the peak is about n*w*h/2 bytes instead of
     * n*w*h*2. use[z]=false skips a frame (e.g. exposure mismatch). Output: 16-bit little-endian mosaic in the x64
     * scale. out[0] (if given) receives the effective number of averaged frames.
     */
    static byte[] merge(Frames src,int n,int w,int h,int[] cfa,float black,float white,double[] noise,int ref,boolean[] use,Params p,StringBuilder log,double[] effective)throws java.io.IOException{
        int gw=w/2,gh=h/2;
        float[] refGrey=grey(src.raw(ref),w,h,black,white);
        int[][][] off=new int[n][][];int[] g=new int[2];
        for(int z=0;z<n;z++){if(z==ref||(use!=null&&!use[z]))continue;
            off[z]=align(refGrey,grey(src.raw(z),w,h,black,white),gw,gh,p,g);
            if(log!=null)log.append(z).append(':').append(g[0]*2).append(',').append(g[1]*2).append(';');}
        refGrey=null;
        float scale=white-black;byte[] out=new byte[w*h*2];double[] stats=new double[2];
        for(int pos=0;pos<4;pos++){
            int oy=pos/2,ox=pos%2,col=cfa[pos];
            char[][] planes=new char[n][];
            for(int z=0;z<n;z++)if(z==ref||off[z]!=null)planes[z]=plane(src.raw(z),w,h,pos);
            float[] m=mergePlane(planes,black,scale,ref,gw,gh,off,p.alignTile,noise[2*col],noise[2*col+1],p.c,stats);
            planes=null;
            for(int y=0;y<gh;y++)for(int x=0;x<gw;x++){
                int v=Math.round((m[y*gw+x]*scale+black)*SCALE16);v=Math.max(0,Math.min(65535,v));
                int k=((2*y+oy)*w+2*x+ox)*2;out[k]=(byte)v;out[k+1]=(byte)(v>>>8);}
        }
        double eff=stats[1]>0&&stats[0]>0?stats[1]/stats[0]:1;
        if(effective!=null&&effective.length>0)effective[0]=eff;
        if(log!=null)log.append(String.format(Locale.US,"c=%.1f;tile=%d;n_efetivo=%.2f",p.c,TILE,eff));
        return out;
    }
}
