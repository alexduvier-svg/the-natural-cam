package br.com.duvier.renonativeraw;
/** 0.1.8: background queue admits at most two Max bursts at once and never goes negative. */
public class JobGateTest {
 public static void main(String[] args)throws Exception{
  int checks=0;
  JobGate g=new JobGate(2);
  t(g.tryAcquire());t(g.tryAcquire());t(!g.tryAcquire());t(g.inUse()==2);checks+=4;
  g.release();t(g.inUse()==1);t(g.tryAcquire());t(!g.tryAcquire());checks+=3;
  g.release();g.release();t(g.inUse()==0);checks++;
  try{g.release();throw new AssertionError("negative");}catch(IllegalStateException ok){checks++;}
  try{new JobGate(0);throw new AssertionError("zero");}catch(IllegalArgumentException ok){checks++;}
  // Concurrent capture (camera thread) and processing (background thread) never exceed capacity.
  JobGate c=new JobGate(2);int[] max={0};Thread[] th=new Thread[8];
  for(int i=0;i<th.length;i++){th[i]=new Thread(()->{for(int k=0;k<20000;k++)if(c.tryAcquire()){synchronized(max){max[0]=Math.max(max[0],c.inUse());}c.release();}});th[i].start();}
  for(Thread x:th)x.join();
  t(max[0]<=2&&c.inUse()==0);checks++;
  System.out.println(checks+" job queue checks passed (capacity, release, concurrency)");
 }
 static void t(boolean b){if(!b)throw new AssertionError();}
}
