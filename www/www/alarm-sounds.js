(function (global) {
  "use strict";

  const DEFAULT_SOUND_ID = "led_alam";

  // "led_alam" đứng đầu danh sách để hiển thị ở vị trí đầu tiên trên các hộp chọn âm thanh
  const SOUND_LIST = [
    { id: "led_alam", label: "LED Alam" },
    { id: "beep", label: "Tiếng Bíp Tiêu Chuẩn" },
    { id: "chime", label: "Chuông Kép Điện Tử" },
    { id: "pulse", label: "Nhịp Nhanh Khẩn Cấp" },
    { id: "classic", label: "Sóng Vuông Cổ Điển" },
    { id: "alert_siren", label: "Alert Siren" },
    { id: "vintage_beeps", label: "Vintage Beeps" },
    { id: "classic_radio", label: "Classic Radio Alarm" },
    { id: "rooster", label: "Rooster" },
    { id: "birds", label: "Birds" },
    { id: "fast_beeps", label: "Fast Beeps" },
    { id: "music_box", label: "Music Box" },
    { id: "vintage_double_beeps", label: "Vintage Double Beeps" },
    { id: "zen", label: "Zen" },
    { id: "piano", label: "Piano" },
    { id: "pop", label: "Pop" },
    { id: "chimes", label: "Chimes" },
    { id: "phone_dialing", label: "Phone Dialing" },
    { id: "bongoes", label: "Bongoes" }
  ];

  const SOUNDS = SOUND_LIST.map((item) => item.id);

  const SOUND_NAMES = SOUND_LIST.reduce((acc, item) => {
    acc[item.id] = item.label;
    return acc;
  }, {});

  function normalizeSoundId(raw) {
    const cleaned = typeof raw === "string"
      ? raw.trim().toLowerCase().replace(/\.wav$/i, "")
      : "";
    return SOUNDS.includes(cleaned) ? cleaned : DEFAULT_SOUND_ID;
  }

  function populateSoundSelect(selectEl, selectedId) {
    if (!selectEl) return;
    const prevVal = selectedId !== undefined ? normalizeSoundId(selectedId) : normalizeSoundId(selectEl.value);
    const existingMap = new Map();
    Array.from(selectEl.options || []).forEach((opt) => {
      if (opt && typeof opt.value === "string") {
        existingMap.set(opt.value, opt.textContent);
      }
    });

    const fragment = document.createDocumentFragment();
    const added = new Set();

    SOUND_LIST.forEach((item) => {
      const opt = document.createElement("option");
      opt.value = item.id;
      opt.textContent = item.label;
      fragment.appendChild(opt);
      added.add(item.id);
    });

    existingMap.forEach((txt, val) => {
      if (!added.has(val)) {
        const opt = document.createElement("option");
        opt.value = val;
        opt.textContent = txt || val;
        fragment.appendChild(opt);
        added.add(val);
      }
    });

    selectEl.innerHTML = "";
    selectEl.appendChild(fragment);
    selectEl.value = added.has(prevVal) ? prevVal : DEFAULT_SOUND_ID;
  }

  function populateAllSoundSelects(defaultSelectedId) {
    const target = normalizeSoundId(defaultSelectedId || DEFAULT_SOUND_ID);
    ["edit-sound", "oneshot-sound", "cal-sound"].forEach((id) => {
      const el = document.getElementById(id);
      if (el) populateSoundSelect(el, target);
    });
  }

  // Giai điệu tăng dần âm lượng & nhịp trong 5 giây đầu rồi chuyển sang không lời tỉnh táo
  function playLedAlamPattern(ctx, level) {
    const now = ctx.currentTime;
    const rampGain = Math.max(0.04, Math.min(1, level * 1.45));

    const hit = (freq, at, dur, wave, gainScale, freqEnd) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = wave || "triangle";
      osc.frequency.setValueAtTime(freq, now + at);
      if (typeof freqEnd === "number") {
        osc.frequency.linearRampToValueAtTime(freqEnd, now + at + dur);
      }
      const peak = Math.max(0.015, rampGain * (gainScale || 1));
      gain.gain.setValueAtTime(0.0001, now + at);
      gain.gain.exponentialRampToValueAtTime(peak, now + at + 0.015);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + at + dur);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(now + at);
      osc.stop(now + at + dur + 0.02);
    };

    // Nhịp nhanh tăng dần đều ở 5 chu kỳ đầu (~5.5s), sau đó chuyển sang chuỗi không lời rõ nét
    const cycleIndex = Math.floor(now % 11);
    if (cycleIndex < 5) {
      const climb = 0.25 + (cycleIndex / 4) * 0.75; // tăng dần từ 25% -> 100%
      [0, 0.14, 0.28, 0.42, 0.56].forEach((offset, idx) => {
        const baseFreq = 587.33 + idx * 95 + cycleIndex * 28;
        hit(baseFreq, offset, 0.11, "triangle", climb, baseFreq * 1.12);
      });
    } else {
      const notes = [523.25, 659.25, 783.99, 1046.5, 880, 1174.66];
      notes.forEach((freq, idx) => {
        hit(freq, idx * 0.15, 0.24, idx % 2 === 0 ? "triangle" : "sine", 0.9);
      });
    }
  }

  function playSynthTone(ctx, type, level) {
    if (!ctx) return false;
    const normalized = normalizeSoundId(type);
    if (normalized === "led_alam") {
      playLedAlamPattern(ctx, level);
      return true;
    }

    const now = ctx.currentTime;
    const tone = (freq, at, dur, wave, freqEnd) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = wave;
      osc.frequency.setValueAtTime(freq, now + at);
      if (typeof freqEnd === "number") {
        osc.frequency.linearRampToValueAtTime(freqEnd, now + at + dur);
      }
      gain.gain.setValueAtTime(0.0001, now + at);
      gain.gain.exponentialRampToValueAtTime(level, now + at + 0.015);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + at + dur);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(now + at);
      osc.stop(now + at + dur + 0.02);
    };

    if (normalized === "chime") { tone(880, 0, 0.16, "triangle"); tone(1318.5, 0.18, 0.28, "triangle"); }
    else if (normalized === "pulse") { [0, 0.13, 0.26, 0.39].forEach((t) => tone(1200, t, 0.08, "square")); }
    else if (normalized === "classic") { tone(784, 0, 0.22, "sawtooth"); tone(987.77, 0.25, 0.22, "sawtooth"); }
    else if (normalized === "alert_siren") { tone(650, 0, 0.25, "sawtooth", 1320); tone(1320, 0.26, 0.25, "sawtooth", 650); }
    else if (normalized === "vintage_beeps") { [0, 0.16, 0.32].forEach((t) => tone(920, t, 0.09, "square")); }
    else if (normalized === "classic_radio") { tone(523.25, 0, 0.14, "triangle"); tone(659.25, 0.15, 0.14, "triangle"); tone(783.99, 0.3, 0.2, "triangle"); }
    else if (normalized === "rooster") { tone(587.33, 0, 0.11, "sawtooth", 880); tone(880, 0.12, 0.12, "sawtooth", 1174.66); tone(1174.66, 0.25, 0.26, "sawtooth", 659.25); }
    else if (normalized === "birds") { tone(2093, 0, 0.09, "sine", 2637); tone(2349.32, 0.14, 0.09, "sine", 2793.83); tone(2637, 0.28, 0.11, "sine", 2093); }
    else if (normalized === "fast_beeps") { [0, 0.09, 0.18, 0.27, 0.36].forEach((t) => tone(1350, t, 0.06, "square")); }
    else if (normalized === "music_box") { [0, 0.16, 0.32, 0.48].forEach((f, idx) => tone([523.25, 659.25, 783.99, 1046.5][idx], f, 0.24, "sine")); }
    else if (normalized === "vintage_double_beeps") { [0, 0.11, 0.34, 0.45].forEach((t) => tone(987.77, t, 0.08, "square")); }
    else if (normalized === "zen") { tone(392, 0, 0.45, "sine"); tone(587.33, 0.22, 0.5, "sine"); }
    else if (normalized === "piano") { tone(440, 0, 0.22, "triangle"); tone(554.37, 0.15, 0.22, "triangle"); tone(659.25, 0.3, 0.32, "triangle"); }
    else if (normalized === "pop") { tone(420, 0, 0.07, "sine", 920); tone(560, 0.18, 0.07, "sine", 1180); }
    else if (normalized === "chimes") { [1046.5, 1318.5, 1567.98, 2093].forEach((fr, idx) => tone(fr, idx * 0.12, 0.3, "triangle")); }
    else if (normalized === "phone_dialing") { [0, 0.14, 0.28, 0.42].forEach((t, idx) => tone(697 + idx * 95, t, 0.1, "sine")); }
    else if (normalized === "bongoes") { tone(196, 0, 0.14, "sine", 120); tone(293.66, 0.18, 0.16, "sine", 165); }
    else { tone(1046.5, 0, 0.12, "square"); tone(1046.5, 0.2, 0.12, "square"); }

    return true;
  }

  global.AlarmSounds = {
    DEFAULT_SOUND_ID,
    SOUND_LIST,
    SOUNDS,
    SOUND_NAMES,
    normalizeSoundId,
    populateSoundSelect,
    populateAllSoundSelects,
    playSynthTone
  };
})(window);
