package com.company.grabadorapantalla.pro;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * Transparent bridge launched by the Jieshuo Lua plugin. It has no app UI:
 * Android owns the screen-capture consent dialog, and this Activity forwards
 * the one-time result to RecordingService.
 */
public class CaptureConsentActivity extends Activity {
    public static final String ACTION_PLUGIN_RECORD = "com.company.grabadorapantalla.pro.PLUGIN_RECORD";
    private static final int REQ_CAPTURE = 7201;
    private static final int REQ_MICROPHONE = 7202;
    private static final String PREFS = "recorder_settings";
    private static final String CHANNEL_ID = "screen_recording";
    private int audioMode;
    private boolean requestInProgress;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getIntent() == null || !ACTION_PLUGIN_RECORD.equals(getIntent().getAction())) {
            finish();
            return;
        }
        createNotificationChannel();
        String current = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(RecordingService.PREF_STATE, RecordingService.STATE_IDLE);
        if (RecordingService.STATE_STARTING.equals(current)
                || RecordingService.STATE_RECORDING.equals(current)
                || RecordingService.STATE_PAUSED.equals(current)
                || RecordingService.STATE_STOPPING.equals(current)) {
            finish();
            return;
        }
        audioMode = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt("audio_mode", RecordingService.AUDIO_NONE);
        requestMicrophoneIfNeeded();
    }

    private void requestMicrophoneIfNeeded() {
        if (audioMode != RecordingService.AUDIO_MIC && audioMode != RecordingService.AUDIO_BOTH) {
            requestCapturePermission();
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            requestCapturePermission();
        } else {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MICROPHONE);
        }
    }

    private void requestCapturePermission() {
        if (requestInProgress || isFinishing()) return;
        requestInProgress = true;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(RecordingService.PREF_STATE, RecordingService.STATE_STARTING)
                .putString(RecordingService.PREF_DETAIL, "Esperando autorización de Android…")
                .apply();
        MediaProjectionManager manager =
                (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (manager == null) {
            setIdle("No se pudo abrir la solicitud de captura de Android.");
            finish();
            return;
        }
        try {
            startActivityForResult(manager.createScreenCaptureIntent(), REQ_CAPTURE);
        } catch (Exception e) {
            setIdle("No se pudo mostrar el permiso de captura: " + e.getClass().getSimpleName());
            finish();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_MICROPHONE) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                requestCapturePermission();
            } else {
                setIdle("No se concedió el permiso del micrófono; no se inició la grabación.");
                finish();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_CAPTURE) return;
        if (resultCode != RESULT_OK || data == null) {
            setIdle("Permiso de captura cancelado.");
            finish();
            return;
        }
        launchRecordingService(resultCode, data);
    }

    private void launchRecordingService(int resultCode, Intent data) {
        android.content.SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        int resolutionIndex = p.getInt("resolution_index", 2);
        int resolution = resolutionIndex == 0 ? 854 : resolutionIndex == 1 ? 1280
                : resolutionIndex == 3 ? 2560 : 1920;
        int fpsIndex = p.getInt("fps_index", 1);
        int fps = fpsIndex == 0 ? 24 : fpsIndex == 2 ? 60 : 30;
        int durationIndex = p.getInt("duration_index", 0);
        int duration = durationIndex == 1 ? 10 * 60_000 : durationIndex == 2 ? 30 * 60_000
                : durationIndex == 3 ? 60 * 60_000 : durationIndex == 4 ? 120 * 60_000 : 0;
        int qualityIndex = p.getInt("audio_quality_index", 0);
        int bitrate = qualityIndex == 1 ? 192000 : qualityIndex == 2 ? 256000 : 128000;
        int countdownIndex = p.getInt("countdown_index", 0);
        int delaySeconds = countdownIndex == 1 ? 3 : countdownIndex == 2 ? 5
                : countdownIndex == 3 ? 10 : 0;

        Intent serviceIntent = new Intent(this, RecordingService.class);
        serviceIntent.setAction(RecordingService.ACTION_START);
        serviceIntent.putExtra(RecordingService.EXTRA_RESULT_CODE, resultCode);
        serviceIntent.putExtra(RecordingService.EXTRA_RESULT_DATA, data);
        serviceIntent.putExtra(RecordingService.EXTRA_AUDIO_MODE, audioMode);
        serviceIntent.putExtra(RecordingService.EXTRA_RESOLUTION, resolution);
        serviceIntent.putExtra(RecordingService.EXTRA_FPS, fps);
        serviceIntent.putExtra(RecordingService.EXTRA_MIC_VOLUME, p.getInt("mic_volume", 100));
        serviceIntent.putExtra(RecordingService.EXTRA_INTERNAL_VOLUME, p.getInt("internal_volume", 100));
        serviceIntent.putExtra(RecordingService.EXTRA_MAX_DURATION, duration);
        serviceIntent.putExtra(RecordingService.EXTRA_ORIENTATION, p.getInt("orientation_index", 0));
        serviceIntent.putExtra(RecordingService.EXTRA_AUDIO_BITRATE, bitrate);
        serviceIntent.putExtra(RecordingService.EXTRA_KEEP_SCREEN_ON, p.getBoolean("keep_screen_on", false));
        serviceIntent.putExtra(RecordingService.EXTRA_OUTPUT_TREE, p.getString("output_tree_uri", null));

        Runnable start = () -> {
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent);
                else startService(serviceIntent);
            } catch (Exception e) {
                setIdle("No se pudo iniciar la grabación: " + e.getClass().getSimpleName());
            } finally {
                finish();
            }
        };
        if (delaySeconds > 0) new Handler(Looper.getMainLooper()).postDelayed(start, delaySeconds * 1000L);
        else start.run();
    }

    private void setIdle(String detail) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(RecordingService.PREF_STATE, RecordingService.STATE_IDLE)
                .putString(RecordingService.PREF_DETAIL, detail)
                .apply();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "Grabación de pantalla", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }
}
