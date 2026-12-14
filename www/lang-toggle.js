(function () {
  "use strict";
  var KEY = "led_alarm_lang_v1";
  var lang = "vi";
  var obs = null;
  var textMap = new WeakMap();
  var attrMap = new WeakMap();
  var ATTRS = ["placeholder", "title", "aria-label"];

  var BTN_TITLE = { vi: "Chuyển Anh / Việt", en: "Switch VI / EN" };
  var GLOBE = '<svg class="lang-globe" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"></circle><path d="M3 12h18"></path><path d="M12 3a14.5 14.5 0 0 0 0 18a14.5 14.5 0 0 0 0-18"></path></svg>';

  var WD_SHORT = { CN: "Sun", T2: "Mon", T3: "Tue", T4: "Wed", T5: "Thu", T6: "Fri", T7: "Sat" };
  var WD_FULL = { "Chủ Nhật": "Sunday", "Thứ Hai": "Monday", "Thứ Ba": "Tuesday", "Thứ Tư": "Wednesday", "Thứ Năm": "Thursday", "Thứ Sáu": "Friday", "Thứ Bảy": "Saturday" };
  var MONTHS = ["", "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];

  var EXACT = {
    "Thông báo 1 lần": "One-time alert",
    "Lịch": "Calendar",
    "Chuyển đổi định dạng giờ 24H hoặc 12H": "Switch between 24H and 12H format",
    "Bảng thông báo và đếm ngược báo thức": "Alarm notice and countdown panel",
    "Chưa bật báo thức ngày": "No daily alarm on",
    "Chạm biểu tượng đồng hồ để cài đặt": "Tap the clock icon to set up",
    "Còn": "Left",
    "Cài báo thức": "Set alarm",
    "Gạt tắt báo thức": "Switch alarm off",
    "Gạt tắt thông báo 1 lần": "Switch one-time alert off",
    "Sửa thông báo 1 lần": "Edit one-time alert",
    "Xóa thông báo 1 lần": "Delete one-time alert",
    "Báo thức lịch đã lưu": "Saved calendar alarm",
    "Báo thức lịch": "Calendar alarm",
    "Gạt tắt báo thức lịch (vào Lịch để bật lại)": "Switch calendar alarm off (open Calendar to turn it on again)",
    "Gạt tắt báo thức lịch": "Switch calendar alarm off",
    "Sửa trong Lịch": "Edit in Calendar",
    "Xóa báo thức lịch": "Delete calendar alarm",
    "Đồng hồ LED": "LED clock",
    "Vùng quảng cáo": "Ad area",
    "BÁO THỨC 1 LẦN": "ONE-TIME ALARM",
    "BÁO THỨC LỊCH": "CALENDAR ALARM",
    "CHỈ KÊU 1 LẦN": "RINGS ONCE ONLY",
    "Không hẹn lại — bấm Tắt để dừng hoàn toàn": "No snooze — press Off to stop completely",
    "Tắt": "Off",
    "Màn hình thông báo 1 lần và lịch": "One-time and calendar alert screen",
    "BÁO THỨC ĐANG REO": "ALARM RINGING",
    "Báo thức": "Alarm",
    "Tắt báo thức": "Turn off alarm",
    "Màn hình báo thức tối giản": "Minimal alarm screen",
    "Danh sách báo thức": "Alarm list",
    "Cài đặt": "Settings",
    "Đóng": "Close",
    "+ Thêm báo thức mới": "+ Add new alarm",
    "Xóa báo thức": "Delete alarm",
    "Thêm báo thức ngày": "Add daily alarm",
    "Chỉnh sửa báo thức ngày": "Edit daily alarm",
    "Thiết lập báo thức": "Alarm setup",
    "Hủy": "Cancel",
    "HỦY": "CANCEL",
    "Chọn giờ và phút": "Choose hour and minute",
    "Giờ": "Hour",
    "Phút": "Minute",
    "Lặp lại theo ngày trong tuần (Bắt buộc)": "Repeat on weekdays (required)",
    "Âm thanh báo thức": "Alarm sound",
    "Nhạc máy": "Device music",
    "Đổi nhạc máy": "Change device music",
    "Nhạc trên thiết bị": "Music on device",
    "Gỡ": "Remove",
    "Nghe thử": "Preview",
    "Nhãn báo thức": "Alarm label",
    "Ví dụ: Thức dậy đi làm": "Example: Wake up for work",
    "Lưu báo thức": "Save alarm",
    "Chỉnh sửa thông báo 1 lần": "Edit one-time alert",
    "Ghi chú thông báo 1 lần": "One-time alert note",
    "Giờ thông báo 1 lần": "One-time alert hour",
    "Phút thông báo 1 lần": "One-time alert minute",
    "ÂM THANH THÔNG BÁO 1 LẦN": "ONE-TIME ALERT SOUND",
    "Âm thanh thông báo 1 lần": "One-time alert sound",
    "ÂM THANH BÁO THỨC": "ALARM SOUND",
    "Âm thanh báo thức lịch": "Calendar alarm sound",
    "Ghi chú": "Note",
    "Quay lại lịch": "Back to calendar",
    "Tháng trước": "Previous month",
    "Tháng sau": "Next month",
    "XÓA": "CLEAR",
    "Xong": "Done",
    "Nối màn hình tối giản": "Linked to minimal screen",
    "Thời gian hẹn lại từ 5 đến 30 phút": "Snooze time from 5 to 30 minutes",
    "Màu sắc màn hình LED": "LED screen color",
    "Xanh lá": "Green",
    "Xanh cyan": "Cyan",
    "Cam": "Orange",
    "Đỏ": "Red",
    "Tím": "Purple",
    "Trắng": "White",
    "Vàng": "Yellow",
    "Hồng": "Pink",
    "Âm lượng báo thức": "Alarm volume",
    "Rung khi báo thức": "Vibrate on alarm",
    "Bộ rung của thiết bị Android": "Android device vibrator",
    "Độ sáng cố định": "Fixed brightness",
    "Giữ độ sáng ổn định trên màn hình LED": "Keep brightness steady on the LED screen",
    "Một lần": "One time",
    "1 lần": "One-time",
    "Hàng ngày": "Every day",
    "Đang reo": "Ringing",
    "Đang reo...": "Ringing...",
    "Tiếng Bíp Tiêu Chuẩn": "Standard Beep",
    "Chuông Kép Điện Tử": "Electronic Double Chime",
    "Nhịp Nhanh Khẩn Cấp": "Urgent Fast Pulse",
    "Sóng Vuông Cổ Điển": "Classic Square Wave"
  };

  var PHRASES = [
    ['Chưa có báo thức nào được lưu. Nhấn "+ Thêm báo thức mới" bên dưới để tạo.', 'No alarms saved yet. Tap "+ Add new alarm" below to create one.'],
    ["Vui lòng chọn ít nhất một ngày lặp (T2–CN) để lưu thẻ báo thức ngày, hoặc dùng icon đồng hồ số 1 ở góc trên cho thông báo 1 lần.", "Please pick at least one repeat day (Mon–Sun) to save a daily alarm, or use the clock icon with the number 1 at the top for a one-time alert."],
    ["Thời điểm lịch đã qua, vui lòng chọn giờ khác.", "That calendar time has already passed. Please choose another time."],
    ["Bạn có thay đổi chưa lưu. Hủy chỉnh sửa báo thức này?", "You have unsaved changes. Discard editing this alarm?"],
    ["Không nhận được xác nhận quyền báo thức chính xác từ hệ thống.", "Did not receive confirmation of the exact alarm permission from the system."],
    ['Cần cấp quyền "Báo thức & lời nhắc" để báo thức reo đúng giờ.', 'The "Alarms & reminders" permission is needed for alarms to ring on time.'],
    ["Mở cài đặt ngay?", "Open settings now?"]
  ];

  function trDay(tok) { return WD_SHORT[tok] || tok; }

  var PATS = [
    [/^Tháng (\d{1,2}) năm (\d{4})$/, function (m, mo, y) { return (MONTHS[+mo] || "Month " + mo) + " " + y; }],
    [/^(T[2-7]|CN), (\d{1,2}) thg (\d{1,2})$/, function (m, d, day, mo) { return trDay(d) + ", " + day + " " + (MONTHS[+mo] || mo).slice(0, 3); }],
    [/^(Chủ Nhật|Thứ (?:Hai|Ba|Tư|Năm|Sáu|Bảy)), (.+)$/, function (m, d, rest) { return WD_FULL[d] + ", " + rest; }],
    [/^(T[2-7]|CN), (\d{2}\/\d{2}\/\d{4})$/, function (m, d, rest) { return trDay(d) + ", " + rest; }],
    [/^(?:T[2-7]|CN)(?:, (?:T[2-7]|CN))*$/, function (m) { return m.replace(/T[2-7]|CN/g, trDay); }],
    [/^Còn (.+)$/, function (m, t) { return "Left " + t; }],
    [/^Báo lại (\d+) phút$/, function (m, n) { return "Snooze " + n + " min"; }],
    [/^Báo lại (\d+)p$/, function (m, n) { return "Snoozed " + n + "m"; }],
    [/^Đang chờ báo lại (\d+) phút$/, function (m, n) { return "Snoozed for " + n + " min"; }],
    [/^Mốc hẹn lại: (\d+) phút$/, function (m, n) { return "Snooze: " + n + " min"; }],
    [/^Hẹn lại \((\d+)[–-](\d+) phút\)$/, function (m, a, b) { return "Snooze (" + a + "–" + b + " min)"; }],
    [/^(\d+)p$/, function (m, n) { return n + "m"; }],
    [/^Đang reo • (.+)$/, function (m, n) { return "Ringing • " + n; }],
    [/^Âm thanh: (.+)$/, function (m, s) { return "Sound: " + trCore(s); }],
    [/^Nhạc máy: (.+)$/, function (m, s) { return "Device music: " + trCore(s); }],
    [/^Trùng thời điểm (.+?) — ưu tiên (.+) đã lưu trước\.$/, function (m, t, who) {
      return "Conflicts at " + t + " — the alarm saved first takes priority: " + who.replace(/^thẻ /, "card ") + ".";
    }]
  ];

  function phrases(c) {
    var out = c;
    for (var i = 0; i < PHRASES.length; i++) {
      if (out.indexOf(PHRASES[i][0]) !== -1) out = out.split(PHRASES[i][0]).join(PHRASES[i][1]);
    }
    return out;
  }

  function trCore(c) {
    if (Object.prototype.hasOwnProperty.call(EXACT, c)) return EXACT[c];
    if (c.indexOf(" • ") !== -1) return c.split(" • ").map(trCore).join(" • ");
    for (var i = 0; i < PATS.length; i++) {
      if (PATS[i][0].test(c)) return c.replace(PATS[i][0], PATS[i][1]);
    }
    return phrases(c);
  }

  function tr(s) {
    s = String(s == null ? "" : s);
    if (!/[A-Za-zÀ-ỹ]/.test(s)) return s;
    var core = s.trim();
    if (!core) return s;
    var lead = s.slice(0, s.indexOf(core));
    var trail = s.slice(lead.length + core.length);
    return lead + trCore(core) + trail;
  }

  function norm(v) { return String(v || "").toLowerCase() === "en" ? "en" : "vi"; }
  function getLang() {
    try { return norm(localStorage.getItem(KEY)); } catch (e) { return "vi"; }
  }

  function isInsideSwitch(node) {
    var el = node.nodeType === 1 ? node : node.parentNode;
    return !!(el && el.closest && el.closest("[data-lang-switch]"));
  }

  function skipText(node) {
    if (isInsideSwitch(node)) return true;
    var p = node.parentNode;
    if (!p || p.nodeType !== 1) return true;
    var t = p.tagName;
    return t === "SCRIPT" || t === "STYLE" || t === "TEXTAREA";
  }

  function procText(node) {
    if (skipText(node)) return;
    var cur = node.data;
    var rec = textMap.get(node);
    if (rec && cur === rec.en) return;
    var en = tr(cur);
    if (en === cur) { if (rec) textMap.delete(node); return; }
    textMap.set(node, { vi: cur, en: en });
    node.data = en;
  }

  function procAttr(el, a) {
    if (el.closest && el.closest("[data-lang-switch]")) return;
    var v = el.getAttribute(a);
    if (v == null) return;
    var rec = attrMap.get(el) || {};
    if (rec[a] && rec[a].en === v) return;
    var en = tr(v);
    if (en === v) { if (rec[a]) delete rec[a]; return; }
    rec[a] = { vi: v, en: en };
    attrMap.set(el, rec);
    el.setAttribute(a, en);
  }

  function walk(root) {
    if (root.nodeType === 3) { procText(root); return; }
    if (root.nodeType !== 1) return;
    if (isInsideSwitch(root)) return;
    var tw = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
    var n;
    var list = [];
    while ((n = tw.nextNode())) list.push(n);
    list.forEach(procText);
    var els = root.querySelectorAll("[placeholder],[title],[aria-label]");
    for (var i = 0; i < els.length; i++) ATTRS.forEach(function (a) { procAttr(els[i], a); });
    ATTRS.forEach(function (a) { procAttr(root, a); });
  }

  function revertAll() {
    var tw = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
    var n;
    var list = [];
    while ((n = tw.nextNode())) list.push(n);
    list.forEach(function (node) {
      if (isInsideSwitch(node)) return;
      var rec = textMap.get(node);
      if (rec && node.data === rec.en) node.data = rec.vi;
      textMap.delete(node);
    });
    var els = document.body.querySelectorAll("*");
    for (var i = 0; i < els.length; i++) {
      var rec = attrMap.get(els[i]);
      if (!rec) continue;
      Object.keys(rec).forEach(function (a) {
        if (els[i].getAttribute(a) === rec[a].en) els[i].setAttribute(a, rec[a].vi);
      });
      attrMap.delete(els[i]);
    }
  }

  function observe() {
    if (!obs) return;
    obs.observe(document.body, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ATTRS });
  }

  function startObserver() {
    if (obs) return;
    obs = new MutationObserver(function (recs) {
      if (lang !== "en") return;
      obs.disconnect();
      try {
        recs.forEach(function (r) {
          if (r.type === "characterData") procText(r.target);
          else if (r.type === "attributes") procAttr(r.target, r.attributeName);
          else r.addedNodes.forEach(walk);
        });
      } catch (e) {}
      observe();
    });
  }

  function renderSwitchInner(curLang) {
    var letter = curLang === "en" ? "E" : "V";
    return GLOBE + '<span data-lang-badge class="lang-code">' + letter + '</span>';
  }

  function injectGlobe() {
    var bar = document.querySelector(".top-controls");
    if (!bar) return;
    var old = document.getElementById("btn-lang-switch");
    if (old && old.classList.contains("icon-cal-btn")) {
      old.classList.add("lang-switch-btn");
      old.innerHTML = renderSwitchInner(lang);
      return;
    }
    if (old) old.parentNode.removeChild(old);
    var b = document.createElement("button");
    b.id = "btn-lang-switch";
    b.type = "button";
    b.className = "icon-cal-btn lang-switch-btn";
    b.setAttribute("data-lang-switch", "");
    b.setAttribute("aria-label", "Language switch");
    b.innerHTML = renderSwitchInner(lang);
    var one = document.getElementById("btn-open-oneshot");
    bar.insertBefore(b, one || bar.firstChild);
  }

  function injectStyle() {
    if (document.getElementById("lang-toggle-style")) return;
    var st = document.createElement("style");
    st.id = "lang-toggle-style";
    st.textContent =
      ".lang-switch-btn,.badge-lang{display:inline-flex;align-items:center;justify-content:center;gap:5px;min-width:44px;padding:0 9px;box-sizing:border-box}" +
      ".lang-switch-btn .lang-globe,.badge-lang .lang-globe{width:15px;height:15px;display:block;flex-shrink:0}" +
      ".lang-switch-btn .lang-code{font-size:12px;font-weight:700;line-height:1;letter-spacing:0.04em}";
    document.head.appendChild(st);
  }

  function apply(next) {
    var cur = norm(next);
    var changed = cur !== lang;
    lang = cur;
    document.documentElement.setAttribute("lang", cur);

    var btn = document.querySelector("[data-lang-switch]");
    if (btn) {
      btn.setAttribute("data-lang", cur);
      btn.setAttribute("aria-pressed", String(cur === "en"));
      btn.setAttribute("title", BTN_TITLE[cur]);
      var badge = btn.querySelector("[data-lang-badge]");
      var nextLetter = cur === "en" ? "E" : "V";
      if (!badge) {
        btn.innerHTML = renderSwitchInner(cur);
      } else {
        badge.textContent = nextLetter;
      }
      btn.classList.toggle("has-active", cur === "en");
    }

    startObserver();
    if (obs) obs.disconnect();
    if (cur === "en") {
      walk(document.body);
      observe();
    } else if (changed) {
      revertAll();
    }

    try {
      window.dispatchEvent(new CustomEvent("lang:change", { detail: { lang: cur } }));
    } catch (e) {}
  }

  function setLang(next) {
    var n = norm(next);
    try { localStorage.setItem(KEY, n); } catch (e) {}
    apply(n);
  }

  function toggle() { setLang(getLang() === "vi" ? "en" : "vi"); }

  var nativeConfirm = window.confirm ? window.confirm.bind(window) : null;
  if (nativeConfirm) {
    window.confirm = function (msg) { return nativeConfirm(lang === "en" ? tr(msg) : msg); };
  }

  document.addEventListener("click", function (e) {
    var target = e.target.closest && e.target.closest("[data-lang-switch]");
    if (!target) return;
    e.preventDefault();
    toggle();
  });

  function init() {
    lang = getLang();
    injectStyle();
    injectGlobe();
    apply(lang);
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", init);
  else init();

  window.LangSwitch = { getLang: getLang, setLang: setLang, toggle: toggle, apply: apply, t: tr };
})();
