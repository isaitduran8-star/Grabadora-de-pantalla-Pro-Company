package com.company.grabadorapantalla.pro;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Surface;
import android.view.WindowManager;
import android.view.Gravity;
import android.view.View;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class RecordingService extends Service {
    public static final String ACTION_START="com.company.grabadorapantalla.pro.START", ACTION_STOP="com.company.grabadorapantalla.pro.STOP", ACTION_PAUSE="com.company.grabadorapantalla.pro.PAUSE", ACTION_RESUME="com.company.grabadorapantalla.pro.RESUME", ACTION_MIC_ON="com.company.grabadorapantalla.pro.MIC_ON", ACTION_MIC_OFF="com.company.grabadorapantalla.pro.MIC_OFF", ACTION_FLOAT_REFRESH="com.company.grabadorapantalla.pro.FLOAT_REFRESH", ACTION_FLOAT_HIDE="com.company.grabadorapantalla.pro.FLOAT_HIDE";
    public static final String EXTRA_RESULT_CODE="resultCode", EXTRA_RESULT_DATA="resultData", EXTRA_AUDIO_MODE="audioMode", EXTRA_RESOLUTION="resolution", EXTRA_FPS="fps", EXTRA_MIC_VOLUME="micVolume", EXTRA_INTERNAL_VOLUME="internalVolume", EXTRA_MAX_DURATION="maxDuration", EXTRA_ORIENTATION="orientation", EXTRA_AUDIO_BITRATE="audioBitrate", EXTRA_KEEP_SCREEN_ON="keepScreenOn", EXTRA_OUTPUT_TREE="outputTree";
    public static final int AUDIO_NONE=0, AUDIO_MIC=1, AUDIO_INTERNAL=2, AUDIO_BOTH=3;
    public static final String CHANNEL_ID="screen_recording";
    public static final String PREFS="recorder_settings", PREF_STATE="service_state", PREF_DETAIL="service_detail";
    public static final String STATE_IDLE="idle", STATE_STARTING="starting", STATE_RECORDING="recording", STATE_PAUSED="paused", STATE_ERROR="error", STATE_STOPPING="stopping";
    private static final int NOTIFICATION_ID=3107;
    private static final String TAG="GrabadorPantalla";
    private MediaProjection projection; private MediaProjection.Callback projectionCallback; private VirtualDisplay virtualDisplay;
    private CodecRecorder encoder; private File tempFile; private Uri outputUri; private boolean recording, stopping, micEnabled;
    private WindowManager overlayWindowManager; private View floatingPanel; private Button floatingMicButton, floatingPauseButton;
    private int activeAudioMode=AUDIO_NONE, recordWidth, recordHeight, recordDpi, targetLongEdge=1920, targetFps=30, micVolume=100, internalVolume=100, maxDurationMs, orientationMode, audioBitrate=128000;
    private String outputTreeUri;
    private android.os.PowerManager.WakeLock wakeLock;
    private final android.os.Handler timerHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable maxDurationRunnable=()->stopRecording();

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        String action=intent.getAction();
        if(ACTION_STOP.equals(action)){stopRecording();return START_NOT_STICKY;}
        if(ACTION_PAUSE.equals(action)){pauseRecording();return START_NOT_STICKY;}
        if(ACTION_RESUME.equals(action)){resumeRecording();return START_NOT_STICKY;}
        if(ACTION_MIC_ON.equals(action)){changeMic(true);return START_NOT_STICKY;}
        if(ACTION_MIC_OFF.equals(action)){changeMic(false);return START_NOT_STICKY;}
        if(ACTION_FLOAT_REFRESH.equals(action)){refreshFloatingControls();return START_NOT_STICKY;}
        if(ACTION_FLOAT_HIDE.equals(action)){getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("floating_enabled",false).apply();refreshFloatingControls();return START_NOT_STICKY;}
        if(ACTION_START.equals(action)){
            getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString(PREF_STATE,STATE_STARTING).putString(PREF_DETAIL,"").apply();
            try{activeAudioMode=intent.getIntExtra(EXTRA_AUDIO_MODE,AUDIO_NONE);micEnabled=activeAudioMode==AUDIO_MIC||activeAudioMode==AUDIO_BOTH;targetLongEdge=intent.getIntExtra(EXTRA_RESOLUTION,1080);targetFps=intent.getIntExtra(EXTRA_FPS,30);micVolume=intent.getIntExtra(EXTRA_MIC_VOLUME,100);internalVolume=intent.getIntExtra(EXTRA_INTERNAL_VOLUME,100);maxDurationMs=intent.getIntExtra(EXTRA_MAX_DURATION,0);orientationMode=intent.getIntExtra(EXTRA_ORIENTATION,0);audioBitrate=intent.getIntExtra(EXTRA_AUDIO_BITRATE,128000);outputTreeUri=intent.getStringExtra(EXTRA_OUTPUT_TREE);startForegroundCompat(activeAudioMode);beginRecording(intent);}
            catch(Throwable e){fail("No se pudo iniciar:\n"+describeFailure(e));}
        }
        return START_NOT_STICKY;
    }
    private void startForegroundCompat(int mode){Notification n=buildNotification();if(Build.VERSION.SDK_INT>=29){int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;if(micEnabled)type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;startForeground(NOTIFICATION_ID,n,type);}else startForeground(NOTIFICATION_ID,n);}
    private String audioModeLabel(int mode){switch(mode){case AUDIO_MIC:return "micrófono";case AUDIO_INTERNAL:return micEnabled?"micrófono (cambio desde audio interno)":"audio interno";case AUDIO_BOTH:return "micrófono y audio interno";default:return "sin audio";}}
    private PendingIntent actionIntent(String action,int code){Intent i=new Intent(this,RecordingService.class);i.setAction(action);return PendingIntent.getService(this,code,i,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));}
    private PendingIntent micActionIntent(boolean enable){int code=enable?83:84;int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0);if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED){Intent i=new Intent(this,RecordingService.class);i.setAction(enable?ACTION_MIC_ON:ACTION_MIC_OFF);return PendingIntent.getService(this,code,i,flags);}Intent i=new Intent(this,MainActivity.class);i.setAction(enable?ACTION_MIC_ON:ACTION_MIC_OFF);i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);return PendingIntent.getActivity(this,code,i,flags);}
    private void changeMic(boolean enabled){if(!recording||encoder==null||activeAudioMode==AUDIO_NONE)return;try{if(enabled){micEnabled=true;startForegroundCompat(activeAudioMode);encoder.setMicEnabled(true);}else{encoder.setMicEnabled(false);micEnabled=false;startForegroundCompat(activeAudioMode);}micEnabled=encoder.isMicEnabled();getSharedPreferences(PREFS,MODE_PRIVATE).edit().putBoolean("mic_enabled",micEnabled).apply();((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION_ID,buildNotification());refreshFloatingControls();String msg=activeAudioMode==AUDIO_INTERNAL?(micEnabled?"Micrófono activado. Audio interno pausado para evitar duplicar el sonido.":"Micrófono apagado. Audio interno reanudado."):(micEnabled?"Micrófono activado.":"Micrófono apagado.");setStatus(STATE_PAUSED.equals(getSharedPreferences(PREFS,MODE_PRIVATE).getString(PREF_STATE,STATE_IDLE))?STATE_PAUSED:STATE_RECORDING,msg);Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}catch(Exception e){micEnabled=encoder.isMicEnabled();startForegroundCompat(activeAudioMode);((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION_ID,buildNotification());refreshFloatingControls();Toast.makeText(this,"No se pudo cambiar el micrófono: "+e.getMessage(),Toast.LENGTH_LONG).show();}}
    private Notification buildNotification(){
        Intent open=new Intent(this,MainActivity.class);PendingIntent openPi=PendingIntent.getActivity(this,89,open,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
        boolean paused=STATE_PAUSED.equals(getSharedPreferences(PREFS,MODE_PRIVATE).getString(PREF_STATE,STATE_IDLE));
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL_ID):new Notification.Builder(this);
        long start=getSharedPreferences(PREFS,MODE_PRIVATE).getLong("recording_start_ms",0);
        b.setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle((paused?"Grabación pausada":"Grabación activa")+" — "+audioModeLabel(activeAudioMode)).setContentText("Fuente: "+audioModeLabel(activeAudioMode)+". Micrófono "+(micEnabled?"encendido":"apagado")).setContentIntent(openPi).setOngoing(true);
        if(!paused&&start>0)b.setWhen(System.currentTimeMillis()-(System.currentTimeMillis()-start)).setUsesChronometer(true);
        if(activeAudioMode!=AUDIO_NONE)b.addAction(micEnabled?android.R.drawable.ic_lock_silent_mode:android.R.drawable.ic_btn_speak_now,micEnabled?"Apagar micrófono":"Activar micrófono",micActionIntent(!micEnabled));
        return b.addAction(paused?android.R.drawable.ic_media_play:android.R.drawable.ic_media_pause,paused?"Reanudar":"Pausar",actionIntent(paused?ACTION_RESUME:ACTION_PAUSE,87))
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,"Detener",actionIntent(ACTION_STOP,88)).build();
    }
    private void beginRecording(Intent intent)throws Exception{
        int result=intent.getIntExtra(EXTRA_RESULT_CODE,0);Intent data=getResultData(intent);if(result==0||data==null)throw new IllegalStateException("No llegó la autorización de captura de Android.");
        MediaProjectionManager manager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);projection=manager.getMediaProjection(result,data);if(projection==null)throw new IllegalStateException("Android no entregó la proyección de pantalla.");
        projectionCallback=new MediaProjection.Callback(){@Override public void onStop(){stopRecording();}};projection.registerCallback(projectionCallback,null);
        DisplayMetrics dm=new DisplayMetrics();if(Build.VERSION.SDK_INT>=30){WindowManager wm=getSystemService(WindowManager.class);android.graphics.Rect bounds=wm.getCurrentWindowMetrics().getBounds();recordWidth=bounds.width();recordHeight=bounds.height();recordDpi=getResources().getDisplayMetrics().densityDpi;}else{WindowManager wm=(WindowManager)getSystemService(WINDOW_SERVICE);wm.getDefaultDisplay().getRealMetrics(dm);recordWidth=dm.widthPixels;recordHeight=dm.heightPixels;recordDpi=dm.densityDpi;}
        recordWidth&=~1;recordHeight&=~1;if(recordWidth<2||recordHeight<2)throw new IllegalStateException("No se pudo obtener el tamaño de pantalla.");
        targetLongEdge=Math.max(480,Math.min(2560,targetLongEdge));targetFps=(targetFps==24||targetFps==60)?targetFps:30;micVolume=Math.max(0,Math.min(200,micVolume));internalVolume=Math.max(0,Math.min(200,internalVolume));
        if(orientationMode==1&&recordWidth>recordHeight){int temp=recordWidth;recordWidth=recordHeight;recordHeight=temp;}else if(orientationMode==2&&recordHeight>recordWidth){int temp=recordWidth;recordWidth=recordHeight;recordHeight=temp;}
        int longEdge=Math.max(recordWidth,recordHeight);if(longEdge>targetLongEdge){double s=(double)targetLongEdge/longEdge;recordWidth=((int)(recordWidth*s))&~1;recordHeight=((int)(recordHeight*s))&~1;}
        tempFile=new File(getExternalFilesDir(null),"capture_"+System.currentTimeMillis()+".mp4");
        encoder=new CodecRecorder(this,projection,recordWidth,recordHeight,recordDpi,activeAudioMode,tempFile,targetFps,micVolume,internalVolume,audioBitrate,e->fail("Error durante la grabación:\n"+describeFailure(e)));
        Surface surface=encoder.prepare();virtualDisplay=projection.createVirtualDisplay("GrabadorDePantalla",recordWidth,recordHeight,recordDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,surface,null,null);
        if(virtualDisplay==null)throw new IllegalStateException("Android no creó la pantalla virtual para la grabación.");
        encoder.start();recording=true;getSharedPreferences(PREFS,MODE_PRIVATE).edit().putLong("recording_start_ms",System.currentTimeMillis()).putBoolean("mic_enabled",micEnabled).apply();
        if(intent.getBooleanExtra(EXTRA_KEEP_SCREEN_ON,false)){android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);wakeLock=pm.newWakeLock(android.os.PowerManager.SCREEN_DIM_WAKE_LOCK|android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,"Grabador:KeepScreenOn");wakeLock.acquire();}
        if(maxDurationMs>0)timerHandler.postDelayed(maxDurationRunnable,maxDurationMs);
        refreshFloatingControls();
        setStatus(STATE_RECORDING,"");((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION_ID,buildNotification());Toast.makeText(this,"Grabación iniciada. Audio: "+audioModeLabel(activeAudioMode),Toast.LENGTH_SHORT).show();
    }
    private Intent getResultData(Intent i){if(Build.VERSION.SDK_INT>=33)return i.getParcelableExtra(EXTRA_RESULT_DATA,Intent.class);//noinspection deprecation
        return i.getParcelableExtra(EXTRA_RESULT_DATA);}
    private void setStatus(String state,String detail){getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString(PREF_STATE,state).putString(PREF_DETAIL,detail==null?"":detail).apply();}
    private void pauseRecording(){if(!recording||encoder==null||virtualDisplay==null)return;try{virtualDisplay.setSurface(null);encoder.pause();if(wakeLock!=null&&wakeLock.isHeld()){wakeLock.release();wakeLock=null;}setStatus(STATE_PAUSED,"Grabación pausada.");((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION_ID,buildNotification());refreshFloatingControls();Toast.makeText(this,"Grabación pausada.",Toast.LENGTH_SHORT).show();}catch(Exception e){fail("No se pudo pausar:\n"+describeFailure(e));}}
    private void resumeRecording(){if(!recording||encoder==null||virtualDisplay==null)return;try{virtualDisplay.setSurface(encoder.getSurface());encoder.resume();if(getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("keep_screen_on",false)){android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);wakeLock=pm.newWakeLock(android.os.PowerManager.SCREEN_DIM_WAKE_LOCK,"Grabador:KeepScreenOn");wakeLock.acquire();}setStatus(STATE_RECORDING,"");((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION_ID,buildNotification());refreshFloatingControls();Toast.makeText(this,"Grabación reanudada.",Toast.LENGTH_SHORT).show();}catch(Exception e){fail("No se pudo reanudar:\n"+describeFailure(e));}}
    private void stopRecording(){
        if(stopping)return;stopping=true;boolean wasRecording=recording||STATE_PAUSED.equals(getSharedPreferences(PREFS,MODE_PRIVATE).getString(PREF_STATE,STATE_IDLE));recording=false;refreshFloatingControls();setStatus(STATE_STOPPING,"Deteniendo y guardando grabación…");
        timerHandler.removeCallbacks(maxDurationRunnable);
        if(wakeLock!=null&&wakeLock.isHeld()){try{wakeLock.release();}catch(Exception ignored){}wakeLock=null;}
        timerHandler.removeCallbacks(maxDurationRunnable);if(wakeLock!=null&&wakeLock.isHeld()){try{wakeLock.release();}catch(Exception ignored){}wakeLock=null;}
        if(virtualDisplay!=null){try{virtualDisplay.release();}catch(Exception ignored){}virtualDisplay=null;}
        if(encoder!=null){try{encoder.stop();}catch(Exception e){Log.e(TAG,"Error al cerrar codificador",e);}encoder=null;}
        if(projection!=null){MediaProjection p=projection;if(projectionCallback!=null){try{p.unregisterCallback(projectionCallback);}catch(Exception ignored){}projectionCallback=null;}projection=null;try{p.stop();}catch(Exception ignored){}}
        boolean saved=false;if(wasRecording&&tempFile!=null&&tempFile.exists()&&tempFile.length()>0){try{publishFile(tempFile);saved=true;}catch(Exception e){Log.e(TAG,"No se pudo publicar el video",e);if(outputUri!=null)getContentResolver().delete(outputUri,null,null);}}
        if(tempFile!=null){tempFile.delete();tempFile=null;}((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIFICATION_ID);stopForeground(true);stopSelf();
        String result=wasRecording?(saved?"Grabación guardada en Movies/Grabaciones.":"La grabación no produjo un archivo de video."):"Grabación detenida.";setStatus(STATE_IDLE,result);if(wasRecording)Toast.makeText(this,result,Toast.LENGTH_LONG).show();stopping=false;
    }
    private void publishFile(File file)throws IOException{String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date());String name="Grabacion_pantalla_"+stamp+".mp4";if(outputTreeUri!=null){try{android.net.Uri tree=android.net.Uri.parse(outputTreeUri);outputUri=android.provider.DocumentsContract.createDocument(getContentResolver(),tree,"video/mp4",name);}catch(Exception e){throw new IOException("No se pudo crear el video en la carpeta elegida.",e);}}else{ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.DISPLAY_NAME,name);v.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");v.put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/Grabaciones");v.put(MediaStore.Video.Media.IS_PENDING,1);outputUri=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);}if(outputUri==null)throw new IOException("No se pudo crear el archivo final.");try(FileInputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(outputUri,"w")){if(out==null)throw new IOException("No se pudo abrir el archivo final.");byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);}if(outputTreeUri==null){ContentValues done=new ContentValues();done.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(outputUri,done,null,null);}outputUri=null;}
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void refreshFloatingControls(){boolean enabled=getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("floating_enabled",false);boolean allowed=Build.VERSION.SDK_INT<23||android.provider.Settings.canDrawOverlays(this);if(!recording||!enabled||!allowed){removeFloatingControls();return;}if(overlayWindowManager==null)overlayWindowManager=(WindowManager)getSystemService(WINDOW_SERVICE);if(floatingPanel==null){buildFloatingControls();try{WindowManager.LayoutParams lp=new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;lp.y=dp(72);overlayWindowManager.addView(floatingPanel,lp);}catch(Exception e){Log.e(TAG,"No se pudo mostrar la ventana flotante",e);floatingPanel=null;return;}}updateFloatingControls();}
    private void buildFloatingControls(){LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(8),dp(6),dp(8),dp(6));panel.setBackground(makeOverlayBackground());panel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);TextView title=new TextView(this);title.setText("Controles flotantes de la grabación");title.setContentDescription("Controles flotantes de la grabación");title.setTextColor(Color.WHITE);title.setTextSize(15);title.setAccessibilityHeading(true);title.setGravity(Gravity.CENTER);panel.addView(title,new LinearLayout.LayoutParams(-1,-2));LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER);floatingMicButton=overlayButton(row,"Micrófono",()->startService(new Intent(this,RecordingService.class).setAction(micEnabled?ACTION_MIC_OFF:ACTION_MIC_ON)));floatingPauseButton=overlayButton(row,"Pausar",()->startService(new Intent(this,RecordingService.class).setAction(STATE_PAUSED.equals(getSharedPreferences(PREFS,MODE_PRIVATE).getString(PREF_STATE,STATE_IDLE))?ACTION_RESUME:ACTION_PAUSE)));overlayButton(row,"Detener",()->startService(new Intent(this,RecordingService.class).setAction(ACTION_STOP)));overlayButton(row,"Ocultar",()->startService(new Intent(this,RecordingService.class).setAction(ACTION_FLOAT_HIDE)));panel.addView(row,new LinearLayout.LayoutParams(-1,-2));floatingPanel=panel;}
    private GradientDrawable makeOverlayBackground(){GradientDrawable d=new GradientDrawable();d.setColor(Color.rgb(28,32,40));d.setCornerRadius(dp(14));d.setStroke(dp(1),Color.rgb(170,190,220));return d;}
    private Button overlayButton(LinearLayout parent,String label,Runnable action){Button button=new Button(this);button.setText(label);button.setAllCaps(false);button.setTextSize(14);button.setMinHeight(dp(48));button.setContentDescription(label);button.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);button.setFocusable(true);button.setOnClickListener(v->action.run());parent.addView(button,new LinearLayout.LayoutParams(0,-2,1));return button;}
    private void updateFloatingControls(){if(floatingPanel==null)return;boolean audioAvailable=activeAudioMode!=AUDIO_NONE;if(floatingMicButton!=null){floatingMicButton.setVisibility(audioAvailable?View.VISIBLE:View.GONE);floatingMicButton.setText(micEnabled?"Apagar micrófono":"Activar micrófono");floatingMicButton.setContentDescription(micEnabled?"Apagar el micrófono durante la grabación":"Activar el micrófono durante la grabación");}boolean paused=STATE_PAUSED.equals(getSharedPreferences(PREFS,MODE_PRIVATE).getString(PREF_STATE,STATE_IDLE));if(floatingPauseButton!=null){floatingPauseButton.setText(paused?"Reanudar":"Pausar");floatingPauseButton.setContentDescription(paused?"Reanudar la grabación":"Pausar la grabación");}}
    private void removeFloatingControls(){if(floatingPanel!=null&&overlayWindowManager!=null){try{overlayWindowManager.removeView(floatingPanel);}catch(Exception ignored){}floatingPanel=null;floatingMicButton=null;floatingPauseButton=null;}}
    private String describeFailure(Throwable e){StringBuilder b=new StringBuilder();Throwable t=e;int causes=0;while(t!=null&&causes<3){if(causes>0)b.append("\nCausa: ");b.append(t.getClass().getSimpleName());if(t.getMessage()!=null)b.append(": ").append(t.getMessage());for(StackTraceElement f:t.getStackTrace())if(f.getClassName().startsWith("com.company.grabadorapantalla.pro")){b.append("\n• ").append(f.getClassName()).append('.').append(f.getMethodName()).append(':').append(f.getLineNumber());break;}t=t.getCause();causes++;}return b.toString();}
    private void fail(String message){if(stopping)return;stopping=true;recording=false;removeFloatingControls();timerHandler.removeCallbacks(maxDurationRunnable);if(wakeLock!=null&&wakeLock.isHeld()){try{wakeLock.release();}catch(Exception ignored){}wakeLock=null;}Log.e(TAG,message);setStatus(STATE_ERROR,message);if(virtualDisplay!=null){try{virtualDisplay.release();}catch(Exception ignored){}virtualDisplay=null;}if(encoder!=null){try{encoder.stop();}catch(Exception ignored){}encoder=null;}if(projection!=null){MediaProjection p=projection;if(projectionCallback!=null){try{p.unregisterCallback(projectionCallback);}catch(Exception ignored){}projectionCallback=null;}projection=null;try{p.stop();}catch(Exception ignored){}}if(tempFile!=null){tempFile.delete();tempFile=null;}if(outputUri!=null){getContentResolver().delete(outputUri,null,null);outputUri=null;}stopForeground(false);Intent open=new Intent(this,MainActivity.class);PendingIntent pi=PendingIntent.getActivity(this,91,open,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));Notification.Builder nb=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL_ID):new Notification.Builder(this);Notification n=nb.setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle("No se pudo iniciar la grabación").setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setContentIntent(pi).setAutoCancel(true).build();((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION_ID,n);Toast.makeText(this,message,Toast.LENGTH_LONG).show();stopSelf();stopping=false;}
    @Override public void onDestroy(){removeFloatingControls();if(recording||projection!=null)stopRecording();super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
