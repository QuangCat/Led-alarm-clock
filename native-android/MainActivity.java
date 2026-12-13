package com.quangcat.ledalarmclock;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.WindowManager;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
  private static final int REQ_POST_NOTIFICATIONS = 1001;
  private boolean showingPermissionDialog = false;
  private boolean askedNotificationThisSession = false;
  private boolean notificationDeniedOnce = false;
  private boolean askedExactAlarmThisSession = false;

  @Override
  public void onCreate(Bundle savedInstanceState) {
    registerPlugin(AlarmSchedulerPlugin.class);
    super.onCreate(savedInstanceState);
    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    handleAlarmIntent(getIntent());
    ensureNotificationPermission(false);
    if (!askedNotificationThisSession) {
      ensureExactAlarmPermissionIfNeeded();
    }
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    handleAlarmIntent(intent);
  }

  private void handleAlarmIntent(Intent intent) {
    boolean alarmActive = AlarmSoundService.isAlarmRunning();
    if (intent == null) {
      if (!alarmActive) {
        AlarmSchedulerPlugin.setFromOutside(false);
        clearLockScreenFlags();
      }
      return;
    }

    String alarmId = intent.getStringExtra("alarm_id");
    boolean hasAlarmExtra = alarmId != null && !alarmId.isEmpty();
    boolean oneshotDedicated = intent.getBooleanExtra("oneshot_dedicated", false);
    boolean minimalFallback = !oneshotDedicated && intent.getBooleanExtra("minimal_fallback", false);
    boolean fromOutside = intent.getBooleanExtra("from_outside", false)
        || intent.getBooleanExtra("from_alarm_notification", false)
        || minimalFallback;

    if (hasAlarmExtra || alarmActive) {
      String resolvedId = hasAlarmExtra ? alarmId : AlarmSoundService.getActiveAlarmId();
      if (oneshotDedicated) {
        AlarmSchedulerPlugin.setPendingMinimalAlarm(this, resolvedId, false);
      } else if (minimalFallback) {
        AlarmSchedulerPlugin.setPendingMinimalAlarm(this, resolvedId, true);
      }
      if (fromOutside || alarmActive) {
        applyLockScreenFlags();
      } else {
        clearLockScreenFlags();
      }
      AlarmSchedulerPlugin.notifyAlarmRinging(this, resolvedId, fromOutside);
    } else {
      AlarmSchedulerPlugin.setFromOutside(false);
      clearLockScreenFlags();
    }
  }

  @Override
  public void onResume() {
    super.onResume();
    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    if (AlarmSoundService.isAlarmRunning()) {
      applyLockScreenFlags();
    } else {
      clearLockScreenFlags();
    }
    ensureNotificationPermission(true);
    if (!showingPermissionDialog && !notificationDeniedOnce) {
      ensureExactAlarmPermissionIfNeeded();
    }
  }

  private void ensureNotificationPermission(boolean fromResume) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
        == PackageManager.PERMISSION_GRANTED) {
      notificationDeniedOnce = false;
      return;
    }
    if (showingPermissionDialog || isFinishing()) return;

    if (!fromResume && !askedNotificationThisSession) {
      askedNotificationThisSession = true;
      ActivityCompat.requestPermissions(
          this,
          new String[]{Manifest.permission.POST_NOTIFICATIONS},
          REQ_POST_NOTIFICATIONS
      );
      return;
    }

    if (fromResume && notificationDeniedOnce) {
      showRequiredNotificationDialog();
    }
  }

  @Override
  public void onRequestPermissionsResult(
      int requestCode,
      @NonNull String[] permissions,
      @NonNull int[] grantResults
  ) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    if (requestCode == REQ_POST_NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
      if (!granted) {
        notificationDeniedOnce = true;
        showRequiredNotificationDialog();
      } else {
        notificationDeniedOnce = false;
        ensureExactAlarmPermissionIfNeeded();
      }
    }
  }

  private void ensureExactAlarmPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
    if (AlarmSchedulerPlugin.canScheduleExact(this)) return;
    if (askedExactAlarmThisSession || showingPermissionDialog || isFinishing()) return;

    askedExactAlarmThisSession = true;
    showingPermissionDialog = true;
    runOnUiThread(() -> {
      if (isFinishing()) {
        showingPermissionDialog = false;
        return;
      }
      new AlertDialog.Builder(this)
          .setTitle("Quyền Chuông báo và lời nhắc")
          .setMessage("Bật quyền này để báo thức đổ chuông đúng giờ, kể cả khi ứng dụng chạy nền hoặc đã thoát đa nhiệm.")
          .setCancelable(true)
          .setPositiveButton("Mở Cài đặt", (dialog, which) -> {
            showingPermissionDialog = false;
            openExactAlarmSettings();
          })
          .setNegativeButton("Để sau", (dialog, which) -> {
            showingPermissionDialog = false;
          })
          .setOnCancelListener(dialog -> showingPermissionDialog = false)
          .show();
    });
  }

  private void openExactAlarmSettings() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      try {
        Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
        intent.setData(Uri.parse("package:" + getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
      } catch (Exception ignored) {}
    }
  }

  private void showRequiredNotificationDialog() {
    if (showingPermissionDialog || isFinishing()) return;
    showingPermissionDialog = true;
    runOnUiThread(() -> {
      if (isFinishing()) {
        showingPermissionDialog = false;
        return;
      }
      new AlertDialog.Builder(this)
          .setTitle("Yêu cầu quyền Thông báo")
          .setMessage("Ứng dụng cần quyền Thông báo để hiển thị thông báo báo thức và duy trì âm thanh khi đổ chuông.")
          .setCancelable(false)
          .setPositiveButton("Mở Cài đặt", (dialog, which) -> {
            showingPermissionDialog = false;
            openAppNotificationSettings();
          })
          .setNegativeButton("Thử cấp lại", (dialog, which) -> {
            showingPermissionDialog = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              ActivityCompat.requestPermissions(
                  this,
                  new String[]{Manifest.permission.POST_NOTIFICATIONS},
                  REQ_POST_NOTIFICATIONS
              );
            }
          })
          .show();
    });
  }

  private void openAppNotificationSettings() {
    try {
      Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
      intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      startActivity(intent);
    } catch (Exception ignored) {
      try {
        Intent fallback = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        fallback.setData(Uri.parse("package:" + getPackageName()));
        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(fallback);
      } catch (Exception ignoredInner) {}
    }
  }

  private void applyLockScreenFlags() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true);
      setTurnScreenOn(true);
    } else {
      getWindow().addFlags(
          WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
          WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
      );
    }
  }

  private void clearLockScreenFlags() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(false);
      setTurnScreenOn(false);
    } else {
      getWindow().clearFlags(
          WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
          WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
      );
    }
  }
}
