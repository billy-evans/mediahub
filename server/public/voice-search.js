/* ==============================================================================
 * MEDIAHUB VOICE SEARCH (public/voice-search.js)
 * ==============================================================================
 * One implementation shared by index.html (navbar) and search.html.
 *
 * Behaviour:
 *   • HTTPS + SpeechRecognition → live dictation into the search input, final
 *     transcript triggers the page's own search handler.
 *   • Plain HTTP on the LAN → browsers block microphone access entirely, so we
 *     focus the input and show a precise, non-blocking tooltip explaining that
 *     HTTPS (Tailscale Funnel) or the Native Android TV App is required.
 *   • Permission denied / no device → tooltip with the actual reason.
 *
 * There is no "voice search needs the mediahub tv app" dead end on PC.
 * ============================================================================== */

(function () {
  'use strict';

  const SpeechRecognitionCtor = window.SpeechRecognition || window.webkitSpeechRecognition || null;

  function ensureTipStyles() {
    if (document.getElementById('mhVoiceTipStyles')) return;
    const style = document.createElement('style');
    style.id = 'mhVoiceTipStyles';
    style.textContent = `
      .mh-voice-btn {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        width: 34px;
        height: 34px;
        flex: 0 0 auto;
        border: 1px solid transparent;
        border-radius: 8px;
        background: transparent;
        color: var(--text-muted, #94a3b8);
        cursor: pointer;
        transition: color .15s ease, background .15s ease, border-color .15s ease;
      }
      .mh-voice-btn:hover { color: #fff; background: rgba(255,255,255,.08); }
      .mh-voice-btn:focus-visible { outline: 2px solid var(--accent, #e50914); outline-offset: 2px; }
      .mh-voice-btn.is-listening {
        color: #fff;
        background: rgba(229, 9, 20, .18);
        border-color: rgba(229, 9, 20, .55);
        animation: mhVoicePulse 1.35s ease-in-out infinite;
      }
      @keyframes mhVoicePulse {
        0%, 100% { box-shadow: 0 0 0 0 rgba(229,9,20,.45); }
        50% { box-shadow: 0 0 0 6px rgba(229,9,20,0); }
      }
      .mh-voice-tip {
        position: fixed;
        z-index: 10070;
        max-width: min(340px, calc(100vw - 2rem));
        padding: .7rem .85rem;
        border-radius: 10px;
        background: rgba(15, 18, 25, .98);
        border: 1px solid rgba(255,255,255,.16);
        box-shadow: 0 18px 48px rgba(0,0,0,.68);
        color: #f8fafc;
        font-size: .82rem;
        font-weight: 500;
        line-height: 1.5;
        opacity: 0;
        transform: translateY(-4px);
        transition: opacity .16s ease, transform .16s ease;
        pointer-events: none;
      }
      .mh-voice-tip.is-visible { opacity: 1; transform: translateY(0); }
      .mh-voice-tip strong { color: #fff; display: block; margin-bottom: .15rem; font-weight: 700; }
      .mh-voice-tip code { color: #93c5fd; font-size: .78rem; }
      @media (prefers-reduced-motion: reduce) {
        .mh-voice-btn.is-listening { animation: none; }
        .mh-voice-tip { transition: none; }
      }
    `;
    document.head.appendChild(style);
  }

  let tipEl = null;
  let tipTimer = null;
  const attachedControllers = new WeakMap();

  function escHtml(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, (ch) => ({
      '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    }[ch]));
  }

  function showTip(anchor, title, body, timeout = 6500) {
    ensureTipStyles();
    if (!tipEl) {
      tipEl = document.createElement('div');
      tipEl.className = 'mh-voice-tip';
      tipEl.setAttribute('role', 'status');
      tipEl.setAttribute('aria-live', 'polite');
      document.body.appendChild(tipEl);
    }
    tipEl.innerHTML = `<strong>${escHtml(title)}</strong>${body}`;

    const rect = anchor && anchor.getBoundingClientRect ? anchor.getBoundingClientRect() : null;
    if (rect && rect.width) {
      const width = Math.min(340, window.innerWidth - 32);
      const left = Math.max(16, Math.min(window.innerWidth - width - 16, rect.left + rect.width / 2 - width / 2));
      const top = Math.min(window.innerHeight - 120, rect.bottom + 10);
      tipEl.style.transform = '';
      tipEl.style.width = `${width}px`;
      tipEl.style.left = `${left}px`;
      tipEl.style.top = `${top}px`;
    } else {
      tipEl.style.width = '';
      tipEl.style.left = '50%';
      tipEl.style.top = '84px';
      tipEl.style.transform = 'translateX(-50%)';
    }

    requestAnimationFrame(() => tipEl.classList.add('is-visible'));
    clearTimeout(tipTimer);
    tipTimer = setTimeout(() => tipEl.classList.remove('is-visible'), timeout);
  }

  function hideTip() {
    if (tipEl) tipEl.classList.remove('is-visible');
  }

  function micIcon() {
    return `<svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
      <path d="M12 2a3 3 0 0 0-3 3v6a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z"></path>
      <path d="M19 10v1a7 7 0 0 1-14 0v-1"></path>
      <line x1="12" y1="18" x2="12" y2="22"></line>
      <line x1="8" y1="22" x2="16" y2="22"></line>
    </svg>`;
  }

  /**
   * @param {{inputId:string, buttonId:string, submit?:Function, label?:string}} options
   */
  function attach(options) {
    const input = document.getElementById(options.inputId);
    const button = document.getElementById(options.buttonId);
    if (!input || !button) return null;

    const prev = attachedControllers.get(button);
    if (prev && typeof prev.destroy === 'function') prev.destroy();

    ensureTipStyles();
    button.classList.add('mh-voice-btn');
    button.type = 'button';
    button.setAttribute('aria-label', 'Search by voice');
    button.setAttribute('title', 'Search by voice');
    button.setAttribute('aria-pressed', 'false');
    if (!button.innerHTML.trim()) button.innerHTML = micIcon();

    let recognition = null;
    let listening = false;

    const stop = () => {
      listening = false;
      button.classList.remove('is-listening');
      button.setAttribute('aria-pressed', 'false');
      if (recognition) {
        try { recognition.stop(); } catch (_) {}
      }
    };

    const submit = () => {
      if (typeof options.submit === 'function') {
        options.submit(input.value.trim());
        return;
      }
      const form = input.closest('form');
      if (form && typeof form.requestSubmit === 'function') {
        form.requestSubmit();
        return;
      }
      input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
    };

    const start = () => {
      hideTip();

      if (!window.isSecureContext) {
        input.focus();
        showTip(
          button,
          'Microphone needs a secure origin',
          'Browsers block microphone APIs on plain HTTP. Open MediaHub over HTTPS ' +
          '(e.g. via Tailscale Serve/Funnel or a reverse proxy) ' +
          'or use the Native Android TV App. Typing works everywhere.'
        );
        return;
      }

      if (!SpeechRecognitionCtor) {
        input.focus();
        showTip(
          button,
          'Voice search not supported here',
          'This browser does not expose the Web Speech API. Try Chrome or Edge, or use the Native Android TV App.'
        );
        return;
      }

      if (listening) {
        stop();
        return;
      }

      recognition = new SpeechRecognitionCtor();
      recognition.lang = document.documentElement.lang || 'en-US';
      recognition.interimResults = true;
      recognition.maxAlternatives = 1;
      recognition.continuous = false;

      recognition.onstart = () => {
        listening = true;
        button.classList.add('is-listening');
        button.setAttribute('aria-pressed', 'true');
      };

      recognition.onresult = (event) => {
        let transcript = '';
        let isFinal = false;
        for (let i = event.resultIndex; i < event.results.length; i++) {
          transcript += event.results[i][0].transcript;
          if (event.results[i].isFinal) isFinal = true;
        }
        input.value = transcript.trim();
        input.dispatchEvent(new Event('input', { bubbles: true }));
        if (isFinal) {
          stop();
          submit();
        }
      };

      recognition.onerror = (event) => {
        stop();
        const reason = event.error || 'unknown';
        if (reason === 'not-allowed' || reason === 'service-not-allowed') {
          showTip(button, 'Microphone permission blocked', 'Allow microphone access for this site in your browser settings, then try again.');
        } else if (reason === 'no-speech') {
          showTip(button, 'No speech detected', 'Tap the microphone and speak a title, actor or director name.');
        } else if (reason === 'network') {
          showTip(button, 'Speech service unreachable', 'The browser could not reach its speech service. Check connectivity or type your search.');
        } else {
          showTip(button, 'Voice search failed', `Browser reported: <code>${escHtml(reason)}</code>. You can always type your search.`);
        }
      };

      recognition.onend = () => {
        listening = false;
        button.classList.remove('is-listening');
        button.setAttribute('aria-pressed', 'false');
      };

      try {
        recognition.start();
      } catch (err) {
        stop();
        showTip(button, 'Voice search could not start', escHtml(String(err && err.message ? err.message : err)));
      }
    };

    const onClick = (event) => {
      event.preventDefault();
      event.stopPropagation();
      start();
    };
    const onKeyDown = (event) => {
      if (event.key === 'Escape' && listening) stop();
    };

    button.addEventListener('click', onClick);
    // Keyboard users get the same affordance via the button; Escape stops dictation.
    document.addEventListener('keydown', onKeyDown);

    const destroy = () => {
      stop();
      button.removeEventListener('click', onClick);
      document.removeEventListener('keydown', onKeyDown);
      if (attachedControllers.get(button) === controller) attachedControllers.delete(button);
    };

    const controller = { start, stop, destroy, isListening: () => listening };
    attachedControllers.set(button, controller);
    return controller;
  }

  window.MHVoiceSearch = { attach, showTip, hideTip };
})();
