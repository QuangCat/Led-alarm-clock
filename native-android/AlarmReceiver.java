package com.quangcat.ledalarmclock;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;

public class AlarmReceiver extends BroadcastReceiver {
  public static final String CHANNEL_ID = "led_alarm_clock_channel";

  @Override
  public void onReceive(Context context, Intent intent) {
    String alarmId = intent != null ? intent.getStringExtra("alarm_id") : null;
    if (alarmId == null || alarmId.isEmpty()) return;

    createChannel(context);
    Intent openApp = new Intent(context, MainActivity.class);
    openApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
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
  }

  private void createChannel(Context context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      NotificationChannel channel = new NotificationChannel(
          CHANNEL_ID,
          "Báo thức",
          NotificationManager.IMPORTANCE_HIGH
      );
      NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) nm.createNotificationChannel(channel);
    }
  }
}
