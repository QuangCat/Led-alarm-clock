(function () {
  "use strict";

  const STORAGE_KEY = "led_alarm_clock_alarms_v1";
  const SETTINGS_KEY = "led_alarm_clock_settings_v1";
  const PATCH_VERSION = "2026.12.13-alarm-patch-v10";
  const DEFAULT_SNOOZE_MIN = 5;
  const ALLOWED_SNOOZE = [5, 10, 15, 20, 25, 30];
  const ONE_SHOT_FIRE_WINDOW_MS = 2 * 60 * 1000;
  const RINGING_ALIVE_MS = 30 * 60 * 1000;
  let pollTimer = null;

  function normalizeSnoozeMinutes(v) {
    const n = typeof v === "number" && isFinite(v) ? Math.round(v) : Number(v);
    return ALLOWED_SNOOZE.includes(n) ? n : DEFAULT_SNOOZE_MIN;
  }

  function getSavedSnoozeMinutes() {
    try {
      const raw = localStorage.getItem(SETTINGS_KEY);
      if (!raw) return DEFAULT_SNOOZE_MIN;
      const parsed = JSON.parse(raw);
      return normalizeSnoozeMinutes(parsed && parsed.snoozeMinutes);
    } catch (e) {
      return DEFAULT_SNOOZE_MIN;
    }
  }

  function readStoredAlarmById(id) {
    if (!id) return null;
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return null;
      const list = JSON.parse(raw);
      if (!Array.isArray(list)) return null;
      return list.find((a) => a && a.id === id) || null;
    } catch (e) {
      return null;
    }
  }

  function isRepeating(alarm) {
    return Array.isArray(alarm && alarm.days) && alarm.days.length > 0;
  }

  function isOneShot(alarm) {
    return Boolean(alarm && !isRepeating(alarm) && alarm.oneShotEnabled !== false);
  }

  function isDedicatedOneShotOrCalendar(payload) {
    if (!payload || typeof payload !== "object") return false;
    const stored = payload.id ? readStoredAlarmById(String(payload.id)) : null;
    const src = stored ? Object.assign({}, stored, payload) : payload;
    if (Array.isArray(src.days) && src.days.length > 0) return false;
    if (src.isOneShotOnly === true || src.oneShotEnabled === true) return true;
    if (typeof src.calendarDate === "string" && src.calendarDate.trim().length > 0) return true;
    return !Array.isArray(src.days) || src.days.length === 0;
  }

  function isRingingAlive(alarm, nowMs) {
    return Boolean(
      alarm &&
      alarm.ringing === true &&
      typeof alarm.lastFired === "number" &&
      nowMs - alarm.lastFired <= RINGING_ALIVE_MS
    );
  }

  function hasActiveSnooze(alarm, nowMs) {
    return Boolean(
      alarm &&
      alarm.enabled === true &&
      typeof alarm.snoozeTarget === "number" &&
      alarm.snoozeTarget > nowMs
    );
  }

  function parseIsoDate(iso) {
    if (typeof iso !== "string") return null;
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso.trim());
    if (!m) return null;
    const y = Number(m[1]), mo = Number(m[2]), da = Number(m[3]);
    const dt = new Date(y, mo - 1, da, 0, 0, 0, 0);
    if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== da) return null;
    return dt;
  }

  function computeCalendarTriggerMs(calendarDate, hour, minute) {
    const base = parseIsoDate(calendarDate);
    if (!base) return null;
    base.setHours(hour, minute, 0, 0);
    return base.getTime();
  }

  function isOneShotExpired(alarm, nowMs) {
    if (!isOneShot(alarm)) return false;
    if (isRingingAlive(alarm, nowMs)) return false;
    if (hasActiveSnooze(alarm, nowMs)) return false;
    if (!alarm.enabled) return true;
    if (typeof alarm.snoozeTarget === "number" && alarm.snoozeTarget > 0) {
      return alarm.snoozeTarget + ONE_SHOT_FIRE_WINDOW_MS <= nowMs;
    }
    const trig = alarm.calendarDate
      ? computeCalendarTriggerMs(alarm.calendarDate, alarm.hour, alarm.minute)
      : alarm.triggerAt;
    return Boolean(trig && trig + ONE_SHOT_FIRE_WINDOW_MS <= nowMs);
  }

  function purgeExpiredOneShotsLocally(nowMs) {
    const refMs = typeof nowMs === "number" ? nowMs : Date.now();
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return;
      const list = JSON.parse(raw);
      if (!Array.isArray(list)) return;
      const filtered = list.filter((a) => a && !isOneShotExpired(a, refMs));
      if (filtered.length !== list.length) {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(filtered));
      }
    } catch (e) {}
  }

  function getSchedulerPlugin() {
    const cap = window.Capacitor;
    if (!cap || typeof cap.isNativePlatform !== "function" || !cap.isNativePlatform()) return null;
    if (cap.Plugins && cap.Plugins.AlarmScheduler) return cap.Plugins.AlarmScheduler;
    if (typeof cap.registerPlugin === "function") {
      try { return cap.registerPlugin("AlarmScheduler"); } catch (e) { return null; }
    }
    return null;
  }

  function ensureDeviceSoundPickersVisible() {
    ["btn-pick-device-sound", "cal-pick-device-sound", "oneshot-pick-device-sound"].forEach((id) => {
      const btn = document.getElementById(id);
      if (btn) {
        btn.style.display = "";
        btn.disabled = false;
      }
    });
  }

  function formatSoundLine(rawSound) {
    const clean = String(rawSound || "Tiếng Bíp Tiêu Chuẩn").replace(/^Âm thanh:\s*/i, "").trim();
    return "Âm thanh: " + (clean || "Tiếng Bíp Tiêu Chuẩn");
  }

  function syncMinimalScreenFromPayload(payload) {
    if (!payload || typeof payload !== "object") return;
    if (isDedicatedOneShotOrCalendar(payload)) {
      const minScreen = document.getElementById("minimal-alarm-screen");
      if (minScreen) minScreen.classList.remove("active");
      const osScreen = document.getElementById("oneshot-led-screen");
      if (osScreen) {
        const tEl = document.getElementById("osrTimeText");
        const lEl = document.getElementById("osrLabelText");
        const sEl = document.getElementById("osrSoundText");
        if (tEl && payload.timeText) tEl.textContent = String(payload.timeText);
        if (lEl && payload.label && String(payload.label).trim()) lEl.textContent = String(payload.label).trim();
        if (sEl) sEl.textContent = formatSoundLine(payload.soundName || payload.soundId || payload.sound);
        osScreen.classList.add("active");
      }
      return;
    }

    const screen = document.getElementById("minimal-alarm-screen");
    if (!screen) return;

    if (payload.id && window.__ledAlarmBridge && typeof window.__ledAlarmBridge.setRingingId === "function") {
      window.__ledAlarmBridge.setRingingId(String(payload.id));
    }

    const timeEl = document.getElementById("alarmTimeText");
    const labelEl = document.getElementById("alarmLabelText");
    const soundEl = document.getElementById("alarmSoundText");
    const snoozeBtn = document.getElementById("btnSnooze5");

    if (timeEl && payload.timeText) {
      timeEl.textContent = String(payload.timeText);
    }
    if (labelEl) {
      const lbl = (payload.label && String(payload.label).trim()) || "Báo thức";
      labelEl.textContent = lbl;
    }
    if (soundEl) {
      soundEl.textContent = formatSoundLine(payload.soundName || payload.soundId || payload.sound);
    }
    if (snoozeBtn) {
      const savedMins = getSavedSnoozeMinutes();
      const hasExplicit = payload.snoozeMinutes !== undefined && payload.snoozeMinutes !== null && payload.snoozeMinutes !== "";
      const mins = hasExplicit ? normalizeSnoozeMinutes(payload.snoozeMinutes) : savedMins;
      snoozeBtn.textContent = `Báo lại ${mins} phút`;
    }

    document.querySelectorAll(".screen.active").forEach((el) => {
      if (el.id !== "minimal-alarm-screen") el.classList.remove("active");
    });
    ["calendar-overlay", "oneshot-overlay"].forEach((id) => {
      const ov = document.getElementById(id);
      if (ov) ov.classList.remove("active");
    });

    screen.classList.add("active");
  }

  async function pollNativeRingingState() {
    if (document.visibilityState !== "visible") return;
    purgeExpiredOneShotsLocally(Date.now());
    ensureDeviceSoundPickersVisible();
    const p = getSchedulerPlugin();
    if (!p || typeof p.getRingingAlarm !== "function") return;
    try {
      const res = await p.getRingingAlarm();
      if (res && res.alarm && res.alarm.id) {
        const merged = Object.assign({}, res.alarm, {
          timeText: res.timeText,
          soundName: res.soundName,
          snoozeMinutes: res.snoozeMinutes
        });
        syncMinimalScreenFromPayload(merged);
      }
    } catch (e) {}
  }

  function startPolling() {
    if (pollTimer) return;
    pollTimer = setInterval(pollNativeRingingState, 3000);
  }

  function stopPolling() {
    if (!pollTimer) return;
    clearInterval(pollTimer);
    pollTimer = null;
  }

  function initPatch() {
    window.__ledAlarmPatchVersion = PATCH_VERSION;
    purgeExpiredOneShotsLocally(Date.now());
    ensureDeviceSoundPickersVisible();
    pollNativeRingingState();
    startPolling();

    document.addEventListener("visibilitychange", () => {
      if (document.visibilityState === "visible") {
        ensureDeviceSoundPickersVisible();
        pollNativeRingingState();
        startPolling();
      } else {
        stopPolling();
      }
    });
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initPatch);
  } else {
    initPatch();
  }
})();
