(function () {
  const KEY = "led_alarm_lang_v1";
  const DICT = {
    vi: {
      iconText: "VI",
      title: "Chuyển Anh / Việt",
      oneShot: "Thông báo 1 lần"
    },
    en: {
      iconText: "EN",
      title: "Switch VI / EN",
      oneShot: "One-time alert"
    }
  };

  function norm(v) {
    return String(v || "").toLowerCase() === "en" ? "en" : "vi";
  }

  function getLang() {
    try {
      return norm(localStorage.getItem(KEY));
    } catch (e) {
      return "vi";
    }
  }

  function setLang(lang) {
    const next = norm(lang);
    try {
      localStorage.setItem(KEY, next);
    } catch (e) {}
    apply(next);
  }

  function apply(lang) {
    const cur = norm(lang);
    const d = DICT[cur];
    document.documentElement.setAttribute("lang", cur);

    const btn = document.querySelector("[data-lang-switch]");
    if (btn) {
      btn.setAttribute("data-lang", cur);
      btn.setAttribute("aria-pressed", String(cur === "en"));
      btn.setAttribute("title", d.title);
      const badge = btn.querySelector("[data-lang-badge]") || btn;
      badge.textContent = d.iconText;
    }

    document.querySelectorAll("[data-i18n]").forEach((el) => {
      const k = el.getAttribute("data-i18n");
      if (k && Object.prototype.hasOwnProperty.call(d, k)) {
        el.textContent = d[k];
      }
    });

    window.dispatchEvent(new CustomEvent("lang:change", { detail: { lang: cur, dict: d } }));
  }

  function toggle() {
    setLang(getLang() === "vi" ? "en" : "vi");
  }

  document.addEventListener("click", (e) => {
    const target = e.target.closest("[data-lang-switch]");
    if (!target) return;
    e.preventDefault();
    toggle();
  });

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => apply(getLang()));
  } else {
    apply(getLang());
  }

  window.LangSwitch = { getLang, setLang, toggle, apply };
})();
