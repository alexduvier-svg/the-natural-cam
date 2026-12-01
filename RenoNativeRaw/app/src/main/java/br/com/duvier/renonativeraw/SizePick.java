package br.com.duvier.renonativeraw;

/** 0.1.7 (D3): pick output sizes by aspect ratio, orientation-agnostic. Pure Java for synthetic tests. */
final class SizePick {
    private SizePick(){}
    static final double TOLERANCE=.01;
    /** Long side over short side, so 4096x3072 and 3072x4096 are the same shape. */
    static double ratio(int w,int h){if(w<=0||h<=0)return Double.NaN;return Math.max(w,h)/(double)Math.min(w,h);}
    static boolean sameAspect(int w,int h,int refW,int refH,double tolerance){
        double a=ratio(w,h),b=ratio(refW,refH);
        return Double.isFinite(a)&&Double.isFinite(b)&&Math.abs(a-b)/b<=tolerance;
    }
    /** Largest area among sizes {w,h}; null when empty. Ties keep the first. */
    static int[] largest(int[][] sizes){
        int[] best=null;
        if(sizes!=null)for(int[] s:sizes){if(s==null||s.length<2||s[0]<=0||s[1]<=0)continue;if(best==null||(long)s[0]*s[1]>(long)best[0]*best[1])best=s;}
        return best;
    }
    /** Largest size with the reference aspect (tolerance relative); null when none matches. */
    static int[] largestSameAspect(int[][] sizes,int refW,int refH,double tolerance){
        int[] best=null;
        if(sizes!=null)for(int[] s:sizes){if(s==null||s.length<2||!sameAspect(s[0],s[1],refW,refH,tolerance))continue;if(best==null||(long)s[0]*s[1]>(long)best[0]*best[1])best=s;}
        return best;
    }
    static String list(int[][] sizes){
        if(sizes==null||sizes.length==0)return "[]";
        StringBuilder b=new StringBuilder("[");
        for(int i=0;i<sizes.length;i++){if(i>0)b.append(',');b.append(sizes[i][0]).append('x').append(sizes[i][1]);}
        return b.append(']').toString();
    }
}
