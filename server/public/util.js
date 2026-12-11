/* ==============================================================================
 * MEDIAHUB SHARED UTILITIES (public/util.js)
 * ==============================================================================
 * One source of truth for escaping, byte formatting, API calls, modal focus
 * management, body scroll locking, toast feedback and lightweight prompts.
 *
 * Load this file before every page script and before modal.js / profile-nav.js.
 * ============================================================================== */
(function initMediaHubUtil() {
  'use strict';

  const ESCAPE_MAP = {
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
  };

  const FOCUSABLE_SELECTOR = [
    'a[href]',
    'button:not([disabled])',
    'input:not([disabled]):not([type="hidden"])',
    'select:not([disabled])',
    'textarea:not([disabled])',
    '[tabindex]:not([tabindex="-1"])'
  ].join(',');

  function escapeHtml(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, (ch) => ESCAPE_MAP[ch]);
  }

  function escapeAttr(value) {
    return escapeHtml(value);
  }

  function formatBytes(bytes) {
    const b = Number(bytes);
    if (!Number.isFinite(b) || b <= 0) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB', 'TB', 'PB'];
    let index = Math.floor(Math.log(b) / Math.log(1024));
    if (!Number.isFinite(index) || index < 0) index = 0;
    if (index >= units.length) index = units.length - 1;
    const value = b / Math.pow(1024, index);
    return `${value.toFixed(index > 1 ? 2 : 0)} ${units[index]}`;
  }

  async function apiFetch(url, options = {}) {
    const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) };
    const res = await fetch(url, {
      credentials: 'include',
      ...options,
      headers
    });

    if (res.status === 204) return null;

    const text = await res.text();
    let data = {};
    if (text) {
      try {
        data = JSON.parse(text);
      } catch (_) {
        data = { raw: text };
      }
    }

    if (!res.ok) {
      throw new Error((data && data.error) || `Request failed (${res.status})`);
    }
    return data;
  }

  function getFocusable(root) {
    if (!root) return [];
    return Array.from(root.querySelectorAll(FOCUSABLE_SELECTOR)).filter((el) => {
      if (el.closest('[hidden]')) return false;
      if (el.getAttribute('aria-hidden') === 'true') return false;
      const style = window.getComputedStyle(el);
      return style.display !== 'none' && style.visibility !== 'hidden';
    });
  }

  function focusElement(el) {
    if (!el || typeof el.focus !== 'function') return;
    try {
      el.focus({ preventScroll: true });
    } catch (_) {
      el.focus();
    }
  }

  // --- Shared LIFO overlay stack (available on every page, even without modal.js) ---
  const overlayStack = [];

  function mhRegisterOverlay(id, onDismiss) {
    const existing = overlayStack.findIndex((entry) => entry.id === id);
    if (existing !== -1) overlayStack.splice(existing, 1);
    overlayStack.push({ id, onDismiss });
  }

  function mhUnregisterOverlay(id) {
    const index = overlayStack.findIndex((entry) => entry.id === id);
    if (index !== -1) overlayStack.splice(index, 1);
  }

  function mhIsTopOverlay(id) {
    return overlayStack.length > 0 && overlayStack[overlayStack.length - 1].id === id;
  }

  function mhDismissTopOverlay() {
    const top = overlayStack[overlayStack.length - 1];
    if (!top) return false;
    if (typeof top.onDismiss === 'function') top.onDismiss();
    return true;
  }

  // Track active focus traps in LIFO order so nested dialogs never fight over Tab/Escape.
  const focusTrapStack = [];

  /**
   * Trap Tab/Shift+Tab inside `root`, optionally handle Escape, and restore
   * focus to the previously active element when the returned release function
   * is called.
   *
   * Returns release({ restore = true }).
   */
  function trapFocus(root, options = {}) {
    if (!root) return function noop() {};
    const {
      initialFocus = null,
      onEscape = null,
      autoFocus = true,
      restoreFocus = true
    } = options;

    const previousFocus = document.activeElement;
    const trapToken = { root };
    focusTrapStack.push(trapToken);

    let addedTabIndex = false;
    if (!root.hasAttribute('tabindex')) {
      root.setAttribute('tabindex', '-1');
      addedTabIndex = true;
    }

    function isVisible() {
      if (!root.isConnected || root.classList.contains('hidden')) return false;
      const style = window.getComputedStyle(root);
      return style.display !== 'none' && style.visibility !== 'hidden';
    }

    function onKeyDown(event) {
      if (focusTrapStack[focusTrapStack.length - 1] !== trapToken) return;
      if (!isVisible()) return;

      if (event.key === 'Escape' && typeof onEscape === 'function') {
        event.preventDefault();
        event.stopPropagation();
        if (typeof event.stopImmediatePropagation === 'function') event.stopImmediatePropagation();
        onEscape(event);
        return;
      }
      if (event.key !== 'Tab') return;

      const focusable = getFocusable(root);
      if (!focusable.length) {
        event.preventDefault();
        focusElement(root);
        return;
      }

      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      const active = document.activeElement;

      if (event.shiftKey) {
        if (active === first || !root.contains(active)) {
          event.preventDefault();
          focusElement(last);
        }
      } else if (active === last || !root.contains(active)) {
        event.preventDefault();
        focusElement(first);
      }
    }

    document.addEventListener('keydown', onKeyDown, true);

    if (autoFocus && root.isConnected) {
      const target = initialFocus || getFocusable(root)[0] || root;
      focusElement(target);
    }

    let released = false;
    return function release(releaseOptions = {}) {
      if (released) return;
      released = true;
      document.removeEventListener('keydown', onKeyDown, true);
      const idx = focusTrapStack.indexOf(trapToken);
      if (idx !== -1) focusTrapStack.splice(idx, 1);
      if (addedTabIndex) root.removeAttribute('tabindex');
      const shouldRestore = releaseOptions.restore !== false && restoreFocus;
      if (shouldRestore && previousFocus && document.contains(previousFocus)) {
        focusElement(previousFocus);
      }
    };
  }

  let scrollLockCount = 0;
  let previousBodyOverflow = '';
  let previousBodyPaddingRight = '';

  function lockScroll() {
    if (scrollLockCount === 0) {
      previousBodyOverflow = document.body.style.overflow;
      previousBodyPaddingRight = document.body.style.paddingRight;
      const scrollbarWidth = window.innerWidth - document.documentElement.clientWidth;
      document.body.classList.add('scroll-locked');
      document.body.style.overflow = 'hidden';
      if (scrollbarWidth > 0) {
        document.body.style.paddingRight = `${scrollbarWidth}px`;
      }
    }
    scrollLockCount += 1;
    let released = false;
    return function unlock() {
      if (released) return;
      released = true;
      scrollLockCount = Math.max(0, scrollLockCount - 1);
      if (scrollLockCount === 0) {
        document.body.classList.remove('scroll-locked');
        document.body.style.overflow = previousBodyOverflow;
        document.body.style.paddingRight = previousBodyPaddingRight;
      }
    };
  }

  let toastHost = null;

  function ensureToastHost() {
    if (toastHost && document.contains(toastHost)) return toastHost;
    toastHost = document.createElement('div');
    toastHost.id = 'mhToastHost';
    toastHost.className = 'mh-toast-host';
    toastHost.setAttribute('aria-live', 'polite');
    toastHost.setAttribute('aria-atomic', 'false');
    document.body.appendChild(toastHost);
    return toastHost;
  }

  function toast(message, options = {}) {
    const opts = typeof options === 'string' ? { type: options } : options;
    const type = opts.type || 'info';
    const duration = Number.isFinite(opts.duration) ? opts.duration : 4200;
    const host = ensureToastHost();

    const el = document.createElement('div');
    el.className = `mh-toast is-${type}`;
    el.setAttribute('role', type === 'error' ? 'alert' : 'status');
    el.textContent = String(message == null ? '' : message);
    host.appendChild(el);

    let timer = null;
    function remove() {
      if (timer) clearTimeout(timer);
      el.remove();
    }
    timer = setTimeout(remove, Math.max(800, duration));
    el.addEventListener('click', remove);
    return remove;
  }

  function prompt(message, options = {}) {
    return new Promise((resolve) => {
      const {
        title = 'Enter a value',
        defaultValue = '',
        inputType = 'text',
        confirmLabel = 'Continue',
        cancelLabel = 'Cancel',
        placeholder = ''
      } = options;

      const backdrop = document.createElement('div');
      backdrop.className = 'mh-prompt-backdrop';
      backdrop.innerHTML = `
        <div class="mh-prompt" role="dialog" aria-modal="true" aria-label="${escapeAttr(title)}">
          <h2 class="mh-prompt-title">${escapeHtml(title)}</h2>
          <p class="mh-prompt-message">${escapeHtml(message)}</p>
          <input class="mh-prompt-input" type="${escapeAttr(inputType)}" value="${escapeAttr(defaultValue)}" placeholder="${escapeAttr(placeholder)}" />
          <div class="mh-prompt-actions">
            <button type="button" class="btn" data-prompt-cancel>${escapeHtml(cancelLabel)}</button>
            <button type="button" class="btn btn-primary" data-prompt-ok>${escapeHtml(confirmLabel)}</button>
          </div>
        </div>`;

      const input = backdrop.querySelector('.mh-prompt-input');
      const okBtn = backdrop.querySelector('[data-prompt-ok]');
      const cancelBtn = backdrop.querySelector('[data-prompt-cancel]');
      const unlock = lockScroll();
      const overlayId = `mhPrompt_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
      let finished = false;
      let release = () => {};

      function finish(value) {
        if (finished) return;
        finished = true;
        if (typeof window.mhUnregisterOverlay === 'function') window.mhUnregisterOverlay(overlayId);
        release();
        unlock();
        backdrop.remove();
        resolve(value);
      }

      okBtn.addEventListener('click', () => finish(input.value));
      cancelBtn.addEventListener('click', () => finish(null));
      backdrop.addEventListener('click', (event) => {
        if (event.target === backdrop) finish(null);
      });
      input.addEventListener('keydown', (event) => {
        if (event.key === 'Enter') {
          event.preventDefault();
          finish(input.value);
        }
      });

      // Append to DOM BEFORE trapping focus so focusability checks see the connected dialog.
      document.body.appendChild(backdrop);
      if (typeof window.mhRegisterOverlay === 'function') window.mhRegisterOverlay(overlayId, () => finish(null));
      release = trapFocus(backdrop, {
        initialFocus: input,
        onEscape: () => finish(null)
      });
      input.focus({ preventScroll: true });
      input.select();
    });
  }

  const MHUtil = {
    escapeHtml,
    escapeAttr,
    formatBytes,
    apiFetch,
    getFocusable,
    trapFocus,
    lockScroll,
    toast,
    prompt,
    registerOverlay: mhRegisterOverlay,
    unregisterOverlay: mhUnregisterOverlay,
    isTopOverlay: mhIsTopOverlay,
    dismissTopOverlay: mhDismissTopOverlay
  };

  window.MHUtil = MHUtil;

  // Legacy page-level names. Pages progressively drop their local copies and
  // resolve these globals instead.
  window.escapeHtml = window.escapeHtml || escapeHtml;
  window.escapeAttr = window.escapeAttr || escapeAttr;
  window.formatBytes = window.formatBytes || formatBytes;
  window.apiFetch = window.apiFetch || apiFetch;
  window.mhRegisterOverlay = window.mhRegisterOverlay || mhRegisterOverlay;
  window.mhUnregisterOverlay = window.mhUnregisterOverlay || mhUnregisterOverlay;
  window.mhIsTopOverlay = window.mhIsTopOverlay || mhIsTopOverlay;
  window.mhDismissTopOverlay = window.mhDismissTopOverlay || mhDismissTopOverlay;
})();
