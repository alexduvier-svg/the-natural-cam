package br.com.duvier.renonativeraw;
/** 0.1.7: JPEG size choice (D3), burst timing (M7), result/image matching and buffer backpressure (D1). */
public class BurstCaptureTest {
 static int checks;
 public static void main(String[] args){
  sizes();timing();matcher();pool();
  System.out.println(checks+" burst capture checks passed (JPEG aspect, timing, matching, memory pool)");
 }
 static void sizes(){
  // A 16:9 JPEG larger than the 4:3 ones must not win when the RAW is 4:3.
  int[][] s={{4096,2304},{3072,2304},{1920,1080},{3264,2448},{640,480}};
  eq(SizePick.largest(s),4096,2304);
  eq(SizePick.largestSameAspect(s,4096,3072,SizePick.TOLERANCE),3264,2448);
  eq(SizePick.largestSameAspect(new int[][]{{4096,2304},{4096,3072}},4096,3072,SizePick.TOLERANCE),4096,3072);
  // Orientation does not matter: portrait sizes compare with landscape RAW.
  eq(SizePick.largestSameAspect(new int[][]{{2304,4096},{2448,3264}},4096,3072,SizePick.TOLERANCE),2448,3264);
  // 1 % tolerance: 4000x3008 (1.3298) passes, 4000x2960 (1.351) does not.
  t(SizePick.sameAspect(4000,3008,4096,3072,.01));t(!SizePick.sameAspect(4000,2960,4096,3072,.01));
  t(SizePick.largestSameAspect(new int[][]{{4096,2304},{1920,1080}},4096,3072,.01)==null);
  t(SizePick.largest(new int[0][])==null);
  t(SizePick.list(new int[][]{{4,3},{16,9}}).equals("[4x3,16x9]"));
 }
 static void timing(){
  long f=20_000_000L;
  long[] ts={1_000_000_000L,1_020_000_000L,1_040_000_000L,1_100_000_000L,1_120_000_000L};
  BurstTiming b=BurstTiming.of(new long[]{ts[3],ts[0],ts[4],ts[1],ts[2]},f);
  t(b.totalNs==120_000_000L);t(b.minNs==20_000_000L);t(b.maxNs==60_000_000L);t(Math.abs(b.meanNs-30_000_000.0)<1e-6);t(b.slowGaps==1);
  t(b.report().contains("interval_max_ms=60.0"));
  t(BurstTiming.offsets(ts).equals("[0.0,20.0,40.0,100.0,120.0]"));
  BurstTiming one=BurstTiming.of(new long[]{5},f);t(one.totalNs==0&&one.slowGaps==0);
  // 0.1.6-like sequential capture: ~600 ms per frame is all slow gaps at 50 ms frames.
  long[] slow=new long[16];for(int i=0;i<16;i++)slow[i]=i*600_000_000L;
  t(BurstTiming.of(slow,50_000_000L).slowGaps==15);
 }
 static void matcher(){
  boolean[] want={true,false,false,false};
  BurstMatcher m=new BurstMatcher(want);
  // Images arrive before metadata and out of order.
  m.raw(300);m.raw(100);m.jpeg(100);
  m.result(2,300);m.result(0,100);t(!m.complete());
  m.raw(200);m.result(1,200);m.result(3,400);t(!m.complete());t(m.problem()==null);
  m.raw(400);t(m.complete());t(m.timestamp(3)==400);t(m.timestamps().length==4);
  // A JPEG nobody asked for is a mismatch.
  BurstMatcher j=new BurstMatcher(new boolean[]{true,false});j.result(0,1);j.result(1,2);j.raw(1);j.raw(2);j.jpeg(1);j.jpeg(2);t(j.problem()!=null&&!j.complete());
  // RAW whose timestamp matches no result.
  BurstMatcher o=new BurstMatcher(new boolean[]{false});o.raw(9);o.result(0,1);t(o.problem()!=null);
  // Missing JPEG keeps it incomplete; duplicates are problems.
  BurstMatcher n=new BurstMatcher(new boolean[]{true});n.result(0,7);n.raw(7);t(!n.complete()&&n.problem()==null);n.jpeg(7);t(n.complete());
  BurstMatcher d=new BurstMatcher(new boolean[]{false,false});d.result(0,5);d.result(0,6);t(d.problem()!=null);
  BurstMatcher e=new BurstMatcher(new boolean[]{false,false});e.result(0,5);e.result(1,5);t(e.problem()!=null);
  BurstMatcher r=new BurstMatcher(new boolean[]{false});r.raw(5);r.raw(5);t(r.problem()!=null);
 }
 static void pool(){
  BufferPool p=new BufferPool(2,8);
  byte[] a=p.acquire(),b=p.acquire();t(a!=null&&b!=null&&a!=b);t(p.acquire()==null);t(p.peak()==2);
  p.release(a);byte[] c=p.acquire();t(c==a);t(p.allocated()==2);
  try{p.release(new byte[4]);t(false);}catch(IllegalArgumentException ok){checks++;}
  p.release(b);p.release(c);try{p.release(c);t(false);}catch(IllegalStateException ok){checks++;}
  p.clear();t(p.allocated()==0);
  int frame=4096*3072*2;
  t(BufferPool.fit(512L<<20,frame,2,6)==6);t(BufferPool.fit(100L<<20,frame,2,6)==4);t(BufferPool.fit(10L<<20,frame,2,6)==2);t(BufferPool.fit(-5,frame,2,6)==2);
 }
 static void eq(int[] s,int w,int h){if(s==null||s[0]!=w||s[1]!=h)throw new AssertionError((s==null?"null":s[0]+"x"+s[1])+" != "+w+"x"+h);checks++;}
 static void t(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
}
