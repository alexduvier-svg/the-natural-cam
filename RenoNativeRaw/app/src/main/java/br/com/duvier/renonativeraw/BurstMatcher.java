package br.com.duvier.renonativeraw;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 0.1.7 (D1): matches burst capture results (by request index) with RAW and JPEG files (by sensor timestamp),
 * whatever order they arrive in. Pure Java for synthetic tests.
 */
final class BurstMatcher {
    private final int n;
    private final boolean[] wantJpeg;
    private final long[] ts;
    private final boolean[] hasResult;
    private final Map<Long,Integer> index=new HashMap<>();
    private final Set<Long> raws=new HashSet<>(),jpegs=new HashSet<>();
    private int results;
    private String problem;
    BurstMatcher(boolean[] wantJpeg){
        if(wantJpeg==null||wantJpeg.length==0)throw new IllegalArgumentException("burst");
        n=wantJpeg.length;this.wantJpeg=wantJpeg.clone();ts=new long[n];hasResult=new boolean[n];
    }
    int size(){return n;}
    boolean wantsJpeg(int i){return wantJpeg[i];}
    void result(int i,long timestamp){
        if(i<0||i>=n){fail("resultado fora da rajada: "+i);return;}
        if(hasResult[i]){fail("resultado repetido: "+i);return;}
        if(index.containsKey(timestamp)){fail("timestamp repetido: "+timestamp);return;}
        hasResult[i]=true;ts[i]=timestamp;index.put(timestamp,i);results++;
        checkOrphans();
    }
    void raw(long timestamp){if(!raws.add(timestamp))fail("RAW repetido: "+timestamp);checkOrphans();}
    void jpeg(long timestamp){if(!jpegs.add(timestamp))fail("JPEG repetido: "+timestamp);checkOrphans();}
    /** Once every result is in, any image whose timestamp matches no result is a mismatch. */
    private void checkOrphans(){
        if(results<n)return;
        for(long t:raws)if(!index.containsKey(t)){fail("RAW sem metadados: "+t);return;}
        for(long t:jpegs){Integer i=index.get(t);if(i==null||!wantJpeg[i]){fail("JPEG sem pedido: "+t);return;}}
    }
    private void fail(String s){if(problem==null)problem=s;}
    String problem(){return problem;}
    int results(){return results;}
    int rawCount(){return raws.size();}
    boolean complete(){
        if(problem!=null||results<n)return false;
        for(int i=0;i<n;i++){if(!raws.contains(ts[i]))return false;if(wantJpeg[i]&&!jpegs.contains(ts[i]))return false;}
        return true;
    }
    long timestamp(int i){if(!hasResult[i])throw new IllegalStateException("sem resultado "+i);return ts[i];}
    long[] timestamps(){long[] out=new long[results];int k=0;for(int i=0;i<n;i++)if(hasResult[i])out[k++]=ts[i];return out;}
}
