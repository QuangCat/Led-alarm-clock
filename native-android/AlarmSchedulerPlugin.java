package com.quangcat.ledalarmclock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

@CapacitorPlugin(name = "AlarmScheduler")
public class AlarmSchedulerPlugin extends Plugin {
  public static final String PREFS_NAME = "led_alarm_clock_native_store";
  public static final String KEY_PAYLOAD = "payload_json";
  public static final String KEY_RINGING_ID = "ringing_alarm_id";

  private static AlarmSchedulerPlugin instance;

  @Override
  public void load() {
    instance = this;
    rescheduleAll(getContext());
  }

  public static void notifyAlarmRinging(Context context, String alarmId) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_RINGING_ID, alarmId)
        .apply();
    if (instance != null) {
      JSObject data = new JSObject();
      data.put("id", alarmId);
      instance.notifyListeners("alarmRinging", data, true);
    }
  }

  public static void notifyAlarmStopped(Context context, String alarmId) {
    AlarmSoundService.stopAlarm(context);
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_RINGING_ID)
        .apply();
    if (instance != null) {
      JSObject data = new JSObject();
      data.put("id", alarmId);
      instance.notifyListeners("alarmStopped", data, true);
    }
  }

  public static boolean canScheduleExact(Context context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
      return am != null && am.canScheduleExactAlarms();
    }
    return true;
  }

  public static void rescheduleAll(Context context) {
    String raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PAYLOAD, null);
    if (raw == null) return;
    try {
      JSONObject root = new JSONObject(raw);
      JSONArray alarms = root.optJSONArray("alarms");
      cancelAll(context);
      if (alarms == null) return;
      long now = System.currentTimeMillis();
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a == null || !a.optBoolean("enabled", false)) continue;
        long triggerAt = computeNextTriggerMs(a, now);
        if (triggerAt > now) {
          scheduleExactAt(context, a.optString("id", ""), triggerAt);
        }
      }
    } catch (JSONException ignored) {}
  }

  private static void updateSnoozeInPayload(Context context, String alarmId, long snoozeTargetMs) {
    if (alarmId == null || alarmId.isEmpty()) return;
    String raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PAYLOAD, null);
    if (raw == null) return;
    try {
      JSONObject root = new JSONObject(raw);
      JSONArray alarms = root.optJSONArray("alarms");
      if (alarms == null) return;
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a != null && alarmId.equals(a.optString("id", ""))) {
          a.put("enabled", true);
          a.put("snoozeTarget", snoozeTargetMs);
          a.put("updatedAt", System.currentTimeMillis());
          root.put("updatedAt", System.currentTimeMillis());
          break;
        }
      }
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .edit()
          .putString(KEY_PAYLOAD, root.toString())
          .apply();
    } catch (JSONException ignored) {}
  }

  private static void cancelAll(Context context) {
    String raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PAYLOAD, null);
    if (raw == null) return;
    try {
      JSONArray alarms = new JSONObject(raw).optJSONArray("alarms");
      if (alarms == null) return;
      AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
      if (am == null) return;
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a == null) continue;
        PendingIntent pi = buildPendingIntent(context, a.optString("id", ""), PendingIntent.FLAG_NO_CREATE);
        if (pi != null) {
          am.cancel(pi);
          pi.cancel();
        }
      }
    } catch (JSONException ignored) {}
  }

  private static void scheduleExactAt(Context context, String alarmId, long triggerAtMs) {
    if (alarmId == null || alarmId.isEmpty()) return;
    AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    if (am == null) return;
    PendingIntent pi = buildPendingIntent(context, alarmId, PendingIntent.FLAG_UPDATE_CURRENT);
    if (pi == null) return;

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
        // setAlarmClock: không cần quyền exact alarm, hệ thống ưu tiên cao nhất,
        // hiện icon đồng hồ trên thanh trạng thái, ít bị OEM trì hoãn.
        PendingIntent showPi = buildShowPendingIntent(context, alarmId);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(triggerAtMs, showPi), pi);
      } else {
        am.setExact(AlarmManager.RTC_WAKEUP, triggerAtMs, pi);
      }
    } catch (Exception e) {
      try {
        am.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pi);
      } catch (Exception ignored) {}
    }
  }

  // PendingIntent MỞ ỨNG DỤNG (không kích hoạt báo thức) dùng làm showIntent
  // cho setAlarmClock: khi người dùng chạm vào "báo thức kế tiếp" trong hệ thống.
  public static PendingIntent buildShowPendingIntent(Context context, String alarmId) {
    Intent show = new Intent(context, MainActivity.class);
    show.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    return PendingIntent.getActivity(
        context,
        ("show_" + alarmId).hashCode(),
        show,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
    );
  }

  private static PendingIntent buildPendingIntent(Context context, String alarmId, int extraFlags) {
    Intent intent = new Intent(context, AlarmReceiver.class);
    intent.putExtra("alarm_id", alarmId);
    int flags = extraFlags | PendingIntent.FLAG_IMMUTABLE;
    return PendingIntent.getBroadcast(context, alarmId.hashCode(), intent, flags);
  }

  private static long computeNextTriggerMs(JSONObject alarm, long nowMs) {
    long snooze = alarm.optLong("snoozeTarget", 0L);
    if (snooze > nowMs) return snooze;
    JSONArray days = alarm.optJSONArray("days");
    int hour = alarm.optInt("hour", 0);
    int minute = alarm.optInt("minute", 0);

    if (days == null || days.length() == 0) {
      long explicitTrigger = alarm.optLong("triggerAt", 0L);
      if (explicitTrigger > nowMs) return explicitTrigger;
      java.util.Calendar cal = java.util.Calendar.getInstance();
      cal.setTimeInMillis(nowMs);
      cal.set(java.util.Calendar.HOUR_OF_DAY, hour);
      cal.set(java.util.Calendar.MINUTE, minute);
      cal.set(java.util.Calendar.SECOND, 0);
      cal.set(java.util.Calendar.MILLISECOND, 0);
      if (cal.getTimeInMillis() <= nowMs) cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
      return cal.getTimeInMillis();
    }

    long best = Long.MAX_VALUE;
    for (int offset = 0; offset <= 7; offset++) {
      java.util.Calendar cal = java.util.Calendar.getInstance();
      cal.setTimeInMillis(nowMs);
      cal.add(java.util.Calendar.DAY_OF_YEAR, offset);
      cal.set(java.util.Calendar.HOUR_OF_DAY, hour);
      cal.set(java.util.Calendar.MINUTE, minute);
      cal.set(java.util.Calendar.SECOND, 0);
      cal.set(java.util.Calendar.MILLISECOND, 0);
      long t = cal.getTimeInMillis();
      if (t <= nowMs) continue;
      int jsDay = cal.get(java.util.Calendar.DAY_OF_WEEK) - 1;
      for (int dIdx = 0; dIdx < days.length(); dIdx++) {
        if (days.optInt(dIdx, -1) == jsDay && t < best) {
          best = t;
        }
      }
    }
    return best == Long.MAX_VALUE ? 0L : best;
  }

  @PluginMethod
  public void sync(PluginCall call) {
    JSObject data = call.getData();
    if (data != null) {
      getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .edit()
          .putString(KEY_PAYLOAD, data.toString())
          .apply();
      rescheduleAll(getContext());
    }
    JSObject ret = new JSObject();
    ret.put("exact", canScheduleExact(getContext()));
    call.resolve(ret);
  }

  @PluginMethod
  public void getAlarms(PluginCall call) {
    String raw = getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PAYLOAD, null);
    JSObject ret = new JSObject();
    ret.put("alarms", new JSArray());
    ret.put("updatedAt", 0);
    if (raw != null) {
      try {
        JSONObject root = new JSONObject(raw);
        JSONArray arr = root.optJSONArray("alarms");
        if (arr != null) ret.put("alarms", new JSArray(arr.toString()));
        ret.put("updatedAt", root.optLong("updatedAt", 0L));
      } catch (JSONException ignored) {}
    }
    call.resolve(ret);
  }

  @PluginMethod
  public void dismiss(PluginCall call) {
    String id = call.getString("id", "");
    Context ctx = getContext();
    PendingIntent pi = buildPendingIntent(ctx, id, PendingIntent.FLAG_NO_CREATE);
    AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
    if (pi != null && am != null) {
      am.cancel(pi);
      pi.cancel();
    }
    notifyAlarmStopped(ctx, id);
    call.resolve();
  }

  @PluginMethod
  public void snooze(PluginCall call) {
    String id = call.getString("id", "");
    Long rawSnooze = call.getLong("snoozeTarget");
    long snoozeTarget = rawSnooze != null ? rawSnooze : 0L;
    int minutes = call.getInt("minutes", 5);
    long targetMs = snoozeTarget > 0 ? snoozeTarget : System.currentTimeMillis() + minutes * 60000L;
    Context ctx = getContext();
    updateSnoozeInPayload(ctx, id, targetMs);
    scheduleExactAt(ctx, id, targetMs);
    notifyAlarmStopped(ctx, id);
    call.resolve();
  }

  @PluginMethod
  public void getRingingAlarm(PluginCall call) {
    String ringingId = getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_RINGING_ID, null);
    JSObject ret = new JSObject();
    if (ringingId != null && !ringingId.isEmpty()) {
      JSObject alarmObj = new JSObject();
      alarmObj.put("id", ringingId);
      ret.put("alarm", alarmObj);
    }
    call.resolve(ret);
  }

  @PluginMethod
  public void openExactAlarmSettings(PluginCall call) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
      intent.setData(Uri.parse("package:" + getContext().getPackageName()));
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      getContext().startActivity(intent);
    }
    call.resolve();
  }
}
