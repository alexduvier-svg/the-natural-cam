package br.com.duvier.renonativeraw;
final class FocusPlan {
    private FocusPlan(){}
    static float[] positions(float max,float seed,boolean wide,boolean afterWide){
        java.util.TreeSet<Float> p=new java.util.TreeSet<>();
        p.add(Math.max(0,Math.min(max,seed)));
        if(wide){for(int i=0;i<=10;i++)p.add(max*i/10f);}
        else{float step=Math.max(.025f,max*(afterWide?.05f:.02f));for(int i=-2;i<=2;i++)p.add(Math.max(0,Math.min(max,seed+i*step)));}
        float[] out=new float[p.size()];int i=0;for(float v:p)out[i++]=v;return out;
    }
    static int best(float[] p,double[] scores,float seed){
        int best=-1,near=-1;
        for(int i=0;i<scores.length;i++)if(Double.isFinite(scores[i])){
            if(best<0||scores[i]>scores[best])best=i;
            if(near<0||Math.abs(p[i]-seed)<Math.abs(p[near]-seed))near=i;
        }
        if(best<0||scores[best]<.00004)return -1;
        if(near>=0&&scores[near]>=.00004&&scores[best]<=scores[near]*1.06+.000005)return near;
        return best;
    }
    static boolean ambiguous(double[] s,int best){
        double min=Double.POSITIVE_INFINITY;int count=0;
        for(double v:s)if(Double.isFinite(v)){min=Math.min(min,v);count++;}
        return count<2||s[best]<min*1.08+.000005;
    }
}
