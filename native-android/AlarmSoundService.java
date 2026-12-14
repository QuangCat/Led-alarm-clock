package com.quangcat.ledalarmclock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import org.json.JSONArray;
import org.json.JSONObject;

public class AlarmSoundService extends Service {
  public static final String CHANNEL_ID = "led_alarm_clock_channel_v2";
  public static final int NOTIFICATION_ID = 7001;

  public static final String ACTION_START = "com.quangcat.ledalarmclock.action.START_ALARM";
  public static final String ACTION_STOP = "com.quangcat.ledalarmclock.action.STOP_ALARM";
  public static final String ACTION_DISMISS = "com.quangcat.ledalarmclock.action.DISMISS_ALARM";
  public static final String ACTION_SNOOZE = "com.quangcat.ledalarmclock.action.SNOOZE_ALARM";

  private static volatile boolean isRunning = false;
  private static volatile String activeAlarmId = null;

  private final Handler mainHandler = new Handler(Looper.getMainLooper());
  private MediaPlayer mediaPlayer;
  private Vibrator vibrator;
  private boolean vibrationActive = false;
  private String currentAlarmId;
  private String currentSoundId = AlarmSchedulerPlugin.DEFAULT_SOUND_ID;
  private String currentCustomSoundUri = "";
  private String currentCustomSoundName = "";
  private String currentLabel = "";
  private int currentVolume = 80;
  private boolean currentVibrate = true;
  private int currentSnoozeMinutes = 5;
  private boolean currentDedicatedOneShot = false;

  public static boolean isAlarmRunning() {
    return isRunning;
  }

  public static String getActiveAlarmId() {
    return activeAlarmId;
  }

  private static int clampSnoozeMinutes(int rawMinutes) {
    return Math.min(30, Math.max(5, rawMinutes));
  }

  private static String getFriendlySoundLabel(String soundId) {
    String normalized = AlarmSchedulerPlugin.normalizeSoundId(soundId);
    if ("led_alam".equals(normalized)) return "LED Alam";
    if ("beep".equals(normalized)) return "Tiếng Bíp Tiêu Chuẩn";
    if ("chime".equals(normalized)) return "Chuông Kép Điện Tử";
    if ("pulse".equals(normalized)) return "Nhịp Nhanh Khẩn Cấp";
    if ("classic".equals(normalized)) return "Sóng Vuông Cổ Điển";
    return normalized;
  }

