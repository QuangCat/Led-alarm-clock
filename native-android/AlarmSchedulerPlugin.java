package com.quangcat.ledalarmclock;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import android.provider.Settings;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

@CapacitorPlugin(name = "AlarmScheduler")
public class AlarmSchedulerPlugin extends Plugin {
  public static final String PREFS_NAME = "led_alarm_clock_native_store";
  public static final String STATE_FILE_NAME = "alarms_state.json";
  public static final String CUSTOM_SOUNDS_DIR = "custom_sounds";
  public static final String KEY_PAYLOAD = "payload_json";
  public static final String KEY_RINGING_ID = "ringing_alarm_id";
  public static final String KEY_FROM_OUTSIDE = "ringing_from_outside";
  public static final String KEY_PENDING_MINIMAL = "pending_minimal_alarm";
  public static final String DEFAULT_SOUND_ID = "beep";

  private static final long ONE_SHOT_FIRE_WINDOW_MS = 2L * 60L * 1000L;
  private static final long RINGING_ALIVE_MS = 30L * 60L * 1000L;

  private static final Set<String> VALID_SOUND_IDS = new HashSet<>(Arrays.asList(
      "led_alam", "beep", "chime", "pulse", "classic",
      "alert_siren", "vintage_beeps", "classic_radio", "rooster",
      "birds", "fast_beeps", "music_box", "vintage_double_beeps",
      "zen", "piano", "pop", "chimes",
      "phone_dialing", "bongoes"
  ));

  private static AlarmSchedulerPlugin instance;

  @Override
  public void load() {
    instance = this;
    rescheduleAll(getContext());
  }

  public static String normalizeSoundId(String raw) {
    if (raw == null) return DEFAULT_SOUND_ID;
    String cleaned = raw.trim().toLowerCase();
    if (cleaned.endsWith(".wav")) {
      cleaned = cleaned.substring(0, cleaned.length() - 4);
    }
    return VALID_SOUND_IDS.contains(cleaned) ? cleaned : DEFAULT_SOUND_ID;
  }

  public static String extractSoundId(JSONObject alarmObj) {
    if (alarmObj == null) return DEFAULT_SOUND_ID;
    String candidate = alarmObj.optString("soundId", "");
    if (candidate == null || candidate.trim().isEmpty()) {
      candidate = alarmObj.optString("sound", DEFAULT_SOUND_ID);
    }
    return normalizeSoundId(candidate);
  }

  public static String extractCustomSoundUri(JSONObject item) {
    if (item == null) return "";
    String[] keys = {
      "customSoundUri", "custom_sound_uri", "soundUri", "sound_uri", "audioUri", "audio_uri"
    };
    for (String key : keys) {
      String val = item.optString(key, "");
      if (val != null && !val.trim().isEmpty()) {
        return val.trim();
      }
    }
    JSONObject soundObj = item.optJSONObject("customSound");
    if (soundObj != null) {
      String uri = soundObj.optString("uri", "");
      if (uri != null && !uri.trim().isEmpty()) {
        return uri.trim();
      }
    }
    return "";
  }

  public static String extractCustomSoundName(JSONObject item) {
    if (item == null) return "";
    String[] keys = {
      "customSoundName", "custom_sound_name", "soundName", "sound_name", "audioName", "audio_name"
    };
    for (String key : keys) {
      String val = item.optString(key, "");
      if (val != null && !val.trim().isEmpty()) {
        return val.trim();
      }
    }
    JSONObject soundObj = item.optJSONObject("customSound");
    if (soundObj != null) {
      String name = soundObj.optString("name", "");
      if (name != null && !name.trim().isEmpty()) {
        return name.trim();
      }
    }
    return "";
  }

  private static long extractTimestampMs(JSONObject obj, String key) {
    if (obj == null || key == null) return 0L;
    long val = obj.optLong(key, 0L);
    if (val > 0L) return val;
    double dVal = obj.optDouble(key, 0.0);
    if (!Double.isNaN(dVal) && !Double.isInfinite(dVal) && dVal > 0.0) {
      return (long) dVal;
    }
    return 0L;
  }

  private static boolean isRepeatingAlarm(JSONObject item) {
    if (item == null) return false;
    JSONArray days = item.optJSONArray("days");
    return days != null && days.length() > 0;
  }

  private static boolean isOneShotFlagActive(JSONObject item) {
    if (item == null || isRepeatingAlarm(item)) return false;
    return item.optBoolean("oneShotEnabled", true);
  }

  public static boolean isDedicatedOneShotOrCalendar(JSONObject item) {
    if (item == null) return false;
    if (isRepeatingAlarm(item)) return false;
    if (item.optBoolean("isOneShotOnly", false) || item.optBoolean("oneShotEnabled", false)) {
      return true;
    }
    String calDateStr = item.optString("calendarDate", "");
    if (calDateStr != null && !calDateStr.trim().isEmpty()) {
      return true;
    }
    return true;
  }

