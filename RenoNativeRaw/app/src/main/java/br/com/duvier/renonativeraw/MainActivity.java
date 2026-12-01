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
    private Button focus, shot, zoom, manual, ev, isoButton, timeButton, wbButton, loupeButton;
    private LinearLayout fineRow;
    private TextView focusValue;
    private boolean wbLocked, loupe, manualExposureSupported;
    private int isoChoice, timeChoice;
    private final int[] isoOptions = {0,400,800,1600,3200,6400,12800};
    private final int[] timeOptions = {0,10,30,60,100,125};
    private int autoIso = 0;
    private long autoNs = 0;
    private long lastUiUpdate;
    private float lastFocus = Float.NaN;
    private int captureOrientation;
    private Button burstButton, engineButton;
    private boolean precision=true;
    private boolean fullRender=true;
    private volatile boolean scanning;
    private boolean tracking, autoScan, widePhase, nativeGood, settling, queuedShot;
    private float heldFocus=Float.NaN, nativeSeed;
    private int holdEpoch,holdFrames;
    private TextView confidence;
    private int scanEpoch,scanPosition,scanFrames,scanSamples;
    private boolean scanReadPending;
    private float scanCenter,scanBest;
    private float[] scanDistances;
    private double[] scanScores;
    private double scanSum;
    private String scanReport="not_run";
    private int burstIndex, burstGoal, burstDone;
    private final int[] burstOptions={1,4,8,16};
    private File burstDir;
    private final ArrayList<BurstFusion.Frame> burstFrames=new ArrayList<>();
    private CaptureRequest burstRequest;
    private TotalCaptureResult firstBurstResult;
    private String burstName;
    private volatile int deviceAngle;
    private OrientationEventListener orientationListener;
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
    private float ratio = 1f, manualDiopters = .888f;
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
        root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(dp(12)+bars.left,dp(8)+bars.top,dp(12)+bars.right,dp(8)+bars.bottom);return insets;});
        TextView title = label("RENO NATIVE RAW  •  0.1.6",18); root.addView(title);
        details=label("Teleobjetiva ID 4 · diagnóstico sem filtros",12); root.addView(details);
        view=new TextureView(this);
        FrameLayout frame=new FrameLayout(this);
        root.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        frame.addView(view,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        frame.addOnLayoutChangeListener((v,l,t,r,b2,ol,ot,or,ob)->{
            int w=r-l, ht=b2-t;if(w<=0||ht<=0)return;
            int vw=Math.min(w,Math.round(ht*0.75f)), vh=Math.min(ht,Math.round(vw*4f/3f));
            FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)view.getLayoutParams();
            if(p.width!=vw||p.height!=vh){p.width=vw;p.height=vh;view.setLayoutParams(p);}
        });
        live=label("ISO —  |  Tempo —  |  Foco —",12); root.addView(live);
        confidence=label("FOCO · aguardando",12);root.addView(confidence);
        status=label("Inicializando…",12); status.setMaxLines(3); root.addView(status);
        LinearLayout row = new LinearLayout(this);
        zoom=button(row,"3,5×",()->post(this::cycleZoom));
        ev=button(row,"EV 0",()->post(this::cycleEv));
        manual=button(row,"AF",()->post(this::toggleManual));
        root.addView(row);
        LinearLayout exposure=new LinearLayout(this);
        isoButton=button(exposure,"ISO Auto",()->post(this::cycleIso));
        timeButton=button(exposure,"T Auto",()->post(this::cycleTime));
        wbButton=button(exposure,"WB Auto",()->post(this::toggleWb));
        root.addView(exposure);
        LinearLayout burstRow=new LinearLayout(this);
        burstButton=button(burstRow,"Foto 1×",()->post(this::cycleBurst));
        engineButton=button(burstRow,"Precisão",()->post(()->{if(busy||waitingAf)return;precision=!precision;runOnUiThread(()->engineButton.setText(precision?"Precisão":"Clássico"));message(precision?"Max: fusão adaptativa + revelação RAW.":"Max: motor original 0.1.2.");}));button(burstRow,"12 MP",()->post(()->{if(busy||waitingAf)return;fullRender=!fullRender;runOnUiThread(()->((Button)burstRow.getChildAt(2)).setText(fullRender?"12 MP":"3 MP"));}));root.addView(burstRow);
        fineRow=new LinearLayout(this);
        button(fineRow,"− 0,02 D",()->post(()->adjustFocus(-.02f)));
        focusValue=label("0,888 D",12);focusValue.setGravity(Gravity.CENTER);
        fineRow.addView(focusValue,new LinearLayout.LayoutParams(0,-1,1));
        button(fineRow,"+ 0,02 D",()->post(()->adjustFocus(.02f)));
        fineRow.setVisibility(View.GONE);root.addView(fineRow);
        distance=new SeekBar(this); distance.setMax(1000); distance.setProgress(355); distance.setVisibility(View.GONE); root.addView(distance);
        distance.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int p,boolean fromUser) {
                if(fromUser) post(()->{ if(!manualMode||busy||waitingAf||preview==null)return;
                    Float max=chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
                    setManualFocus(p/1000f*(max==null?0:max));
                });
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        LinearLayout bottom=new LinearLayout(this);
        focus=button(bottom,"◎ FOCAR",()->post(()->{if(manualMode)startContrast();else startFocus(false);}));
        loupeButton=button(bottom,"Lupa 1×",this::toggleLoupe);
        shot=button(bottom,"● FOTO",()->post(this::shutter));
        root.addView(bottom);
        view.setOnClickListener(v->post(()->{if(!manualMode)startFocus(false);}));
        setContentView(root);
        root.requestApplyInsets();
        orientationListener=new OrientationEventListener(this){public void onOrientationChanged(int angle){if(angle!=ORIENTATION_UNKNOWN)deviceAngle=((angle+45)/90*90)%360;}};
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
    @Override protected void onResume(){super.onResume();if(orientationListener!=null)orientationListener.enable();thread=new HandlerThread("reno-camera");thread.start();h=new Handler(thread.getLooper());if(view.isAvailable())requestOpen();}
    @Override protected void onPause(){
        if(orientationListener!=null)orientationListener.disable();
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
            manualExposureSupported=Arrays.stream(caps).anyMatch(x->x==CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)&&chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)!=null&&chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)!=null;
            runOnUiThread(()->{isoButton.setEnabled(manualExposureSupported);timeButton.setEnabled(manualExposureSupported);wbButton.setEnabled(Boolean.TRUE.equals(chars.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE)));});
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
        if(Boolean.TRUE.equals(chars.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE)))b.set(CaptureRequest.CONTROL_AWB_LOCK,wbLocked);
        applyExposure(b);
        b.set(CaptureRequest.CONTROL_AF_MODE,(manualMode||locked||settling)?CaptureRequest.CONTROL_AF_MODE_OFF:CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        b.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
        if(manualMode)b.set(CaptureRequest.LENS_FOCUS_DISTANCE,manualDiopters);
        else if((locked||settling)&&Float.isFinite(heldFocus))b.set(CaptureRequest.LENS_FOCUS_DISTANCE,heldFocus);
        else b.set(CaptureRequest.LENS_FOCUS_DISTANCE,null);
        Range<Float> r=chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
        if(r!=null)b.set(CaptureRequest.CONTROL_ZOOM_RATIO,r.clamp(ratio));
        Range<Integer> er=chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        if(er!=null)b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,er.clamp(evIndex));
    }
    private void applyExposure(CaptureRequest.Builder b){
        if(!manualExposureSupported||(isoChoice==0&&timeChoice==0)){
            b.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON);
            b.set(CaptureRequest.SENSOR_SENSITIVITY,null);
            b.set(CaptureRequest.SENSOR_EXPOSURE_TIME,null);
            b.set(CaptureRequest.SENSOR_FRAME_DURATION,null);
            return;
        }
        Range<Integer> ir=chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
        Range<Long> tr=chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
        double target=(double)autoIso*autoNs;
        int i=isoChoice==0?autoIso:isoOptions[isoChoice];
        long ns=timeChoice==0?autoNs:Math.round(1e9/timeOptions[timeChoice]);
        if(isoChoice==0&&target>0)i=(int)Math.min(Integer.MAX_VALUE,Math.round(target/ns));
        if(timeChoice==0&&target>0)ns=Math.round(target/Math.max(1,i));
        ns=tr.clamp(Math.min(ns,100000000L));i=ir.clamp(i);
        b.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_OFF);
        b.set(CaptureRequest.SENSOR_SENSITIVITY,i);
        b.set(CaptureRequest.SENSOR_EXPOSURE_TIME,ns);
        Long maxFrame=chars.get(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION);
        long frame=Math.max(33333333L,ns);
        if(maxFrame!=null)frame=Math.min(frame,maxFrame);
        b.set(CaptureRequest.SENSOR_FRAME_DURATION,frame);
    }
    private void updateExposure(){
        try{
            apply(preview);repeat();
            String i=isoChoice==0?"ISO Auto":"ISO "+isoOptions[isoChoice];
            String t=timeChoice==0?"T Auto":"1/"+timeOptions[timeChoice];
            runOnUiThread(()->{isoButton.setText(i);timeButton.setText(t);ev.setEnabled(isoChoice==0&&timeChoice==0);});
            message(isoChoice==0&&timeChoice==0?"Exposição automática.":"Exposição manual: confira luz e ISO reais; pode escurecer.");
        }catch(Exception e){message("Exposição: "+e.getMessage());}
    }
    private void cycleIso(){if(busy||waitingAf||preview==null||!manualExposureSupported)return;if(autoIso<=0||autoNs<=0){message("Aguarde medição automática.");return;}isoChoice=(isoChoice+1)%isoOptions.length;updateExposure();}
    private void cycleTime(){if(busy||waitingAf||preview==null||!manualExposureSupported)return;if(autoIso<=0||autoNs<=0){message("Aguarde medição automática.");return;}timeChoice=(timeChoice+1)%timeOptions.length;updateExposure();}
    private void toggleWb(){if(busy||waitingAf||preview==null)return;if(!Boolean.TRUE.equals(chars.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE)))return;
        wbLocked=!wbLocked;try{apply(preview);repeat();runOnUiThread(()->wbButton.setText(wbLocked?"WB fixo":"WB Auto"));}catch(Exception e){message("WB: "+e.getMessage());}}
    private void setManualFocus(float d){
        Float max=chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        if(max==null||max<=0)return;manualDiopters=Math.max(0,Math.min(max,d));
        try{preview.set(CaptureRequest.LENS_FOCUS_DISTANCE,manualDiopters);repeat();
            final int p=Math.round(manualDiopters/max*1000);final String v=String.format(Locale.US,"%.3f D",manualDiopters);
            runOnUiThread(()->{distance.setProgress(p);focusValue.setText(v);});}
        catch(Exception e){message("MF: "+e.getMessage());}
    }
    private void adjustFocus(float delta){if(!manualMode||busy||waitingAf||preview==null)return;setManualFocus(manualDiopters+delta);}
    private void toggleLoupe(){
        if(scanning)return;loupe=!loupe;android.graphics.Matrix m=new android.graphics.Matrix();
        if(loupe)m.setScale(2f,2f,view.getWidth()/2f,view.getHeight()/2f);
        view.setTransform(m);loupeButton.setText(loupe?"Lupa 2×":"Lupa 1×");
    }
    private void repeat()throws CameraAccessException{if(session!=null&&preview!=null)session.setRepeatingRequest(preview.build(),monitor,h);}
    private final CameraCaptureSession.CaptureCallback monitor=new CameraCaptureSession.CaptureCallback(){
        @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest request,TotalCaptureResult r){
            if(s!=session)return;
            Integer af=r.get(CaptureResult.CONTROL_AF_STATE), iso=r.get(CaptureResult.SENSOR_SENSITIVITY);
            Long ns=r.get(CaptureResult.SENSOR_EXPOSURE_TIME);Float fd=r.get(CaptureResult.LENS_FOCUS_DISTANCE);
            lensState=r.get(CaptureResult.LENS_STATE);
            if(fd!=null)lastFocus=fd;
            Integer aeMode=r.get(CaptureResult.CONTROL_AE_MODE);
            if(isoChoice==0&&timeChoice==0&&aeMode!=null&&aeMode==CaptureResult.CONTROL_AE_MODE_ON&&iso!=null&&ns!=null&&iso>0&&ns>0){autoIso=iso;autoNs=ns;}
            String a=af!=null&&af>=0&&af<states.length?states[af]:"—";
            String l="ISO "+iso+" | "+(ns!=null&&ns>0?String.format(Locale.US,"1/%.0f s",1e9/ns):"—")+" | "+(manualMode?"MF":a)+" | "+fd+" D";
            long now=SystemClock.elapsedRealtime();if(now-lastUiUpdate>=150){lastUiUpdate=now;runOnUiThread(()->live.setText(l));}
            if(scanning){scanFrame(request,r);return;}
            if(settling){
                if(!Objects.equals(request.getTag(),"hold:"+holdEpoch))return;
                if(fd!=null&&Math.abs(fd-heldFocus)<=.055f&&stable(lensState)){if(++holdFrames>=2)finishHold(true);}
                else holdFrames=0;
                return;
            }
            if(!waitingAf&&!busy&&!locked&&!manualMode&&now-lastUiUpdate<20){
                boolean good=af!=null&&af==CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED&&stable(lensState);
                confidence(good?"AF · foco passivo informado":"AF · buscando",good?1:0);
            }
            if(!waitingAf||!afTriggered||af==null||busy||!Objects.equals(request.getTag(),"native:"+afToken))return;
            if(af==CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED){
                waitingAf=false;afToken++;nativeGood=fd!=null&&Float.isFinite(fd);
                if(nativeGood){nativeSeed=fd;if(tracking)hold(fd,takeAfterFocus);else autoSearch(fd,false,takeAfterFocus);}
                else nativeFailed(takeAfterFocus);
            }else if(af==CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED){waitingAf=false;afToken++;nativeFailed(takeAfterFocus);}
        }
    };
    private static boolean stable(Integer state){return state!=null&&state==CaptureResult.LENS_STATE_STATIONARY;}
    private void confidence(String msg,int level){
        runOnUiThread(()->{confidence.setText(msg);confidence.setTextColor(level==2?0xff80e2b1:level==1?0xfff3d387:0xffdddddd);});
    }
    private void resumeAf(){
        if(manualMode||preview==null||session==null)return;
        locked=false;settling=false;heldFocus=Float.NaN;waitingAf=false;queuedShot=false;
        try{preview.setTag(null);apply(preview);preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_CANCEL);
            session.capture(preview.build(),null,h);preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);repeat();
        }catch(Exception e){message("AF: "+e.getMessage());}
    }
    private void startContrast(){
        if(!manualMode||busy||waitingAf||preview==null)return;
        autoScan=false;nativeGood=false;queuedShot=false;scanReport="manual_scan";beginScan(manualDiopters,false,false);
    }
    private void autoSearch(float seed,boolean wide,boolean take){
        autoScan=true;queuedShot=take;beginScan(seed,wide,false);
    }
    private void beginScan(float seed,boolean wide,boolean afterWide){
        Float max=chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        if(max==null||max<=0){waitingAf=false;message("Lente sem ajuste manual.");return;}
        scanCenter=Math.max(0,Math.min(max,seed));scanBest=scanCenter;widePhase=wide;
        scanDistances=FocusPlan.positions(max,scanCenter,wide,afterWide);
        scanScores=new double[scanDistances.length];Arrays.fill(scanScores,Double.NaN);
        scanning=true;waitingAf=true;locked=false;scanPosition=0;scanEpoch++;
        final int token=scanEpoch;
        confidence(wide?"FOCO · busca ampla":"FOCO · refinamento",0);
        try{
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_CANCEL);
            session.capture(preview.build(),null,h);
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
            if(isoChoice==0&&timeChoice==0&&Boolean.TRUE.equals(chars.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE)))preview.set(CaptureRequest.CONTROL_AE_LOCK,true);
            nextContrastPosition();
            h.postDelayed(()->{if(scanning&&token==scanEpoch)finishContrast(false,"Busca sem confirmação no tempo limite.");},wide?30000:18000);
        }catch(Exception e){finishContrast(false,"Busca: "+e.getMessage());}
    }
    private void nextContrastPosition()throws CameraAccessException{
        scanFrames=0;scanSamples=0;scanSum=0;scanReadPending=false;
        final int token=scanEpoch,position=scanPosition;
        preview.setTag("focus:"+token+":"+position);
        preview.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_OFF);
        preview.set(CaptureRequest.LENS_FOCUS_DISTANCE,scanDistances[position]);
        repeat();message((widePhase?"Busca ampla ":"Refinando ")+(position+1)+"/"+scanDistances.length+" · mantenha firme");
        h.postDelayed(()->{if(scanning&&token==scanEpoch&&position==scanPosition){scanScores[position]=Double.NaN;advanceScan();}},2400);
    }
    private void scanFrame(CaptureRequest request,TotalCaptureResult result){
        if(!scanning||scanReadPending||!Objects.equals(request.getTag(),"focus:"+scanEpoch+":"+scanPosition))return;
        Integer ls=result.get(CaptureResult.LENS_STATE);Float fd=result.get(CaptureResult.LENS_FOCUS_DISTANCE);
        if(!stable(ls)||fd==null||Math.abs(fd-scanDistances[scanPosition])>.055f){scanFrames=0;return;}
        if(++scanFrames<2)return;
        scanFrames=0;scanReadPending=true;
        final int token=scanEpoch,position=scanPosition;final Handler worker=h;
        Integer sensitivity=result.get(CaptureResult.SENSOR_SENSITIVITY);final int iso=sensitivity==null?0:sensitivity;
        runOnUiThread(()->{
            double score=Double.NaN;android.graphics.Bitmap bm=null;
            try{
                if(scanning&&view.isAvailable()){
                    bm=view.getBitmap(192,256);
                    if(bm!=null){int[] pixels=new int[192*256];bm.getPixels(pixels,0,192,0,0,192,256);score=PhotoMath.focusScoreAdaptive(pixels,192,256,iso);}
                }
            }catch(RuntimeException ignored){}finally{if(bm!=null)bm.recycle();}
            final double value=score;
            if(worker!=null)worker.post(()->{
                if(!scanning||token!=scanEpoch||position!=scanPosition)return;
                scanReadPending=false;
                if(!Double.isFinite(value)){advanceScan();return;}
                scanSum+=value;
                if(++scanSamples<2)return;
                scanScores[position]=scanSum/scanSamples;advanceScan();
            });
        });
    }
    private void advanceScan(){
        if(!scanning)return;
        if(++scanPosition<scanDistances.length){try{nextContrastPosition();}catch(Exception ex){finishContrast(false,"Busca: "+ex.getMessage());}return;}
        int best=FocusPlan.best(scanDistances,scanScores,scanCenter);
        scanReport+=(widePhase?";wide=":";fine=")+Arrays.toString(scanDistances)+";scores="+Arrays.toString(scanScores);
        if(best<0){
            if(autoScan&&nativeGood&&!widePhase){nativeGood=false;scanning=false;scanEpoch++;beginScan(nativeSeed,true,false);return;}
            finishContrast(false,"Contraste insuficiente.");return;
        }
        scanBest=scanDistances[best];
        if(autoScan&&widePhase){
            if(FocusPlan.ambiguous(scanScores,best)){finishContrast(false,"Busca ampla inconclusiva.");return;}
            scanning=false;scanEpoch++;beginScan(scanBest,false,true);return;
        }
        if(autoScan&&!nativeGood&&FocusPlan.ambiguous(scanScores,best)){finishContrast(false,"Foco sem contraste distintivo.");return;}
        scanReport+=";selected="+scanBest;
        finishContrast(true,"Foco estimado por contraste.");
    }
    private void finishContrast(boolean ok,String msg){
        if(!scanning)return;
        scanning=false;waitingAf=false;scanEpoch++;
        try{preview.setTag(null);if(Boolean.TRUE.equals(chars.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE)))preview.set(CaptureRequest.CONTROL_AE_LOCK,false);}catch(Exception ignored){}
        if(!autoScan){
            if(!ok){scanBest=scanCenter;scanReport="inconclusive: "+msg;}
            setManualFocus(scanBest);confidence(ok?"MF · contraste estimado":"MF · inconclusivo",ok?1:0);message(msg);return;
        }
        if(!ok&&nativeGood){message("Refinamento inconclusivo; AF nativo mantido.");hold(nativeSeed,queuedShot);return;}
        if(!ok){resumeAf();confidence("FOCO · não confirmado",0);message(msg+" Reposicione ou use MF.");return;}
        hold(scanBest,queuedShot);
    }
    private void nativeFailed(boolean take){
        waitingAf=false;nativeGood=false;
        if(tracking){resumeAf();confidence("AF-C · não confirmado",0);message("AF-C não travou. Tente novamente.");return;}
        autoSearch(Float.isFinite(lastFocus)?lastFocus:0,true,take);
    }
    private void hold(float d,boolean take){
        if(!Float.isFinite(d)){resumeAf();message("Distância de foco indisponível.");return;}
        Float max=chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        if(max==null||max<=0){resumeAf();message("Foco manual indisponível.");return;}
        heldFocus=Math.max(0,Math.min(max,d));queuedShot=take;settling=true;waitingAf=true;locked=false;holdFrames=0;
        final int token=++holdEpoch;
        try{
            preview.setTag("hold:"+token);preview.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_OFF);
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
            preview.set(CaptureRequest.LENS_FOCUS_DISTANCE,heldFocus);repeat();
            confidence("FOCO · estabilizando lente",1);
            h.postDelayed(()->{if(settling&&token==holdEpoch)finishHold(false);},3500);
        }catch(Exception ex){finishHold(false);}
    }
    private void finishHold(boolean ok){
        if(!settling)return;
        settling=false;waitingAf=false;holdEpoch++;locked=ok;
        if(!ok){resumeAf();confidence("FOCO · travamento não confirmado",0);message("A lente não confirmou posição estável.");return;}
        confidence("FOCO · posição travada",2);message("Foco travado em "+String.format(Locale.US,"%.3f D",heldFocus));
        if(queuedShot){queuedShot=false;capture();}
        else if(tracking){final int token=holdEpoch;h.postDelayed(()->{if(!busy&&locked&&token==holdEpoch)resumeAf();},1200);}
    }
    private void startFocus(boolean take){
        if(session==null||preview==null||busy||waitingAf||manualMode)return;
        int token=++afToken;locked=false;heldFocus=Float.NaN;afTriggered=false;waitingAf=true;takeAfterFocus=take;nativeGood=false;scanReport="native_af";
        try{
            preview.setTag("native:"+token);preview.set(CaptureRequest.CONTROL_AF_MODE,tracking?CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE:CaptureRequest.CONTROL_AF_MODE_AUTO);
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_CANCEL);session.capture(preview.build(),null,h);
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);repeat();
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_START);
            session.capture(preview.build(),new CameraCaptureSession.CaptureCallback(){
                @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest q,TotalCaptureResult r){if(token!=afToken||s!=session)return;afTriggered=true;monitor.onCaptureCompleted(s,q,r);}
                @Override public void onCaptureFailed(CameraCaptureSession s,CaptureRequest q,CaptureFailure f){if(token==afToken){afToken++;nativeFailed(takeAfterFocus);}}
            },h);
            preview.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);repeat();
            confidence("FOCO · AF nativo",0);message("Buscando foco…");
            h.postDelayed(()->{if(token==afToken&&waitingAf&&!scanning&&!settling){afToken++;nativeFailed(takeAfterFocus);}},4000);
        }catch(Exception e){afToken++;nativeFailed(takeAfterFocus);}
    }
    private void shutter(){
        if(session==null||busy)return;
        if(scanning||settling){if(autoScan||settling)queuedShot=true;else message("Aguarde o refinamento MF.");return;}
        if(waitingAf){takeAfterFocus=true;return;}
        if(manualMode){if(!stable(lensState)){message("Lente sem confirmação de estabilidade. Aguarde.");return;}capture();}
        else if(locked&&Float.isFinite(heldFocus))capture();
        else startFocus(true);
    }
    private void cycleZoom(){
        if(busy||waitingAf||preview==null)return;zoomIndex=(zoomIndex+1)%ratios.length;ratio=ratios[zoomIndex];locked=false;heldFocus=Float.NaN;holdEpoch++;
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
            if(manualMode){manualMode=false;tracking=false;}else if(!tracking){tracking=true;}else{tracking=false;manualMode=true;Float max=chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);if(max!=null&&max>0)manualDiopters=Math.max(0,Math.min(max,Float.isFinite(lastFocus)?lastFocus:.888f));}
            locked=false;heldFocus=Float.NaN;scanReport="not_run";apply(preview);repeat();if(manualMode)setManualFocus(manualDiopters);
            runOnUiThread(()->{manual.setText(manualMode?"MF":tracking?"AF-C":"AF");distance.setVisibility(manualMode?View.VISIBLE:View.GONE);fineRow.setVisibility(manualMode?View.VISIBLE:View.GONE);});
            runOnUiThread(()->focus.setText(manualMode?"◎ REFINAR":"◎ FOCAR"));
            confidence(manualMode?"MF · ajuste manual":tracking?"AF-C · contínuo":"AF · adaptativo",0);message(manualMode?"Ajuste ou toque REFINAR.":tracking?"AF-C: captura sem varredura lenta.":"AF adaptativo: busca e refinamento.");
        }catch(Exception e){message("MF: "+e.getMessage());}
    }
    private void cycleBurst(){if(busy||waitingAf)return;burstIndex=(burstIndex+1)%burstOptions.length;int n=burstOptions[burstIndex];runOnUiThread(()->burstButton.setText(n==1?"Foto 1×":"Max RAW "+n));message(n==1?"Captura individual.":"Max RAW: mantenha o celular firme; movimento pode reduzir a fusão.");}
    private void capture(){
        if(busy||session==null||(!manualMode&&!locked))return;
        busy=true;waitingAf=false;final int token=++captureToken;
        burstGoal=burstOptions[burstIndex];burstDone=0;firstBurstResult=null;burstFrames.clear();
        if(burstGoal>1&&!withJpeg){failCapture("Max requer sessão RAW + JPEG; use Foto 1×.");return;}
        clearImages();stillResult=null;
        try{
            CaptureRequest.Builder b=camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(rawReader.getSurface());if(withJpeg)b.addTarget(jpegReader.getSurface());apply(b);
            captureOrientation=orientation();
            if(!manualMode&&locked&&Float.isFinite(heldFocus)){b.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_OFF);b.set(CaptureRequest.LENS_FOCUS_DISTANCE,heldFocus);}
            int[] nr=chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES);
            if(withJpeg&&nr!=null&&Arrays.stream(nr).anyMatch(x->x==CaptureRequest.NOISE_REDUCTION_MODE_FAST))b.set(CaptureRequest.NOISE_REDUCTION_MODE,CaptureRequest.NOISE_REDUCTION_MODE_FAST);
            if(withJpeg){b.set(CaptureRequest.JPEG_QUALITY,(byte)100);b.set(CaptureRequest.JPEG_ORIENTATION,captureOrientation);}
            if(burstGoal>1){
                if(!manualExposureSupported){failCapture("Max exige controle manual de exposição.");return;}
                // Freeze the actual preview exposure (or the explicitly selected manual settings).
                if(isoChoice==0&&timeChoice==0){
                    if(autoIso<=0||autoNs<=0){failCapture("Aguarde a medição automática.");return;}
                    b.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_OFF);
                    b.set(CaptureRequest.SENSOR_SENSITIVITY,autoIso);
                    b.set(CaptureRequest.SENSOR_EXPOSURE_TIME,autoNs);
                    b.set(CaptureRequest.SENSOR_FRAME_DURATION,Math.max(33333333L,autoNs));
                }
                if(Boolean.TRUE.equals(chars.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE)))b.set(CaptureRequest.CONTROL_AWB_LOCK,true);
                burstDir=new File(getCacheDir(),"burst_"+System.currentTimeMillis());if(!burstDir.mkdirs())throw new IOException("Cache indisponível.");
                burstName="RENO_"+new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date());
                burstRequest=b.build();
                submitFrame(burstRequest,token);return;
            }
            message("Capturando "+(withJpeg?"DNG + JPEG":"DNG")+"…");
            submitFrame(b.build(),token);
        }catch(Exception e){failCapture("Captura: "+e.getMessage());}
    }
    private void submitFrame(CaptureRequest request,int token)throws CameraAccessException{
            final int frame=burstDone;
            if(burstGoal>1)message("Max RAW "+(frame+1)+"/"+burstGoal+" · mantenha firme");
            session.capture(request,new CameraCaptureSession.CaptureCallback(){
                @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest req,TotalCaptureResult r){if(token!=captureToken||!busy)return;Float actual=r.get(CaptureResult.LENS_FOCUS_DISTANCE);float expected=manualMode?manualDiopters:heldFocus;if(burstGoal>1&&(actual==null||!Float.isFinite(actual)||Math.abs(actual-expected)>.08f)){failCapture("Max interrompido: posição de foco divergente.");return;}stillResult=r;finishIfReady();}
                @Override public void onCaptureFailed(CameraCaptureSession s,CaptureRequest req,CaptureFailure f){if(token==captureToken)failCapture("Captura recusada: "+f.getReason());}
            },h);
            h.postDelayed(()->{if(token==captureToken&&busy&&burstDone==frame)failCapture("Captura não retornou todos os dados em 15 s.");},15000);
    }
    private int orientation(){Integer n=chars.get(CameraCharacteristics.SENSOR_ORIENTATION);return ((n==null?90:n)+deviceAngle)%360;}
    private int exifOrientation(){switch(captureOrientation){case 90:return 6;case 180:return 3;case 270:return 8;default:return 1;}}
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
        if(burstGoal>1){collectBurst();return;}
        String name="RENO_"+new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date());
        ArrayList<Uri> created=new ArrayList<>();
        try{
            Uri d=createFile(name+".dng","image/x-adobe-dng",false);created.add(d);
            try(OutputStream out=requireStream(d);DngCreator dc=new DngCreator(chars,stillResult)){dc.setOrientation(exifOrientation());dc.writeImage(out,pendingRaw);}
            if(withJpeg){Uri j=createFile(name+".jpg","image/jpeg",true);created.add(j);try(OutputStream out=requireStream(j)){ByteBuffer buf=pendingJpeg.getPlanes()[0].getBuffer();byte[] bytes=new byte[buf.remaining()];buf.get(bytes);out.write(bytes);}}
            Uri meta=createFile(name+".txt","text/plain",false);created.add(meta);
            String report="camera_id=4\nraw="+pendingRaw.getWidth()+"x"+pendingRaw.getHeight()+"\nzoom_requested="+ratio+"\nzoom_actual="+stillResult.get(CaptureResult.CONTROL_ZOOM_RATIO)+"\niso="+stillResult.get(CaptureResult.SENSOR_SENSITIVITY)+"\nexposure_ns="+stillResult.get(CaptureResult.SENSOR_EXPOSURE_TIME)+"\nfocal_length="+stillResult.get(CaptureResult.LENS_FOCAL_LENGTH)+"\nfocus_distance="+stillResult.get(CaptureResult.LENS_FOCUS_DISTANCE)+"\naf_state="+stillResult.get(CaptureResult.CONTROL_AF_STATE)+"\nlens_state="+stillResult.get(CaptureResult.LENS_STATE)+"\nois="+stillResult.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE)+"\nmanual="+manualMode+"\nextensions="+extensions+"\niso_requested="+(isoChoice==0?"auto":isoOptions[isoChoice])+"\nshutter_requested="+(timeChoice==0?"auto":"1/"+timeOptions[timeChoice])+"\nwb_lock="+wbLocked+"\norientation="+captureOrientation+"\nfocus_calibration="+chars.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)+"\nfocus_scan="+scanReport+"\n";
            try(OutputStream out=requireStream(meta)){out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            for(Uri u:created){ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(u,v,null,null);}
            message("Salvo: "+name+" · Downloads/RenoNativeRaw (DNG e ficha)."+(withJpeg?" JPEG na galeria.":""));
        }catch(Exception e){for(Uri u:created)try{getContentResolver().delete(u,null,null);}catch(Exception ignored){}message("Falha ao gravar: "+e.getMessage());}
        finally{busy=false;locked=false;clearImages();stillResult=null;resumeAf();}
    }
    private void collectBurst(){
        try{
            if(firstBurstResult==null)firstBurstResult=stillResult;
            BurstFusion.Frame f=BurstFusion.store(burstDir,burstDone,pendingRaw,pendingJpeg,stillResult);
            burstFrames.add(f);burstDone++;clearImages();stillResult=null;
            if(burstDone<burstGoal){submitFrame(burstRequest,captureToken);return;}
            message("Alinhando e fundindo "+burstDone+" quadros…");
            saveBurst();
        }catch(Exception|OutOfMemoryError e){failCapture("Max: "+e.getMessage());}
    }
    private void saveBurst(){
        ArrayList<Uri> created=new ArrayList<>();
        try{
            BurstFusion.Result raw=precision?BurstFusion.fusePrecision(burstFrames,chars):BurstFusion.fuseRaw(burstFrames,chars);
            BurstFusion.Frame ref=raw.reference;
            Uri original=createFile(burstName+"_ORIGINAL.dng","image/x-adobe-dng",false);created.add(original);
            try(OutputStream out=requireStream(original);DngCreator dc=new DngCreator(chars,ref.result)){
                dc.setOrientation(exifOrientation());dc.writeByteBuffer(out,new Size(ref.width,ref.height),ByteBuffer.wrap(BurstFusion.readBytes(ref.raw)),0);
            }
            Uri jpgRef=createFile(burstName+"_ORIGINAL.jpg","image/jpeg",true);created.add(jpgRef);
            try(OutputStream out=requireStream(jpgRef);InputStream in=new FileInputStream(ref.jpeg)){byte[] chunk=new byte[65536];int n;while((n=in.read(chunk))!=-1)out.write(chunk,0,n);}
            if(raw.used>1){
                Uri d=createFile(burstName+"_MAX.dng","image/x-adobe-dng",false);created.add(d);
                try(OutputStream out=requireStream(d);DngCreator dc=new DngCreator(chars,ref.result)){
                    dc.setOrientation(exifOrientation());dc.setDescription("Experimental RAW fusion; "+raw.used+" accepted frames; reference metadata");dc.writeByteBuffer(out,new Size(ref.width,ref.height),ByteBuffer.wrap(raw.bytes),0);
                }
            }
            String renderStatus="não solicitado";
            if(precision&&raw.used>1){
                Uri natural=null;
                android.graphics.Bitmap rendered=null;
                try{
                    rendered=fullRender?RawDevelopFull.render(raw.bytes,ref,chars,captureOrientation,ratio):RawDevelop.render(raw.bytes,ref,chars,captureOrientation,ratio);
                    natural=createFile(burstName+"_NATURAL.jpg","image/jpeg",true);
                    try(OutputStream out=requireStream(natural)){if(!rendered.compress(android.graphics.Bitmap.CompressFormat.JPEG,98,out))throw new IOException("JPEG RAW falhou.");}
                    created.add(natural);renderStatus=(fullRender?"RAW integral":"RAW 2x2")+", "+rendered.getWidth()+"x"+rendered.getHeight();
                }catch(Exception|OutOfMemoryError ex){if(natural!=null)try{getContentResolver().delete(natural,null,null);}catch(Exception ignored){}renderStatus="indisponível: "+ex.getMessage();}
                finally{if(rendered!=null)rendered.recycle();}
            }
            raw.bytes=null;
            BurstFusion.JpegResult jpeg=new BurstFusion.JpegResult();jpeg.used=1;
            if(!precision)jpeg=BurstFusion.fuseJpeg(burstFrames,ref,raw.accepted);
            if(jpeg.used>1&&jpeg.bitmap!=null){
                Uri u=createFile(burstName+"_MAX.jpg","image/jpeg",true);created.add(u);
                try(OutputStream out=requireStream(u)){if(!jpeg.bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,98,out))throw new IOException("JPEG falhou.");}
            }
            if(jpeg.bitmap!=null)jpeg.bitmap.recycle();
            Uri meta=createFile(burstName+".txt","text/plain",false);created.add(meta);
            String report="camera_id=4\nmode=MAX_RAW\nframes_requested="+burstGoal+"\nframes_raw_accepted="+raw.used+"\nframes_jpeg_accepted="+jpeg.used+"\nreference="+ref.index+"\niso="+ref.result.get(CaptureResult.SENSOR_SENSITIVITY)+"\nexposure_ns="+ref.result.get(CaptureResult.SENSOR_EXPOSURE_TIME)+"\nfocus_distance="+ref.result.get(CaptureResult.LENS_FOCUS_DISTANCE)+"\norientation="+captureOrientation+"\nraw="+ref.width+"x"+ref.height+"\nfocus_scan="+scanReport+"\nengine="+(precision?"precision":"classic_012")+"\nraw_develop="+renderStatus+"\nraw_alignment="+raw.log+"\njpeg_alignment="+jpeg.log+"\n";
            try(OutputStream out=requireStream(meta)){out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            for(Uri u:created){ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(u,v,null,null);}
            message("Max salvo: RAW "+raw.used+"/"+burstGoal+". "+(precision?renderStatus:"JPEG "+jpeg.used+"/"+burstGoal)+". "+(raw.used==1?"Só original: movimento/exposição.":"Compare ORIGINAL e MAX."));
        }catch(Exception|OutOfMemoryError e){for(Uri u:created)try{getContentResolver().delete(u,null,null);}catch(Exception ignored){}message("Max falhou: "+e.getMessage());}
        finally{busy=false;locked=false;clearImages();stillResult=null;resumeAf();cleanBurst();}
    }
    private void cleanBurst(){
        if(burstDir!=null){File[] list=burstDir.listFiles();if(list!=null)for(File f:list)f.delete();burstDir.delete();burstDir=null;}
        burstFrames.clear();burstRequest=null;firstBurstResult=null;
    }
    private Uri createFile(String name,String mime,boolean photo)throws IOException{
        ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,name);v.put(MediaStore.MediaColumns.MIME_TYPE,mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,photo?"DCIM/RenoNativeRaw":"Download/RenoNativeRaw");v.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri u=getContentResolver().insert(photo?MediaStore.Images.Media.EXTERNAL_CONTENT_URI:MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
        if(u==null)throw new IOException("MediaStore recusou "+name);return u;
    }
    private OutputStream requireStream(Uri u)throws IOException{OutputStream o=getContentResolver().openOutputStream(u);if(o==null)throw new IOException("Arquivo sem saída.");return o;}
    private void failCapture(String msg){busy=false;locked=false;stillResult=null;clearImages();cleanBurst();resumeAf();message(msg);}
    private void clearImages(){if(pendingRaw!=null){pendingRaw.close();pendingRaw=null;}if(pendingJpeg!=null){pendingJpeg.close();pendingJpeg=null;}}
    private void closeCamera(){
        generation++;afToken++;captureToken++;scanEpoch++;holdEpoch++;settling=false;scanning=false;heldFocus=Float.NaN;opening=false;waitingAf=false;busy=false;locked=false;stillResult=null;clearImages();cleanBurst();
        if(session!=null){session.close();session=null;}if(camera!=null){camera.close();camera=null;}
        if(rawReader!=null){rawReader.close();rawReader=null;}if(jpegReader!=null){jpegReader.close();jpegReader=null;}if(surface!=null){surface.release();surface=null;}preview=null;
    }
}
