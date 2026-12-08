package com.quangcat.ledalarmclock;

import android.Manifest;
import android.app.AlarmManager;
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
  private boolean askedExactAlarmThisSession = false;

  @Override
  public void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    applyLockScreenFlags();
    ensureNotificationPermission();
    ensureExactAlarmPermissionIfNeeded();
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    applyLockScreenFlags();
  }

  @Override
  public void onResume() {
    super.onResume();
    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    applyLockScreenFlags();
    ensureNotificationPermission();
    ensureExactAlarmPermissionIfNeeded();
  }

  private void ensureExactAlarmPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
    if (AlarmSchedulerPlugin.canScheduleExact(this)) return;
    if (askedExactAlarmThisSession || showingPermissionDialog || isFinishing()) return;
    askedExactAlarmThisSession = true;
    openExactAlarmSettings();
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
        showRequiredNotificationDialog();
      }
    }
  }

  private void ensureNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
        == PackageManager.PERMISSION_GRANTED) {
      return;
    }
    if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS)) {
      ActivityCompat.requestPermissions(
          this,
          new String[]{Manifest.permission.POST_NOTIFICATIONS},
          REQ_POST_NOTIFICATIONS
      );
    } else {
      showRequiredNotificationDialog();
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
          .setMessage("Đồng hồ báo thức cần quyền Thông báo để đổ chuông và hiển thị báo thức ổn định. Nếu không bật, ứng dụng không thể hoạt động đúng.")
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
}
