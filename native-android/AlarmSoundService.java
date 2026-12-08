package com.quangcat.ledalarmclock;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;
import org.json.JSONArray;
import org.json.JSONObject;

public class AlarmSoundService extends Service {
  public static final String CHANNEL_ID = "led_alarm_clock_channel";
  public static final int NOTIFICATION_ID = 9001;
  public static final String EXTRA_ALARM_ID = "alarm_id";

  private MediaPlayer mediaPlayer;
  private Ringtone fallbackRingtone;
  private PowerManager.WakeLock wakeLock;
  private String currentAlarmId;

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
    String alarmId = intent != null ? intent.getStringExtra(EXTRA_ALARM_ID) : null;
    if (alarmId == null || alarmId.isEmpty()) {
      alarmId = getApplicationContext()
          .getSharedPreferences(AlarmSchedulerPlugin.PREFS_NAME, Context.MODE_PRIVATE)
          .getString(AlarmSchedulerPlugin.KEY_RINGING_ID, "");
    }
    currentAlarmId = alarmId;

    Notification notification = buildNotification(alarmId);

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      );
    } else {
      startForeground(NOTIFICATION_ID, notification);
    }

    String soundName = resolveAlarmSound(getApplicationContext(), alarmId);
    startSoundPlayback(soundName);
    return START_REDELIVER_INTENT;
  }

  @Override
  public void onTaskRemoved(Intent rootIntent) {
    super.onTaskRemoved(rootIntent);
    Context appCtx = getApplicationContext();
    String ringingId = appCtx
        .getSharedPreferences(AlarmSchedulerPlugin.PREFS_NAME, Context.MODE_PRIVATE)
        .getString(AlarmSchedulerPlugin.KEY_RINGING_ID, null);
    String targetId = (ringingId != null && !ringingId.isEmpty()) ? ringingId : currentAlarmId;
    if (targetId != null && !targetId.isEmpty()) {
      rescheduleImmediateRecovery(appCtx, targetId);
    }
  }

  private void rescheduleImmediateRecovery(Context context, String alarmId) {
    try {
      AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
      if (am == null) return;
      Intent intent = new Intent(context, AlarmReceiver.class);
      intent.putExtra("alarm_id", alarmId);
      PendingIntent pi = PendingIntent.getBroadcast(
          context,
          ("recover_" + alarmId).hashCode(),
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
      );
      long triggerAt = System.currentTimeMillis() + 400L;
      try {
        // setAlarmClock không cần quyền exact alarm và được hệ thống ưu tiên cao nhất.
        PendingIntent showPi = AlarmSchedulerPlugin.buildShowPendingIntent(context, alarmId);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(triggerAt, showPi), pi);
      } catch (Exception e) {
        am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
      }
    } catch (Exception ignored) {}
  }

  private String resolveAlarmSound(Context context, String alarmId) {
    if (alarmId == null || alarmId.isEmpty()) return "beep";
    String raw = context.getSharedPreferences(AlarmSchedulerPlugin.PREFS_NAME, Context.MODE_PRIVATE)
        .getString(AlarmSchedulerPlugin.KEY_PAYLOAD, null);
    if (raw == null || raw.isEmpty()) return "beep";
    try {
      JSONObject root = new JSONObject(raw);
      JSONArray alarms = root.optJSONArray("alarms");
      if (alarms == null) return "beep";
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a != null && alarmId.equals(a.optString("id", ""))) {
          String s = a.optString("sound", "beep").trim().toLowerCase();
          if (!s.isEmpty()) return s;
        }
      }
    } catch (Exception ignored) {}
    return "beep";
  }

  private void startSoundPlayback(String soundName) {
    stopSoundPlayback();

    AudioAttributes alarmAttrs = null;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      alarmAttrs = new AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ALARM)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build();
    }

    if (soundName != null && !soundName.isEmpty()) {
      String cleanName = soundName.replaceAll("[^a-z0-9_]", "_");
      int resId = getResources().getIdentifier(cleanName, "raw", getPackageName());
      if (resId != 0) {
        try {
          AssetFileDescriptor afd = getResources().openRawResourceFd(resId);
          if (afd != null) {
            MediaPlayer mp = new MediaPlayer();
            if (alarmAttrs != null) {
              mp.setAudioAttributes(alarmAttrs);
            }
            mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            mp.setLooping(true);
            mp.prepare();
            mp.start();
            mediaPlayer = mp;
            return;
          }
        } catch (Exception ignored) {
          releaseMediaPlayer();
        }
      }
    }

    Uri alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
    if (alertUri == null) {
      alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
    }

    if (alertUri != null) {
      try {
        MediaPlayer mp = new MediaPlayer();
        mp.setDataSource(getApplicationContext(), alertUri);
        if (alarmAttrs != null) {
          mp.setAudioAttributes(alarmAttrs);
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
          if (alarmAttrs != null) {
            rt.setAudioAttributes(alarmAttrs);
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
        .setSmallIcon(R.drawable.ic_stat_alarm)
        .setContentTitle("LED Alarm Clock")
        .setContentText("Báo thức đang reo — chạm để mở và tắt")
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setFullScreenIntent(contentPi, true)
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
