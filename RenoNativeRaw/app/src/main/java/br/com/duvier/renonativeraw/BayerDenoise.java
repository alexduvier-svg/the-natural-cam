package br.com.duvier.renonativeraw;

import java.util.Locale;

/**
 * 0.1.12: light noise cleaning inside the fused RAW (decision of 01/12/2026: the DNG comes "treated, with room for
 * Lightroom"). Works on each CFA plane separately (colors never mix), with an edge-preserving 5x5 bilateral whose
 * range follows the sensor's own noise model sigma(x) = sqrt(S*x + O), divided by the number of averaged frames.
 * Light = range 1.2 sigma and 50 % blend: removes part of the grain, keeps detail and leaves the rest to Lightroom.
 * No sharpening, no color, no tone in the DNG. Pure Java for synthetic tests.
 */
final class BayerDenoise {
    static final int OFF=0,LIGHT=1;
    private BayerDenoise(){}
    /**
     * data: w*h little-endian 16-bit sensels; black/white in the same scale; noise: S,O per color R,G,B for a
     * single frame on a normalized [0,1] signal (Camera2 SENSOR_NOISE_PROFILE); frames: mean samples per pixel.
     */
    static String apply(byte[] data,int w,int h,int[] cfa,float black,float white,double[] noise,double frames,int level){
        if(level==OFF)return "dng_limpeza=desligada";
        if(w<8||h<8||(w&1)!=0||(h&1)!=0||data.length!=w*h*2)throw new IllegalArgumentException("RAW shape");
        if(noise==null||noise.length!=6)throw new IllegalArgumentException("noise profile");
        float range=1.2f,mix=.5f;double n=Math.max(1,frames);
        int pw=w/2,ph=h/2;float scale=white-black;
        float[] ws=new float[25];for(int dy=-2;dy<=2;dy++)for(int dx=-2;dx<=2;dx++)ws[(dy+2)*5+dx+2]=(float)Math.exp(-(dx*dx+dy*dy)/2.0);
        // Range weight by |difference| / sigma, tabulated in 1/32 steps up to 8 sigma.
        float[] wr=new float[257];for(int i=0;i<wr.length;i++){double r=i/32.0;wr[i]=(float)Math.exp(-r*r/(2*range*range));}
        float[] plane=new float[pw*ph],out=new float[pw*ph];
        double removed=0;long count=0;
        for(int p=0;p<4;p++){
            int oy=p/2,ox=p%2,c=cfa[p];double S=noise[2*c]/n,O=noise[2*c+1]/n;
            for(int y=0;y<ph;y++)for(int x=0;x<pw;x++){int k=((2*y+oy)*w+2*x+ox)*2;plane[y*pw+x]=Math.max(0,(((data[k]&255)|((data[k+1]&255)<<8))-black)/scale);}
            for(int y=0;y<ph;y++)for(int x=0;x<pw;x++){
                float v=plane[y*pw+x];float sigma=(float)Math.sqrt(Math.max(1e-12,S*v+O));float inv=32f/sigma;
                float sum=0,wsum=0;
                for(int dy=-2;dy<=2;dy++){int yy=y+dy;yy=yy<0?-yy:yy>=ph?2*ph-2-yy:yy;int row=yy*pw;
                    for(int dx=-2;dx<=2;dx++){int xx=x+dx;xx=xx<0?-xx:xx>=pw?2*pw-2-xx:xx;float q=plane[row+xx];
                        int di=(int)(Math.abs(q-v)*inv);float wt=ws[(dy+2)*5+dx+2]*(di<257?wr[di]:0);sum+=wt*q;wsum+=wt;}}
                float d=v+mix*(sum/wsum-v);out[y*pw+x]=d;removed+=Math.abs(d-v)/sigma;count++;
            }
            for(int y=0;y<ph;y++)for(int x=0;x<pw;x++){int k=((2*y+oy)*w+2*x+ox)*2;
                int z=Math.round(out[y*pw+x]*scale+black);z=Math.max(0,Math.min(65535,z));data[k]=(byte)z;data[k+1]=(byte)(z>>>8);}
        }
        return String.format(Locale.US,"dng_limpeza=leve;amostras=%.2f;ajuste_medio_sigma=%.2f",n,removed/Math.max(1,count));
    }
}
