package br.com.duvier.renonativeraw;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.Range;
import android.util.Size;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final String ID = "4";
    private TextureView view;
    private TextView status, live, details;
    private Button focus, shot, zoom, manual, ev;
    private SeekBar distance;
    private HandlerThread thread;
    private Handler h;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private CameraCharacteristics chars;
    private CaptureRequest.Builder preview;
    private Surface surface;
    private ImageReader rawReader, jpegReader;
    private boolean opening, withJpeg = true, busy, waitingAf, afTriggered, takeAfterFocus, locked, manualMode;
    private float ratio = 1f, manualDiopters = .8f;
    private int evIndex, generation, afToken, captureToken;
    private String extensions = "";
    private Integer lensState;
    private TotalCaptureResult stillResult;
    private Image pendingRaw, pendingJpeg;
    private int zoomIndex;
    private final float[] ratios = {1f,2f,10f/3.5f};
    private final String[] zoomLabels = {"3,5×","7×","10×"};
    private final String[] states = {"Inativo","Busca passiva","Foco passivo","Busca ativa","Foco travado","Falha de foco","Passivo sem foco"};

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(12),dp(8),dp(12),dp(8));
        root.setBackgroundColor(0xff101010);
        TextView title = label("RENO NATIVE RAW  •  0.1.0",18); root.addView(title);
        details=label("Teleobjetiva ID 4 · diagnóstico sem filtros",12); root.addView(details);
        view=new TextureView(this);
        root.addView(view,new LinearLayout.LayoutParams(-1,0,1));
        live=label("ISO —  |  Tempo —  |  Foco —",12); root.addView(live);
        status=label("Inicializando…",14); root.addView(status);
        LinearLayout row = new LinearLayout(this);
        zoom=button(row,"3,5×",()->post(this::cycleZoom));
        ev=button(row,"EV 0",()->post(this::cycleEv));
        manual=button(row,"AF",()->post(this::toggleManual));
        root.addView(row);
        distance=new SeekBar(this); distance.setMax(1000); distance.setProgress(320); distance.setVisibility(View.GONE); root.addView(distance);
        distance.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int p,boolean fromUser) {
                if(fromUser) post(()->{ if(!manualMode||busy||preview==null)return;
                    Float max=chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
                    manualDiopters=p/1000f*(max==null?0:max);
                    try { preview.set(CaptureRequest.LENS_FOCUS_DISTANCE,manualDiopters); repeat(); }
                    catch(Exception e){message("Foco manual: "+e.getMessage());}
                });
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        LinearLayout bottom=new LinearLayout(this);
        focus=button(bottom,"◎ FOCAR",()->post(()->startFocus(false)));
        shot=button(bottom,"● FOTO",()->post(this::shutter));
        root.addView(bottom);
        setContentView(root);
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int ht){requestOpen();}
            public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int ht){}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s){return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture s){}
        });
    }
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffeeeeee);return t;}
    private Button button(LinearLayout r,String s,Runnable a){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setMinHeight(dp(48));r.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->a.run());return b;}
    private void message(String s){runOnUiThread(()->status.setText(s));}
    private void post(Runnable r){Handler q=h;if(q!=null)q.post(r);}
    @Override protected void onResume(){super.onResume();thread=new HandlerThread("reno-camera");thread.start();h=new Handler(thread.getLooper());if(view.isAvailable())requestOpen();}
    @Override protected void onPause(){
        Handler q=h;
        if(q!=null){q.post(this::closeCamera);thread.quitSafely();try{thread.join(2500);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
        h=null;thread=null;super.onPause();
    }
    private void requestOpen(){
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},10);return;}
        post(this::openCamera);
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==10&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)requestOpen();else message("Permissão de câmera necessária.");}
    private static Size biggest(Size[] sizes){if(sizes==null||sizes.length==0)return null;return Collections.max(Arrays.asList(sizes),Comparator.comparingLong(s->(long)s.getWidth()*s.getHeight()));}
    private static Size previewSize(Size[] sizes){
        if(sizes==null||sizes.length==0)return null;
        Size best=null;long score=Long.MAX_VALUE;
        for(Size s:sizes){long p=(long)s.getWidth()*s.getHeight();long n=Math.abs(p-1440L*1080)+Math.round(Math.abs(s.getWidth()/(double)s.getHeight()-4.0/3)*3000000);
            if(n<score){best=s;score=n;}}
        return best;
    }
    private void openCamera(){
        if(camera!=null||opening||!view.isAvailable()||checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;
        opening=true;
        int token=++generation;
        try {
            CameraManager m=getSystemService(CameraManager.class);
            if(!Arrays.asList(m.getCameraIdList()).contains(ID))throw new IllegalStateException("ID 4 indisponível; sem troca silenciosa de lente.");
            chars=m.getCameraCharacteristics(ID);
            float[] focals=chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if(focals==null||focals.length==0||Math.abs(focals[0]-12.19f)>1f)throw new IllegalStateException("ID 4 não corresponde à tele de 12,19 mm.");
            int[] caps=chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
            if(caps==null||Arrays.stream(caps).noneMatch(x->x==CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW))throw new IllegalStateException("RAW não anunciado em ID 4.");
            try{extensions=m.getCameraExtensionCharacteristics(ID).getSupportedExtensions().toString();}catch(Exception e){extensions="consulta falhou";}
            StreamConfigurationMap map=chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if(map==null)throw new IllegalStateException("Mapa de formatos indisponível.");
            Size raw=biggest(map.getOutputSizes(ImageFormat.RAW_SENSOR));
            Size jpg=biggest(map.getOutputSizes(ImageFormat.JPEG));
            Size ps=previewSize(map.getOutputSizes(SurfaceTexture.class));
            if(raw==null||ps==null)throw new IllegalStateException("RAW_SENSOR ou prévia indisponível.");
            rawReader=ImageReader.newInstance(raw.getWidth(),raw.getHeight(),ImageFormat.RAW_SENSOR,2);
            rawReader.setOnImageAvailableListener(r->receive(r,true),h);
            if(jpg!=null){jpegReader=ImageReader.newInstance(jpg.getWidth(),jpg.getHeight(),ImageFormat.JPEG,2);jpegReader.setOnImageAvailableListener(r->receive(r,false),h);}
            SurfaceTexture st=view.getSurfaceTexture();if(st==null)throw new IllegalStateException("Visor indisponível.");
            st.setDefaultBufferSize(ps.getWidth(),ps.getHeight());surface=new Surface(st);
            withJpeg=jpegReader!=null;
            String d="ID 4 • RAW "+raw.getWidth()+"×"+raw.getHeight()+" • extensões "+extensions;
            runOnUiThread(()->details.setText(d));
            m.openCamera(ID,new CameraDevice.StateCallback(){
                public void onOpened(CameraDevice c){if(token!=generation){c.close();return;}opening=false;camera=c;configure();}
                public void onDisconnected(CameraDevice c){c.close();if(token==generation){closeCamera();message("Câmera desconectada.");}}
                public void onError(CameraDevice c,int e){c.close();if(token==generation){closeCamera();message("Erro ao abrir ID 4: "+e);}}
            },h);
        }catch(Exception e){closeCamera();message("Falha: "+e.getMessage());}
    }
    private void configure(){
        try{
            ArrayList<Surface> outputs=new ArrayList<>();outputs.add(surface);outputs.add(rawReader.getSurface());if(withJpeg)outputs.add(jpegReader.getSurface());
            int token=generation;
            camera.createCaptureSession(outputs,new CameraCaptureSession.StateCallback(){
                public void onConfigured(CameraCaptureSession s){if(token!=generation){s.close();return;}session=s;
                    try{preview=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);preview.addTarget(surface);apply(preview);repeat();message(withJpeg?"RAW + JPEG prontos. Toque FOCAR ou FOTO.":"Somente RAW: JPEG simultâneo indisponível.");}
                    catch(Exception e){message("Prévia falhou: "+e.getMessage());}
                }
                public void onConfigureFailed(CameraCaptureSession s){s.close();if(token!=generation)return;if(withJpeg){withJpeg=false;message("Sessão dupla recusada. Tentando RAW isolado.");configure();}else message("Sessão RAW recusada pelo aparelho.");}
            },h);
        }catch(Exception e){message("Sessão: "+e.getMessage());}
    }
    private void apply(CaptureRequest.Builder b){
        b.set(CaptureRequest.CONTROL_MODE,CaptureRequest.CONTROL_MODE_AUTO);
        b.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON);
        b.set(CaptureRequest.CONTROL_AWB_MODE,CaptureRequest.CONTROL_AWB_MODE_AUTO);
        b.set(CaptureRequest.CONTROL_AF_MODE,manualMode?CaptureRequest.CONTROL_AF_MODE_OFF:CaptureRequest.CONTROL_AF_MODE_AUTO);
        b.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
        if(manualMode)b.set(CaptureRequest.LENS_FOCUS_DISTANCE,manualDiopters);
        Range<Float> r=chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
        if(r!=null)b.set(CaptureRequest.CONTROL_ZOOM_RATIO,r.clamp(ratio));
        Range<Integer> er=chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        if(er!=null)b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,er.clamp(evIndex));
    }
    private void repeat()throws CameraAccessException{if(session!=null&&preview!=null)session.setRepeatingRequest(preview.build(),monitor,h);}
    private final CameraCaptureSession.CaptureCallback monitor=new CameraCaptureSession.CaptureCallback(){
        @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest request,TotalCaptureResult r){
            if(s!=session)return;
            Integer af=r.get(CaptureResult.CONTROL_AF_STATE), iso=r.get(CaptureResult.SENSOR_SENSITIVITY);
            Long ns=r.get(CaptureResult.SENSOR_EXPOSURE_TIME);Float fd=r.get(CaptureResult.LENS_FOCUS_DISTANCE);
            lensState=r.get(CaptureResult.LENS_STATE);
            String a=af!=null&&af>=0&&af<states.length?states[af]:"—";
            String l="ISO "+iso+" | "+(ns!=null&&ns>0?String.format(Locale.US,"1/%.0f s",1e9/ns):"—")+" | "+(manualMode?"MF":a)+" | "+fd+" D";
            runOnUiThread(()->live.setText(l));
            if(!waitingAf||!afTriggered||af==null)return;
            if(af==CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED){waitingAf=false;locked=true;message("Foco confirmado pela API.");if(takeAfterFocus)capture();}
            else if(af==CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED){waitingAf=false;locked=false;message("Foco não confirmado. Reposicione e tente novamente.");}
        }
    };
    private void startFocus(boolean take){
        if(session==null||preview==null||busy)return;
        if(manualMode){message("MF ativo: ajuste a barra e confirme visualmente.");return;}
        int token=++afToken;waitingAf=false;locked=false;afTriggered=false;
        try{
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_CANCEL);session.capture(preview.build(),null,h);
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);repeat();
            takeAfterFocus=take;waitingAf=true;
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_START);
            session.capture(preview.build(),new CameraCaptureSession.CaptureCallback(){
                @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest q,TotalCaptureResult r){if(token!=afToken||s!=session)return;afTriggered=true;monitor.onCaptureCompleted(s,q,r);}
                @Override public void onCaptureFailed(CameraCaptureSession s,CaptureRequest q,CaptureFailure f){if(token==afToken){waitingAf=false;message("Falha ao iniciar AF.");}}
            },h);
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);repeat();
            message("Buscando foco…");
            h.postDelayed(()->{if(token==afToken&&waitingAf){waitingAf=false;locked=false;message("AF sem confirmação em 4 s. Tente novamente ou MF.");}},4000);
        }catch(Exception e){waitingAf=false;message("AF: "+e.getMessage());}
    }
    private void shutter(){
        if(session==null||busy)return;
        if(waitingAf){takeAfterFocus=true;return;}
        if(manualMode){if(lensState!=null&&lensState==CaptureResult.LENS_STATE_MOVING){message("Lente em movimento. Aguarde e fotografe novamente.");return;}capture();}
        else startFocus(true);
    }
    private void cycleZoom(){
        if(busy||waitingAf||preview==null)return;zoomIndex=(zoomIndex+1)%ratios.length;ratio=ratios[zoomIndex];locked=false;
        try{apply(preview);repeat();runOnUiThread(()->zoom.setText(zoomLabels[zoomIndex]));message("Zoom solicitado à ID 4. DNG pode manter sensor inteiro.");}catch(Exception e){message("Zoom: "+e.getMessage());}
    }
    private void cycleEv(){
        if(busy||waitingAf||preview==null)return;
        android.util.Rational step=chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
        Range<Integer> range=chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        if(step==null||step.doubleValue()<=0||range==null)return;
        evIndex=evIndex==0?range.clamp((int)Math.round(-.7/step.doubleValue())):0;
        try{apply(preview);repeat();String s=String.format(Locale.US,"EV %.1f",evIndex*step.doubleValue());runOnUiThread(()->ev.setText(s));}catch(Exception e){message("EV: "+e.getMessage());}
    }
    private void toggleManual(){
        if(busy||waitingAf||preview==null)return;
        try{
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_CANCEL);session.capture(preview.build(),null,h);
            manualMode=!manualMode;locked=false;apply(preview);repeat();
            runOnUiThread(()->{manual.setText(manualMode?"MF":"AF");distance.setVisibility(manualMode?View.VISIBLE:View.GONE);});
            message(manualMode?"Ajuste a distância pela barra.":"AF automático selecionado.");
        }catch(Exception e){message("MF: "+e.getMessage());}
    }
    private void capture(){
        if(busy||session==null||(!manualMode&&!locked))return;
        busy=true;waitingAf=false;final int token=++captureToken;
        clearImages();stillResult=null;
        try{
            CaptureRequest.Builder b=camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(rawReader.getSurface());if(withJpeg)b.addTarget(jpegReader.getSurface());apply(b);
            if(withJpeg){b.set(CaptureRequest.JPEG_QUALITY,(byte)100);b.set(CaptureRequest.JPEG_ORIENTATION,orientation());}
            message("Capturando "+(withJpeg?"DNG + JPEG":"DNG")+"…");
            session.capture(b.build(),new CameraCaptureSession.CaptureCallback(){
                @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest req,TotalCaptureResult r){if(token!=captureToken||!busy)return;stillResult=r;finishIfReady();}
                @Override public void onCaptureFailed(CameraCaptureSession s,CaptureRequest req,CaptureFailure f){if(token==captureToken)failCapture("Captura recusada: "+f.getReason());}
            },h);
            h.postDelayed(()->{if(token==captureToken&&busy)failCapture("Captura não retornou todos os dados em 15 s.");},15000);
        }catch(Exception e){failCapture("Captura: "+e.getMessage());}
    }
    private int orientation(){Integer n=chars.get(CameraCharacteristics.SENSOR_ORIENTATION);return n==null?90:n;}
    private int exifOrientation(){switch(orientation()){case 90:return 6;case 180:return 3;case 270:return 8;default:return 1;}}
    private void receive(ImageReader r,boolean raw){
        Image im=null;
        try{im=r.acquireNextImage();if(im==null)return;if(!busy){im.close();return;}
            if(raw){if(pendingRaw!=null)pendingRaw.close();pendingRaw=im;}else{if(pendingJpeg!=null)pendingJpeg.close();pendingJpeg=im;}finishIfReady();
        }catch(Exception e){if(im!=null&&im!=pendingRaw&&im!=pendingJpeg)im.close();failCapture("Leitura: "+e.getMessage());}
    }
    private void finishIfReady(){
        if(!busy||stillResult==null||pendingRaw==null||(withJpeg&&pendingJpeg==null))return;
        Long ts=stillResult.get(CaptureResult.SENSOR_TIMESTAMP);
        if(ts==null||pendingRaw.getTimestamp()!=ts||(withJpeg&&pendingJpeg.getTimestamp()!=ts)){failCapture("Metadados e imagens não correspondem. Repita.");return;}
        String name="RENO_"+new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date());
        ArrayList<Uri> created=new ArrayList<>();
        try{
            Uri d=createFile(name+".dng","image/x-adobe-dng",false);created.add(d);
            try(OutputStream out=requireStream(d);DngCreator dc=new DngCreator(chars,stillResult)){dc.setOrientation(exifOrientation());dc.writeImage(out,pendingRaw);}
            if(withJpeg){Uri j=createFile(name+".jpg","image/jpeg",true);created.add(j);try(OutputStream out=requireStream(j)){ByteBuffer buf=pendingJpeg.getPlanes()[0].getBuffer();byte[] bytes=new byte[buf.remaining()];buf.get(bytes);out.write(bytes);}}
            Uri meta=createFile(name+".txt","text/plain",false);created.add(meta);
            String report="camera_id=4\nraw="+pendingRaw.getWidth()+"x"+pendingRaw.getHeight()+"\nzoom_requested="+ratio+"\nzoom_actual="+stillResult.get(CaptureResult.CONTROL_ZOOM_RATIO)+"\niso="+stillResult.get(CaptureResult.SENSOR_SENSITIVITY)+"\nexposure_ns="+stillResult.get(CaptureResult.SENSOR_EXPOSURE_TIME)+"\nfocal_length="+stillResult.get(CaptureResult.LENS_FOCAL_LENGTH)+"\nfocus_distance="+stillResult.get(CaptureResult.LENS_FOCUS_DISTANCE)+"\naf_state="+stillResult.get(CaptureResult.CONTROL_AF_STATE)+"\nlens_state="+stillResult.get(CaptureResult.LENS_STATE)+"\nois="+stillResult.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE)+"\nmanual="+manualMode+"\nextensions="+extensions+"\n";
            try(OutputStream out=requireStream(meta)){out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            for(Uri u:created){ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(u,v,null,null);}
            message("Salvo: "+name+" · Downloads/RenoNativeRaw (DNG e ficha)."+(withJpeg?" JPEG na galeria.":""));
        }catch(Exception e){for(Uri u:created)try{getContentResolver().delete(u,null,null);}catch(Exception ignored){}message("Falha ao gravar: "+e.getMessage());}
        finally{busy=false;locked=false;clearImages();stillResult=null;}
    }
    private Uri createFile(String name,String mime,boolean photo)throws IOException{
        ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,name);v.put(MediaStore.MediaColumns.MIME_TYPE,mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,photo?"DCIM/RenoNativeRaw":"Download/RenoNativeRaw");v.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri u=getContentResolver().insert(photo?MediaStore.Images.Media.EXTERNAL_CONTENT_URI:MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
        if(u==null)throw new IOException("MediaStore recusou "+name);return u;
    }
    private OutputStream requireStream(Uri u)throws IOException{OutputStream o=getContentResolver().openOutputStream(u);if(o==null)throw new IOException("Arquivo sem saída.");return o;}
    private void failCapture(String msg){busy=false;locked=false;stillResult=null;clearImages();message(msg);}
    private void clearImages(){if(pendingRaw!=null){pendingRaw.close();pendingRaw=null;}if(pendingJpeg!=null){pendingJpeg.close();pendingJpeg=null;}}
    private void closeCamera(){
        generation++;afToken++;captureToken++;opening=false;waitingAf=false;busy=false;locked=false;stillResult=null;clearImages();
        if(session!=null){session.close();session=null;}if(camera!=null){camera.close();camera=null;}
        if(rawReader!=null){rawReader.close();rawReader=null;}if(jpegReader!=null){jpegReader.close();jpegReader=null;}if(surface!=null){surface.release();surface=null;}preview=null;
    }
}
