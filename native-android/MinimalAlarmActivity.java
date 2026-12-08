package com.quangcat.ledalarmclock;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.Calendar;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class MinimalAlarmActivity extends Activity {
  private WebView webView;
  private String alarmId = "";
  private boolean fromOutside = false;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    applyLockScreenFlags();
    readIntentExtras(getIntent());

    if (!fromOutside) {
      finish();
      return;
    }

    webView = new WebView(this);
    webView.setBackgroundColor(Color.parseColor("#121617"));
    WebSettings settings = webView.getSettings();
    settings.setJavaScriptEnabled(true);
    settings.setDomStorageEnabled(true);
    settings.setAllowFileAccess(true);

    webView.addJavascriptInterface(new MinimalBridge(), "MinimalBridge");
    webView.setWebViewClient(new WebViewClient() {
      @Override
      public void onPageFinished(WebView view, String url) {
        String safeJson = JSONObject.quote(buildAlarmInfoJson());
        view.evaluateJavascript(
            "if (window.onMinimalAlarmReady) window.onMinimalAlarmReady(" + safeJson + ");",
            null
        );
      }
    });

    setContentView(webView);
    webView.loadUrl("file:///android_asset/www/minimal-alarm.html");
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    readIntentExtras(intent);
    if (!fromOutside) {
      finish();
      return;
    }
    if (webView != null) {
      String safeJson = JSONObject.quote(buildAlarmInfoJson());
      webView.evaluateJavascript(
          "if (window.onMinimalAlarmReady) window.onMinimalAlarmReady(" + safeJson + ");",
          null
      );
    }
  }

  private void readIntentExtras(Intent intent) {
    SharedPreferences prefs = getSharedPreferences(AlarmSchedulerPlugin.PREFS_NAME, MODE_PRIVATE);
    String id = intent != null ? intent.getStringExtra("alarm_id") : null;
    if (id == null || id.isEmpty()) {
      id = prefs.getString(AlarmSchedulerPlugin.KEY_RINGING_ID, "");
    }
    alarmId = id != null ? id : "";

    boolean flagOutside = intent != null && (
        intent.getBooleanExtra("from_outside", false)
            || intent.getBooleanExtra("from_alarm_notification", false)
    );
    boolean prefOutside = prefs.getBoolean(AlarmSchedulerPlugin.KEY_FROM_OUTSIDE, false);
    fromOutside = flagOutside || prefOutside;
  }

  private void applyLockScreenFlags() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true);
      setTurnScreenOn(true);
    } else {
      getWindow().addFlags(
          WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
              | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
              | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
      );
    }
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    View decorView = getWindow().getDecorView();
    if (decorView != null) {
      decorView.setSystemUiVisibility(
          View.SYSTEM_UI_FLAG_LAYOUT_STABLE
              | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
      );
    }
  }

  private String formatDisplayTime(int hour24, int minute, boolean is24Hour) {
    int h = Math.max(0, Math.min(23, hour24));
    int m = Math.max(0, Math.min(59, minute));
    if (is24Hour) {
      return String.format(Locale.US, "%02d:%02d", h, m);
    }
    int h12 = h % 12 == 0 ? 12 : h % 12;
    String amPm = h >= 12 ? "PM" : "AM";
    return String.format(Locale.US, "%02d:%02d %s", h12, m, amPm);
  }

  private String buildAlarmInfoJson() {
    JSONObject out = new JSONObject();
    boolean is24Hour = true;
    String matchedTime = "";
    String matchedLabel = "Báo thức";

    try {
      SharedPreferences prefs = getSharedPreferences(AlarmSchedulerPlugin.PREFS_NAME, MODE_PRIVATE);
      String raw = prefs.getString(AlarmSchedulerPlugin.KEY_PAYLOAD, null);
      if (raw != null && !raw.isEmpty()) {
        JSONObject root = new JSONObject(raw);
        JSONObject settingsObj = root.optJSONObject("settings");
        if (settingsObj != null) {
          is24Hour = settingsObj.optBoolean("is24Hour", true);
        }
        JSONArray alarms = root.optJSONArray("alarms");
        if (alarms != null && alarmId != null && !alarmId.isEmpty()) {
          for (int i = 0; i < alarms.length(); i++) {
            JSONObject a = alarms.optJSONObject(i);
            if (a != null && alarmId.equals(a.optString("id", ""))) {
              int h = a.optInt("hour", 0);
              int m = a.optInt("minute", 0);
              matchedTime = formatDisplayTime(h, m, is24Hour);
              String lbl = a.optString("label", "Báo thức");
              if (lbl != null && !lbl.trim().isEmpty()) {
                matchedLabel = lbl.trim();
              }
              break;
            }
          }
        }
      }

      if (matchedTime.isEmpty()) {
        Calendar now = Calendar.getInstance();
        matchedTime = formatDisplayTime(
            now.get(Calendar.HOUR_OF_DAY),
            now.get(Calendar.MINUTE),
            is24Hour
        );
      }

      out.put("id", alarmId);
      out.put("label", matchedLabel);
      out.put("timeText", matchedTime);
      out.put("is24Hour", is24Hour);
    } catch (Exception ignored) {}

    return out.toString();
  }

  private void updatePayloadAfterAction(String id, boolean isSnooze, long snoozeTargetMs) {
    if (id == null || id.isEmpty()) return;
    try {
      SharedPreferences prefs = getSharedPreferences(AlarmSchedulerPlugin.PREFS_NAME, MODE_PRIVATE);
      String raw = prefs.getString(AlarmSchedulerPlugin.KEY_PAYLOAD, null);
      if (raw == null || raw.isEmpty()) return;

      JSONObject root = new JSONObject(raw);
      JSONArray alarms = root.optJSONArray("alarms");
      if (alarms == null) return;

      long nowMs = System.currentTimeMillis();
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a != null && id.equals(a.optString("id", ""))) {
          JSONArray days = a.optJSONArray("days");
          boolean repeating = days != null && days.length() > 0;
          a.put("updatedAt", nowMs);
          if (isSnooze) {
            a.put("enabled", true);
            a.put("snoozeTarget", snoozeTargetMs);
          } else {
            a.put("snoozeTarget", JSONObject.NULL);
            if (!repeating) {
              a.put("enabled", false);
              a.put("triggerAt", JSONObject.NULL);
            }
          }
          break;
        }
      }

      root.put("updatedAt", nowMs);
      prefs.edit()
          .putString(AlarmSchedulerPlugin.KEY_PAYLOAD, root.toString())
          .putBoolean(AlarmSchedulerPlugin.KEY_FROM_OUTSIDE, false)
          .remove(AlarmSchedulerPlugin.KEY_RINGING_ID)
          .apply();
    } catch (Exception ignored) {}
  }

  private void cancelAlarmPendingIntent(String id) {
    if (id == null || id.isEmpty()) return;
    try {
      Intent intent = new Intent(this, AlarmReceiver.class);
      intent.putExtra("alarm_id", id);
      PendingIntent pi = PendingIntent.getBroadcast(
          this,
          id.hashCode(),
          intent,
          PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
      );
      AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
      if (pi != null && am != null) {
        am.cancel(pi);
        pi.cancel();
      }
    } catch (Exception ignored) {}
  }

  private void scheduleSnoozeExact(String id, long targetMs) {
    if (id == null || id.isEmpty()) return;
    try {
      Intent intent = new Intent(this, AlarmReceiver.class);
      intent.putExtra("alarm_id", id);
      PendingIntent pi = PendingIntent.getBroadcast(
          this,
          id.hashCode(),
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
      );
      AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
      if (am != null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
          Intent show = new Intent(this, MinimalAlarmActivity.class);
          show.putExtra("alarm_id", id);
          show.putExtra("from_outside", true);
          PendingIntent showPi = PendingIntent.getActivity(
              this,
              ("show_" + id).hashCode(),
              show,
              PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
          );
          am.setAlarmClock(new AlarmManager.AlarmClockInfo(targetMs, showPi), pi);
        } else {
          am.setExact(AlarmManager.RTC_WAKEUP, targetMs, pi);
        }
      }
    } catch (Exception ignored) {}
  }

  public class MinimalBridge {
    @JavascriptInterface
    public void dismiss() {
      runOnUiThread(() -> {
        cancelAlarmPendingIntent(alarmId);
        updatePayloadAfterAction(alarmId, false, 0L);
        AlarmSchedulerPlugin.notifyAlarmStopped(getApplicationContext(), alarmId);
        finish();
      });
    }

    @JavascriptInterface
    public void snooze5Minutes() {
      runOnUiThread(() -> {
        long targetMs = System.currentTimeMillis() + 5L * 60L * 1000L;
        scheduleSnoozeExact(alarmId, targetMs);
        updatePayloadAfterAction(alarmId, true, targetMs);
        AlarmSchedulerPlugin.notifyAlarmStopped(getApplicationContext(), alarmId);
        finish();
      });
    }
  }
}
