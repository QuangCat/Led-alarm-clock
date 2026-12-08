package com.quangcat.ledalarmclock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

public class BootReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    if (context == null || intent == null) return;
    String action = intent.getAction();
    if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
        && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
      return;
    }

    PowerManager.WakeLock wakeLock = null;
    try {
      PowerManager pm = (PowerManager) context.getApplicationContext().getSystemService(Context.POWER_SERVICE);
      if (pm != null) {
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "com.quangcat.ledalarmclock:BootRescheduleWakeLock"
        );
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire(10000L);
      }
      AlarmSchedulerPlugin.rescheduleAll(context.getApplicationContext());
    } catch (Exception ignored) {
    } finally {
      if (wakeLock != null && wakeLock.isHeld()) {
        try {
          wakeLock.release();
        } catch (Exception ignored) {}
      }
    }
  }
}