  private static boolean isRingingAlive(JSONObject item, long nowMs) {
    if (item == null || !item.optBoolean("ringing", false)) return false;
    long fired = extractTimestampMs(item, "lastFired");
    return fired > 0L && nowMs - fired <= RINGING_ALIVE_MS;
  }

  private static boolean shouldDropOneShot(JSONObject item, long nowMs) {
    if (item == null || !isOneShotFlagActive(item)) return false;
    if (isRingingAlive(item, nowMs)) return false;
    long snoozeMs = extractTimestampMs(item, "snoozeTarget");
    if (snoozeMs > 0L && snoozeMs + ONE_SHOT_FIRE_WINDOW_MS > nowMs) return false;
    if (!item.optBoolean("enabled", false)) return true;

    String calDateStr = item.optString("calendarDate", "");
    if (calDateStr != null && !calDateStr.trim().isEmpty()) {
      int hour = item.optInt("hour", 0);
      int minute = item.optInt("minute", 0);
      long calMs = parseCalendarDateMs(calDateStr, hour, minute);
      return calMs <= 0L || calMs + ONE_SHOT_FIRE_WINDOW_MS <= nowMs;
    }

    long trigMs = extractTimestampMs(item, "triggerAt");
    return trigMs > 0L && trigMs + ONE_SHOT_FIRE_WINDOW_MS <= nowMs;
  }

  private static File getStateFile(Context context) {
    return new File(context.getFilesDir(), STATE_FILE_NAME);
  }

  private static String readFileUtf8(File file) {
    if (file == null || !file.exists() || !file.isFile()) return null;
    try (FileInputStream fis = new FileInputStream(file)) {
      byte[] buf = new byte[(int) file.length()];
      int offset = 0;
      while (offset < buf.length) {
        int read = fis.read(buf, offset, buf.length - offset);
        if (read < 0) break;
        offset += read;
      }
      return new String(buf, 0, offset, StandardCharsets.UTF_8);
    } catch (Exception ignored) {
      return null;
    }
  }

