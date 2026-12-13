(function () {
  "use strict";

  const STORAGE_KEY = "led_alarm_clock_alarms_v1";
  const META_KEY = "led_alarm_clock_meta_v1";
  const PATCH_VERSION = "2026.12.13-alarm-patch-v5";
  const DEFAULT_SNOOZE_MIN = 5;
  const ALLOWED_SNOOZE = [5, 10, 15, 20, 25, 30];

  function normalizeSnoozeMinutes(v) {
    const n = typeof v === "number" && isFinite(v) ? Math.round(v) : Number(v);
    return ALLOWED_SNOOZE.includes(n) ? n : DEFAULT_SNOOZE_MIN;
  }

  function isRepeating(alarm) {
    return Array.isArray(alarm && alarm.days) && alarm.days.length > 0;
  }

  function isOneShot(alarm) {
    return Boolean(alarm && !isRepeating(alarm) && alarm.oneShotEnabled !== false);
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
    if (!alarm.enabled) return true;
    if (typeof alarm.snoozeTarget === "number" && alarm.snoozeTarget > 0) {
      return alarm.snoozeTarget <= nowMs;
    }
    const trig = alarm.calendarDate
      ? computeCalendarTriggerMs(alarm.calendarDate, alarm.hour, alarm.minute)
      : alarm.triggerAt;
    return Boolean(trig && trig <= nowMs);
  }

  function purgeExpiredOneShotsInStorage(nowMs) {
    const refMs = typeof nowMs === "number" ? nowMs : Date.now();
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return false;
      const list = JSON.parse(raw);
      if (!Array.isArray(list)) return false;
      const filtered = list.filter((a) => a && !isOneShotExpired(a, refMs));
      if (filtered.length !== list.length) {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(filtered));
        localStorage.setItem(META_KEY, JSON.stringify({ localUpdatedAt: Date.now() }));
        if (window.__ledAlarmBridge && typeof window.__ledAlarmBridge.purgeAndSync === "function") {
          window.__ledAlarmBridge.purgeAndSync();
        }
        return true;
      }
    } catch (e) {}
    return false;
  }

  function removeOneShotByIdInStorage(alarmId) {
    if (!alarmId) return;
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return;
      const list = JSON.parse(raw);
      if (!Array.isArray(list)) return;
      const filtered = list.filter((a) => {
        if (!a) return false;
        if (a.id !== alarmId) return true;
        return !isOneShot(a);
      });
      if (filtered.length !== list.length) {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(filtered));
        localStorage.setItem(META_KEY, JSON.stringify({ localUpdatedAt: Date.now() }));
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
    ["btn-pick-device-sound", "cal-pick-device-sound"].forEach((id) => {
      const btn = document.getElementById(id);
      if (btn) {
        btn.style.display = "";
        btn.disabled = false;
      }
    });
  }

  function enforceOneWaySwitches() {
    const quickSw = document.getElementById("quick-alarm-switch");
    if (quickSw && !quickSw.checked) {
      quickSw.dataset.onewayGuard = "1";
    }
    const calSw = document.getElementById("cal-saved-switch");
    if (calSw && !calSw.checked) {
      calSw.dataset.onewayGuard = "1";
    }
  }

  function forceStopRingingAudio() {
    try {
      const audios = document.querySelectorAll("audio");
      audios.forEach((a) => {
        try { a.pause(); a.currentTime = 0; } catch (e) {}
      });
      if ("vibrate" in navigator) {
        navigator.vibrate(0);
      }
    } catch (e) {}
  }

  function syncMinimalScreenFromPayload(payload) {
    if (!payload || typeof payload !== "object") return;
    const screen = document.getElementById("minimal-alarm-screen");
    if (!screen) return;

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
      const snd = (payload.soundName || payload.soundId || payload.sound || "Tiếng Bíp Tiêu Chuẩn");
      soundEl.textContent = "Âm thanh: " + String(snd);
    }
    if (snoozeBtn) {
      const mins = normalizeSnoozeMinutes(payload.snoozeMinutes);
      snoozeBtn.textContent = `Báo lại ${mins} phút`;
    }

    document.querySelectorAll(".screen.active").forEach((el) => {
      if (el.id !== "minimal-alarm-screen") el.classList.remove("active");
    });
    const calOverlay = document.getElementById("calendar-overlay");
    if (calOverlay) calOverlay.classList.remove("active");

    screen.classList.add("active");
  }

  async function dismissActiveAlarm() {
    forceStopRingingAudio();
    const p = getSchedulerPlugin();
    let alarmId = "";
    try {
      if (p && typeof p.getRingingAlarm === "function") {
        const cur = await p.getRingingAlarm();
        if (cur && cur.alarm && cur.alarm.id) alarmId = String(cur.alarm.id);
      }
    } catch (e) {}

    if (p && typeof p.dismiss === "function") {
      try {
        await p.dismiss({ id: alarmId });
      } catch (e) {}
    }

    if (alarmId) {
      removeOneShotByIdInStorage(alarmId);
    }

    if (window.__ledAlarmBridge && typeof window.__ledAlarmBridge.dismissAlarmById === "function") {
      window.__ledAlarmBridge.dismissAlarmById(alarmId);
    } else {
      const screen = document.getElementById("minimal-alarm-screen");
      if (screen) screen.classList.remove("active");
    }
  }

  async function snoozeActiveAlarm() {
    forceStopRingingAudio();
    const p = getSchedulerPlugin();
    let alarmId = "";
    let snoozeMin = DEFAULT_SNOOZE_MIN;
    try {
      if (p && typeof p.getRingingAlarm === "function") {
        const cur = await p.getRingingAlarm();
        if (cur && cur.alarm && cur.alarm.id) alarmId = String(cur.alarm.id);
        if (cur && cur.snoozeMinutes) snoozeMin = normalizeSnoozeMinutes(cur.snoozeMinutes);
      }
    } catch (e) {}

    if (p && typeof p.snooze === "function") {
      try {
        await p.snooze({ id: alarmId, minutes: snoozeMin });
      } catch (e) {}
    }

    if (window.__ledAlarmBridge && typeof window.__ledAlarmBridge.snoozeAlarmById === "function") {
      window.__ledAlarmBridge.snoozeAlarmById(alarmId, snoozeMin);
    } else {
      const screen = document.getElementById("minimal-alarm-screen");
      if (screen) screen.classList.remove("active");
    }
  }

  function bindPatchControls() {
    const btnDismiss = document.getElementById("btnDismiss");
    if (btnDismiss && !btnDismiss.dataset.patchBound) {
      btnDismiss.dataset.patchBound = "1";
      btnDismiss.addEventListener("click", () => {
        dismissActiveAlarm();
      }, false);
    }

    const btnSnooze = document.getElementById("btnSnooze5");
    if (btnSnooze && !btnSnooze.dataset.patchBound) {
      btnSnooze.dataset.patchBound = "1";
      btnSnooze.addEventListener("click", () => {
        snoozeActiveAlarm();
      }, false);
    }
  }

  async function pollNativeRingingState() {
    purgeExpiredOneShotsInStorage(Date.now());
    ensureDeviceSoundPickersVisible();
    enforceOneWaySwitches();
    const p = getSchedulerPlugin();
    if (!p || typeof p.getRingingAlarm !== "function") return;
    try {
      const res = await p.getRingingAlarm();
      if (res && res.alarm && res.alarm.id) {
        syncMinimalScreenFromPayload({
          id: res.alarm.id,
          timeText: res.timeText,
          label: res.alarm.label,
          soundId: res.alarm.soundId || res.alarm.sound,
          soundName: res.soundName,
          snoozeMinutes: res.snoozeMinutes
        });
      }
    } catch (e) {}
  }

  function initPatch() {
    window.__ledAlarmPatchVersion = PATCH_VERSION;
    purgeExpiredOneShotsInStorage(Date.now());
    ensureDeviceSoundPickersVisible();
    bindPatchControls();
    enforceOneWaySwitches();
    pollNativeRingingState();

    setInterval(pollNativeRingingState, 2000);

    document.addEventListener("visibilitychange", () => {
      if (document.visibilityState === "visible") {
        ensureDeviceSoundPickersVisible();
        pollNativeRingingState();
      }
    });
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initPatch);
  } else {
    initPatch();
  }
})();
