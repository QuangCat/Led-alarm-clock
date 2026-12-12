(function () {
  if (window.__LED_ONE_SHOT_PURGE_PATCH__) return;
  window.__LED_ONE_SHOT_PURGE_PATCH__ = true;

  var ALARMS_KEY = "led_alarm_clock_alarms_v1";
  var META_KEY = "led_alarm_clock_meta_v1";

  function isPlainOneShot(a) {
    if (!a || typeof a !== "object") return false;
    var hasDays = Array.isArray(a.days) && a.days.length > 0;
    var hasCal = Boolean(a.calendarDate && String(a.calendarDate).trim());
    return !hasDays && !hasCal;
  }

  function shouldRemoveOneShot(a, nowMs) {
    if (!isPlainOneShot(a)) return false;
    var hasSnooze = typeof a.snoozeTarget === "number" && a.snoozeTarget > nowMs;
    if (hasSnooze) return false;
    if (a.enabled === false) return true;
    if (typeof a.triggerAt === "number" && a.triggerAt > 0 && a.triggerAt <= nowMs) return true;
    return false;
  }

  function getPlugin() {
    try {
      var cap = window.Capacitor;
      if (!cap || !cap.isNativePlatform || !cap.isNativePlatform()) return null;
      return (cap.Plugins && cap.Plugins.AlarmScheduler) ||
        (cap.registerPlugin && cap.registerPlugin("AlarmScheduler")) || null;
    } catch (e) {
      return null;
    }
  }

  function purgeOneShotNow() {
    try {
      var raw = localStorage.getItem(ALARMS_KEY);
      if (!raw) return;
      var list = JSON.parse(raw);
      if (!Array.isArray(list)) return;

      var nowMs = Date.now();
      var nextList = list.filter(function (a) {
        return !shouldRemoveOneShot(a, nowMs);
      });

      if (nextList.length === list.length) return;

      var stamp = nowMs;
      localStorage.setItem(ALARMS_KEY, JSON.stringify(nextList));
      localStorage.setItem(META_KEY, JSON.stringify({ localUpdatedAt: stamp }));

      var plugin = getPlugin();
      if (plugin && typeof plugin.sync === "function") {
        var rawSettings = localStorage.getItem("led_alarm_clock_settings_v1");
        var settings = rawSettings ? JSON.parse(rawSettings) : {};
        Promise.resolve(plugin.sync({
          alarms: nextList,
          settings: settings,
          updatedAt: stamp
        })).catch(function () {});
      }
    } catch (e) {}
  }

  setInterval(purgeOneShotNow, 1000);
  document.addEventListener("change", function () {
    setTimeout(purgeOneShotNow, 60);
  }, true);
  document.addEventListener("click", function () {
    setTimeout(purgeOneShotNow, 120);
  }, true);
  document.addEventListener("visibilitychange", function () {
    if (document.visibilityState === "visible") {
      setTimeout(purgeOneShotNow, 120);
    }
  });
})();
