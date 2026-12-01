package br.com.duvier.renonativeraw;
final class FusionMath {
    private FusionMath(){}
    static double parabola(double left,double center,double right){
        double d=left-2*center+right;if(!Double.isFinite(d)||d<=1e-6)return 0;
        return Math.max(-1,Math.min(1,(left-right)/d));
    }
    static int interpolate(int a,int b,int c,int d,int wx,int wy){
        return (int)(((long)a*(256-wx)*(256-wy)+(long)b*wx*(256-wy)+(long)c*(256-wx)*wy+(long)d*wx*wy+32768)>>>16);
    }
    static double threshold(double signal,int white,double s,double o){
        double floor=white*.008;
        if(s<=0&&o<=0)return Math.max(white*.012,4*Math.sqrt(signal+1));
        double sigma=white*Math.sqrt(Math.max(0,s*(signal/white)+o));
        return Math.max(floor,Math.min(white*.045,2.5*sigma));
    }
}
