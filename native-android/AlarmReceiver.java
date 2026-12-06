package com.quangcat.ledalarmclock;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;

public class AlarmReceiver extends BroadcastReceiver {
  public static final String CHANNEL_ID = "led_alarm_clock_channel";

  private static Ringtone activeRingtone;
  private static PowerManager.WakeLock activeWakeLock;

  @Override
  public void onReceive(Context context, Intent intent) {
    String alarmId = intent != null ? intent.getStringExtra("alarm_id") : null;
    if (alarmId == null || alarmId.isEmpty()) return;

    acquireWakeLock(context);
    try {
      createChannel(context);
      startAlarmSound(context);

      Intent openApp = new Intent(context, MainActivity.class);
      openApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
      openApp.putExtra("alarm_id", alarmId);

      PendingIntent contentPi = PendingIntent.getActivity(
          context,
          alarmId.hashCode(),
          openApp,
          PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
      );

      NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
          .setSmallIcon(R.mipmap.ic_launcher)
          .setContentTitle("LED Alarm Clock")
          .setContentText("Báo thức đang tới giờ")
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .setCategory(NotificationCompat.CATEGORY_ALARM)
          .setAutoCancel(true)
          .setContentIntent(contentPi);

      NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) {
        nm.notify(alarmId.hashCode(), builder.build());
      }

      AlarmSchedulerPlugin.notifyAlarmRinging(context, alarmId);
      AlarmSchedulerPlugin.rescheduleAll(context);
    } finally {
      releaseWakeLock();
    }
  }

  public static synchronized void startAlarmSound(Context context) {
    stopAlarmSound();
    try {
      Uri alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
      if (alertUri == null) {
        alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
      }
      if (alertUri == null) return;

      Ringtone rt = RingtoneManager.getRingtone(context.getApplicationContext(), alertUri);
      if (rt == null) return;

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
      activeRingtone = rt;
    } catch (Exception ignored) {}
  }

  public static synchronized void stopAlarmSound() {
    if (activeRingtone != null) {
      try {
        if (activeRingtone.isPlaying()) {
          activeRingtone.stop();
        }
      } catch (Exception ignored) {}
      activeRingtone = null;
    }
  }

  private void acquireWakeLock(Context context) {
    try {
      PowerManager pm = (PowerManager) context.getApplicationContext().getSystemService(Context.POWER_SERVICE);
      if (pm != null) {
        if (activeWakeLock == null) {
          activeWakeLock = pm.newWakeLock(
              PowerManager.PARTIAL_WAKE_LOCK,
              "com.quangcat.ledalarmclock:AlarmWakeLock"
          );
          activeWakeLock.setReferenceCounted(false);
        }
        if (!activeWakeLock.isHeld()) {
          activeWakeLock.acquire(15000L);
        }
      }
    } catch (Exception ignored) {}
  }

  private void releaseWakeLock() {
    try {
      if (activeWakeLock != null && activeWakeLock.isHeld()) {
        activeWakeLock.release();
      }
    } catch (Exception ignored) {}
  }

  private void createChannel(Context context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      NotificationChannel channel = new NotificationChannel(
          CHANNEL_ID,
          "Báo thức",
          NotificationManager.IMPORTANCE_HIGH
      );
      channel.setDescription("Thông báo và âm thanh báo thức");
      NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) nm.createNotificationChannel(channel);
    }
  }
}