  public static void startAlarm(Context context, String alarmId, boolean fromOutside) {
    if (context == null) return;
    Intent intent = new Intent(context, AlarmSoundService.class);
    intent.setAction(ACTION_START);
    if (alarmId != null && !alarmId.isEmpty()) {
      intent.putExtra("alarm_id", alarmId);
    }
    intent.putExtra("from_outside", fromOutside);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      context.startForegroundService(intent);
    } else {
      context.startService(intent);
    }
  }

  public static void stopAlarm(Context context) {
    if (context == null) return;
    isRunning = false;
    activeAlarmId = null;
    Intent intent = new Intent(context, AlarmSoundService.class);
    intent.setAction(ACTION_STOP);
    try {
      context.stopService(intent);
    } catch (Exception ignored) {}
  }

  @Override
  public void onCreate() {
    super.onCreate();
    ensureNotificationChannel();
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    String action = intent != null ? intent.getAction() : null;
    String intentAlarmId = intent != null ? intent.getStringExtra("alarm_id") : null;
    boolean fromOutside = intent != null && intent.getBooleanExtra("from_outside", false);

    if (ACTION_STOP.equals(action)) {
      isRunning = false;
      activeAlarmId = null;
      stopPlaybackAndVibration();
      stopForeground(true);
      stopSelfResult(startId);
      return START_NOT_STICKY;
    }

    if (ACTION_DISMISS.equals(action)) {
      String targetId = (intentAlarmId != null && !intentAlarmId.isEmpty())
          ? intentAlarmId : currentAlarmId;
      isRunning = false;
      activeAlarmId = null;
      stopPlaybackAndVibration();
      if (targetId != null && !targetId.isEmpty()) {
        AlarmSchedulerPlugin.clearSnoozeForAlarm(this, targetId);
        AlarmSchedulerPlugin.markOneShotAfterTrigger(this, targetId);
      } else {
        AlarmSchedulerPlugin.clearSnoozeForAlarm(this, null);
      }
      AlarmSchedulerPlugin.notifyAlarmStopped(this, targetId);
      stopForeground(true);
      stopSelfResult(startId);
      return START_NOT_STICKY;
    }

    if (ACTION_SNOOZE.equals(action)) {
      String targetId = (intentAlarmId != null && !intentAlarmId.isEmpty())
          ? intentAlarmId : currentAlarmId;
      loadAlarmAndSettings(targetId);
      isRunning = false;
      activeAlarmId = null;
      stopPlaybackAndVibration();
      if (currentDedicatedOneShot) {
        if (targetId != null && !targetId.isEmpty()) {
          AlarmSchedulerPlugin.clearSnoozeForAlarm(this, targetId);
          AlarmSchedulerPlugin.markOneShotAfterTrigger(this, targetId);
        }
        AlarmSchedulerPlugin.notifyAlarmStopped(this, targetId);
        stopForeground(true);
        stopSelfResult(startId);
        return START_NOT_STICKY;
      }
      int safeMinutes = clampSnoozeMinutes(currentSnoozeMinutes);
      long targetMs = System.currentTimeMillis() + safeMinutes * 60000L;
      if (targetId != null && !targetId.isEmpty()) {
        AlarmSchedulerPlugin.updateSnoozeInPayload(this, targetId, targetMs);
        AlarmSchedulerPlugin.scheduleExactAt(this, targetId, targetMs);
        AlarmSchedulerPlugin.notifyAlarmSnoozed(this, targetId, targetMs, safeMinutes);
      }
      stopForeground(true);
      stopSelfResult(startId);
      return START_NOT_STICKY;
    }

    loadAlarmAndSettings(intentAlarmId);
    isRunning = true;
    activeAlarmId = currentAlarmId;

    Notification notification = buildNotification(fromOutside);
    try {
      startForeground(NOTIFICATION_ID, notification);
    } catch (Exception ignored) {}

    AlarmSchedulerPlugin.notifyAlarmRinging(this, currentAlarmId, fromOutside);
    startPlaybackAndVibration();

    if (fromOutside) {
      AlarmSchedulerPlugin.setPendingMinimalAlarm(this, currentAlarmId, !currentDedicatedOneShot);
      mainHandler.postDelayed(() -> {
        if (!isRunning) return;
        try {
          Intent launch = AlarmSchedulerPlugin.buildMinimalLaunchIntent(this, currentAlarmId, true);
          startActivity(launch);
        } catch (Exception ignored) {}
      }, 150L);
    }

    return START_NOT_STICKY;
  }

  private void loadAlarmAndSettings(String requestedId) {
    currentAlarmId = (requestedId != null && !requestedId.isEmpty()) ? requestedId : "alarm_default";
    currentSoundId = AlarmSchedulerPlugin.DEFAULT_SOUND_ID;
    currentCustomSoundUri = "";
    currentCustomSoundName = "";
    currentLabel = "";
    currentVolume = 80;
    currentVibrate = true;
    currentSnoozeMinutes = 5;
    currentDedicatedOneShot = false;

    JSONObject root = AlarmSchedulerPlugin.readUnifiedState(this);
    JSONObject settings = root.optJSONObject("settings");
    if (settings != null) {
      currentVolume = Math.max(10, Math.min(100, settings.optInt("volume", 80)));
      currentVibrate = settings.optBoolean("vibrate", true);
      currentSnoozeMinutes = clampSnoozeMinutes(settings.optInt("snoozeMinutes", 5));
    }

    JSONArray alarms = root.optJSONArray("alarms");
    JSONObject matched = null;
    if (alarms != null && requestedId != null && !requestedId.isEmpty()) {
      for (int i = 0; i < alarms.length(); i++) {
        JSONObject item = alarms.optJSONObject(i);
        if (item != null && requestedId.equals(item.optString("id", ""))) {
          matched = item;
          break;
        }
      }
    }
    if (matched != null) {
      currentAlarmId = matched.optString("id", currentAlarmId);
      currentSoundId = AlarmSchedulerPlugin.extractSoundId(matched);
      currentCustomSoundUri = AlarmSchedulerPlugin.extractCustomSoundUri(matched);
      currentCustomSoundName = AlarmSchedulerPlugin.extractCustomSoundName(matched);
      currentLabel = matched.optString("label", "");
      currentDedicatedOneShot = AlarmSchedulerPlugin.isDedicatedOneShotOrCalendar(matched);
    }
  }

  private int resolveRawSoundResId(String soundId) {
    String normalized = AlarmSchedulerPlugin.normalizeSoundId(soundId);
    int resId = getResources().getIdentifier(normalized, "raw", getPackageName());
    if (resId != 0) return resId;
    int beepId = getResources().getIdentifier("beep", "raw", getPackageName());
    if (beepId != 0) return beepId;
    return 0;
  }

  private void scheduleLedAlamRamp(MediaPlayer mp, float targetGain, boolean useCustomUri) {
    if (mp == null || useCustomUri || !"led_alam".equals(AlarmSchedulerPlugin.normalizeSoundId(currentSoundId))) {
      return;
    }
    float startGain = Math.max(0.08f, targetGain * 0.25f);
    try {
      mp.setVolume(startGain, startGain);
    } catch (Exception ignored) {}

    int steps = 5;
    long stepDelayMs = 1000L;
    for (int i = 1; i <= steps; i++) {
      final float ratio = 0.25f + (0.75f * i / steps);
      final float nextGain = Math.min(1.0f, targetGain * ratio);
      mainHandler.postDelayed(() -> {
        if (!isRunning || mediaPlayer == null) return;
        try {
          mediaPlayer.setVolume(nextGain, nextGain);
        } catch (Exception ignored) {}
      }, i * stepDelayMs);
    }
  }

  private boolean tryPlayUri(Uri uri, AudioAttributes attrs, float gain, boolean applyLedRamp, boolean useCustomUri) {
    if (uri == null) return false;
    MediaPlayer mp = null;
    try {
      mp = new MediaPlayer();
      mp.setAudioAttributes(attrs);
      mp.setDataSource(this, uri);
      mp.setLooping(true);
      mp.setVolume(gain, gain);
      mp.prepare();
      mp.start();
      mediaPlayer = mp;
      if (applyLedRamp) {
        scheduleLedAlamRamp(mp, gain, useCustomUri);
      }
      return true;
    } catch (Exception ignored) {
      if (mp != null) {
        try {
          if (mp.isPlaying()) mp.stop();
        } catch (Exception ignored2) {}
        try {
          mp.release();
        } catch (Exception ignored2) {}
      }
      return false;
    }
  }

  private void startPlaybackAndVibration() {
    stopPlaybackAndVibration();
    float gain = Math.max(0.05f, Math.min(1.0f, currentVolume / 100.0f));

    AudioAttributes attrs = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build();

    boolean played = false;
    if (currentCustomSoundUri != null && !currentCustomSoundUri.trim().isEmpty()) {
      try {
        played = tryPlayUri(Uri.parse(currentCustomSoundUri.trim()), attrs, gain, false, true);
      } catch (Exception ignored) {
        played = false;
      }
    }

    if (!played) {
      int rawResId = resolveRawSoundResId(currentSoundId);
      Uri fallbackUri = rawResId != 0
          ? Uri.parse("android.resource://" + getPackageName() + "/" + rawResId)
          : android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI;
      tryPlayUri(fallbackUri, attrs, gain, true, false);
    }

    if (currentVibrate) {
      startVibration();
    }
  }

  private void startVibration() {
    try {
      Vibrator vib;
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
        vib = vm != null ? vm.getDefaultVibrator() : null;
      } else {
        vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
      }
      if (vib == null || !vib.hasVibrator()) return;
      vibrator = vib;
      vibrationActive = true;

      long[] pattern = new long[]{0L, 500L, 400L, 500L, 900L};
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vib.vibrate(VibrationEffect.createWaveform(pattern, 0));
      } else {
        vib.vibrate(pattern, 0);
      }
    } catch (Exception ignored) {}
  }

  private void releaseMediaPlayer() {
    if (mediaPlayer != null) {
      try {
        if (mediaPlayer.isPlaying()) mediaPlayer.stop();
      } catch (Exception ignored) {}
      try {
        mediaPlayer.release();
      } catch (Exception ignored) {}
      mediaPlayer = null;
    }
  }

  private void stopPlaybackAndVibration() {
    mainHandler.removeCallbacksAndMessages(null);
    releaseMediaPlayer();
    if (vibrationActive && vibrator != null) {
      try {
        vibrator.cancel();
      } catch (Exception ignored) {}
    }
    vibrationActive = false;
  }

  private Notification buildNotification(boolean fromOutside) {
    Intent openIntent = AlarmSchedulerPlugin.buildMinimalLaunchIntent(this, currentAlarmId, fromOutside);
    PendingIntent contentPi = PendingIntent.getActivity(
        this,
        ("content_" + currentAlarmId).hashCode(),
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
    );

    Intent dismissIntent = new Intent(this, AlarmSoundService.class);
    dismissIntent.setAction(ACTION_DISMISS);
    dismissIntent.putExtra("alarm_id", currentAlarmId);
    PendingIntent dismissPi = PendingIntent.getService(
        this,
        ("dismiss_" + currentAlarmId).hashCode(),
        dismissIntent,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
    );

    String trimmedLabel = (currentLabel != null) ? currentLabel.trim() : "";
    String title = !trimmedLabel.isEmpty() ? trimmedLabel : "Báo thức đang reo";
    String soundDisplay = (currentCustomSoundUri != null && !currentCustomSoundUri.trim().isEmpty())
        ? (!currentCustomSoundName.trim().isEmpty() ? currentCustomSoundName.trim() : "Âm thanh thiết bị")
        : getFriendlySoundLabel(currentSoundId);
    String text = "Âm thanh: " + soundDisplay;

    int smallIcon = getResources().getIdentifier("ic_stat_alarm", "drawable", getPackageName());
    if (smallIcon == 0) {
      smallIcon = android.R.drawable.ic_lock_idle_alarm;
    }

    NotificationCompat.BigTextStyle bigTextStyle = new NotificationCompat.BigTextStyle()
        .bigText(title)
        .setSummaryText(text);

    NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(smallIcon)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(bigTextStyle)
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setOngoing(true)
        .setAutoCancel(false)
        .setContentIntent(contentPi);

    if (!currentDedicatedOneShot) {
      Intent snoozeIntent = new Intent(this, AlarmSoundService.class);
      snoozeIntent.setAction(ACTION_SNOOZE);
      snoozeIntent.putExtra("alarm_id", currentAlarmId);
      PendingIntent snoozePi = PendingIntent.getService(
          this,
          ("snooze_" + currentAlarmId).hashCode(),
          snoozeIntent,
          PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
      );
      builder.addAction(0, "Báo lại " + clampSnoozeMinutes(currentSnoozeMinutes) + "p", snoozePi);
    }

    builder.addAction(0, "Tắt", dismissPi);

    if (fromOutside) {
      builder.setFullScreenIntent(contentPi, true);
    }

    return builder.build();
  }

  private void ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
    NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    if (nm == null) return;
    NotificationChannel existing = nm.getNotificationChannel(CHANNEL_ID);
    if (existing != null) return;

    NotificationChannel channel = new NotificationChannel(
        CHANNEL_ID,
        "Báo thức LED Alarm Clock",
        NotificationManager.IMPORTANCE_HIGH
    );
    channel.setDescription("Thông báo và âm thanh khi báo thức đổ chuông");
    channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
    channel.setSound(null, null);
    channel.enableVibration(false);
    nm.createNotificationChannel(channel);
  }

  @Override
  public void onDestroy() {
    isRunning = false;
    activeAlarmId = null;
    stopPlaybackAndVibration();
    super.onDestroy();
  }

  @Nullable
  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }
}