  private static void writeFileUtf8(File file, String content) {
    if (file == null || content == null) return;
    File tmp = new File(file.getParentFile(), STATE_FILE_NAME + ".tmp");
    try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
      fos.write(content.getBytes(StandardCharsets.UTF_8));
      fos.flush();
      if (tmp.renameTo(file)) return;
    } catch (Exception ignored) {}
    try (FileOutputStream fos = new FileOutputStream(file, false)) {
      fos.write(content.getBytes(StandardCharsets.UTF_8));
      fos.flush();
    } catch (Exception ignored) {}
  }

  private static JSONObject normalizeRootPayload(String rawJson) {
    long now = System.currentTimeMillis();
    JSONObject root = new JSONObject();
    JSONArray normalizedAlarms = new JSONArray();
    long updatedAt = 0L;
    boolean droppedOneShot = false;

    if (rawJson != null && !rawJson.trim().isEmpty()) {
      try {
        JSONObject parsed = new JSONObject(rawJson);
        updatedAt = extractTimestampMs(parsed, "updatedAt");
        JSONArray src = parsed.optJSONArray("alarms");
        if (src != null) {
          for (int i = 0; i < src.length(); i++) {
            JSONObject item = src.optJSONObject(i);
            if (item == null) continue;
            if (shouldDropOneShot(item, now)) {
              droppedOneShot = true;
              continue;
            }
            JSONObject copy = new JSONObject(item.toString());
            String sid = extractSoundId(copy);
            String customUri = extractCustomSoundUri(copy);
            String customName = extractCustomSoundName(copy);
            boolean repeating = isRepeatingAlarm(copy);
            String calDateStr = copy.optString("calendarDate", "").trim();
            boolean isOneShot = !repeating && copy.optBoolean("oneShotEnabled", true);
            copy.put("soundId", sid);
            copy.put("sound", sid);
            copy.put("oneShotEnabled", isOneShot);
            copy.put("isOneShotOnly", !repeating && (copy.optBoolean("isOneShotOnly", false) || (isOneShot && calDateStr.isEmpty())));
            copy.put("ringing", !repeating && copy.optBoolean("ringing", false));
            copy.put("originBridgeEnabled", copy.optBoolean("originBridgeEnabled", false));
            if (!calDateStr.isEmpty()) {
              copy.put("calendarDate", calDateStr);
            } else {
              copy.remove("calendarDate");
            }
            if (!customUri.isEmpty()) {
              copy.put("customSoundUri", customUri);
            } else {
              copy.remove("customSoundUri");
            }
            if (!customName.isEmpty()) {
              copy.put("customSoundName", customName);
            } else {
              copy.remove("customSoundName");
            }
            long trigMs = extractTimestampMs(copy, "triggerAt");
            if (trigMs > 0L) {
              copy.put("triggerAt", trigMs);
            }
            long snoozeMs = extractTimestampMs(copy, "snoozeTarget");
            if (snoozeMs > 0L) {
              copy.put("snoozeTarget", snoozeMs);
            }
            if (extractTimestampMs(copy, "updatedAt") <= 0L) {
              copy.put("updatedAt", updatedAt > 0L ? updatedAt : now);
            }
            normalizedAlarms.put(copy);
          }
        }
        if (parsed.has("settings")) {
          root.put("settings", parsed.opt("settings"));
        }
      } catch (JSONException ignored) {}
    }

    try {
      root.put("alarms", normalizedAlarms);
      long finalUpdatedAt = droppedOneShot ? Math.max(updatedAt, now) : (updatedAt > 0L ? updatedAt : now);
      root.put("updatedAt", finalUpdatedAt);
    } catch (JSONException ignored) {}
    return root;
  }

  private static String preserveRingingAlarms(Context ctx, String incomingJson) {
    try {
      long now = System.currentTimeMillis();
      JSONArray cur = readUnifiedState(ctx).optJSONArray("alarms");
      if (cur == null) return incomingJson;
      Set<String> keep = new HashSet<>();
      for (int i = 0; i < cur.length(); i++) {
        JSONObject c = cur.optJSONObject(i);
        if (c != null && isRingingAlive(c, now)) keep.add(c.optString("id", ""));
      }
      if (keep.isEmpty()) return incomingJson;
      JSONObject incoming = new JSONObject(incomingJson);
      JSONArray inAlarms = incoming.optJSONArray("alarms");
      JSONArray out = new JSONArray();
      if (inAlarms != null) {
        for (int i = 0; i < inAlarms.length(); i++) {
          JSONObject a = inAlarms.optJSONObject(i);
          if (a != null && !keep.contains(a.optString("id", ""))) out.put(a);
        }
      }
      for (int i = 0; i < cur.length(); i++) {
        JSONObject c = cur.optJSONObject(i);
        if (c != null && keep.contains(c.optString("id", ""))) out.put(c);
      }
      incoming.put("alarms", out);
      return incoming.toString();
    } catch (Exception e) {
      return incomingJson;
    }
  }

  public static synchronized void writeUnifiedState(Context context, String rawPayload) {
    if (context == null) return;
    JSONObject root = normalizeRootPayload(rawPayload);
    String serialized = root.toString();
    writeFileUtf8(getStateFile(context), serialized);
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_PAYLOAD, serialized)
        .apply();
  }

  public static synchronized JSONObject readUnifiedState(Context context) {
    if (context == null) return normalizeRootPayload(null);
    String fromFile = readFileUtf8(getStateFile(context));
    String fromPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PAYLOAD, null);

    JSONObject fileObj = (fromFile != null && !fromFile.trim().isEmpty())
        ? normalizeRootPayload(fromFile) : null;
    JSONObject prefsObj = (fromPrefs != null && !fromPrefs.trim().isEmpty())
        ? normalizeRootPayload(fromPrefs) : null;

    if (fileObj == null && prefsObj == null) {
      return normalizeRootPayload(null);
    }
    if (fileObj == null) {
      writeFileUtf8(getStateFile(context), prefsObj.toString());
      return prefsObj;
    }
    if (prefsObj == null) {
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .edit()
          .putString(KEY_PAYLOAD, fileObj.toString())
          .apply();
      return fileObj;
    }

    long fTime = extractTimestampMs(fileObj, "updatedAt");
    long pTime = extractTimestampMs(prefsObj, "updatedAt");
    if (pTime > fTime) {
      writeFileUtf8(getStateFile(context), prefsObj.toString());
      return prefsObj;
    }
    return fileObj;
  }

  public static JSONObject findAlarmById(Context context, String alarmId) {
    if (context == null || alarmId == null || alarmId.isEmpty()) return null;
    JSONObject root = readUnifiedState(context);
    JSONArray alarms = root.optJSONArray("alarms");
    if (alarms == null) return null;
    for (int i = 0; i < alarms.length(); i++) {
      JSONObject a = alarms.optJSONObject(i);
      if (a != null && alarmId.equals(a.optString("id", ""))) {
        return a;
      }
    }
    return null;
  }

  public static void setFromOutside(boolean fromOutside) {
    if (instance != null && instance.getContext() != null) {
      instance.getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .edit()
          .putBoolean(KEY_FROM_OUTSIDE, fromOutside)
          .apply();
    }
  }

  public static void setPendingMinimalAlarm(Context context, String alarmId, boolean active) {
    if (context == null) return;
    boolean dedicatedOneShot = false;
    if (alarmId != null && !alarmId.isEmpty()) {
      JSONObject found = findAlarmById(context, alarmId);
      if (found != null) {
        dedicatedOneShot = isDedicatedOneShotOrCalendar(found);
      }
    }
    SharedPreferences.Editor ed = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
    ed.putBoolean(KEY_PENDING_MINIMAL, active && !dedicatedOneShot);
    if (alarmId != null && !alarmId.isEmpty()) {
      ed.putString(KEY_RINGING_ID, alarmId);
    }
    ed.apply();
  }

  public static void clearSnoozeForAlarm(Context context, String alarmId) {
    if (context == null) return;
    SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    String currentRingingId = prefs.getString(KEY_RINGING_ID, "");
    SharedPreferences.Editor ed = prefs.edit();
    ed.putBoolean(KEY_PENDING_MINIMAL, false);
    ed.putBoolean(KEY_FROM_OUTSIDE, false);
    if (alarmId == null || alarmId.isEmpty() || alarmId.equals(currentRingingId)) {
      ed.remove(KEY_RINGING_ID);
    }
    ed.apply();

    if (alarmId == null || alarmId.isEmpty()) return;

    AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    if (am != null) {
      PendingIntent pi = buildPendingIntent(context, alarmId, PendingIntent.FLAG_NO_CREATE);
      if (pi != null) {
        am.cancel(pi);
        pi.cancel();
      }
    }

    JSONObject root = readUnifiedState(context);
    JSONArray alarms = root.optJSONArray("alarms");
    if (alarms == null) return;
    long now = System.currentTimeMillis();
    try {
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a != null && alarmId.equals(a.optString("id", ""))) {
          a.put("snoozeTarget", JSONObject.NULL);
          a.put("ringing", false);
          a.put("updatedAt", now);
          break;
        }
      }
      root.put("updatedAt", now);
      writeUnifiedState(context, root.toString());
    } catch (JSONException ignored) {}
  }

  public static void notifyAlarmRinging(Context context, String alarmId) {
    notifyAlarmRinging(context, alarmId, false);
  }

  public static void notifyAlarmRinging(Context context, String alarmId, boolean fromOutside) {
    if (context == null) return;
    JSONObject alarmObj = findAlarmById(context, alarmId);
    String soundId = extractSoundId(alarmObj);
    String customUri = extractCustomSoundUri(alarmObj);
    String customName = extractCustomSoundName(alarmObj);
    String label = alarmObj != null ? alarmObj.optString("label", "") : "";
    int hour = alarmObj != null ? alarmObj.optInt("hour", 0) : 0;
    int minute = alarmObj != null ? alarmObj.optInt("minute", 0) : 0;
    boolean dedicatedOneShot = alarmObj != null && isDedicatedOneShotOrCalendar(alarmObj);

    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_RINGING_ID, alarmId)
        .putBoolean(KEY_FROM_OUTSIDE, fromOutside)
        .putBoolean(KEY_PENDING_MINIMAL, fromOutside && !dedicatedOneShot)
        .apply();

    if (instance != null) {
      JSObject data = new JSObject();
      data.put("id", alarmId);
      data.put("soundId", soundId);
      data.put("sound", soundId);
      data.put("customSoundUri", customUri);
      data.put("customSoundName", customName);
      data.put("label", label);
      data.put("hour", hour);
      data.put("minute", minute);
      data.put("fromOutside", fromOutside);
      data.put("isOneShotOnly", dedicatedOneShot);
      data.put("oneShotEnabled", dedicatedOneShot);
      if (alarmObj != null) {
        String calDate = alarmObj.optString("calendarDate", "");
        if (!calDate.isEmpty()) {
          data.put("calendarDate", calDate);
        }
        JSONArray daysArr = alarmObj.optJSONArray("days");
        if (daysArr != null) {
          try {
            data.put("days", new JSArray(daysArr.toString()));
          } catch (JSONException ignored) {}
        }
      }
      instance.notifyListeners("alarmRinging", data, true);
    }
  }

  public static void notifyAlarmStopped(Context context, String alarmId) {
    if (context == null) return;
    AlarmSoundService.stopAlarm(context);
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(KEY_RINGING_ID)
        .putBoolean(KEY_FROM_OUTSIDE, false)
        .putBoolean(KEY_PENDING_MINIMAL, false)
        .apply();
    if (instance != null) {
      JSObject data = new JSObject();
      data.put("id", alarmId);
      data.put("fromOutside", false);
      instance.notifyListeners("alarmStopped", data, true);
    }
  }

  public static void notifyAlarmSnoozed(Context context, String alarmId, long snoozeTargetMs, int minutes) {
    if (context == null) return;
    if (alarmId != null && !alarmId.isEmpty()) {
      JSONObject found = findAlarmById(context, alarmId);
      if (found != null && isDedicatedOneShotOrCalendar(found)) {
        markOneShotAfterTrigger(context, alarmId);
        notifyAlarmStopped(context, alarmId);
        return;
      }
    }
    int safeMinutes = Math.min(30, Math.max(5, minutes));
    long targetMs = snoozeTargetMs > 0L
        ? snoozeTargetMs
        : System.currentTimeMillis() + safeMinutes * 60000L;
    if (alarmId != null && !alarmId.isEmpty()) {
      updateSnoozeInPayload(context, alarmId, targetMs);
      scheduleExactAt(context, alarmId, targetMs);
    }
    notifyAlarmStopped(context, alarmId);
    if (instance != null) {
      JSObject data = new JSObject();
      data.put("id", alarmId);
      data.put("snoozeTarget", targetMs);
      data.put("minutes", safeMinutes);
      instance.notifyListeners("alarmSnoozed", data, true);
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
    if (context == null) return;
    JSONObject root = readUnifiedState(context);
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
  }

  public static void updateSnoozeInPayload(Context context, String alarmId, long snoozeTargetMs) {
    if (context == null || alarmId == null || alarmId.isEmpty()) return;
    JSONObject root = readUnifiedState(context);
    JSONArray alarms = root.optJSONArray("alarms");
    if (alarms == null) return;
    long now = System.currentTimeMillis();
    try {
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a != null && alarmId.equals(a.optString("id", ""))) {
          String sid = extractSoundId(a);
          a.put("enabled", true);
          a.put("ringing", false);
          a.put("snoozeTarget", snoozeTargetMs);
          a.put("soundId", sid);
          a.put("sound", sid);
          a.put("updatedAt", now);
          root.put("updatedAt", now);
          break;
        }
      }
      writeUnifiedState(context, root.toString());
    } catch (JSONException ignored) {}
  }

  public static void markAlarmRinging(Context context, String alarmId) {
    if (context == null || alarmId == null || alarmId.isEmpty()) return;
    JSONObject root = readUnifiedState(context);
    JSONArray alarms = root.optJSONArray("alarms");
    if (alarms == null) return;
    long now = System.currentTimeMillis();
    try {
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a == null || !alarmId.equals(a.optString("id", ""))) continue;
        long snooze = extractTimestampMs(a, "snoozeTarget");
        if (snooze > 0L && snooze <= now + 5000L) {
          a.put("snoozeTarget", JSONObject.NULL);
        }
        a.put("lastFired", now);
        a.put("updatedAt", now);
        if (isOneShotFlagActive(a)) {
          a.put("ringing", true);
        }
        break;
      }
      root.put("updatedAt", now);
      writeUnifiedState(context, root.toString());
    } catch (JSONException ignored) {}
  }

  public static void markOneShotAfterTrigger(Context context, String alarmId) {
    if (context == null || alarmId == null || alarmId.isEmpty()) return;
    JSONObject root = readUnifiedState(context);
    JSONArray alarms = root.optJSONArray("alarms");
    if (alarms == null) return;
    long now = System.currentTimeMillis();
    try {
      JSONArray remaining = new JSONArray();
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject a = alarms.optJSONObject(i);
        if (a == null) continue;
        if (alarmId.equals(a.optString("id", ""))) {
          boolean oneShotActive = isOneShotFlagActive(a);
          long snooze = extractTimestampMs(a, "snoozeTarget");
          if (snooze > 0L && snooze <= now + 5000L) {
            a.put("snoozeTarget", JSONObject.NULL);
            if (oneShotActive) {
              continue;
            }
          } else if (oneShotActive) {
            continue;
          }
          a.put("ringing", false);
          a.put("lastFired", now);
          a.put("updatedAt", now);
        }
        remaining.put(a);
      }
      root.put("alarms", remaining);
      root.put("updatedAt", now);
      writeUnifiedState(context, root.toString());
    } catch (JSONException ignored) {}
  }

  private static void cancelAll(Context context) {
    JSONObject root = readUnifiedState(context);
    JSONArray alarms = root.optJSONArray("alarms");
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
  }

  public static void scheduleExactAt(Context context, String alarmId, long triggerAtMs) {
    if (context == null || alarmId == null || alarmId.isEmpty()) return;
    AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    if (am == null) return;
    PendingIntent pi = buildPendingIntent(context, alarmId, PendingIntent.FLAG_UPDATE_CURRENT);
    if (pi == null) return;

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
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

  public static Intent buildMinimalLaunchIntent(Context context, String alarmId, boolean fromOutside) {
    boolean dedicatedOneShot = false;
    if (context != null && alarmId != null && !alarmId.isEmpty()) {
      JSONObject found = findAlarmById(context, alarmId);
      if (found != null) {
        dedicatedOneShot = isDedicatedOneShotOrCalendar(found);
      }
    }
    Intent launch = new Intent(context, MainActivity.class);
    launch.addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK
            | Intent.FLAG_ACTIVITY_CLEAR_TOP
            | Intent.FLAG_ACTIVITY_SINGLE_TOP
    );
    if (alarmId != null && !alarmId.isEmpty()) {
      launch.putExtra("alarm_id", alarmId);
    }
    launch.putExtra("from_outside", fromOutside);
    launch.putExtra("from_alarm_notification", fromOutside);
    launch.putExtra("minimal_fallback", fromOutside && !dedicatedOneShot);
    launch.putExtra("oneshot_dedicated", dedicatedOneShot);
    return launch;
  }

  public static PendingIntent buildShowPendingIntent(Context context, String alarmId) {
    Intent show = buildMinimalLaunchIntent(context, alarmId, true);
    return PendingIntent.getActivity(
        context,
        Objects.hashCode("show_" + alarmId),
        show,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
    );
  }

  private static PendingIntent buildPendingIntent(Context context, String alarmId, int extraFlags) {
    if (context == null || alarmId == null || alarmId.isEmpty()) return null;
    Intent intent = new Intent(context, AlarmReceiver.class);
    intent.putExtra("alarm_id", alarmId);
    int flags = extraFlags | PendingIntent.FLAG_IMMUTABLE;
    return PendingIntent.getBroadcast(context, Objects.hashCode(alarmId), intent, flags);
  }

  private static long parseCalendarDateMs(String calDateStr, int hour, int minute) {
    if (calDateStr == null) return 0L;
    String[] parts = calDateStr.trim().split("-");
    if (parts.length != 3) return 0L;
    try {
      int year = Integer.parseInt(parts[0]);
      int month = Integer.parseInt(parts[1]) - 1;
      int day = Integer.parseInt(parts[2]);
      Calendar cal = Calendar.getInstance();
      cal.setLenient(false);
      cal.set(year, month, day, hour, minute, 0);
      cal.set(Calendar.MILLISECOND, 0);
      return cal.getTimeInMillis();
    } catch (Exception ignored) {
      return 0L;
    }
  }

  private static long computeNextTriggerMs(JSONObject alarm, long nowMs) {
    long snooze = extractTimestampMs(alarm, "snoozeTarget");
    if (snooze > nowMs) return snooze;
    JSONArray days = alarm.optJSONArray("days");
    int hour = alarm.optInt("hour", 0);
    int minute = alarm.optInt("minute", 0);

    if (days == null || days.length() == 0) {
      String calDateStr = alarm.optString("calendarDate", "");
      if (calDateStr != null && !calDateStr.trim().isEmpty()) {
        long calMs = parseCalendarDateMs(calDateStr, hour, minute);
        return calMs > nowMs ? calMs : 0L;
      }
      long explicitTrigger = extractTimestampMs(alarm, "triggerAt");
      if (explicitTrigger > nowMs) return explicitTrigger;
      Calendar cal = Calendar.getInstance();
      cal.setTimeInMillis(nowMs);
      cal.set(Calendar.HOUR_OF_DAY, hour);
      cal.set(Calendar.MINUTE, minute);
      cal.set(Calendar.SECOND, 0);
      cal.set(Calendar.MILLISECOND, 0);
      if (cal.getTimeInMillis() <= nowMs) cal.add(Calendar.DAY_OF_YEAR, 1);
      return cal.getTimeInMillis();
    }

    long best = Long.MAX_VALUE;
    for (int offset = 0; offset <= 7; offset++) {
      Calendar cal = Calendar.getInstance();
      cal.setTimeInMillis(nowMs);
      cal.add(Calendar.DAY_OF_YEAR, offset);
      cal.set(Calendar.HOUR_OF_DAY, hour);
      cal.set(Calendar.MINUTE, minute);
      cal.set(Calendar.SECOND, 0);
      cal.set(Calendar.MILLISECOND, 0);
      long t = cal.getTimeInMillis();
      if (t <= nowMs) continue;
      int jsDay = cal.get(Calendar.DAY_OF_WEEK) - 1;
      for (int dIdx = 0; dIdx < days.length(); dIdx++) {
        if (days.optInt(dIdx, -1) == jsDay && t < best) {
          best = t;
        }
      }
    }
    return best == Long.MAX_VALUE ? 0L : best;
  }

  private static String copySoundToInternalStorage(Context context, Uri sourceUri, String displayName) {
    if (context == null || sourceUri == null) return sourceUri != null ? sourceUri.toString() : "";
    try {
      File dir = new File(context.getFilesDir(), CUSTOM_SOUNDS_DIR);
      if (!dir.exists() && !dir.mkdirs()) {
        return sourceUri.toString();
      }
      String safeName = (displayName != null ? displayName : "sound")
          .replaceAll("[^a-zA-Z0-9._-]", "_");
      if (safeName.isEmpty()) safeName = "sound";
      File outFile = new File(dir, System.currentTimeMillis() + "_" + safeName);

      try (InputStream in = context.getContentResolver().openInputStream(sourceUri);
           OutputStream out = new FileOutputStream(outFile, false)) {
        if (in == null) return sourceUri.toString();
        byte[] buf = new byte[8192];
        int len;
        while ((len = in.read(buf)) > 0) {
          out.write(buf, 0, len);
        }
        out.flush();
      }
      return Uri.fromFile(outFile).toString();
    } catch (Exception ignored) {
      return sourceUri.toString();
    }
  }

  @PluginMethod
  public void pickDeviceSound(PluginCall call) {
    Context ctx = getContext();
    if (ctx == null) {
      JSObject err = new JSObject();
      err.put("picked", false);
      err.put("cancelled", true);
      call.resolve(err);
      return;
    }
    try {
      Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
      intent.addCategory(Intent.CATEGORY_OPENABLE);
      intent.setType("audio/*");
      intent.addFlags(
          Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
      );
      startActivityForResult(call, intent, "onDeviceSoundPicked");
    } catch (Exception e) {
      try {
        Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
        fallback.addCategory(Intent.CATEGORY_OPENABLE);
        fallback.setType("audio/*");
        fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(call, fallback, "onDeviceSoundPicked");
      } catch (Exception ignored) {
        JSObject err = new JSObject();
        err.put("picked", false);
        err.put("cancelled", true);
        call.resolve(err);
      }
    }
  }

  @ActivityCallback
  private void onDeviceSoundPicked(PluginCall call, ActivityResult result) {
    if (call == null) return;
    JSObject ret = new JSObject();
    Intent data = result != null ? result.getData() : null;
    Uri uri = (result != null && result.getResultCode() == Activity.RESULT_OK && data != null)
        ? data.getData()
        : null;

    if (uri == null) {
      ret.put("picked", false);
      ret.put("cancelled", true);
      call.resolve(ret);
      return;
    }

    Context ctx = getContext();
    if (ctx != null) {
      int takeFlags = data.getFlags()
          & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
      if ((takeFlags & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) {
        takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
      }
      try {
        ctx.getContentResolver().takePersistableUriPermission(uri, takeFlags);
      } catch (Exception ignored) {}
    }

    String displayName = resolveDisplayName(ctx, uri);
    String storedUri = copySoundToInternalStorage(ctx, uri, displayName);
    ret.put("picked", true);
    ret.put("cancelled", false);
    ret.put("uri", storedUri);
    ret.put("customSoundUri", storedUri);
    ret.put("name", displayName);
    ret.put("customSoundName", displayName);
    call.resolve(ret);
  }

  private static String resolveDisplayName(Context context, Uri uri) {
    if (context == null || uri == null) return "Nhạc trên thiết bị";
    ContentResolver cr = context.getContentResolver();
    try (Cursor cursor = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (cursor != null && cursor.moveToFirst()) {
        int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
        if (idx >= 0) {
          String name = cursor.getString(idx);
          if (name != null && !name.trim().isEmpty()) {
            return name.trim();
          }
        }
      }
    } catch (Exception ignored) {}

    String lastSeg = uri.getLastPathSegment();
    if (lastSeg != null && !lastSeg.trim().isEmpty()) {
      int slash = lastSeg.lastIndexOf('/');
      return (slash >= 0 ? lastSeg.substring(slash + 1) : lastSeg).trim();
    }
    return "Nhạc trên thiết bị";
  }

  @PluginMethod
  public void sync(PluginCall call) {
    JSObject data = call.getData();
    Context ctx = getContext();
    if (data != null && ctx != null) {
      cancelAll(ctx);
      writeUnifiedState(ctx, preserveRingingAlarms(ctx, data.toString()));
      rescheduleAll(ctx);
    }
    JSObject ret = new JSObject();
    ret.put("exact", ctx != null && canScheduleExact(ctx));
    call.resolve(ret);
  }

  @PluginMethod
  public void getAlarms(PluginCall call) {
    Context ctx = getContext();
    JSONObject root = readUnifiedState(ctx);
    JSObject ret = new JSObject();
    ret.put("alarms", new JSArray());
    ret.put("updatedAt", 0);
    JSONArray arr = root.optJSONArray("alarms");
    if (arr != null) {
      try {
        ret.put("alarms", new JSArray(arr.toString()));
      } catch (JSONException ignored) {}
    }
    ret.put("updatedAt", extractTimestampMs(root, "updatedAt"));
    call.resolve(ret);
  }

  @PluginMethod
  public void dismiss(PluginCall call) {
    String id = call.getString("id", "");
    Context ctx = getContext();
    if (ctx != null) {
      if (id != null && !id.isEmpty()) {
        clearSnoozeForAlarm(ctx, id);
        markOneShotAfterTrigger(ctx, id);
      } else {
        clearSnoozeForAlarm(ctx, null);
      }
      rescheduleAll(ctx);
      notifyAlarmStopped(ctx, id);
    }
    call.resolve();
  }

  @PluginMethod
  public void snooze(PluginCall call) {
    String id = call.getString("id", "");
    Long rawSnooze = call.getLong("snoozeTarget");
    long snoozeTarget = rawSnooze != null ? rawSnooze : 0L;
    int rawMinutes = call.getInt("minutes", 5);
    int minutes = Math.min(30, Math.max(5, rawMinutes));
    long targetMs = snoozeTarget > 0 ? snoozeTarget : System.currentTimeMillis() + minutes * 60000L;
    Context ctx = getContext();
    if (ctx != null) {
      if (id != null && !id.isEmpty()) {
        JSONObject found = findAlarmById(ctx, id);
        if (found != null && isDedicatedOneShotOrCalendar(found)) {
          markOneShotAfterTrigger(ctx, id);
          rescheduleAll(ctx);
          notifyAlarmStopped(ctx, id);
          call.resolve();
          return;
        }
      }
      updateSnoozeInPayload(ctx, id, targetMs);
      scheduleExactAt(ctx, id, targetMs);
      notifyAlarmStopped(ctx, id);
    }
    call.resolve();
  }

  @PluginMethod
  public void openMinimalAlarm(PluginCall call) {
    String id = call.getString("id", "");
    Context ctx = getContext();
    if (ctx != null) {
      setPendingMinimalAlarm(ctx, id, true);
      Intent intent = buildMinimalLaunchIntent(ctx, id, true);
      try {
        ctx.startActivity(intent);
      } catch (Exception ignored) {}
    }
    call.resolve();
  }

  @PluginMethod
  public void getRingingAlarm(PluginCall call) {
    Context ctx = getContext();
    JSObject ret = new JSObject();
    ret.put("fromOutside", false);
    ret.put("pendingMinimal", false);
    ret.put("ringing", false);
    if (ctx != null) {
      SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
      String ringingId = prefs.getString(KEY_RINGING_ID, null);
      boolean fromOutside = prefs.getBoolean(KEY_FROM_OUTSIDE, false);
      boolean pendingMinimal = prefs.getBoolean(KEY_PENDING_MINIMAL, false);
      boolean isActuallyRinging = AlarmSoundService.isAlarmRunning();

      JSONObject root = readUnifiedState(ctx);
      JSONObject settings = root.optJSONObject("settings");
      int snoozeMins = settings != null ? Math.min(30, Math.max(5, settings.optInt("snoozeMinutes", 5))) : 5;
      ret.put("snoozeMinutes", snoozeMins);

      if (!isActuallyRinging && !pendingMinimal) {
        if (ringingId != null || fromOutside) {
          prefs.edit()
              .remove(KEY_RINGING_ID)
              .putBoolean(KEY_FROM_OUTSIDE, false)
              .putBoolean(KEY_PENDING_MINIMAL, false)
              .apply();
        }
        call.resolve(ret);
        return;
      }

      ret.put("fromOutside", fromOutside);
      ret.put("pendingMinimal", pendingMinimal);
      ret.put("ringing", isActuallyRinging);

      if (ringingId != null && !ringingId.isEmpty()) {
        JSONObject found = findAlarmById(ctx, ringingId);
        JSObject alarmObj = new JSObject();
        alarmObj.put("id", ringingId);
        if (found != null) {
          String sid = extractSoundId(found);
          String customUri = extractCustomSoundUri(found);
          String customName = extractCustomSoundName(found);
          int h = found.optInt("hour", 0);
          int m = found.optInt("minute", 0);
          boolean dedicatedOneShot = isDedicatedOneShotOrCalendar(found);
          alarmObj.put("hour", h);
          alarmObj.put("minute", m);
          alarmObj.put("label", found.optString("label", ""));
          alarmObj.put("soundId", sid);
          alarmObj.put("sound", sid);
          alarmObj.put("isOneShotOnly", dedicatedOneShot);
          alarmObj.put("oneShotEnabled", dedicatedOneShot);
          String calDate = found.optString("calendarDate", "");
          if (!calDate.isEmpty()) {
            alarmObj.put("calendarDate", calDate);
          }
          JSONArray daysArr = found.optJSONArray("days");
          if (daysArr != null) {
            try {
              alarmObj.put("days", new JSArray(daysArr.toString()));
            } catch (JSONException ignored) {}
          }
          if (!customUri.isEmpty()) {
            alarmObj.put("customSoundUri", customUri);
          }
          if (!customName.isEmpty()) {
            alarmObj.put("customSoundName", customName);
          }
          ret.put("timeText", String.format(Locale.US, "%02d:%02d", h, m));
          ret.put("soundName", !customName.isEmpty() ? customName : sid);
        }
        ret.put("alarm", alarmObj);
      }
    }
    call.resolve(ret);
  }

  @PluginMethod
  public void openExactAlarmSettings(PluginCall call) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && getContext() != null) {
      Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
      intent.setData(Uri.parse("package:" + getContext().getPackageName()));
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      getContext().startActivity(intent);
    }
    call.resolve();
  }
}
