package br.com.duvier.renonativeraw;

import java.util.Arrays;
import java.util.Locale;

/** 0.1.7 (M7): inter-frame timing from SENSOR_TIMESTAMP values. Pure Java for synthetic tests. */
final class BurstTiming {
    final long[] sorted;
    final long totalNs,minNs,maxNs;
    final double meanNs;
    final int slowGaps;
    private BurstTiming(long[] sorted,long total,long min,long max,double mean,int slow){this.sorted=sorted;totalNs=total;minNs=min;maxNs=max;meanNs=mean;slowGaps=slow;}
    /** expectedFrameNs: nominal frame time; an interval above 1.5x it counts as a slow gap (0 disables). */
    static BurstTiming of(long[] timestamps,long expectedFrameNs){
        if(timestamps==null||timestamps.length==0)throw new IllegalArgumentException("timestamps");
        long[] s=timestamps.clone();Arrays.sort(s);
        if(s.length==1)return new BurstTiming(s,0,0,0,0,0);
        long min=Long.MAX_VALUE,max=0;int slow=0;
        for(int i=1;i<s.length;i++){long d=s[i]-s[i-1];min=Math.min(min,d);max=Math.max(max,d);if(expectedFrameNs>0&&d>expectedFrameNs*3/2)slow++;}
        long total=s[s.length-1]-s[0];
        return new BurstTiming(s,total,min,max,total/(double)(s.length-1),slow);
    }
    static String ms(double ns){return String.format(Locale.US,"%.1f",ns/1e6);}
    /** Offsets of each frame from the first, in capture order, milliseconds. */
    static String offsets(long[] timestamps){
        if(timestamps==null||timestamps.length==0)return "[]";
        long first=Long.MAX_VALUE;for(long t:timestamps)first=Math.min(first,t);
        StringBuilder b=new StringBuilder("[");
        for(int i=0;i<timestamps.length;i++){if(i>0)b.append(',');b.append(ms(timestamps[i]-first));}
        return b.append(']').toString();
    }
    String report(){
        return "burst_span_ms="+ms(totalNs)+"\ninterval_mean_ms="+ms(meanNs)+"\ninterval_min_ms="+ms(minNs)+"\ninterval_max_ms="+ms(maxNs)+"\nslow_gaps="+slowGaps+"\n";
    }
}
