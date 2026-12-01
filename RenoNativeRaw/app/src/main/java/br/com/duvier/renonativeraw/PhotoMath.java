package br.com.duvier.renonativeraw;
final class PhotoMath {
    private PhotoMath(){}
    static int y(int p){return (77*((p>>>16)&255)+150*((p>>>8)&255)+29*(p&255)+128)>>8;}
    static int clamp(int x){return Math.max(0,Math.min(255,x));}
    static double focusScore(int[] p,int w,int h){
        if(w<12||h<12||p.length!=w*h)return Double.NaN;
        // Central half of preview, 2x2 smoothing to reduce high-ISO grain bias.
        double energy=0,mean=0;int n=0;
        for(int yy=h/4;yy<h*3/4-4;yy+=2)for(int x=w/4;x<w*3/4-4;x+=2){
            double c=block(p,w,x,yy),r=block(p,w,x+2,yy),d=block(p,w,x,yy+2);
            double dx=r-c,dy=d-c;
            // Soft noise floor rather than rewarding single-pixel variations.
            energy+=Math.max(0,dx*dx+dy*dy-8);mean+=c;n++;
        }
        if(n<1||mean/n<8)return 0;
        double l=mean/n;return energy/n/((l+16)*(l+16));
    }
    static double focusScoreAdaptive(int[] p,int w,int h,int iso){
        if(w<16||h<16||p.length!=w*h)return Double.NaN;
        double floor=8+Math.min(32,Math.max(0,iso-800)/500.0);
        double energy=0,mean=0;int n=0;
        for(int yy=h/4;yy<h*3/4-6;yy+=2)for(int x=w/4;x<w*3/4-6;x+=2){
            double c=block(p,w,x,yy),r=block(p,w,x+4,yy),d=block(p,w,x,yy+4);
            double dx=r-c,dy=d-c;energy+=Math.max(0,dx*dx+dy*dy-floor);mean+=c;n++;
        }
        if(n<1||mean/n<8)return 0;
        double l=mean/n;return energy/n/((l+16)*(l+16));
    }
    /** 0.1.9: same score as focusScoreAdaptive, over the tapped region {x0,y0,x1,y1} instead of the center. */
    static double focusScoreAdaptiveRoi(int[] p,int w,int h,int iso,int x0,int y0,int x1,int y1){
        if(w<16||h<16||p.length!=w*h)return Double.NaN;
        x0=Math.max(0,x0);y0=Math.max(0,y0);x1=Math.min(w,x1);y1=Math.min(h,y1);
        if(x1-x0<12||y1-y0<12)return Double.NaN;
        double floor=8+Math.min(32,Math.max(0,iso-800)/500.0);
        double energy=0,mean=0;int n=0;
        for(int yy=y0;yy<y1-6;yy+=2)for(int x=x0;x<x1-6;x+=2){
            double c=block(p,w,x,yy),r=block(p,w,x+4,yy),d=block(p,w,x,yy+4);
            double dx=r-c,dy=d-c;energy+=Math.max(0,dx*dx+dy*dy-floor);mean+=c;n++;
        }
        if(n<1||mean/n<8)return 0;
        double l=mean/n;return energy/n/((l+16)*(l+16));
    }
    private static double block(int[] p,int w,int x,int yy){int i=yy*w+x;return (y(p[i])+y(p[i+1])+y(p[i+w])+y(p[i+w+1]))*.25;}
    static int chooseFocus(double[] scores,int center){
        if(center<0||center>=scores.length||!Double.isFinite(scores[center]))throw new IllegalArgumentException("center");
        int best=center;
        for(int i=0;i<scores.length;i++)if(Double.isFinite(scores[i])&&scores[i]>scores[best])best=i;
        // No needless lens change on a marginal peak.
        return scores[best]>scores[center]*1.06+0.000005?best:center;
    }
    static int clean(int center,int left,int right,int up,int down){
        int yy=y(center);
        int red=(center>>>16)&255,blue=center&255;
        float cr=red-yy,cb=blue-yy;
        float sumR=cr*2,sumB=cb*2,weights=2;
        // Use only neighbors with similar luminance and moderately similar chroma.
        for(int k=0;k<4;k++){
            int p=k==0?left:k==1?right:k==2?up:down;
            int l=y(p);int rr=((p>>>16)&255)-l,bb=(p&255)-l;
            float d=Math.abs(l-yy),c=Math.abs(rr-cr)+Math.abs(bb-cb);
            float weight=Math.max(0,1-d/20f)*Math.max(0,1-c/80f);
            sumR+=rr*weight;sumB+=bb*weight;weights+=weight;
        }
        float strength=.25f+.45f*(1-Math.min(1,yy/125f));
        int r=clamp(Math.round(yy+cr+(sumR/weights-cr)*strength));
        int b=clamp(Math.round(yy+cb+(sumB/weights-cb)*strength));
        // Solve the original luma for green; clipping/rounding may introduce small error.
        int g=clamp(Math.round((256f*yy-77*r-29*b)/150f));
        return 0xff000000|(r<<16)|(g<<8)|b;
    }
}
