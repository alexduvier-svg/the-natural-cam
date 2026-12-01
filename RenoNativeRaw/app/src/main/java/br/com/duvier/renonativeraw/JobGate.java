package br.com.duvier.renonativeraw;

/**
 * 0.1.8: limits how many Max RAW bursts exist at once (being captured, waiting or being processed), so the
 * background queue never holds more RAW on disk and in memory than the phone can handle. Pure Java for tests.
 */
final class JobGate {
    final int capacity;
    private int inUse;
    JobGate(int capacity){if(capacity<1)throw new IllegalArgumentException("capacity");this.capacity=capacity;}
    synchronized boolean tryAcquire(){if(inUse>=capacity)return false;inUse++;return true;}
    synchronized void release(){if(inUse<=0)throw new IllegalStateException("liberação sem uso");inUse--;}
    synchronized int inUse(){return inUse;}
}
