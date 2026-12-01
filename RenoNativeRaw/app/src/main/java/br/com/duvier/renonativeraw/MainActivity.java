package br.com.duvier.renonativeraw;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.ColorSpaceTransform;
import android.hardware.camera2.params.LensShadingMap;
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
    static final String VERSION = "0.1.14-teste";
    private TextureView view;
    private TextView status, live, details;
    private Button focus, shot, manual, ev, isoButton, timeButton, wbButton, loupeButton;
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
    private Button engineButton, renderButton, settingsButton, compareButton, sharpenButton, noiseButton;
    private boolean compareDevelop, vividColor, labFrames;
    // 0.1.14: 0 = Detalhe (tile merge, default), 1 = Precisão, 2 = Clássico.
    private int engine;
    private Button labButton;
    private ScrollView settingsScroll;
    private int sharpenLevel, dngCleanLevel;
    private Button colorButton, dngButton;
    private int noiseLevel;
    // 0.1.8 layout: direct choice chips, collapsible settings, queue badge over the preview.
    private final TextView[] zoomChips=new TextView[3], burstChips=new TextView[4];
    private TextView queueBadge;
    // 0.1.9: tap-to-focus point in the preview (NaN = center), the marker, and the 4:3 box overlays live in.
    private volatile float tapU=Float.NaN, tapV=Float.NaN;
    private View focusMarker;
    private FrameLayout box;
    private LinearLayout settingsPanel;
    private android.content.SharedPreferences prefs;
    // 0.1.8: fusion and development run on one background thread; the camera is free right after the burst.
    private static final JobGate GATE=new JobGate(2);
    private static HandlerThread processThread;
    private static Handler processor;
    private static volatile java.lang.ref.WeakReference<MainActivity> current=new java.lang.ref.WeakReference<>(null);
    private boolean gateHeld;
    static final class Job{
        String name,scanReport,captureReport,caps;boolean precision,fullRender,compare,vivid,lab,tile;int nr,sharpen,dngClean;long wallMs;int orientation,exif,goal,w,h,queueAtHandoff;float ratio;
        CameraCharacteristics chars;File dir;long startNs,handoffNs;long[] ts;File[] raws,jpegs;TotalCaptureResult[] results;
    }
    private static synchronized Handler processor(){
        if(processor==null){processThread=new HandlerThread("reno-process",android.os.Process.THREAD_PRIORITY_DEFAULT);processThread.start();processor=new Handler(processThread.getLooper());}
        return processor;
    }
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
    // 0.1.7 (D1): one captureBurst, RAW copied to a bounded in-memory pool, written by a separate thread.
    private boolean burstActive;
    private BurstMatcher matcher;
    private BufferPool pool;
    private HandlerThread writerThread;
    private Handler writer;
    private TotalCaptureResult[] burstResults;
    private ArrayList<CaptureRequest> burstQueue;
    private int burstNext, poolCapacity, poolPeak;
    private long jpegQueuedBytes, burstStartNs, burstLastResultNs, burstWrittenNs, heapPeak, nativePeak, rawMinFrameNs;
    private String burstMode = "", captureCaps = "";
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
        prefs=getSharedPreferences("reno",MODE_PRIVATE);
        burstIndex=Math.max(0,Math.min(burstOptions.length-1,prefs.getInt("burst",0)));
        zoomIndex=Math.max(0,Math.min(ratios.length-1,prefs.getInt("zoom",0)));ratio=ratios[zoomIndex];
        engine=Math.max(0,Math.min(2,prefs.getInt("engine",0)));precision=engine!=2;fullRender=prefs.getBoolean("full",true);compareDevelop=prefs.getBoolean("compare",false);labFrames=prefs.getBoolean("lab",false);sharpenLevel=prefs.getInt("sharpenLevel",Finish.SHARP_NORMAL);vividColor=prefs.getBoolean("vivid",true);dngCleanLevel=prefs.getInt("dngClean",BayerDenoise.OFF);noiseLevel=prefs.getInt("noise",Finish.NR_LIGHT);
        if(GATE.inUse()==0)cleanOrphans();
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff000000);
        root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(dp(10)+bars.left,dp(4)+bars.top,dp(10)+bars.right,dp(8)+bars.bottom);return insets;});
        // Header: name and what the lens really delivers.
        TextView title=label("RENO RAW  "+VERSION.replace("-teste",""),15);title.setTypeface(null,android.graphics.Typeface.BOLD);root.addView(title);
        details=label("Teleobjetiva ID 4",11);details.setTextColor(0xff9a9a9a);root.addView(details);
        // Preview 4:3 with information drawn over it.
        view=new TextureView(this);
        FrameLayout frame=new FrameLayout(this);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,0,1);fp.topMargin=dp(6);root.addView(frame,fp);
        box=new FrameLayout(this);frame.addView(box,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));box.addView(view,new FrameLayout.LayoutParams(-1,-1));
        frame.addOnLayoutChangeListener((v,l,t,r,b2,ol,ot,or,ob)->{
            int w=r-l, ht=b2-t;if(w<=0||ht<=0)return;
            int vw=Math.min(w,Math.round(ht*0.75f)), vh=Math.min(ht,Math.round(vw*4f/3f));
            FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)box.getLayoutParams();
            if(p.width!=vw||p.height!=vh){p.width=vw;p.height=vh;box.setLayoutParams(p);}
        });
        live=overlay("ISO —  ·  —  ·  —",11);box.addView(live,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START));
        queueBadge=overlay("",12);queueBadge.setTextColor(0xff111111);queueBadge.setBackground(round(0xfff3d387,dp(12)));queueBadge.setVisibility(View.GONE);
        box.addView(queueBadge,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END));
        confidence=overlay("FOCO · aguardando",12);box.addView(confidence,new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START));
        focusMarker=new View(this);focusMarker.setBackground(marker(0xfff3d387));focusMarker.setVisibility(View.GONE);
        box.addView(focusMarker,new FrameLayout.LayoutParams(dp(76),dp(76)));
        status=label("Inicializando…",12);status.setTextColor(0xffbdbdbd);status.setMaxLines(2);status.setPadding(dp(2),dp(6),dp(2),dp(2));root.addView(status);
        // Settings: hidden by default; everything from 0.1.6 is still here.
        settingsPanel=new LinearLayout(this);settingsPanel.setOrientation(LinearLayout.VERTICAL);settingsPanel.setVisibility(View.GONE);
        LinearLayout r1=new LinearLayout(this);
        ev=button(r1,"EV 0",()->post(this::cycleEv));
        manual=button(r1,"AF",()->post(this::toggleManual));
        loupeButton=button(r1,"Lupa 1×",this::toggleLoupe);
        settingsPanel.addView(r1);
        LinearLayout r2=new LinearLayout(this);
        isoButton=button(r2,"ISO Auto",()->post(this::cycleIso));
        timeButton=button(r2,"T Auto",()->post(this::cycleTime));
        wbButton=button(r2,"WB Auto",()->post(this::toggleWb));
        settingsPanel.addView(r2);
        LinearLayout r3=new LinearLayout(this);
        engineButton=button(r3,engineLabel(),()->post(()->{if(busy||waitingAf)return;engine=(engine+1)%3;precision=engine!=2;prefs.edit().putInt("engine",engine).apply();runOnUiThread(()->engineButton.setText(engineLabel()));message(engine==0?"Max Detalhe: fusão por blocos, mantém a textura (padrão).":engine==1?"Max Precisão: fusão 0.1.12 (mais lisa).":"Max Clássico: motor 0.1.2 (sem NATURAL; Comparar não se aplica).");}));
        renderButton=button(r3,fullRender?"12 MP":"3 MP",()->post(()->{if(busy||waitingAf)return;fullRender=!fullRender;prefs.edit().putBoolean("full",fullRender).apply();runOnUiThread(()->renderButton.setText(fullRender?"12 MP":"3 MP"));}));
        LinearLayout r6=new LinearLayout(this);
        compareButton=button(r6,compareDevelop?"Comparar: sim":"Comparar: não",()->post(()->{compareDevelop=!compareDevelop;prefs.edit().putBoolean("compare",compareDevelop).apply();runOnUiThread(()->compareButton.setText(compareDevelop?"Comparar: sim":"Comparar: não"));message(compareDevelop?(precision?"Comparar: cada Max em Precisão grava também A (revelação 0.1.9) e B (0.1.10 sem acabamento).":"Comparar só funciona em Precisão: o Clássico não revela NATURAL."):"Comparar desligado: só o NATURAL.");}));
        settingsPanel.addView(r3);
        LinearLayout r4=new LinearLayout(this);
        sharpenButton=button(r4,sharpenLabel(),()->post(()->{sharpenLevel=sharpenLevel==Finish.SHARP_NORMAL?Finish.SHARP_STRONG:sharpenLevel==Finish.SHARP_STRONG?Finish.SHARP_OFF:Finish.SHARP_NORMAL;prefs.edit().putInt("sharpenLevel",sharpenLevel).apply();runOnUiThread(()->sharpenButton.setText(sharpenLabel()));message("Nitidez do JPEG: "+sharpenLabel().replace("Nitidez: ","")+". O MAX.dng nunca recebe nitidez.");}));
        noiseButton=button(r4,noiseLabel(),()->post(()->{noiseLevel=noiseLevel==Finish.NR_LIGHT?Finish.NR_STRONG:noiseLevel==Finish.NR_STRONG?Finish.NR_OFF:Finish.NR_LIGHT;prefs.edit().putInt("noise",noiseLevel).apply();runOnUiThread(()->noiseButton.setText(noiseLabel()));message("Limpeza de ruído do JPEG: "+noiseLabel().replace("Ruído: ","")+". A limpeza do DNG é a opção DNG.");}));
        settingsPanel.addView(r4);
        LinearLayout r5=new LinearLayout(this);
        colorButton=button(r5,colorLabel(),()->post(()->{vividColor=!vividColor;prefs.edit().putBoolean("vivid",vividColor).apply();runOnUiThread(()->colorButton.setText(colorLabel()));message(vividColor?"Cor OPPO no JPEG: saturação e contraste calibrados no JPEG da OPPO.":"Cor natural no JPEG: sem reforço de cor nem contraste.");}));
        dngButton=button(r5,dngLabel(),()->post(()->{dngCleanLevel=dngCleanLevel==BayerDenoise.LIGHT?BayerDenoise.OFF:BayerDenoise.LIGHT;prefs.edit().putInt("dngClean",dngCleanLevel).apply();runOnUiThread(()->dngButton.setText(dngLabel()));message(dngCleanLevel==BayerDenoise.LIGHT?"MAX.dng 16 bits com limpeza leve no RAW (sem nitidez, sem cor): o resto fica para o Lightroom.":"MAX.dng 16 bits sem limpeza: fusão pura.");}));
        settingsPanel.addView(r5);
        labButton=button(r6,labLabel(),()->post(()->{labFrames=!labFrames;prefs.edit().putBoolean("lab",labFrames).apply();runOnUiThread(()->labButton.setText(labLabel()));message(labFrames?"Laboratório: cada Max grava também os quadros RAW (cerca de 400 MB) em Download/RenoNativeRaw/lab.":"Laboratório desligado.");}));
        settingsPanel.addView(r6);
        fineRow=new LinearLayout(this);
        button(fineRow,"− 0,02 D",()->post(()->adjustFocus(-.02f)));
        focusValue=label("0,888 D",12);focusValue.setGravity(Gravity.CENTER);
        fineRow.addView(focusValue,new LinearLayout.LayoutParams(0,-1,1));
        button(fineRow,"+ 0,02 D",()->post(()->adjustFocus(.02f)));
        fineRow.setVisibility(View.GONE);settingsPanel.addView(fineRow);
        distance=new SeekBar(this);distance.setMax(1000);distance.setProgress(355);distance.setVisibility(View.GONE);settingsPanel.addView(distance);
        distance.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean fromUser){
                if(fromUser)post(()->{if(!manualMode||busy||waitingAf||preview==null)return;
                    Float max=chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
                    setManualFocus(p/1000f*(max==null?0:max));
                });
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        settingsPanel.setVisibility(View.VISIBLE);settingsPanel.setPadding(dp(6),dp(6),dp(6),dp(6));
        settingsScroll=new ScrollView(this);settingsScroll.addView(settingsPanel);settingsScroll.setBackground(round(0xE6101010,dp(14)));settingsScroll.setVisibility(View.GONE);
        frame.addView(settingsScroll,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        // Zoom and capture mode: one tap each, current choice highlighted.
        LinearLayout zr=chipRow(root);
        for(int i=0;i<zoomChips.length;i++){final int k=i;zoomChips[i]=chip(zr,zoomLabels[i],()->post(()->selectZoom(k)));}
        LinearLayout br=chipRow(root);
        for(int i=0;i<burstChips.length;i++){final int k=i;burstChips[i]=chip(br,burstOptions[i]==1?"Foto":"Max "+burstOptions[i],()->post(()->selectBurst(k)));}
        refreshChips();
        // Bottom: settings, round shutter, focus.
        LinearLayout bottom=new LinearLayout(this);bottom.setGravity(Gravity.CENTER_VERTICAL);bottom.setPadding(0,dp(6),0,0);
        settingsButton=button(bottom,"Ajustes",this::toggleSettings);
        shot=new Button(this);shot.setText("");shot.setContentDescription("Foto");
        android.graphics.drawable.GradientDrawable ring=new android.graphics.drawable.GradientDrawable();ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);ring.setColor(0xffffffff);ring.setStroke(dp(5),0xff5a5a5a);shot.setBackground(ring);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(78),dp(78));sp.setMargins(dp(18),0,dp(18),0);bottom.addView(shot,sp);shot.setOnClickListener(v->post(this::shutter));
        focus=button(bottom,"◎ Focar",()->{hideMarker();post(()->{tapU=Float.NaN;tapV=Float.NaN;if(preview!=null)preview.set(CaptureRequest.CONTROL_AF_REGIONS,afRegions());if(manualMode)startContrast();else startFocus(false);});});
        root.addView(bottom);
        view.setOnTouchListener((v,e)->{
            if(e.getActionMasked()==MotionEvent.ACTION_UP){
                float u=e.getX()/Math.max(1,v.getWidth()),w=e.getY()/Math.max(1,v.getHeight());
                showMarker(e.getX(),e.getY());post(()->tapFocus(u,w));v.performClick();
            }
            return true;
        });
        setContentView(root);
        root.requestApplyInsets();
        updateBadge();
        orientationListener=new OrientationEventListener(this){public void onOrientationChanged(int angle){if(angle!=ORIENTATION_UNKNOWN)deviceAngle=((angle+45)/90*90)%360;}};
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int ht){requestOpen();}
            public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int ht){}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s){return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture s){}
        });
    }
    private android.graphics.drawable.GradientDrawable round(int color,int radius){android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setCornerRadius(radius);g.setColor(color);return g;}
    private TextView overlay(String s,int size){TextView t=label(s,size);t.setBackground(round(0x99000000,dp(8)));t.setPadding(dp(8),dp(4),dp(8),dp(4));
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2);t.setLayoutParams(p);return t;}
    private LinearLayout chipRow(LinearLayout root){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER);r.setPadding(0,dp(6),0,0);root.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    private TextView chip(LinearLayout row,String s,Runnable a){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(14);t.setGravity(Gravity.CENTER);t.setPadding(dp(14),0,dp(14),0);t.setMinWidth(dp(64));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(40));p.setMargins(dp(4),0,dp(4),0);row.addView(t,p);t.setOnClickListener(v->a.run());return t;
    }
    private void paint(TextView t,boolean on){t.setBackground(round(on?0xfff3d387:0x26ffffff,dp(20)));t.setTextColor(on?0xff111111:0xffeeeeee);t.setTypeface(null,on?android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL);}
    private void refreshChips(){for(int i=0;i<zoomChips.length;i++)paint(zoomChips[i],i==zoomIndex);for(int i=0;i<burstChips.length;i++)paint(burstChips[i],i==burstIndex);}
    private android.graphics.drawable.GradientDrawable marker(int color){android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setStroke(dp(2),color);g.setCornerRadius(dp(8));return g;}
    private void showMarker(float x,float y){focusMarker.setTranslationX(x-dp(38));focusMarker.setTranslationY(y-dp(38));focusMarker.setBackground(marker(0xfff3d387));focusMarker.setVisibility(View.VISIBLE);}
    private void hideMarker(){runOnUiThread(()->{if(focusMarker!=null)focusMarker.setVisibility(View.GONE);});}
    /** 0.1.9: AF region at the tapped point, in the post-zoom active array (Camera2 API 30+ convention). */
    private android.hardware.camera2.params.MeteringRectangle[] afRegions(){
        float u=tapU,v=tapV;
        if(chars==null||!Float.isFinite(u)||!Float.isFinite(v))return null;
        Integer max=chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);
        android.graphics.Rect a=chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        if(max==null||max<1||a==null)return null;
        Integer so=chars.get(CameraCharacteristics.SENSOR_ORIENTATION);
        float[] sp=TapMap.toSensor(u,v,so==null?90:so);
        int[] r=TapMap.region(sp[0],sp[1],a.width(),a.height(),.125f);
        return new android.hardware.camera2.params.MeteringRectangle[]{new android.hardware.camera2.params.MeteringRectangle(r[0],r[1],r[2]-r[0],r[3]-r[1],android.hardware.camera2.params.MeteringRectangle.METERING_WEIGHT_MAX)};
    }
    private String focusPoint(){float u=tapU,v=tapV;return Float.isFinite(u)?String.format(Locale.US,"%.3f,%.3f",u,v):"centro";}
    private void tapFocus(float u,float v){
        if(busy||waitingAf||preview==null)return;
        tapU=u;tapV=v;
        preview.set(CaptureRequest.CONTROL_AF_REGIONS,afRegions());
        if(manualMode)startContrast();else startFocus(false);
    }
    private String sharpenLabel(){return sharpenLevel==Finish.SHARP_STRONG?"Nitidez: forte":sharpenLevel==Finish.SHARP_NORMAL?"Nitidez: sim":"Nitidez: não";}
    private String engineLabel(){return engine==0?"Detalhe":engine==1?"Precisão":"Clássico";}
    private String labLabel(){return labFrames?"Lab: quadros sim":"Lab: quadros não";}
    private String colorLabel(){return vividColor?"Cor: OPPO":"Cor: natural";}
    private String dngLabel(){return dngCleanLevel==BayerDenoise.LIGHT?"DNG: limpeza leve":"DNG: sem limpeza";}
    private String noiseLabel(){return noiseLevel==Finish.NR_STRONG?"Ruído: forte":noiseLevel==Finish.NR_LIGHT?"Ruído: leve":"Ruído: sem limpeza";}
    private void toggleSettings(){boolean open=settingsScroll.getVisibility()!=View.VISIBLE;settingsScroll.setVisibility(open?View.VISIBLE:View.GONE);settingsButton.setText(open?"Fechar":"Ajustes");}
    private void shutterState(boolean capturing){runOnUiThread(()->{if(shot!=null){shot.setAlpha(capturing?.35f:1f);}});}
    private void updateBadge(){int n=GATE.inUse()-(gateHeld?1:0);if(queueBadge==null)return;queueBadge.setVisibility(n>0?View.VISIBLE:View.GONE);queueBadge.setText(n==1?"Processando 1":"Processando "+n);}
    private void refreshBadge(){runOnUiThread(this::updateBadge);}
    private static void say(String s){MainActivity a=current.get();if(a!=null)a.message(s);}
    private static void badge(){MainActivity a=current.get();if(a!=null)a.refreshBadge();}
    /** Burst folders left by a process that died mid-queue; only called when no job is alive. */
    private void cleanOrphans(){File[] dirs=getCacheDir().listFiles();if(dirs==null)return;for(File d:dirs)if(d.isDirectory()&&d.getName().startsWith("burst_")){File[] l=d.listFiles();if(l!=null)for(File f:l)f.delete();d.delete();}}
    private void button(Button b){b.setAllCaps(false);b.setTextColor(0xffeeeeee);b.setBackground(round(0x26ffffff,dp(12)));}
    private void askNotificationsOnce(){
        if(Build.VERSION.SDK_INT<33||prefs.getBoolean("askedNotif",false))return;
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;
        if(checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)return;
        prefs.edit().putBoolean("askedNotif",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);
    }
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffeeeeee);return t;}
    private Button button(LinearLayout r,String s,Runnable a){Button b=new Button(this);b.setText(s);button(b);b.setMinHeight(dp(48));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(b,p);b.setOnClickListener(v->a.run());return b;}
    private void message(String s){runOnUiThread(()->status.setText(s));}
    private void post(Runnable r){Handler q=h;if(q!=null)q.post(r);}
    @Override protected void onResume(){super.onResume();current=new java.lang.ref.WeakReference<>(this);updateBadge();askNotificationsOnce();if(orientationListener!=null)orientationListener.enable();thread=new HandlerThread("reno-camera");thread.start();h=new Handler(thread.getLooper());if(view.isAvailable())requestOpen();}
    @Override protected void onPause(){
        if(current.get()==this)current=new java.lang.ref.WeakReference<>(null);
        if(orientationListener!=null)orientationListener.disable();
        Handler q=h;
        if(q!=null){q.post(this::closeCamera);thread.quitSafely();try{thread.join(2500);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
        h=null;thread=null;super.onPause();
    }
    private void requestOpen(){
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},10);return;}
        post(this::openCamera);
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==11)return;if(r==10&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)requestOpen();else message("Permissão de câmera necessária.");}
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
            Size[] jpegs=map.getOutputSizes(ImageFormat.JPEG);
            Size jpg=null;String jpegChoice="nenhum";
            if(raw!=null&&jpegs!=null&&jpegs.length>0){
                // D3: same framing as the DNG. Fall back to the largest JPEG only when no size has the RAW aspect.
                int[] pick=SizePick.largestSameAspect(dims(jpegs),raw.getWidth(),raw.getHeight(),SizePick.TOLERANCE);
                if(pick!=null){jpg=new Size(pick[0],pick[1]);jpegChoice="mesma_proporcao_do_raw";}
                else{jpg=biggest(jpegs);jpegChoice="maior_disponivel_proporcao_diferente_do_raw";}
            }
            Size ps=previewSize(map.getOutputSizes(SurfaceTexture.class));
            if(raw==null||ps==null)throw new IllegalStateException("RAW_SENSOR ou prévia indisponível.");
            captureCaps=caps(map,raw,jpg,jpegs,jpegChoice);
            rawReader=ImageReader.newInstance(raw.getWidth(),raw.getHeight(),ImageFormat.RAW_SENSOR,6);
            rawReader.setOnImageAvailableListener(r->receive(r,true),h);
            if(jpg!=null){jpegReader=ImageReader.newInstance(jpg.getWidth(),jpg.getHeight(),ImageFormat.JPEG,4);jpegReader.setOnImageAvailableListener(r->receive(r,false),h);}
            SurfaceTexture st=view.getSurfaceTexture();if(st==null)throw new IllegalStateException("Visor indisponível.");
            st.setDefaultBufferSize(ps.getWidth(),ps.getHeight());surface=new Surface(st);
            withJpeg=jpegReader!=null;
            String d="ID 4 • RAW "+raw.getWidth()+"×"+raw.getHeight()+(jpg==null?"":" • JPEG "+jpg.getWidth()+"×"+jpg.getHeight())+" • extensões "+extensions;
            runOnUiThread(()->details.setText(d));
            m.openCamera(ID,new CameraDevice.StateCallback(){
                public void onOpened(CameraDevice c){if(token!=generation){c.close();return;}opening=false;camera=c;configure();}
                public void onDisconnected(CameraDevice c){c.close();if(token==generation){closeCamera();message("Câmera desconectada.");}}
                public void onError(CameraDevice c,int e){c.close();if(token==generation){closeCamera();message("Erro ao abrir ID 4: "+e);}}
            },h);
        }catch(Exception e){closeCamera();message("Falha: "+e.getMessage());}
    }
    private static int[][] dims(Size[] s){if(s==null)return new int[0][];int[][] o=new int[s.length][];for(int i=0;i<s.length;i++)o[i]=new int[]{s[i].getWidth(),s[i].getHeight()};return o;}
    /** M7: what the device declares, written into every ficha. Nothing here changes capture. */
    private String caps(StreamConfigurationMap map,Size raw,Size jpg,Size[] jpegs,String jpegChoice){
        StringBuilder c=new StringBuilder();
        c.append("raw_sizes=").append(SizePick.list(dims(map.getOutputSizes(ImageFormat.RAW_SENSOR)))).append('\n');
        c.append("jpeg_sizes=").append(SizePick.list(dims(jpegs))).append('\n');
        c.append("jpeg_sizes_high_res=").append(SizePick.list(dims(map.getHighResolutionOutputSizes(ImageFormat.JPEG)))).append('\n');
        c.append("jpeg_configured=").append(jpg==null?"none":jpg.getWidth()+"x"+jpg.getHeight()).append("\njpeg_choice=").append(jpegChoice).append('\n');
        try{rawMinFrameNs=map.getOutputMinFrameDuration(ImageFormat.RAW_SENSOR,raw);c.append("raw_min_frame_ns=").append(rawMinFrameNs).append("\nraw_stall_ns=").append(map.getOutputStallDuration(ImageFormat.RAW_SENSOR,raw)).append('\n');}catch(RuntimeException e){c.append("raw_min_frame_ns=erro\n");}
        if(jpg!=null)try{c.append("jpeg_min_frame_ns=").append(map.getOutputMinFrameDuration(ImageFormat.JPEG,jpg)).append("\njpeg_stall_ns=").append(map.getOutputStallDuration(ImageFormat.JPEG,jpg)).append('\n');}catch(RuntimeException e){c.append("jpeg_min_frame_ns=erro\n");}
        c.append("ois_modes=").append(Arrays.toString(chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION))).append("\nois_requested=nao\n");
        c.append("lens_shading_map_modes=").append(Arrays.toString(chars.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_LENS_SHADING_MAP_MODES))).append('\n');
        c.append("lens_shading_applied=").append(chars.get(CameraCharacteristics.SENSOR_INFO_LENS_SHADING_APPLIED)).append("\nlens_shading_requested=nao\n");
        android.app.ActivityManager am=getSystemService(android.app.ActivityManager.class);
        c.append("memory_class_mb=").append(am==null?-1:am.getMemoryClass()).append("\nlarge_memory_class_mb=").append(am==null?-1:am.getLargeMemoryClass()).append("\nheap_max_mb=").append(Runtime.getRuntime().maxMemory()>>20).append('\n');
        return c.toString();
    }
    /** M7: per-capture facts that matter for diagnosis (shading map, frame timing). */
    private static String resultInfo(CaptureResult r){
        android.hardware.camera2.params.LensShadingMap m=r.get(CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP);
        return "lens_shading_map_mode="+r.get(CaptureResult.STATISTICS_LENS_SHADING_MAP_MODE)+"\nlens_shading_map="+(m==null?"ausente":"presente "+m.getColumnCount()+"x"+m.getRowCount())
            +"\nframe_duration_ns="+r.get(CaptureResult.SENSOR_FRAME_DURATION)+"\nrolling_shutter_skew_ns="+r.get(CaptureResult.SENSOR_ROLLING_SHUTTER_SKEW)+"\n";
    }
    private static String jpegDims(File f){if(f==null)return "none";android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeFile(f.getPath(),o);return o.outWidth+"x"+o.outHeight;}
    private static String jpegDims(byte[] b){android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(b,0,b.length,o);return o.outWidth+"x"+o.outHeight;}
    private void sampleHeap(){Runtime rt=Runtime.getRuntime();heapPeak=Math.max(heapPeak,rt.totalMemory()-rt.freeMemory());nativePeak=Math.max(nativePeak,Debug.getNativeHeapAllocatedSize());}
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
        b.set(CaptureRequest.CONTROL_AF_REGIONS,afRegions());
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
        runOnUiThread(()->{confidence.setText(msg);confidence.setTextColor(level==2?0xff80e2b1:level==1?0xfff3d387:0xffdddddd);if(focusMarker!=null&&focusMarker.getVisibility()==View.VISIBLE)focusMarker.setBackground(marker(level==2?0xff80e2b1:0xfff3d387));});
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
                    if(bm!=null){int[] pixels=new int[192*256];bm.getPixels(pixels,0,192,0,0,192,256);float tu=tapU,tv=tapV;if(Float.isFinite(tu)){int[] q=TapMap.roi(tu,tv,192,256);score=PhotoMath.focusScoreAdaptiveRoi(pixels,192,256,iso,q[0],q[1],q[2],q[3]);}else score=PhotoMath.focusScoreAdaptive(pixels,192,256,iso);}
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
    private void selectZoom(int i){
        if(busy||waitingAf||preview==null||i==zoomIndex)return;zoomIndex=i;tapU=Float.NaN;tapV=Float.NaN;hideMarker();ratio=ratios[zoomIndex];locked=false;heldFocus=Float.NaN;holdEpoch++;
        prefs.edit().putInt("zoom",zoomIndex).apply();
        try{apply(preview);repeat();runOnUiThread(this::refreshChips);message("Zoom "+zoomLabels[zoomIndex]+" na ID 4. DNG mantém o sensor inteiro.");}catch(Exception e){message("Zoom: "+e.getMessage());}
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
    private void selectBurst(int i){if(busy||waitingAf)return;burstIndex=i;prefs.edit().putInt("burst",i).apply();int n=burstOptions[i];runOnUiThread(this::refreshChips);message(n==1?"Captura individual.":"Max RAW "+n+": mantenha o celular firme; a rajada dura cerca de "+(n*33)+" ms.");}
    private void capture(){
        if(busy||session==null||(!manualMode&&!locked))return;
        busy=true;waitingAf=false;final int token=++captureToken;shutterState(true);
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
                if(!GATE.tryAcquire()){failCapture("Aguarde: "+GATE.inUse()+" Max ainda em processamento.");return;}
                gateHeld=true;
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
                startBurst(b,token);return;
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
        if(burstActive){drainBurst();return;}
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
            Uri d=createFile(name+".dng","image/x-adobe-dng",true);created.add(d);
            try(OutputStream out=requireStream(d);DngCreator dc=new DngCreator(chars,stillResult)){dc.setOrientation(exifOrientation());dc.writeImage(out,pendingRaw);}
            String jpegReal="none";
            if(withJpeg){Uri j=createFile(name+".jpg","image/jpeg",true);created.add(j);try(OutputStream out=requireStream(j)){ByteBuffer buf=pendingJpeg.getPlanes()[0].getBuffer();byte[] bytes=new byte[buf.remaining()];buf.get(bytes);out.write(bytes);jpegReal=jpegDims(bytes);}}
            Uri meta=createFile(name+".txt","text/plain",false);created.add(meta);
            String report="camera_id=4\nraw="+pendingRaw.getWidth()+"x"+pendingRaw.getHeight()+"\nzoom_requested="+ratio+"\nzoom_actual="+stillResult.get(CaptureResult.CONTROL_ZOOM_RATIO)+"\niso="+stillResult.get(CaptureResult.SENSOR_SENSITIVITY)+"\nexposure_ns="+stillResult.get(CaptureResult.SENSOR_EXPOSURE_TIME)+"\nfocal_length="+stillResult.get(CaptureResult.LENS_FOCAL_LENGTH)+"\nfocus_distance="+stillResult.get(CaptureResult.LENS_FOCUS_DISTANCE)+"\naf_state="+stillResult.get(CaptureResult.CONTROL_AF_STATE)+"\nlens_state="+stillResult.get(CaptureResult.LENS_STATE)+"\nois="+stillResult.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE)+"\nmanual="+manualMode+"\nextensions="+extensions+"\niso_requested="+(isoChoice==0?"auto":isoOptions[isoChoice])+"\nshutter_requested="+(timeChoice==0?"auto":"1/"+timeOptions[timeChoice])+"\nwb_lock="+wbLocked+"\norientation="+captureOrientation+"\nfocus_calibration="+chars.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)+"\nfocus_scan="+scanReport+";point="+focusPoint()+"\n"
                +"app_version="+VERSION+"\njpeg_real="+jpegReal+"\n"+resultInfo(stillResult)+captureCaps;
            try(OutputStream out=requireStream(meta)){out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            for(Uri u:created){ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(u,v,null,null);}
            message("Salvo: "+name+" · Downloads/RenoNativeRaw (DNG e ficha)."+(withJpeg?" JPEG na galeria.":""));
        }catch(Exception e){for(Uri u:created)try{getContentResolver().delete(u,null,null);}catch(Exception ignored){}message("Falha ao gravar: "+e.getMessage());}
        finally{busy=false;locked=false;clearImages();stillResult=null;resumeAf();shutterState(false);}
    }
    /** D1: all frames in one captureBurst (JPEG only where the engine needs it), checked as they arrive. */
    private void startBurst(CaptureRequest.Builder b,int token)throws CameraAccessException{
        int n=burstGoal;boolean[] want=new boolean[n];
        // Precision: JPEG only on frame 0 (ORIGINAL.jpg). Classic keeps a JPEG per frame for its JPEG fusion.
        for(int i=0;i<n;i++)want[i]=!precision||i==0;
        matcher=new BurstMatcher(want);burstResults=new TotalCaptureResult[n];
        int frameBytes=rawReader.getWidth()*rawReader.getHeight()*2;
        Runtime rt=Runtime.getRuntime();long budget=rt.maxMemory()-(rt.totalMemory()-rt.freeMemory())-(192L<<20);
        pool=new BufferPool(BufferPool.fit(budget,frameBytes,2,6),frameBytes);poolCapacity=pool.capacity;poolPeak=0;
        jpegQueuedBytes=0;heapPeak=0;nativePeak=0;burstLastResultNs=0;burstWrittenNs=0;sampleHeap();
        writerThread=new HandlerThread("reno-writer");writerThread.start();writer=new Handler(writerThread.getLooper());
        ArrayList<CaptureRequest> list=new ArrayList<>();
        for(int i=0;i<n;i++){
            if(want[i])b.addTarget(jpegReader.getSurface());else b.removeTarget(jpegReader.getSurface());
            b.setTag("burst:"+token+":"+i);list.add(b.build());
        }
        burstActive=true;burstQueue=null;burstNext=0;
        burstStartNs=SystemClock.elapsedRealtimeNanos();
        message("Max RAW "+n+" · rajada contínua · mantenha firme");
        try{session.captureBurst(list,burstCallback(token),h);burstMode="captureBurst";}
        catch(CameraAccessException|IllegalArgumentException|IllegalStateException e){
            // Device refused the burst: same pipeline, one request at a time, recorded in the ficha.
            burstMode="sequencial ("+e.getClass().getSimpleName()+")";burstQueue=list;submitNext(token);
        }
        h.postDelayed(()->{if(token==captureToken&&busy&&burstActive)failCapture("Max: rajada não terminou em "+(15+n)+" s.");},15000L+1000L*n);
    }
    private void submitNext(int token)throws CameraAccessException{session.capture(burstQueue.get(burstNext++),burstCallback(token),h);}
    private static int tagIndex(Object tag,int token){
        if(!(tag instanceof String))return -1;String[] p=((String)tag).split(":");
        if(p.length!=3||!p[0].equals("burst")||!p[1].equals(String.valueOf(token)))return -1;
        try{return Integer.parseInt(p[2]);}catch(NumberFormatException e){return -1;}
    }
    private CameraCaptureSession.CaptureCallback burstCallback(int token){
        return new CameraCaptureSession.CaptureCallback(){
            @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest req,TotalCaptureResult r){
                if(token!=captureToken||!busy||!burstActive)return;
                int i=tagIndex(req.getTag(),token);if(i<0)return;
                Float actual=r.get(CaptureResult.LENS_FOCUS_DISTANCE);float expected=manualMode?manualDiopters:heldFocus;
                if(actual==null||!Float.isFinite(actual)||Math.abs(actual-expected)>.08f){failCapture("Max interrompido: posição de foco divergente no quadro "+(i+1)+".");return;}
                Long ts=r.get(CaptureResult.SENSOR_TIMESTAMP);if(ts==null){failCapture("Max: quadro sem timestamp.");return;}
                burstResults[i]=r;matcher.result(i,ts);burstLastResultNs=SystemClock.elapsedRealtimeNanos();
                message("Max RAW "+matcher.results()+"/"+burstGoal+" · mantenha firme");
                if(burstQueue!=null&&burstNext<burstQueue.size()){try{submitNext(token);}catch(Exception e){failCapture("Max: "+e.getMessage());return;}}
                checkBurst(token);
            }
            @Override public void onCaptureFailed(CameraCaptureSession s,CaptureRequest req,CaptureFailure f){if(token==captureToken&&burstActive)failCapture("Max: quadro recusado pela câmera ("+f.getReason()+").");}
            @Override public void onCaptureBufferLost(CameraCaptureSession s,CaptureRequest req,Surface target,long frame){if(token==captureToken&&burstActive)failCapture("Max: imagem perdida pela câmera (quadro "+frame+").");}
        };
    }
    /** Copies queued images while pool buffers are free; otherwise leaves them in the ImageReader (backpressure). */
    private void drainBurst(){
        if(!burstActive||pool==null||writer==null)return;
        final int token=captureToken;final File dir=burstDir;
        try{
            while(rawReader!=null){
                byte[] buf=pool.acquire();if(buf==null)break;
                Image im=rawReader.acquireNextImage();
                if(im==null){pool.release(buf);break;}
                final long ts=im.getTimestamp();
                try{
                    if(im.getWidth()!=rawReader.getWidth()||im.getHeight()!=rawReader.getHeight())throw new IOException("RAW com tamanho inesperado.");
                    Image.Plane p=im.getPlanes()[0];RawPack.pack(p.getBuffer(),p.getRowStride(),p.getPixelStride(),im.getWidth(),im.getHeight(),buf);
                }finally{im.close();}
                poolPeak=Math.max(poolPeak,pool.peak());sampleHeap();
                final byte[] data=buf;
                writer.post(()->{
                    try{writeFile(new File(dir,ts+".raw"),data);post(()->rawWritten(token,ts,data));}
                    catch(Exception e){post(()->{if(token==captureToken&&burstActive)failCapture("Max: gravação do RAW falhou: "+e.getMessage());});}
                });
            }
            while(jpegReader!=null&&jpegQueuedBytes<(48L<<20)){
                Image im=jpegReader.acquireNextImage();if(im==null)break;
                final long ts=im.getTimestamp();final byte[] bytes;
                try{ByteBuffer bb=im.getPlanes()[0].getBuffer();bytes=new byte[bb.remaining()];bb.get(bytes);}finally{im.close();}
                jpegQueuedBytes+=bytes.length;sampleHeap();
                writer.post(()->{
                    try{writeFile(new File(dir,ts+".jpg"),bytes);post(()->jpegWritten(token,ts,bytes.length));}
                    catch(Exception e){post(()->{if(token==captureToken&&burstActive)failCapture("Max: gravação do JPEG falhou: "+e.getMessage());});}
                });
            }
        }catch(Exception|OutOfMemoryError e){failCapture("Max: "+e.getMessage());}
    }
    private static void writeFile(File f,byte[] data)throws IOException{try(FileOutputStream out=new FileOutputStream(f)){out.write(data);}}
    private void rawWritten(int token,long ts,byte[] data){
        if(token!=captureToken||!burstActive||pool==null)return;
        pool.release(data);matcher.raw(ts);drainBurst();checkBurst(token);
    }
    private void jpegWritten(int token,long ts,int bytes){
        if(token!=captureToken||!burstActive)return;
        jpegQueuedBytes-=bytes;matcher.jpeg(ts);drainBurst();checkBurst(token);
    }
    private void checkBurst(int token){
        if(token!=captureToken||!burstActive||matcher==null)return;
        if(matcher.problem()!=null){failCapture("Metadados e imagens não correspondem: "+matcher.problem());return;}
        if(!matcher.complete())return;
        try{
            burstWrittenNs=SystemClock.elapsedRealtimeNanos();burstActive=false;
            stopWriter();pool.clear();pool=null;
            Job j=new Job();int n=burstGoal;
            j.name=burstName;j.scanReport=scanReport+";point="+focusPoint();j.precision=precision;j.tile=engine==0;j.fullRender=fullRender;j.orientation=captureOrientation;j.exif=exifOrientation();
            j.compare=compareDevelop;j.lab=labFrames;j.nr=noiseLevel;j.sharpen=sharpenLevel;j.vivid=vividColor;j.dngClean=dngCleanLevel;j.wallMs=System.currentTimeMillis();j.goal=n;j.w=rawReader.getWidth();j.h=rawReader.getHeight();j.ratio=ratio;j.chars=chars;j.caps=captureCaps;j.startNs=burstStartNs;
            j.ts=new long[n];j.raws=new File[n];j.jpegs=new File[n];j.results=burstResults.clone();
            for(int i=0;i<n;i++){j.ts[i]=matcher.timestamp(i);j.raws[i]=new File(burstDir,j.ts[i]+".raw");j.jpegs[i]=matcher.wantsJpeg(i)?new File(burstDir,j.ts[i]+".jpg"):null;}
            j.captureReport=captureReport(j);
            j.dir=burstDir;burstDir=null; // the job owns the files from here on
            gateHeld=false;j.queueAtHandoff=GATE.inUse();j.handoffNs=SystemClock.elapsedRealtimeNanos();
            final Context app=getApplicationContext();
            ProcessingService.start(app);
            processor().post(()->processJob(app,j));
            busy=false;locked=false;cleanBurst();resumeAf();shutterState(false);refreshBadge();
            message("Max "+n+" capturado em "+BurstTiming.ms(burstLastResultNs-burstStartNs)+" ms · processando em segundo plano. Pode fotografar.");
        }catch(Exception|OutOfMemoryError e){failCapture("Max: "+e.getMessage());}
    }
    private void stopWriter(){
        HandlerThread t=writerThread;writerThread=null;writer=null;
        if(t!=null){t.quitSafely();try{t.join(3000);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    }
    private static void discard(ImageReader r){
        if(r==null)return;
        try{Image im;while((im=r.acquireNextImage())!=null)im.close();}catch(RuntimeException ignored){}
    }
    /** M7: per-frame facts, burst timing and capture memory, computed at handoff. */
    private String captureReport(Job j){
        StringBuilder b=new StringBuilder();
        long first=Long.MAX_VALUE;for(long t:j.ts)first=Math.min(first,t);
        CaptureResult r0=j.results[0];
        Long fd=r0.get(CaptureResult.SENSOR_FRAME_DURATION),ex=r0.get(CaptureResult.SENSOR_EXPOSURE_TIME);
        long expected=Math.max(rawMinFrameNs,Math.max(fd==null?0:fd,ex==null?0:ex));
        b.append("capture_mode=").append(burstMode).append("\nexpected_frame_ns=").append(expected).append('\n');
        b.append(BurstTiming.of(j.ts,expected).report());
        b.append("frame_offsets_ms=").append(BurstTiming.offsets(j.ts)).append('\n');
        b.append("frames=");
        for(int i=0;i<j.results.length;i++){CaptureResult r=j.results[i];
            b.append(i).append(":t=").append(BurstTiming.ms(j.ts[i]-first)).append("ms,iso=").append(r.get(CaptureResult.SENSOR_SENSITIVITY))
             .append(",exp=").append(r.get(CaptureResult.SENSOR_EXPOSURE_TIME)).append(",focus=").append(r.get(CaptureResult.LENS_FOCUS_DISTANCE))
             .append(",lens=").append(r.get(CaptureResult.LENS_STATE)).append(",ois=").append(r.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE)).append(";");}
        b.append("\nt_capture_ms=").append(BurstTiming.ms(burstLastResultNs-burstStartNs)).append("\nt_written_ms=").append(BurstTiming.ms(burstWrittenNs-burstStartNs))
         .append("\npool_buffers=").append(poolCapacity).append("\npool_peak=").append(poolPeak).append("\ncapture_heap_peak_mb=").append(heapPeak>>20).append("\ncapture_native_heap_peak_mb=").append(nativePeak>>20).append('\n');
        return b.toString();
    }
    /** 0.1.10 (M5): EXIF for the developed JPEG. Metadata only; a failure never loses the photo. */
    private static String writeExif(File f,CaptureResult r,CameraCharacteristics c,Job j,String develop){
        try{
            android.media.ExifInterface e=new android.media.ExifInterface(f.getPath());
            String when=new SimpleDateFormat("yyyy:MM:dd HH:mm:ss",Locale.US).format(new Date(j.wallMs));
            e.setAttribute(android.media.ExifInterface.TAG_DATETIME_ORIGINAL,when);
            e.setAttribute(android.media.ExifInterface.TAG_DATETIME_DIGITIZED,when);
            e.setAttribute(android.media.ExifInterface.TAG_DATETIME,when);
            e.setAttribute(android.media.ExifInterface.TAG_MAKE,Build.MANUFACTURER);
            e.setAttribute(android.media.ExifInterface.TAG_MODEL,Build.MODEL);
            e.setAttribute(android.media.ExifInterface.TAG_SOFTWARE,"Reno Native RAW "+VERSION+" ("+develop+")");
            e.setAttribute(android.media.ExifInterface.TAG_ORIENTATION,"1");
            Integer iso=r.get(CaptureResult.SENSOR_SENSITIVITY);
            // TAG_ISO_SPEED_RATINGS is EXIF tag 0x8827 (PhotographicSensitivity in EXIF 2.3).
            if(iso!=null)e.setAttribute(android.media.ExifInterface.TAG_ISO_SPEED_RATINGS,String.valueOf(iso));
            Long ns=r.get(CaptureResult.SENSOR_EXPOSURE_TIME);
            if(ns!=null&&ns>0)e.setAttribute(android.media.ExifInterface.TAG_EXPOSURE_TIME,ns+"/1000000000");
            Float ap=r.get(CaptureResult.LENS_APERTURE);
            if(ap!=null)e.setAttribute(android.media.ExifInterface.TAG_F_NUMBER,Math.round(ap*100)+"/100");
            Float fl=r.get(CaptureResult.LENS_FOCAL_LENGTH);
            if(fl!=null){
                e.setAttribute(android.media.ExifInterface.TAG_FOCAL_LENGTH,Math.round(fl*100)+"/100");
                android.util.SizeF phys=c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                if(phys!=null&&phys.getWidth()>0){
                    double diag=Math.hypot(phys.getWidth(),phys.getHeight());
                    // The NATURAL JPEG is cropped by the zoom ratio, so its 35 mm equivalent grows with it.
                    e.setAttribute(android.media.ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,String.valueOf(Math.round(fl*43.27/diag*Math.max(1,j.ratio))));
                }
            }
            e.saveAttributes();
            return "ok";
        }catch(Exception ex){return "falhou "+ex.getMessage();}
    }
    private static double[] matrix(ColorSpaceTransform t){if(t==null)return null;double[] m=new double[9];for(int y=0;y<3;y++)for(int x=0;x<3;x++)m[y*3+x]=t.getElement(x,y).doubleValue();return m;}
    /**
     * Camera2 noise profile as S,O per color R,G,B for one frame. The pairs come in the sensor's CFA order
     * (BGGR on this tele: B, G, G, R), as DngCreator reads them; 0.1.12 assumed R first and swapped R and B.
     */
    static double[] noiseProfile(CaptureResult r,int[] cfa){
        android.util.Pair<Double,Double>[] np=r.get(CaptureResult.SENSOR_NOISE_PROFILE);
        if(np==null||np.length<4||cfa==null||cfa.length!=4)return null;
        int[] at=new int[3];java.util.Arrays.fill(at,-1);for(int p=3;p>=0;p--)at[cfa[p]]=p;
        for(int v:at)if(v<0)return null;
        double[] out={np[at[0]].first,np[at[0]].second,np[at[1]].first,np[at[1]].second,np[at[2]].first,np[at[2]].second};
        for(double v:out)if(!Double.isFinite(v)||v<0)return null;
        return out;
    }
    /** 0.1.12: DNG metadata from the reference frame, in the 16-bit scale of the fused RAW. */
    private static DngWriter.Info dngInfo(CameraCharacteristics c,CaptureResult r,int w,int h,Job j,int used,double meanSamples)throws IOException{
        DngWriter.Info in=new DngWriter.Info();in.width=w;in.height=h;in.orientation=j.exif;
        Integer cfa=c.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT);
        if(cfa==null||cfa<0||cfa>3)throw new IOException("CFA não Bayer.");
        in.cfa=new int[][]{{0,1,1,2},{1,0,2,1},{1,2,0,1},{2,1,1,0}}[cfa];
        float[] black=r.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL);
        if(black==null||black.length!=4){black=new float[4];android.hardware.camera2.params.BlackLevelPattern p=c.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN);if(p==null)throw new IOException("Black level ausente.");for(int y=0;y<2;y++)for(int x=0;x<2;x++)black[y*2+x]=p.getOffsetForIndex(x,y);}
        Integer white=r.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL);if(white==null)white=c.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL);
        if(white==null||white<=0)throw new IOException("White level ausente.");
        in.black=new float[4];for(int i=0;i<4;i++)in.black[i]=black[i]*BurstFusion.SCALE16;
        in.white=Math.min(65535,white*BurstFusion.SCALE16);
        in.colorMatrix1=matrix(c.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM1));in.colorMatrix2=matrix(c.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM2));
        in.calibration1=matrix(c.get(CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM1));in.calibration2=matrix(c.get(CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM2));
        in.forwardMatrix1=matrix(c.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX1));in.forwardMatrix2=matrix(c.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX2));
        if(in.colorMatrix1==null)throw new IOException("Matriz de cor ausente.");
        Integer il1=c.get(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT1);Byte il2=c.get(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT2);
        if(il1!=null)in.illuminant1=il1;if(il2!=null)in.illuminant2=il2;
        android.util.Rational[] neutral=r.get(CaptureResult.SENSOR_NEUTRAL_COLOR_POINT);
        if(neutral==null||neutral.length!=3)throw new IOException("Ponto neutro ausente.");
        in.asShotNeutral=new double[]{neutral[0].doubleValue(),neutral[1].doubleValue(),neutral[2].doubleValue()};
        double[] np=noiseProfile(r,in.cfa);
        if(np!=null){in.noiseProfile=new double[6];for(int i=0;i<6;i++)in.noiseProfile[i]=np[i]/Math.max(1,meanSamples);}
        LensShadingMap map=r.get(CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP);
        if(map!=null){int cols=map.getColumnCount(),rows=map.getRowCount();float[] g=new float[cols*rows*4];
            for(int y=0;y<rows;y++)for(int x=0;x<cols;x++)for(int ch=0;ch<4;ch++)g[(y*cols+x)*4+ch]=map.getGainFactor(ch,x,y);
            in.opcodeList2=DngWriter.gainMaps(g,cols,rows,in.cfa,w,h);}
        Long ns=r.get(CaptureResult.SENSOR_EXPOSURE_TIME);if(ns!=null)in.exposureSeconds=ns/1e9;
        Float ap=r.get(CaptureResult.LENS_APERTURE);if(ap!=null)in.fNumber=ap;
        Float fl=r.get(CaptureResult.LENS_FOCAL_LENGTH);if(fl!=null)in.focalLength=fl;
        Integer iso=r.get(CaptureResult.SENSOR_SENSITIVITY);if(iso!=null)in.iso=iso;
        in.make=Build.MANUFACTURER;in.model=Build.MODEL;in.uniqueModel=Build.MODEL+"-"+Build.MANUFACTURER+"-"+Build.BRAND;in.software=Build.FINGERPRINT;
        in.dateTime=new SimpleDateFormat("yyyy:MM:dd HH:mm:ss",Locale.US).format(new Date(j.wallMs));
        in.description="Reno Native RAW "+VERSION+": "+used+" frames fused, 16-bit";
        in.cropOriginX=8;in.cropOriginY=8;in.cropWidth=w-16;in.cropHeight=h-16;in.activeArea=new int[]{0,0,h,w};
        return in;
    }
    private static long heapNow(){Runtime rt=Runtime.getRuntime();return rt.totalMemory()-rt.freeMemory();}
    /** 0.1.8: runs on the background thread. Same fusion, development and files as 0.1.7 saveBurst. */
    private static void processJob(Context app,Job j){
        long start=SystemClock.elapsedRealtimeNanos();long heap=heapNow();long cpu0=Debug.threadCpuTimeNanos();
        PowerManager pm=app.getSystemService(PowerManager.class);int thermal0=pm==null?-1:pm.getCurrentThermalStatus();
        ContentResolver cr=app.getContentResolver();
        ArrayList<Uri> created=new ArrayList<>();
        CameraCharacteristics chars=j.chars;
        try{
            say("Processando "+j.name.substring(Math.max(0,j.name.length()-10))+": fundindo "+j.goal+" quadros…");
            ArrayList<BurstFusion.Frame> frames=new ArrayList<>();
            for(int i=0;i<j.goal;i++)frames.add(BurstFusion.load(i,j.raws[i],j.jpegs[i],j.w,j.h,j.results[i]));
            long loadNs=SystemClock.elapsedRealtimeNanos()-start;heap=Math.max(heap,heapNow());
            long fuse0=SystemClock.elapsedRealtimeNanos();
            BurstFusion.Result raw;
            if(j.tile){
                Integer cfaKey=chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT);
                int[] cfaArr=cfaKey==null||cfaKey<0||cfaKey>3?null:new int[][]{{0,1,1,2},{1,0,2,1},{1,2,0,1},{2,1,1,0}}[cfaKey];
                raw=BurstFusion.fuseTile(frames,chars,noiseProfile(frames.get(0).result,cfaArr),new TileMerge.Params());
            }else raw=j.precision?BurstFusion.fusePrecision(frames,chars):BurstFusion.fuseRaw(frames,chars);
            long fuseNs=SystemClock.elapsedRealtimeNanos()-fuse0;heap=Math.max(heap,heapNow());
            BurstFusion.Frame ref=raw.reference;
            // ORIGINAL.dng stays the fusion reference (pixel-comparable with MAX); ORIGINAL.jpg comes from the
            // reference when it has a JPEG (Classic), otherwise from frame 0 (Precision: JPEG only on frame 0).
            BurstFusion.Frame jpegFrame=ref.jpeg!=null?ref:frames.get(0);
            long save0=SystemClock.elapsedRealtimeNanos();
            Uri original=createFile(cr,j.name+"_ORIGINAL.dng","image/x-adobe-dng",true);created.add(original);
            try(OutputStream out=requireStream(cr,original);DngCreator dc=new DngCreator(chars,ref.result)){
                dc.setOrientation(j.exif);dc.writeByteBuffer(out,new Size(ref.width,ref.height),ByteBuffer.wrap(BurstFusion.readBytes(ref.raw)),0);
            }
            String labLog="nao";
            if(j.lab){
                // 0.1.13 lab: each frame as its own DNG with its own metadata, for offline merge development.
                long lab0=SystemClock.elapsedRealtimeNanos();int saved=0;
                for(BurstFusion.Frame fr:frames){
                    ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,j.name+"_f"+String.format(Locale.US,"%02d",fr.index)+".dng");
                    v.put(MediaStore.MediaColumns.MIME_TYPE,"image/x-adobe-dng");v.put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/RenoNativeRaw/lab");
                    Uri u=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);if(u==null)continue;
                    try(OutputStream out=requireStream(cr,u);DngCreator dc=new DngCreator(chars,fr.result)){
                        dc.setOrientation(j.exif);dc.setDescription("Reno lab frame "+fr.index+" of "+j.goal+(fr==ref?" (reference)":""));
                        dc.writeByteBuffer(out,new Size(fr.width,fr.height),ByteBuffer.wrap(BurstFusion.readBytes(fr.raw)),0);saved++;
                    }catch(Exception ex){try{cr.delete(u,null,null);}catch(Exception ignored){}}
                }
                labLog="quadros="+saved+";pasta=Download/RenoNativeRaw/lab;ms="+BurstTiming.ms(SystemClock.elapsedRealtimeNanos()-lab0);
            }
            Uri jpgRef=createFile(cr,j.name+"_ORIGINAL.jpg","image/jpeg",true);created.add(jpgRef);
            try(OutputStream out=requireStream(cr,jpgRef);InputStream in=new FileInputStream(jpegFrame.jpeg)){byte[] chunk=new byte[65536];int n;while((n=in.read(chunk))!=-1)out.write(chunk,0,n);}
            String dngLog="nao_gravado";
            if(raw.used>1){
                DngWriter.Info info=dngInfo(chars,ref.result,ref.width,ref.height,j,raw.used,raw.meanSamples);
                long clean0=SystemClock.elapsedRealtimeNanos();
                double[] single=noiseProfile(ref.result,info.cfa);
                String cleanLog=single==null?"dng_limpeza=sem_modelo_de_ruido":BayerDenoise.apply(raw.bytes,ref.width,ref.height,info.cfa,info.black[0],info.white,single,raw.meanSamples,j.dngClean);
                Uri d=createFile(cr,j.name+"_MAX.dng","image/x-adobe-dng",true);created.add(d);
                try(OutputStream out=new java.io.BufferedOutputStream(requireStream(cr,d),1<<20)){DngWriter.write(out,info,raw.bytes);}
                dngLog="proprio_16bit;preto="+Math.round(info.black[0])+";branco="+info.white+";"+cleanLog+";ms="+BurstTiming.ms(SystemClock.elapsedRealtimeNanos()-clean0);
            }
            long saveNs=SystemClock.elapsedRealtimeNanos()-save0;
            String renderStatus="não solicitado";long develop0=SystemClock.elapsedRealtimeNanos();StringBuilder developLog=new StringBuilder();
            if(j.precision&&raw.used>1){
                // 0.1.10: complete development by default; "Comparar" also writes A (0.1.9), B (+shading), C (+highlights).
                List<DevelopOptions> plan=j.fullRender?DevelopOptions.plan(j.compare,j.nr,j.sharpen,j.vivid):Collections.singletonList(new DevelopOptions("3MP_0.1.9","_NATURAL",false,false,false));
                for(DevelopOptions o:plan){
                    Uri natural=null;
                    android.graphics.Bitmap rendered=null;long t0=SystemClock.elapsedRealtimeNanos();
                    try{
                        say("Processando "+j.name.substring(Math.max(0,j.name.length()-10))+": revelando "+o.name+"…");
                        rendered=j.fullRender?RawDevelopFull.render(raw.bytes,ref,chars,j.orientation,j.ratio,o,BurstFusion.SCALE16):RawDevelop.render(raw.bytes,ref,chars,j.orientation,j.ratio,BurstFusion.SCALE16);
                        File tmp=new File(j.dir,"develop.jpg");
                        try(OutputStream out=new FileOutputStream(tmp)){if(!rendered.compress(android.graphics.Bitmap.CompressFormat.JPEG,98,out))throw new IOException("JPEG RAW falhou.");}
                        String exif=writeExif(tmp,ref.result,chars,j,o.name);
                        natural=createFile(cr,j.name+o.suffix+".jpg","image/jpeg",true);
                        try(OutputStream out=requireStream(cr,natural);InputStream in=new FileInputStream(tmp)){byte[] chunk=new byte[65536];int n;while((n=in.read(chunk))!=-1)out.write(chunk,0,n);}
                        if(!tmp.delete())tmp.deleteOnExit();
                        created.add(natural);
                        if(o.suffix.equals("_NATURAL"))renderStatus=(j.fullRender?"RAW integral":"RAW 2x2")+", "+rendered.getWidth()+"x"+rendered.getHeight();
                        developLog.append(o.name).append(':').append(o.log).append(";exif=").append(exif).append(";ms=").append(BurstTiming.ms(SystemClock.elapsedRealtimeNanos()-t0)).append(" | ");
                    }catch(Exception|OutOfMemoryError ex){
                        if(natural!=null)try{cr.delete(natural,null,null);}catch(Exception ignored){}
                        developLog.append(o.name).append(":falhou ").append(ex.getMessage()).append(" | ");
                        if(o.suffix.equals("_NATURAL"))renderStatus="indisponível: "+ex.getMessage();
                    }
                    finally{heap=Math.max(heap,heapNow());if(rendered!=null)rendered.recycle();}
                }
            }else if(!j.precision&&j.compare)developLog.append("comparar_ignorado=classico_nao_revela_NATURAL");
            long developNs=SystemClock.elapsedRealtimeNanos()-develop0;
            raw.bytes=null;
            BurstFusion.JpegResult jpeg=new BurstFusion.JpegResult();jpeg.used=1;
            if(!j.precision)jpeg=BurstFusion.fuseJpeg(frames,ref,raw.accepted);
            heap=Math.max(heap,heapNow());
            if(jpeg.used>1&&jpeg.bitmap!=null){
                Uri u=createFile(cr,j.name+"_MAX.jpg","image/jpeg",true);created.add(u);
                try(OutputStream out=requireStream(cr,u)){if(!jpeg.bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,98,out))throw new IOException("JPEG falhou.");}
            }
            if(jpeg.bitmap!=null)jpeg.bitmap.recycle();
            Uri meta=createFile(cr,j.name+".txt","text/plain",false);created.add(meta);
            String report="camera_id=4\nmode=MAX_RAW\nframes_requested="+j.goal+"\nframes_raw_accepted="+raw.used+"\nframes_jpeg_accepted="+jpeg.used+"\nreference="+ref.index+"\niso="+ref.result.get(CaptureResult.SENSOR_SENSITIVITY)+"\nexposure_ns="+ref.result.get(CaptureResult.SENSOR_EXPOSURE_TIME)+"\nfocus_distance="+ref.result.get(CaptureResult.LENS_FOCUS_DISTANCE)+"\norientation="+j.orientation+"\nraw="+ref.width+"x"+ref.height+"\nfocus_scan="+j.scanReport+"\nengine="+(j.tile?"detalhe_blocos":j.precision?"precision":"classic_012")+"\nraw_develop="+renderStatus+"\nraw_alignment="+raw.log+"\njpeg_alignment="+jpeg.log+"\n"
                +"app_version="+VERSION+"\noriginal_dng_frame="+ref.index+"\noriginal_jpeg_frame="+jpegFrame.index+"\njpeg_frames="+(j.precision?"0":"todos")+"\njpeg_real="+jpegDims(jpegFrame.jpeg)+"\n"
                +j.captureReport
                +"processing=segundo_plano\nqueue_at_handoff="+j.queueAtHandoff+"\nt_queue_wait_ms="+BurstTiming.ms(start-j.handoffNs)
                +"\nt_load_ms="+BurstTiming.ms(loadNs)+"\nt_fuse_ms="+BurstTiming.ms(fuseNs)+"\nt_save_dng_ms="+BurstTiming.ms(saveNs)+"\nt_develop_ms="+BurstTiming.ms(developNs)
                +"\nt_total_until_ficha_ms="+BurstTiming.ms(SystemClock.elapsedRealtimeNanos()-j.startNs)
                +"\nprocess_heap_peak_mb="+(heap>>20)+"\nprocess_priority=default\nprocess_cpu_ms="+BurstTiming.ms(Debug.threadCpuTimeNanos()-cpu0)
                +"\nthermal_status_start="+thermal0+"\nthermal_status_end="+(pm==null?-1:pm.getCurrentThermalStatus())+"\n"
                +"develop_version=0.1.12\ndevelop_compare="+j.compare+"\njpeg_nitidez="+j.sharpen+"\njpeg_limpeza="+j.nr+"\njpeg_cor="+(j.vivid?"oppo":"natural")+"\nmax_dng="+dngLog+"\nlab_quadros="+labLog+"\ndng_pasta=DCIM/RenoNativeRaw\nservico_primeiro_plano=sim\ndevelop="+developLog+"\n"
                +resultInfo(ref.result)+j.caps;
            try(OutputStream out=requireStream(cr,meta)){out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            for(Uri u:created){ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.IS_PENDING,0);cr.update(u,v,null,null);}
            say("Max salvo: RAW "+raw.used+"/"+j.goal+". "+(j.precision?renderStatus:"JPEG "+jpeg.used+"/"+j.goal)+". "+(raw.used==1?"Só original: movimento/exposição.":"Compare ORIGINAL e MAX."));
        }catch(Exception|OutOfMemoryError e){for(Uri u:created)try{cr.delete(u,null,null);}catch(Exception ignored){}say("Max falhou: "+e.getMessage());}
        finally{
            File[] list=j.dir.listFiles();if(list!=null)for(File f:list)f.delete();j.dir.delete();
            GATE.release();badge();
            if(GATE.inUse()==0)ProcessingService.stop(app);
        }
    }
    private void cleanBurst(){
        burstActive=false;stopWriter();pool=null;matcher=null;burstQueue=null;burstResults=null;jpegQueuedBytes=0;
        if(gateHeld){gateHeld=false;GATE.release();refreshBadge();}
        discard(rawReader);discard(jpegReader);
        if(burstDir!=null){File[] list=burstDir.listFiles();if(list!=null)for(File f:list)f.delete();burstDir.delete();burstDir=null;}
        burstFrames.clear();burstRequest=null;firstBurstResult=null;
    }
    private Uri createFile(String name,String mime,boolean photo)throws IOException{return createFile(getContentResolver(),name,mime,photo);}
    private static Uri createFile(ContentResolver cr,String name,String mime,boolean photo)throws IOException{
        ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,name);v.put(MediaStore.MediaColumns.MIME_TYPE,mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,photo?"DCIM/RenoNativeRaw":"Download/RenoNativeRaw");v.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri u=cr.insert(photo?MediaStore.Images.Media.EXTERNAL_CONTENT_URI:MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
        if(u==null)throw new IOException("MediaStore recusou "+name);return u;
    }
    private OutputStream requireStream(Uri u)throws IOException{return requireStream(getContentResolver(),u);}
    private static OutputStream requireStream(ContentResolver cr,Uri u)throws IOException{OutputStream o=cr.openOutputStream(u);if(o==null)throw new IOException("Arquivo sem saída.");return o;}
    private void failCapture(String msg){busy=false;locked=false;stillResult=null;clearImages();cleanBurst();resumeAf();shutterState(false);message(msg);}
    private void clearImages(){if(pendingRaw!=null){pendingRaw.close();pendingRaw=null;}if(pendingJpeg!=null){pendingJpeg.close();pendingJpeg=null;}}
    private void closeCamera(){
        generation++;afToken++;captureToken++;scanEpoch++;holdEpoch++;settling=false;scanning=false;heldFocus=Float.NaN;opening=false;waitingAf=false;busy=false;locked=false;stillResult=null;clearImages();cleanBurst();
        if(session!=null){session.close();session=null;}if(camera!=null){camera.close();camera=null;}
        if(rawReader!=null){rawReader.close();rawReader=null;}if(jpegReader!=null){jpegReader.close();jpegReader=null;}if(surface!=null){surface.release();surface=null;}preview=null;
    }
}
