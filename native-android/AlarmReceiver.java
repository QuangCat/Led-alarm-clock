package com.quangcat.ledalarmclock;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;

public class AlarmReceiver extends BroadcastReceiver {
  public static final String CHANNEL_ID = "led_alarm_clock_channel";
  private static PowerManager.WakeLock activeWakeLock;

  @Override
  public void onReceive(Context context, Intent intent) {
    String alarmId = intent != null ? intent.getStringExtra("alarm_id") : null;
    if (alarmId == null || alarmId.isEmpty()) return;

    acquireWakeLock(context);
    try {
      createChannel(context);

      // Thông báo chính do AlarmSoundService (foreground) đăng với ID 9001.
      // Receiver KHÔNG đăng thêm thông báo thứ hai để tránh trùng/sót.
      try {
        AlarmSoundService.startAlarm(context, alarmId);
      } catch (Exception e) {
        // Dự phòng: nếu không khởi động được service thì vẫn hiện thông báo.
        postFallbackNotification(context, alarmId);
      }

      AlarmSchedulerPlugin.notifyAlarmRinging(context, alarmId, true);
      AlarmSchedulerPlugin.rescheduleAll(context);
    } finally {
      releaseWakeLock();
    }
  }

  public static synchronized void stopAlarmSound(Context context) {
    if (context != null) {
      AlarmSoundService.stopAlarm(context);
    }
  }

  private void postFallbackNotification(Context context, String alarmId) {
    try {
      Intent openApp = new Intent(context, MainActivity.class);
      openApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
      openApp.putExtra("alarm_id", alarmId);
      openApp.putExtra("from_outside", true);
      openApp.putExtra("from_alarm_notification", true);

      PendingIntent contentPi = PendingIntent.getActivity(
          context,
          alarmId.hashCode(),
          openApp,
          PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
      );

      NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
          .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
          .setContentTitle("LED Alarm Clock")
          .setContentText("Báo thức đang tới giờ")
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .setCategory(NotificationCompat.CATEGORY_ALARM)
          .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
          .setFullScreenIntent(contentPi, true)
          .setAutoCancel(true)
          .setContentIntent(contentPi);

      NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) {
        nm.notify(alarmId.hashCode(), builder.build());
      }
    } catch (Exception ignored) {}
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
