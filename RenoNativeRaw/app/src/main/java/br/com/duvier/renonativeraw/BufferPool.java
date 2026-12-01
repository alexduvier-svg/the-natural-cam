package br.com.duvier.renonativeraw;

import java.util.ArrayDeque;

/**
 * 0.1.7 (D1): bounded pool of RAW-sized buffers. When empty, acquire() returns null and the caller leaves
 * images queued in the ImageReader (backpressure) instead of allocating more heap. Pure Java for tests.
 */
final class BufferPool {
    final int capacity,bytes;
    private final ArrayDeque<byte[]> free=new ArrayDeque<>();
    private int allocated,inUse,peak;
    BufferPool(int capacity,int bytes){
        if(capacity<1||bytes<1)throw new IllegalArgumentException("pool");
        this.capacity=capacity;this.bytes=bytes;
    }
    /** Buffers that fit in a heap budget, clamped to [min,max]. */
    static int fit(long budgetBytes,int frameBytes,int min,int max){
        long n=frameBytes<=0?min:budgetBytes/frameBytes;
        return (int)Math.max(min,Math.min(max,n));
    }
    byte[] acquire(){
        byte[] b=free.pollFirst();
        if(b==null){if(allocated>=capacity)return null;b=new byte[bytes];allocated++;}
        inUse++;peak=Math.max(peak,inUse);return b;
    }
    void release(byte[] b){
        if(b==null||b.length!=bytes)throw new IllegalArgumentException("buffer alheio");
        if(inUse<=0)throw new IllegalStateException("liberação sem uso");
        inUse--;free.addLast(b);
    }
    /** Drops every buffer so the heap is free before fusion. */
    void clear(){free.clear();allocated=inUse;}
    int allocated(){return allocated;}
    int inUse(){return inUse;}
    int peak(){return peak;}
}
