/* ==============================================================================
 * MediaHub — shared navbar profile switcher
 * Injects a profile button + "Who's watching?" modal into every page's navbar and
 * switches the active profile via POST /api/profiles/switch.
 * Self-contained: no dependencies, safe to include on any page with a .navbar.
 * ============================================================================== */
(function () {
  'use strict';

  const STATE = { me: null, busy: false, releaseFocus: null, unlockScroll: null };

  const CSS = `
  .pn-btn {
    display: inline-flex; align-items: center; gap: 0.55rem;
    padding: 0.32rem 0.85rem 0.32rem 0.32rem; border-radius: 999px;
    background: rgba(255,255,255,0.08); border: 1px solid var(--border-color, rgba(255,255,255,0.16));
    color: var(--text-main, #f8fafc); font: inherit; font-size: 0.85rem; font-weight: 600;
    cursor: pointer; max-width: 15rem; transition: background .15s, border-color .15s;
  }
  .pn-btn:hover { background: rgba(255,255,255,0.16); border-color: rgba(255,255,255,0.34); }
  .pn-avatar {
    width: 1.85rem; height: 1.85rem; border-radius: 50%; flex: 0 0 auto;
    display: inline-flex; align-items: center; justify-content: center;
    color: #fff; font-size: 0.8rem; font-weight: 800; text-transform: uppercase;
    background: #e50914;
  }
  .pn-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .pn-backdrop {
    position: fixed; inset: 0; z-index: 10000;
    background: rgba(4,5,8,0.82); backdrop-filter: blur(8px);
    display: flex; align-items: center; justify-content: center; padding: 1.5rem;
    animation: pnFade .18s ease;
  }
  @keyframes pnFade { from { opacity: 0 } to { opacity: 1 } }
  .pn-modal {
    width: min(680px, 94vw); max-height: 88vh; overflow: auto;
    background: #0f1219; border: 1px solid rgba(255,255,255,0.12); border-radius: 18px;
    padding: 1.6rem; box-shadow: 0 30px 80px rgba(0,0,0,.7);
  }
  .pn-head { display: flex; align-items: center; justify-content: space-between; gap: 1rem; margin-bottom: 1.1rem; }
  .pn-title { font-size: 1.25rem; font-weight: 800; letter-spacing: -0.01em; }
  .pn-close {
    background: transparent; border: 0; color: #94a3b8; font-size: 1.5rem; line-height: 1;
    cursor: pointer; padding: 0.3rem 0.55rem; border-radius: 8px;
  }
  .pn-close:hover { background: rgba(255,255,255,.1); color: #fff; }
  .pn-grid { display: flex; flex-wrap: wrap; gap: 0.9rem; }
  .pn-card {
    flex: 0 0 auto; width: 8.2rem; display: flex; flex-direction: column; align-items: center; gap: 0.45rem;
    padding: 0.9rem 0.5rem 0.7rem; border-radius: 12px; cursor: pointer;
    background: transparent; border: 2px solid transparent; color: inherit; font: inherit;
    transition: background .15s, border-color .15s, transform .15s;
  }
  .pn-card:hover { background: rgba(255,255,255,0.08); border-color: rgba(255,255,255,0.35); transform: translateY(-2px); }
  .pn-card.is-active { border-color: #e50914; background: rgba(229,9,20,0.12); }
  .pn-card .pn-big {
    width: 4.4rem; height: 4.4rem; border-radius: 12px; display: flex; align-items: center; justify-content: center;
    color: #fff; font-size: 1.6rem; font-weight: 800; text-transform: uppercase;
  }
  .pn-card .pn-card-name { font-size: 0.86rem; font-weight: 700; max-width: 7.4rem; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .pn-card .pn-card-account { font-size: 0.7rem; color: #64748b; max-width: 7.4rem; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .pn-group-label { width: 100%; font-size: 0.72rem; font-weight: 700; letter-spacing: .08em; text-transform: uppercase; color: #64748b; margin-top: .4rem; }
  .pn-foot { display: flex; justify-content: space-between; align-items: center; gap: 1rem; margin-top: 1.2rem; padding-top: 1rem; border-top: 1px solid rgba(255,255,255,0.1); }
  .pn-link { color: #93c5fd; font-size: 0.85rem; font-weight: 600; text-decoration: none; }
  .pn-link:hover { text-decoration: underline; }
  .pn-err { color: #fca5a5; font-size: 0.82rem; }
  @media (max-width: 520px) {
    .pn-name { display: none; }
    .pn-btn { padding: 0.28rem; }
    .pn-card { width: 7rem; }
  }`;

  function injectStyle() {
    if (document.getElementById('pn-style')) return;
    const s = document.createElement('style');
    s.id = 'pn-style';
    s.textContent = CSS;
    document.head.appendChild(s);
  }

  const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const initial = (p) => ((p && (p.profile_name || p.username)) || '?').trim().charAt(0) || '?';
  const colorOf = (p) => (p && p.avatar_color) || '#e50914';
  const avatarHtml = (p, size) => {
    if (p && p.avatar_icon && typeof window.mhProfileIcon === 'function') {
      return window.mhProfileIcon(p.avatar_icon, size);
    }
    return esc(initial(p));
  };

  async function api(url, opts = {}) {
    const headers = { 'Content-Type': 'application/json', ...(opts.headers || {}) };
    const res = await fetch(url, {
      credentials: 'include',
      ...opts,
      headers
    });
    if (!res.ok) throw new Error(`${res.status} ${res.statusText}`);
    if (res.status === 204) return null;
    return res.json();
  }

  function activeProfile(me) {
    if (!me) return null;
    const profiles = me.profiles || (me.accounts || []).flatMap((a) => a.profiles || []);
    return profiles.find((p) => Number(p.id) === Number(me.user && me.user.activeProfileId)) || profiles[0] || null;
  }

  function syncNavChrome(me) {
    if (!me) return;
    STATE.me = me;
    const mem = activeProfile(me);
    const label = document.querySelector('.pn-name');
    if (label && mem) label.textContent = mem.profile_name || '';
    const av = document.querySelector('.pn-btn .pn-avatar');
    if (av && mem) {
      av.innerHTML = avatarHtml(mem, 16);
      av.style.background = colorOf(mem);
    }
    const chipName = document.getElementById('profileChipName');
    if (chipName && mem) {
      const acct = (me.user && me.user.username) || mem.account_username || '';
      chipName.textContent = acct ? `${mem.profile_name || ''} · ${acct}` : (mem.profile_name || '');
    }
    if (me.user) {
      const navUser = document.getElementById('navUsername');
      if (navUser && me.user.username) navUser.textContent = me.user.username;
      const navAdmin = document.getElementById('navAdminBtn');
      if (navAdmin) navAdmin.classList.toggle('hidden', !me.user.isAdmin);
      const navTvControl = document.getElementById('navTvControlBtn');
      if (navTvControl) navTvControl.classList.toggle('hidden', !me.user.isAdmin);
    }
  }

  function closeModal() {
    const el = document.querySelector('.pn-backdrop');
    if (el) el.remove();
    if (typeof window.mhUnregisterOverlay === 'function') window.mhUnregisterOverlay('profileNav');
    if (typeof STATE.releaseFocus === 'function') {
      STATE.releaseFocus();
      STATE.releaseFocus = null;
    }
    if (typeof STATE.unlockScroll === 'function') {
      STATE.unlockScroll();
      STATE.unlockScroll = null;
    }
  }

  function openModal() {
    closeModal();
    const me = STATE.me;
    if (!me) return;
    const accounts = me.accounts || [];
    const profiles = me.profiles || accounts.flatMap((a) => a.profiles || []);
    const active = activeProfile(me);

    const backdrop = document.createElement('div');
    backdrop.className = 'pn-backdrop';
    backdrop.addEventListener('click', (e) => { if (e.target === backdrop) closeModal(); });

    const cards = [];
    if (accounts.length > 1) {
      for (const a of accounts) {
        cards.push(`<div class="pn-group-label">${esc(a.username)}</div>`);
        for (const p of (a.profiles || [])) cards.push(cardHtml(p, active, a.username));
      }
    } else {
      for (const p of profiles) cards.push(cardHtml(p, active, ''));
    }

    backdrop.innerHTML = `
      <div class="pn-modal" role="dialog" aria-modal="true" aria-label="Switch profile">
        <div class="pn-head">
          <div class="pn-title">Who's watching?</div>
          <button class="pn-close" type="button" aria-label="Close">×</button>
        </div>
        <div class="pn-grid">${cards.join('')}</div>
        <div class="pn-foot">
          <a class="pn-link" href="/account.html">Manage profiles</a>
          <div class="pn-err" id="pnErr"></div>
        </div>
      </div>`;

    backdrop.querySelector('.pn-close').addEventListener('click', closeModal);

    backdrop.querySelectorAll('.pn-card').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const id = Number(btn.dataset.profileId);
        if (Number(active && active.id) === id) { closeModal(); return; }
        if (STATE.busy) return;
        STATE.busy = true;
        btn.style.opacity = '0.5';
        try {
          const res = await api('/api/profiles/switch', { method: 'POST', body: JSON.stringify({ profileId: id }) });
          syncNavChrome(res);
          closeModal();
          // Let the page rebuild personal rows (Continue Watching / My List / recommendations)
          window.dispatchEvent(new CustomEvent('profile-switched', { detail: res }));
          if (window.MediaHubProfileChanged) window.MediaHubProfileChanged(res);
          const discoveryHost = document.getElementById('discoveryMount');
          if (window.DiscoveryEngine && window.DiscoveryEngine.renderAllRows && discoveryHost) {
            try {
              window.userWatchlist = await api('/api/watchlist').catch(() => []);
              window.watchProgressList = await api('/api/progress').catch(() => []);
              await window.DiscoveryEngine.renderAllRows({ useCachedLocal: true });
            } catch (_) {}
          } else if (!window.MediaHubProfileChanged) {
            location.reload();
          }
        } catch (e) {
          const err = document.getElementById('pnErr');
          if (err) err.textContent = e.message || 'Could not switch profile';
          btn.style.opacity = '';
        } finally {
          STATE.busy = false;
        }
      });
    });

    document.body.appendChild(backdrop);
    if (typeof window.mhRegisterOverlay === 'function') window.mhRegisterOverlay('profileNav', closeModal);
    if (window.MHUtil && typeof window.MHUtil.lockScroll === 'function') {
      STATE.unlockScroll = window.MHUtil.lockScroll();
    }
    const first = backdrop.querySelector('.pn-card') || backdrop.querySelector('.pn-close');
    if (window.MHUtil && typeof window.MHUtil.trapFocus === 'function') {
      STATE.releaseFocus = window.MHUtil.trapFocus(backdrop, {
        initialFocus: first,
        onEscape: closeModal
      });
    } else if (first) {
      first.focus();
    }
  }

  function cardHtml(p, active, accountName) {
    const isActive = Number(p.id) === Number(active && active.id);
    return `<button type="button" class="pn-card${isActive ? ' is-active' : ''}" data-profile-id="${esc(p.id)}" title="${esc(p.profile_name)}">
      <span class="pn-big" style="background:${esc(colorOf(p))}">${avatarHtml(p, 34)}</span>
      <span class="pn-card-name">${esc(p.profile_name || 'Profile')}</span>
      ${accountName ? `<span class="pn-card-account">${esc(accountName)}</span>` : ''}
    </button>`;
  }

  function buildButton(trigger) {
    const me = STATE.me;
    const p = activeProfile(me);
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'pn-btn';
    btn.id = 'profileNavBtn';
    btn.title = 'Switch profile';
    btn.setAttribute('aria-haspopup', 'dialog');
    btn.innerHTML = `<span class="pn-avatar" style="background:${esc(colorOf(p))}">${avatarHtml(p, 16)}</span><span class="pn-name">${esc((p && p.profile_name) || (me.user && me.user.username) || 'Profile')}</span>`;
    btn.addEventListener('click', (e) => { e.preventDefault(); openModal(); });
    if (trigger) {
      // Existing page control (e.g. account.html's profile chip): turn it into the switcher trigger
      trigger.addEventListener('click', (e) => { e.preventDefault(); openModal(); });
      trigger.setAttribute('aria-haspopup', 'dialog');
      syncNavChrome(me);
      return null;
    }
    return btn;
  }

  async function init() {
    const nav = document.querySelector('.navbar');
    if (!nav) return;
    let host = nav.querySelector('.nav-right');
    if (!host) {
      // account.html / admin.html keep their nav links in a plain flex div — use the last one
      const groups = Array.from(nav.children).filter((c) => c.tagName === 'DIV');
      host = groups[groups.length - 1] || nav;
    }
    let me;
    try { me = await api('/api/auth/me'); } catch (_) { return; }
    if (!me || !me.user) return;
    STATE.me = me;
    injectStyle();

    const existing = document.getElementById('profileChip') || document.querySelector('[data-profile-switcher]');
    if (existing) { buildButton(existing); return; }
    if (document.getElementById('profileNavBtn')) return;

    const btn = buildButton(null);
    if (!btn) return;
    host.appendChild(btn);
  }

  window.openProfileSwitcher = openModal;
  window.closeProfileSwitcher = closeModal;
  window.MHProfileNavSync = syncNavChrome;
  window.addEventListener('profile-switched', (ev) => {
    if (ev && ev.detail) syncNavChrome(ev.detail);
  });

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
