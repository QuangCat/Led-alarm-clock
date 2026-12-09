package com.quangcat.ledalarmclock;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public class AlarmReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    if (context == null) return;
    Context appCtx = context.getApplicationContext();
    String alarmId = intent != null ? intent.getStringExtra("alarm_id") : null;

    PowerManager.WakeLock wakeLock = null;
    try {
      PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
      if (pm != null) {
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "com.quangcat.ledalarmclock:AlarmReceiverWakeLock"
        );
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire(10000L);
      }

      String resolvedId = resolveAlarmId(appCtx, alarmId);
      if (resolvedId == null || resolvedId.isEmpty()) {
        resolvedId = "alarm_default";
      }

      if (AlarmSoundService.isAlarmRunning() && resolvedId.equals(AlarmSoundService.getActiveAlarmId())) {
        return;
      }

      AlarmSchedulerPlugin.markOneShotAfterTrigger(appCtx, resolvedId);
      AlarmSchedulerPlugin.rescheduleAll(appCtx);

      boolean appInForeground = isAppInForeground(appCtx);
      boolean fromOutside = !appInForeground;

      AlarmSoundService.startAlarm(appCtx, resolvedId, fromOutside);
    } catch (Exception ignored) {
    } finally {
      if (wakeLock != null && wakeLock.isHeld()) {
        try {
          wakeLock.release();
        } catch (Exception ignored) {}
      }
    }
  }

  private String resolveAlarmId(Context context, String explicitId) {
    JSONObject root = AlarmSchedulerPlugin.readUnifiedState(context);
    JSONArray alarms = root.optJSONArray("alarms");
    if (alarms == null) return explicitId;

    if (explicitId != null && !explicitId.isEmpty()) {
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject item = alarms.optJSONObject(i);
        if (item != null && explicitId.equals(item.optString("id", ""))) {
          return explicitId;
        }
      }
      return explicitId;
    }

    long now = System.currentTimeMillis();
    for (int i = 0; i < alarms.length(); i++) {
      JSONObject item = alarms.optJSONObject(i);
      if (item != null && item.optBoolean("enabled", false)) {
        long snooze = item.optLong("snoozeTarget", 0L);
        if (snooze > 0L && Math.abs(now - snooze) <= 120000L) {
          return item.optString("id", "");
        }
      }
    }

    for (int i = 0; i < alarms.length(); i++) {
      JSONObject item = alarms.optJSONObject(i);
      if (item != null && item.optBoolean("enabled", false)) {
        return item.optString("id", "");
      }
    }
    return null;
  }

  private boolean isAppInForeground(Context context) {
    try {
      ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
      if (am == null) return false;
      List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
      if (procs == null) return false;
      String pkg = context.getPackageName();
      for (ActivityManager.RunningAppProcessInfo info : procs) {
        if (info != null
            && pkg.equals(info.processName)
            && info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
          return true;
        }
      }
    } catch (Exception ignored) {}
    return false;
  }
}
