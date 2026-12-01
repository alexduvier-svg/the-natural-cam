package br.com.duvier.renonativeraw;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * 0.1.11: foreground service while Max bursts are being processed. On 01/12 a fusion took 449 s of wall time
 * for 53 s of CPU because Android froze the app once the user left it (gallery). With this service and its
 * "Processando" notification the process stays active until the queue is empty. It does no work itself.
 */
public class ProcessingService extends Service {
    static final String CHANNEL="processamento";
    static void start(Context c){try{c.startForegroundService(new Intent(c,ProcessingService.class));}catch(RuntimeException ignored){}}
    static void stop(Context c){try{c.stopService(new Intent(c,ProcessingService.class));}catch(RuntimeException ignored){}}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        NotificationManager nm=getSystemService(NotificationManager.class);
        if(nm!=null&&nm.getNotificationChannel(CHANNEL)==null)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Processamento Max RAW",NotificationManager.IMPORTANCE_LOW));
        Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Reno RAW").setContentText("Processando Max RAW…").setOngoing(true).build();
        try{
            if(Build.VERSION.SDK_INT>=35)startForeground(1,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING);
            else startForeground(1,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        }catch(RuntimeException e){stopSelf();}
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int startId,int fgsType){stopSelf();}
    @Override public IBinder onBind(Intent intent){return null;}
}
