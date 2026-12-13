(function () {
  if (window.OneShotReminderScreen) return;

  const MODAL_ID = 'oneshot-led-reminder-modal';
  const STYLE_ID = 'oneshot-led-reminder-style';
  let currentAlarm = null;

  function isOneShotOrCalendar(alarm) {
    if (!alarm || typeof alarm !== 'object') return false;
    const days = Array.isArray(alarm.days) ? alarm.days : [];
    const hasCal = typeof alarm.calendarDate === 'string' && alarm.calendarDate.trim().length > 0;
    const isOneShot = Boolean(alarm.oneShotEnabled) || (!hasCal && days.length === 0);
    return hasCal || isOneShot;
  }

  function resolveLedAccent(alarm) {
    const rawColor = String(
      alarm?.ledColor ||
      alarm?.color ||
      alarm?.themeColor ||
      window.currentLedColor ||
      window.ledColor ||
      localStorage.getItem('ledColor') ||
      localStorage.getItem('alarmLedColor') ||
      ''
    ).trim().toLowerCase();

    if (rawColor.includes('amber') || rawColor.includes('gold') || rawColor.includes('ffb0') || rawColor.includes('ffaa')) {
      return {
        main: '#ff9f1c',
        soft: 'rgba(255, 159, 28, 0.22)',
        glow: 'rgba(255, 159, 28, 0.55)'
      };
    }
    if (rawColor.includes('orange') || rawColor.includes('ff6b') || rawColor.includes('ff55') || rawColor.includes('cam')) {
      return {
        main: '#ff5e1a',
        soft: 'rgba(255, 94, 26, 0.22)',
        glow: 'rgba(255, 94, 26, 0.55)'
      };
    }
    return {
      main: '#ff2a2a',
      soft: 'rgba(255, 42, 42, 0.22)',
      glow: 'rgba(255, 42, 42, 0.62)'
    };
  }

  function formatTimeParts(alarm) {
    const hNum = Number(alarm?.hour);
    const mNum = Number(alarm?.minute);
    const h = Number.isFinite(hNum) ? String(hNum).padStart(2, '0') : '--';
    const m = Number.isFinite(mNum) ? String(mNum).padStart(2, '0') : '--';
    const period = Number.isFinite(hNum) ? (hNum < 12 ? 'SÁNG' : 'CHIỀU / TỐI') : '';
    return { timeStr: `${h}:${m}`, period };
  }

  function formatBadge(alarm) {
    if (alarm && typeof alarm.calendarDate === 'string' && alarm.calendarDate.trim().length > 0) {
      return `BÁO THỨC LỊCH • ${alarm.calendarDate.trim()}`;
    }
    return 'BÁO THỨC 1 LẦN';
  }

  function closeMinimalScreenIfOpen() {
    const selectors = [
      '#minimal-alarm-screen',
      '#minimalAlarmScreen',
      '.minimal-alarm-overlay',
      '.minimal-alarm-modal',
      '[data-minimal-alarm-screen="true"]'
    ];
    selectors.forEach((sel) => {
      document.querySelectorAll(sel).forEach((el) => {
        el.style.display = 'none';
        el.classList.remove('active', 'open', 'show', 'visible');
      });
    });
    if (typeof window.closeMinimalAlarmScreen === 'function') {
      try { window.closeMinimalAlarmScreen(); } catch (_) {}
    }
    if (typeof window.hideMinimalAlarm === 'function') {
      try { window.hideMinimalAlarm(); } catch (_) {}
    }
  }

  function ensureStyle() {
    if (document.getElementById(STYLE_ID)) return;
    const style = document.createElement('style');
    style.id = STYLE_ID;
    style.textContent = `
      #${MODAL_ID} {
        position: fixed;
        inset: 0;
        z-index: 2147483646;
        display: none;
        align-items: center;
        justify-content: center;
        padding: 22px;
        background:
          radial-gradient(circle at 50% 35%, var(--osr-soft, rgba(255,42,42,0.18)), rgba(6,8,13,0.96) 72%);
        backdrop-filter: blur(8px);
        font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, "Liberation Mono", monospace;
      }
      #${MODAL_ID}.is-open {
        display: flex;
      }
      #${MODAL_ID} .osr-card {
        width: 100%;
        max-width: 368px;
        border-radius: 26px;
        padding: 28px 22px 24px;
        background: #0c1018;
        border: 1.5px solid var(--osr-main, #ff2a2a);
        box-shadow:
          0 0 28px var(--osr-soft, rgba(255,42,42,0.25)),
          inset 0 0 24px rgba(255,255,255,0.02);
        color: #f8fafc;
        text-align: center;
      }
      #${MODAL_ID} .osr-badge {
        display: inline-block;
        padding: 6px 14px;
        border-radius: 999px;
        font-size: 11px;
        font-weight: 800;
        letter-spacing: 0.08em;
        color: var(--osr-main, #ff2a2a);
        background: var(--osr-soft, rgba(255,42,42,0.18));
        border: 1px solid var(--osr-main, #ff2a2a);
        margin-bottom: 18px;
      }
      #${MODAL_ID} .osr-time {
        font-size: 58px;
        font-weight: 900;
        line-height: 1;
        letter-spacing: 3px;
        color: var(--osr-main, #ff2a2a);
        text-shadow: 0 0 18px var(--osr-glow, rgba(255,42,42,0.6));
      }
      #${MODAL_ID} .osr-period {
        margin-top: 8px;
        font-size: 12px;
        font-weight: 700;
        letter-spacing: 0.16em;
        color: var(--osr-main, #ff2a2a);
        opacity: 0.88;
      }
      #${MODAL_ID} .osr-label {
        margin-top: 20px;
        font-size: 17px;
        font-weight: 700;
        color: #fff7ed;
        word-break: break-word;
      }
      #${MODAL_ID} .osr-sub {
        margin-top: 8px;
        margin-bottom: 26px;
        font-size: 12px;
        color: #94a3b8;
        font-family: system-ui, -apple-system, sans-serif;
      }
      #${MODAL_ID} .osr-dismiss {
        width: 100%;
        height: 56px;
        border: 1px solid rgba(255,255,255,0.16);
        border-radius: 16px;
        background: var(--osr-main, #ff2a2a);
        color: #ffffff;
        font-family: system-ui, -apple-system, sans-serif;
        font-size: 18px;
        font-weight: 800;
        letter-spacing: 0.04em;
        cursor: pointer;
        box-shadow: 0 10px 26px var(--osr-glow, rgba(255,42,42,0.45));
        transition: transform 0.12s ease, opacity 0.12s ease;
      }
      #${MODAL_ID} .osr-dismiss:active {
        transform: scale(0.98);
      }
      #${MODAL_ID} .osr-dismiss:disabled {
        opacity: 0.65;
      }
    `;
    document.head.appendChild(style);
  }

  function ensureModalDom() {
    ensureStyle();
    let modal = document.getElementById(MODAL_ID);
    if (modal) return modal;

    modal = document.createElement('div');
    modal.id = MODAL_ID;
    modal.innerHTML = `
      <div class="osr-card" role="dialog" aria-modal="true">
        <div class="osr-badge" id="osr-led-badge">BÁO THỨC 1 LẦN</div>
        <div class="osr-time" id="osr-led-time">07:00</div>
        <div class="osr-period" id="osr-led-period">SÁNG</div>
        <div class="osr-label" id="osr-led-label">Nhắc việc</div>
        <div class="osr-sub">Không hẹn lại — chỉ kêu 1 lần</div>
        <button type="button" class="osr-dismiss" id="osr-led-dismiss-btn">Tắt</button>
      </div>
    `;
    document.body.appendChild(modal);

    const btn = modal.querySelector('#osr-led-dismiss-btn');
    if (btn) {
      btn.addEventListener('click', async function () {
        if (!currentAlarm) {
          hide();
          return;
        }
        const target = Object.assign({}, currentAlarm);
        const alarmId = String(target.id || '');
        btn.disabled = true;
        btn.textContent = 'Đang tắt...';

        try {
          if (typeof window.dismissOneShotOrCalendarAlarm === 'function') {
            await window.dismissOneShotOrCalendarAlarm(target);
          } else {
            const plugin = window.Capacitor?.Plugins?.AlarmScheduler;
            if (plugin && typeof plugin.dismiss === 'function') {
              await plugin.dismiss({ id: alarmId });
            }
            document.dispatchEvent(new CustomEvent('oneshot-alarm-dismissed', {
              detail: { id: alarmId, alarm: target }
            }));
          }
        } finally {
          btn.disabled = false;
          btn.textContent = 'Tắt';
          hide();
        }
      });
    }

    return modal;
  }

  function show(alarm) {
    if (!isOneShotOrCalendar(alarm)) return false;
    currentAlarm = Object.assign({}, alarm);
    closeMinimalScreenIfOpen();

    const modal = ensureModalDom();
    const palette = resolveLedAccent(currentAlarm);
    modal.style.setProperty('--osr-main', palette.main);
    modal.style.setProperty('--osr-soft', palette.soft);
    modal.style.setProperty('--osr-glow', palette.glow);

    const { timeStr, period } = formatTimeParts(currentAlarm);
    const badgeEl = modal.querySelector('#osr-led-badge');
    const timeEl = modal.querySelector('#osr-led-time');
    const periodEl = modal.querySelector('#osr-led-period');
    const labelEl = modal.querySelector('#osr-led-label');

    if (badgeEl) badgeEl.textContent = formatBadge(currentAlarm);
    if (timeEl) timeEl.textContent = timeStr;
    if (periodEl) periodEl.textContent = period;
    if (labelEl) labelEl.textContent = (currentAlarm.label || '').trim() || 'Nhắc việc';

    modal.classList.add('is-open');
    return true;
  }

  function hide(alarmId) {
    if (alarmId && currentAlarm && String(currentAlarm.id || '') !== String(alarmId)) {
      return;
    }
    currentAlarm = null;
    const modal = document.getElementById(MODAL_ID);
    if (modal) {
      modal.classList.remove('is-open');
    }
  }

  window.OneShotReminderScreen = {
    isOneShotOrCalendar,
    closeMinimalScreenIfOpen,
    show,
    hide
  };
})();
