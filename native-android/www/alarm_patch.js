(function () {
  if (window.__LED_ALARM_PATCH_LOADED__) return;
  window.__LED_ALARM_PATCH_LOADED__ = true;

  function onReady(fn) {
    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', fn, { once: true });
    } else {
      fn();
    }
  }

  onReady(function () {
    // Điểm móc nối cho các bản cập nhật giao diện & âm thanh tiếp theo
  });
})();
