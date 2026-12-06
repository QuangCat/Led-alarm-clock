package com.quangcat.ledalarmclock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;

public class AlarmSoundService extends Service {
  public static final String CHANNEL_ID = "led_alarm_clock_channel";
  public static final int NOTIFICATION_ID = 9001;
  public static final String EXTRA_ALARM_ID = "alarm_id";

  private MediaPlayer mediaPlayer;
  private Ringtone fallbackRingtone;
  private PowerManager.WakeLock wakeLock;

  public static void startAlarm(Context context, String alarmId) {
    Context appCtx = context.getApplicationContext();
    Intent intent = new Intent(appCtx, AlarmSoundService.class);
    intent.putExtra(EXTRA_ALARM_ID, alarmId);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      appCtx.startForegroundService(intent);
    } else {
      appCtx.startService(intent);
    }
  }

  public static void stopAlarm(Context context) {
    Context appCtx = context.getApplicationContext();
    Intent intent = new Intent(appCtx, AlarmSoundService.class);
    appCtx.stopService(intent);
  }

  @Override
  public void onCreate() {
    super.onCreate();
    createChannel();
    acquireWakeLock();
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    String alarmId = intent != null ? intent.getStringExtra(EXTRA_ALARM_ID) : "";
    Notification notification = buildNotification(alarmId);

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      );
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION_ID, notification);
    } else {
      startForeground(NOTIFICATION_ID, notification);
    }

    startSoundPlayback();
    return START_NOT_STICKY;
  }

  private void startSoundPlayback() {
    stopSoundPlayback();

    Uri alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
    if (alertUri == null) {
      alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
    }

    if (alertUri != null) {
      try {
        MediaPlayer mp = new MediaPlayer();
        mp.setDataSource(getApplicationContext(), alertUri);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
          mp.setAudioAttributes(
              new AudioAttributes.Builder()
                  .setUsage(AudioAttributes.USAGE_ALARM)
                  .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                  .build()
          );
        }
        mp.setLooping(true);
        mp.prepare();
        mp.start();
        mediaPlayer = mp;
        return;
      } catch (Exception ignored) {
        releaseMediaPlayer();
      }
    }

    try {
      if (alertUri == null) {
        alertUri = RingtoneManager.getActualDefaultRingtoneUri(
            getApplicationContext(),
            RingtoneManager.TYPE_ALARM
        );
      }
      if (alertUri != null) {
        Ringtone rt = RingtoneManager.getRingtone(getApplicationContext(), alertUri);
        if (rt != null) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            rt.setAudioAttributes(
                new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            );
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            rt.setLooping(true);
          }
          rt.play();
          fallbackRingtone = rt;
        }
      }
    } catch (Exception ignored) {}
  }

  private void stopSoundPlayback() {
    releaseMediaPlayer();
    if (fallbackRingtone != null) {
      try {
        if (fallbackRingtone.isPlaying()) {
          fallbackRingtone.stop();
        }
      } catch (Exception ignored) {}
      fallbackRingtone = null;
    }
  }

  private void releaseMediaPlayer() {
    if (mediaPlayer != null) {
      try {
        if (mediaPlayer.isPlaying()) {
          mediaPlayer.stop();
        }
      } catch (Exception ignored) {}
      try {
        mediaPlayer.reset();
        mediaPlayer.release();
      } catch (Exception ignored) {}
      mediaPlayer = null;
    }
  }

  private Notification buildNotification(String alarmId) {
    Intent openApp = new Intent(this, MainActivity.class);
    openApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    if (alarmId != null && !alarmId.isEmpty()) {
      openApp.putExtra("alarm_id", alarmId);
    }

    PendingIntent contentPi = PendingIntent.getActivity(
        this,
        NOTIFICATION_ID,
        openApp,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
    );

    return new NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle("LED Alarm Clock")
        .setContentText("Báo thức đang reo — chạm để mở và tắt")
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setOngoing(true)
        .setContentIntent(contentPi)
        .build();
  }

  private void acquireWakeLock() {
    try {
      PowerManager pm = (PowerManager) getApplicationContext().getSystemService(Context.POWER_SERVICE);
      if (pm != null && wakeLock == null) {
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "com.quangcat.ledalarmclock:AlarmSoundServiceWakeLock"
        );
        wakeLock.setReferenceCounted(false);
      }
      if (wakeLock != null && !wakeLock.isHeld()) {
        wakeLock.acquire(10 * 60 * 1000L);
      }
    } catch (Exception ignored) {}
  }

  private void releaseWakeLock() {
    try {
      if (wakeLock != null && wakeLock.isHeld()) {
        wakeLock.release();
      }
    } catch (Exception ignored) {}
  }

  private void createChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      NotificationChannel channel = new NotificationChannel(
          CHANNEL_ID,
          "Báo thức",
          NotificationManager.IMPORTANCE_HIGH
      );
      channel.setDescription("Thông báo và âm thanh báo thức");
      NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) {
        nm.createNotificationChannel(channel);
      }
    }
  }

  @Override
  public void onDestroy() {
    stopSoundPlayback();
    releaseWakeLock();
    stopForeground(true);
    super.onDestroy();
  }

  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }
}
