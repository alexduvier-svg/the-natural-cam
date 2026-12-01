package br.com.duvier.renonativeraw;

/**
 * 8x8 RAW thumbnail and sharpness used to pick the fusion reference. Code moved verbatim from
 * BurstFusion (0.1.6) so it can be tested in pure Java; the arithmetic is unchanged.
 */
final class RawThumb {
    private RawThumb(){}
    private static int get(byte[] a,int p){return (a[p*2]&255)|((a[p*2+1]&255)<<8);}
    static float[] rawThumb(byte[] a,int w,int h){
        int tw=w/8,th=h/8;float[] t=new float[tw*th];
        for(int y=0;y<th;y++)for(int x=0;x<tw;x++){int sum=0;
            for(int dy=0;dy<8;dy++)for(int dx=0;dx<8;dx++)sum+=get(a,(y*8+dy)*w+x*8+dx);
            t[y*tw+x]=sum/64f;
        }return t;
    }
    static double sharpness(float[] t,int w,int h){
        double s=0;int n=0;
        for(int y=h/4;y<h*3/4-2;y+=2)for(int x=w/4;x<w*3/4-2;x+=2){
            double dx=(t[y*w+x+2]+t[(y+1)*w+x+2]-t[y*w+x]-t[(y+1)*w+x])/2;
            double dy=(t[(y+2)*w+x]+t[(y+2)*w+x+1]-t[y*w+x]-t[y*w+x+1])/2;
            s+=Math.min(dx*dx+dy*dy,1e7);n++;
        }return s/Math.max(1,n);
    }
}
