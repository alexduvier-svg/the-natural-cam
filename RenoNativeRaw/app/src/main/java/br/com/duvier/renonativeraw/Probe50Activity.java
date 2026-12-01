package br.com.duvier.renonativeraw;

import android.app.Activity;
import android.content.ContentValues;
import android.graphics.ImageFormat;
import android.hardware.camera2.*;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/**
 * 0.1.15 probe (diagnostic only, opened by adb): can a third-party app get the tele's 8192x6144 RAW through the
 * OPPO/MediaTek vendor keys (remosaic)? Tries a few configurations, captures one frame each and writes a report
 * (and the first 50 MP buffer, if any) to Download/RenoNativeRaw/probe. Does not touch the main camera screen.
 */
public class Probe50Activity extends Activity {
    private TextView text;private final StringBuilder report=new StringBuilder();
    private HandlerThread thread;private Handler h;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);text=new TextView(this);text.setTextSize(11);text.setPadding(24,48,24,24);ScrollView s=new ScrollView(this);s.addView(text);setContentView(s);
        thread=new HandlerThread("probe");thread.start();h=new Handler(thread.getLooper());
        new Thread(this::run).start();
    }
    private void log(String s){report.append(s).append('\n');runOnUiThread(()->text.setText(report));}
    @SuppressWarnings({"unchecked","rawtypes"})
    private void run(){
        String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date());
        log("Probe 50 MP — "+MainActivity.VERSION+" — "+stamp+" — "+Build.MODEL);
        try{
            CameraManager m=getSystemService(CameraManager.class);CameraCharacteristics c=m.getCameraCharacteristics("4");
            for(CameraCharacteristics.Key k:c.getKeys()){String n=k.getName().toLowerCase(Locale.US);
                if(n.contains("raw.size")||n.contains("pixel.array")||n.contains("remosaic")||n.contains("pixel.size")||n.contains("maximumresolution")){Object v=c.get(k);log("caracteristica "+k.getName()+" = "+str(v));}}
            List<CaptureRequest.Key<?>> req=c.getAvailableCaptureRequestKeys();List<CaptureRequest.Key<?>> ses=c.getAvailableSessionKeys();
            CaptureRequest.Key remosaic=null,rawSize=null,packed=null,process=null;
            for(CaptureRequest.Key<?> k:req){String n=k.getName();String l=n.toLowerCase(Locale.US);
                if(l.contains("remosaic")||l.contains("raw.size")||l.contains("packedraw")||l.contains("processraw")||l.contains("raw.bpp"))log("chave de pedido "+n);
                if(l.endsWith("remosaicenable")&&!l.contains("seamless"))remosaic=k;if(l.endsWith("custom.support.raw.size"))rawSize=k;if(l.endsWith("packedraw.enable"))packed=k;if(l.endsWith("processraw.enable"))process=k;}
            if(ses!=null)for(CaptureRequest.Key<?> k:ses)log("chave de sessão "+k.getName());
            log("tamanhos RAW anunciados: "+Arrays.toString(c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(ImageFormat.RAW_SENSOR)));
            int[][] tries={{8192,6144,0},{8192,6144,1},{4096,3072,1},{8192,6144,2}};
            String[] names={"A: RAW 8192x6144 sem chaves","B: RAW 8192x6144 + remosaic + raw.size","C: RAW 4096x3072 + remosaic + raw.size","D: RAW 8192x6144 + remosaic + raw.size + packed/process desligados"};
            boolean saved=false;
            for(int i=0;i<tries.length;i++){
                log("\n--- "+names[i]);
                try{
                    Image im=captureOne(m,tries[i][0],tries[i][1],tries[i][2]>0?remosaic:null,tries[i][2]>0?rawSize:null,tries[i][2]==2?packed:null,tries[i][2]==2?process:null);
                    if(im==null){log("resultado: nenhuma imagem em 6 s");continue;}
                    Image.Plane p=im.getPlanes()[0];ByteBuffer buf=p.getBuffer();
                    log("resultado: imagem "+im.getWidth()+"x"+im.getHeight()+" formato "+im.getFormat()+" rowStride "+p.getRowStride()+" pixelStride "+p.getPixelStride()+" bytes "+buf.remaining());
                    long sum=0;int max=0,n=0;ByteBuffer d=buf.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN);
                    for(int k=0;k+1<d.limit()&&n<2_000_000;k+=2*97){int v=d.getShort(k)&0xffff;sum+=v;max=Math.max(max,v);n++;}
                    log("amostra: media "+(n==0?0:sum/n)+" max "+max);
                    if(!saved&&im.getWidth()>=8000){saved=true;save("probe_"+stamp+"_"+im.getWidth()+"x"+im.getHeight()+"_stride"+p.getRowStride()+".raw",buf);log("buffer salvo.");}
                    im.close();
                }catch(Throwable t){log("falhou: "+t.getClass().getSimpleName()+": "+t.getMessage());}
            }
        }catch(Throwable t){log("erro geral: "+t);}
        try{save("probe50mp_"+stamp+".txt",ByteBuffer.wrap(report.toString().getBytes(StandardCharsets.UTF_8)));}catch(Exception e){log("relatório não salvo: "+e);}
        log("\nFIM");
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private Image captureOne(CameraManager m,int w,int hgt,CaptureRequest.Key remosaic,CaptureRequest.Key rawSize,CaptureRequest.Key packed,CaptureRequest.Key process)throws Exception{
        CountDownLatch opened=new CountDownLatch(1);CameraDevice[] dev=new CameraDevice[1];String[] err={null};
        m.openCamera("4",new CameraDevice.StateCallback(){
            public void onOpened(CameraDevice d){dev[0]=d;opened.countDown();}
            public void onDisconnected(CameraDevice d){d.close();err[0]="desconectada";opened.countDown();}
            public void onError(CameraDevice d,int e){d.close();err[0]="erro "+e;opened.countDown();}},h);
        if(!opened.await(5,TimeUnit.SECONDS)||dev[0]==null)throw new IllegalStateException("câmera não abriu: "+err[0]);
        CameraDevice d=dev[0];ImageReader reader=ImageReader.newInstance(w,hgt,ImageFormat.RAW_SENSOR,2);
        try{
            BlockingQueue<Image> q=new LinkedBlockingQueue<>();reader.setOnImageAvailableListener(r->{Image i=r.acquireNextImage();if(i!=null)q.offer(i);},h);
            CaptureRequest.Builder rb=d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);rb.addTarget(reader.getSurface());
            rb.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_OFF);rb.set(CaptureRequest.SENSOR_SENSITIVITY,400);rb.set(CaptureRequest.SENSOR_EXPOSURE_TIME,10_000_000L);
            rb.set(CaptureRequest.SENSOR_FRAME_DURATION,33_333_333L);
            if(remosaic!=null)try{rb.set(remosaic,new int[]{1});log("pedido: remosaic=1");}catch(Throwable t){log("remosaic recusado: "+t.getMessage());}
            if(rawSize!=null)try{rb.set(rawSize,new int[]{8192,6144});log("pedido: raw.size=8192x6144");}catch(Throwable t){log("raw.size recusado: "+t.getMessage());}
            if(packed!=null)try{rb.set(packed,new int[]{0});log("pedido: packedRaw=0");}catch(Throwable t){log("packedRaw recusado: "+t.getMessage());}
            if(process!=null)try{rb.set(process,new int[]{0});log("pedido: processRaw=0");}catch(Throwable t){log("processRaw recusado: "+t.getMessage());}
            CaptureRequest request=rb.build();
            CountDownLatch configured=new CountDownLatch(1);CameraCaptureSession[] sess=new CameraCaptureSession[1];
            SessionConfiguration sc=new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,Collections.singletonList(new OutputConfiguration(reader.getSurface())),
                r->h.post(r),new CameraCaptureSession.StateCallback(){
                    public void onConfigured(CameraCaptureSession s){sess[0]=s;configured.countDown();}
                    public void onConfigureFailed(CameraCaptureSession s){err[0]="configuração recusada pela câmera";configured.countDown();}});
            sc.setSessionParameters(request);
            d.createCaptureSession(sc);
            if(!configured.await(6,TimeUnit.SECONDS)||sess[0]==null)throw new IllegalStateException("sessão: "+(err[0]==null?"sem resposta":err[0]));
            CaptureResult[] res=new CaptureResult[1];
            sess[0].capture(request,new CameraCaptureSession.CaptureCallback(){
                public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest rq,TotalCaptureResult r){res[0]=r;}
                public void onCaptureFailed(CameraCaptureSession s,CaptureRequest rq,CaptureFailure f){log("captura falhou: motivo "+f.getReason());}},h);
            Image im=q.poll(6,TimeUnit.SECONDS);
            if(res[0]!=null)log("resultado: ISO "+res[0].get(CaptureResult.SENSOR_SENSITIVITY)+" tempo "+res[0].get(CaptureResult.SENSOR_EXPOSURE_TIME));
            sess[0].close();
            return im;
        }finally{d.close();Thread.sleep(300);if(reader!=null){/* closed after the image is read */}}
    }
    private void save(String name,ByteBuffer data)throws Exception{
        ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,name);v.put(MediaStore.MediaColumns.MIME_TYPE,name.endsWith(".txt")?"text/plain":"application/octet-stream");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/RenoNativeRaw/probe");
        Uri u=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);if(u==null)throw new IllegalStateException("MediaStore");
        try(OutputStream o=getContentResolver().openOutputStream(u)){ByteBuffer d=data.duplicate();byte[] chunk=new byte[1<<20];while(d.hasRemaining()){int k=Math.min(chunk.length,d.remaining());d.get(chunk,0,k);o.write(chunk,0,k);}}
    }
    private static String str(Object v){if(v instanceof int[])return Arrays.toString((int[])v);if(v instanceof float[])return Arrays.toString((float[])v);if(v instanceof long[])return Arrays.toString((long[])v);if(v instanceof byte[])return Arrays.toString((byte[])v);return String.valueOf(v);}
    @Override protected void onDestroy(){super.onDestroy();if(thread!=null)thread.quitSafely();}
}
