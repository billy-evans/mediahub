'use strict';

/**
 * MediaHub spatial + DOM audit.
 *
 * Runs against the STAGING server (:3001, hubdb_test) using a real staging
 * session cookie. Never points at production.
 *
 * Coverage (MASTER_TODO block 7):
 *   7.3 zero console errors / uncaught exceptions
 *   7.4 no horizontal document overflow
 *   7.5 bounding boxes for nav, row cards, modal controls
 *   7.6 vertical scroll reachability top -> bottom -> top
 *   7.7 subtitle offset buttons shift live VTTCue timings
 */

const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');
const { test, expect } = require('@playwright/test');

const BASE_URL = process.env.MH_BASE_URL || 'http://127.0.0.1:3001';
const TOKEN_PATH = process.env.MH_SESSION_FILE || '/tmp/mh_staging_token';

function loadOrMintSessionToken() {
  try {
    if (fs.existsSync(TOKEN_PATH)) {
      const existing = fs.readFileSync(TOKEN_PATH, 'utf8').trim();
      if (existing) return existing;
    }
  } catch (_) {}
  try {
    const scriptPath = path.join(__dirname, '..', 'scripts', 'staging-session.js');
    const raw = execFileSync(process.execPath, [scriptPath], { encoding: 'utf8', timeout: 15_000 });
    const parsed = JSON.parse(raw.trim());
    if (parsed && parsed.token) {
      try { fs.writeFileSync(TOKEN_PATH, parsed.token); } catch (_) {}
      return parsed.token;
    }
  } catch (err) {
    throw new Error(
      `Staging session token not found at ${TOKEN_PATH} and auto-mint failed (${err.message}). ` +
      'Run scripts/staging-session.js first.'
    );
  }
  throw new Error(`Unable to obtain staging session token from ${TOKEN_PATH}`);
}

const SESSION_TOKEN = loadOrMintSessionToken();

const PAGES = [
  {
    name: 'home',
    path: '/?noprofile=1',
    ready: '#appShell:not(.hidden)',
    cardSelector: '#discoveryMount .media-card',
    extra: async (page) => {
      await expect(page.locator('#navSearchInput')).toBeVisible();
      await expect(page.locator('#navVoiceSearchBtn')).toBeVisible();
      expect(await page.locator('#navSearchInput').getAttribute('aria-label')).toBe('Search MediaHub');

      const carousel = await page.evaluate(() => {
        const scroller = document.querySelector('#discoveryMount .horizontal-scroller');
        if (!scroller) return null;
        const styles = getComputedStyle(scroller);
        return { top: parseFloat(styles.paddingTop), bottom: parseFloat(styles.paddingBottom) };
      });
      expect(carousel, 'discovery rows must render a horizontal carousel').not.toBeNull();
      expect(carousel.top, 'carousel top padding must absorb the -5px hover lift').toBeGreaterThanOrEqual(8);
      expect(carousel.bottom, 'carousel bottom padding must absorb the card shadow').toBeGreaterThanOrEqual(12);

      await page.keyboard.press('Tab');
      const focusRing = await page.evaluate(() => {
        const el = document.activeElement;
        const styles = getComputedStyle(el);
        return { tag: el.tagName, style: styles.outlineStyle, width: parseFloat(styles.outlineWidth) };
      });
      expect(['solid', 'auto']).toContain(focusRing.style);
      expect(focusRing.width).toBeGreaterThanOrEqual(2);
    }
  },
  {
    name: 'search',
    path: '/search.html',
    ready: '#catalogGrid',
    cardSelector: '#catalogGrid .media-card',
    extra: async (page) => {
      await expect(page.locator('#searchInput')).toBeVisible();
      await expect(page.locator('#voiceSearchBtn')).toBeVisible();
    }
  },
  {
    name: 'account',
    path: '/account.html',
    ready: 'main.container',
    extra: async (page) => {
      await expect(page.locator('#accounts')).toBeVisible();
      await expect(page.locator('header.navbar')).toBeVisible();
    }
  },
  {
    name: 'admin',
    path: '/admin.html',
    ready: 'main.container',
    extra: async (page) => {
      const sections = page.locator('main .dashboard-card');
      expect(await sections.count()).toBeGreaterThan(0);
      await expect(page.locator('main .dashboard-card').first()).toBeVisible();
    }
  },
  {
    name: 'labels',
    path: '/labels.html',
    ready: 'body.ready #app',
    navSelector: 'header.top',
    extra: async (page) => {
      await expect(page.locator('#labelList .label-row').first()).toBeVisible();
      await expect(page.locator('#placesGrid')).toBeVisible();
      await expect(page.locator('#poster')).toBeVisible();
    }
  },
  {
    name: 'discord-activity',
    path: '/discord/activity',
    ready: '#authPill',
    navSelector: 'header',
    extra: async (page) => {
      await expect(page.locator('#joinCard')).toBeVisible();
      await expect(page.locator('#joinCode')).toBeVisible();
      await expect(page.locator('#joinForm button[type="submit"]')).toBeVisible();
      await expect(page.locator('#createCard')).toBeVisible();
    }
  }
];

function trackErrors(page, origin = BASE_URL) {
  const errors = [];
  page.on('pageerror', (error) => errors.push(`pageerror: ${error.message}`));
  page.on('console', (message) => {
    if (message.type() !== 'error') return;
    const location = (message.location() && message.location().url) || '';
    // Cross-origin artwork/CDN failures are environmental; JS and same-origin
    // resource failures are real regressions and still fail the audit.
    if (location && !location.startsWith(origin)) return;
    errors.push(`console: ${message.text()}${location ? ` @ ${location}` : ''}`);
  });
  page.on('response', (res) => {
    const url = res.url();
    if (!url.startsWith(origin)) return;
    const pathname = new URL(url).pathname;
    const isStatic =
      /\.(css|js|ico|png|svg|woff2?|json)$/i.test(pathname) ||
      pathname === '/favicon.ico' ||
      pathname === '/apple-touch-icon.png';
    if (isStatic && res.status() >= 400) {
      errors.push(`http ${res.status()}: ${pathname}`);
    }
  });
  return errors;
}

async function viewportMetrics(page) {
  return page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    clientWidth: document.documentElement.clientWidth,
    innerWidth: window.innerWidth,
    scrollHeight: document.documentElement.scrollHeight,
    innerHeight: window.innerHeight
  }));
}

async function expectNoHorizontalOverflow(page) {
  const metrics = await viewportMetrics(page);
  expect(
    metrics.scrollWidth,
    `document scrollWidth ${metrics.scrollWidth}px must not exceed viewport ${metrics.innerWidth}px`
  ).toBeLessThanOrEqual(metrics.innerWidth + 1);
}

async function expectNavInsideViewport(page, selector = 'header.navbar') {
  const nav = page.locator(selector).first();
  await expect(nav).toBeVisible();
  const box = await nav.boundingBox();
  expect(box, 'navbar must have a bounding box').not.toBeNull();
  const width = await page.evaluate(() => window.innerWidth);
  expect(box.x).toBeGreaterThanOrEqual(-1);
  expect(box.x + box.width).toBeLessThanOrEqual(width + 1);
  expect(box.height).toBeGreaterThan(20);
}

async function expectScrollReachability(page) {
  const metrics = await viewportMetrics(page);
  if (metrics.scrollHeight <= metrics.innerHeight + 40) {
    // Short page: prove it starts at the top and stays there.
    expect(await page.evaluate(() => window.scrollY)).toBe(0);
    return;
  }

  await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
  await page.waitForTimeout(150);
  const bottomY = await page.evaluate(() => window.scrollY);
  expect(bottomY, 'page must scroll down to the bottom').toBeGreaterThan(0);

  await page.evaluate(() => window.scrollTo(0, 0));
  await page.waitForTimeout(150);
  expect(await page.evaluate(() => window.scrollY), 'page must scroll back to the top').toBe(0);
}

test.beforeEach(async ({ context }) => {
  await context.addCookies([
    {
      name: 'mh_session',
      value: SESSION_TOKEN,
      url: BASE_URL,
      httpOnly: true,
      sameSite: 'Lax'
    }
  ]);
});

for (const spec of PAGES) {
  test(`${spec.name}: layout, overflow, console and scroll audit`, async ({ page }) => {
    const errors = trackErrors(page);

    const response = await page.goto(BASE_URL + spec.path, { waitUntil: 'domcontentloaded' });
    expect(response, 'navigation must return a response').not.toBeNull();
    expect(response.status(), `${spec.path} must return HTTP 200`).toBe(200);

    await page.locator(spec.ready).first().waitFor({ state: 'visible', timeout: 30_000 });
    // Let the client hydrate rows/panels before measuring.
    await page.waitForTimeout(1500);

    await expectNoHorizontalOverflow(page);
    await expectNavInsideViewport(page, spec.navSelector || 'header.navbar');

    const tokens = await page.evaluate(() => {
      const styles = getComputedStyle(document.documentElement);
      return {
        accent: styles.getPropertyValue('--accent').trim(),
        background: styles.getPropertyValue('--bg-primary').trim()
      };
    });
    expect(tokens.accent, 'every page must use the mandated accent token').toBe('#e50914');
    expect(tokens.background, 'every page must use the mandated background token').toBe('#07080c');

    if (spec.cardSelector) {
      const cards = page.locator(spec.cardSelector);
      await expect(cards.first()).toBeVisible({ timeout: 20_000 });
      expect(await cards.count(), 'page must render discovery/search cards').toBeGreaterThan(0);
      const box = await cards.first().boundingBox();
      expect(box).not.toBeNull();
      expect(box.width).toBeGreaterThan(60);
      expect(box.height).toBeGreaterThan(60);
      const innerWidth = await page.evaluate(() => window.innerWidth);
      expect(box.x + box.width).toBeLessThanOrEqual(innerWidth + 1);
    }

    await spec.extra(page);
    await expectScrollReachability(page);

    expect(errors, `console/page errors on ${spec.path}`).toEqual([]);
  });
}

test('modal: in-viewport panel, scrollable body, top-most-only Escape', async ({ page }) => {
  const errors = trackErrors(page);

  await page.route('**/api/media/**/enriched*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        details: {
          title: 'Audit Movie',
          name: 'Audit Movie',
          overview: 'Deterministic modal fixture for the spatial audit.',
          release_date: '2020-01-01',
          genres: [{ id: 28, name: 'Action' }],
          vote_average: 7.5
        },
        credits: { cast: [], crew: [] },
        similar: []
      })
    });
  });
  await page.route('**/api/source/**', async (route) => {
    await route.fulfill({ status: 200, contentType: 'application/json', body: '{"sources":[]}' });
  });

  await page.goto(BASE_URL + '/?noprofile=1', { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });
  await page.waitForTimeout(1000);

  await page.evaluate(() => window.openMediaModal('movie', 335984));
  const modal = page.locator('#mediaModal');
  await expect(modal).toBeVisible();

  await expect(modal).toHaveAttribute('role', 'dialog');
  await expect(modal).toHaveAttribute('aria-modal', 'true');

  const geometry = await page.evaluate(() => {
    const panel = document.querySelector('#mediaModal .modal-panel');
    const body = document.querySelector('#mediaModal .modal-body-content');
    const closeBtn = Array.from(document.querySelectorAll('#mediaModal button')).find(
      (button) => button.textContent.trim() === 'Close'
    );
    const rect = panel.getBoundingClientRect();
    const closeRect = closeBtn.getBoundingClientRect();
    return {
      panel: { left: rect.left, top: rect.top, right: rect.right, bottom: rect.bottom },
      close: { left: closeRect.left, top: closeRect.top, right: closeRect.right, bottom: closeRect.bottom },
      closeName: closeBtn.getAttribute('aria-label') || closeBtn.textContent.trim(),
      panelOverflow: getComputedStyle(panel).overflowY,
      bodyPadding: getComputedStyle(body).paddingTop,
      innerWidth: window.innerWidth,
      innerHeight: window.innerHeight
    };
  });

  expect(geometry.panel.left).toBeGreaterThanOrEqual(-1);
  expect(geometry.panel.top).toBeGreaterThanOrEqual(-1);
  expect(geometry.panel.right).toBeLessThanOrEqual(geometry.innerWidth + 1);
  expect(geometry.panel.bottom).toBeLessThanOrEqual(geometry.innerHeight + 1);
  expect(geometry.close.left).toBeGreaterThanOrEqual(-1);
  expect(geometry.close.right).toBeLessThanOrEqual(geometry.innerWidth + 1);
  expect(geometry.close.bottom).toBeLessThanOrEqual(geometry.innerHeight + 1);
  expect(geometry.closeName.length).toBeGreaterThan(0);
  expect(['auto', 'scroll']).toContain(geometry.panelOverflow);
  expect(geometry.bodyPadding).not.toBe('0px');

  // Two real overlays: dice (top-most) must close first, media modal second.
  await page.evaluate(() => window.openDiceRollModal());
  await expect(page.locator('#diceRollModal')).toBeVisible();

  await page.keyboard.press('Escape');
  await expect(page.locator('#diceRollModal')).toBeHidden();
  await expect(modal).toBeVisible();

  await page.keyboard.press('Escape');
  await expect(modal).toBeHidden();

  // Outside click on the backdrop also respects the stack.
  await page.evaluate(() => window.openMediaModal('movie', 335984));
  await expect(modal).toBeVisible();
  await page.mouse.click(2, 2);
  await expect(modal).toBeHidden();

  await expectNoHorizontalOverflow(page);
  expect(errors, 'modal interaction must not raise console errors').toEqual([]);
});

test('watch party player: subtitle offset buttons shift live cues', async ({ page }) => {
  const errors = trackErrors(page);

  await page.goto(BASE_URL + '/?noprofile=1', { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });
  await page.waitForTimeout(800);

  const room = await page.evaluate(async () => {
    const response = await fetch('/api/watch-party/create', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ tmdbId: 335984, mediaType: 'movie', title: 'UI Audit Subtitle Fixture' })
    });
    return response.json();
  });
  expect(room.roomId, 'staging must create a watch party room').toMatch(/^PARTY-[A-F0-9]+$/);

  await page.goto(`${BASE_URL}/watch.html?party=${encodeURIComponent(room.roomId)}`, {
    waitUntil: 'domcontentloaded'
  });
  await page.locator('#subOffsetMinus').waitFor({ state: 'visible', timeout: 30_000 });

  await expect(page.locator('#subOffsetMinus')).toBeVisible();
  await expect(page.locator('#subOffsetPlus')).toBeVisible();
  await expect(page.locator('#subOffsetReset')).toBeVisible();
  await expect(page.locator('#subOffsetLabel')).toHaveText('0ms');

  // At every viewport (including mobile 390px), #subOffsetPlus must render a
  // visible icon or text — never an empty box.
  const plusHasVisibleContent = await page.evaluate(() => {
    const btn = document.getElementById('subOffsetPlus');
    if (!btn) return false;
    const svg = btn.querySelector('svg');
    if (svg) {
      const r = svg.getBoundingClientRect();
      if (r.width >= 8 && r.height >= 8) return true;
    }
    const span = btn.querySelector('span');
    if (span && getComputedStyle(span).display !== 'none' && span.textContent.trim().length > 0) return true;
    return false;
  });
  expect(plusHasVisibleContent, '#subOffsetPlus must render visible icon or text').toBe(true);

  const inert = await page.evaluate(() => {
    window.__auditTrack = document.getElementById('mhVideo').addTextTrack('subtitles', 'Audit', 'en');
    window.__auditTrack.mode = 'hidden';
    window.__auditTrack.addCue(new VTTCue(10, 12, 'Audit cue'));
    window.changeSubtitleTrack(0);
    return window.__auditTrack.cues[0].startTime;
  });
  expect(inert).toBeCloseTo(10, 2);

  await page.locator('#subOffsetPlus').click();
  await expect(page.locator('#subOffsetLabel')).toHaveText('+100ms');
  expect(await page.evaluate(() => window.__auditTrack.cues[0].startTime)).toBeCloseTo(10.1, 2);

  await page.locator('#subOffsetMinus').click();
  await expect(page.locator('#subOffsetLabel')).toHaveText('0ms');
  expect(await page.evaluate(() => window.__auditTrack.cues[0].startTime)).toBeCloseTo(10, 2);

  await page.locator('#subOffsetMinus').click();
  await expect(page.locator('#subOffsetLabel')).toHaveText('-100ms');
  expect(await page.evaluate(() => window.__auditTrack.cues[0].startTime)).toBeCloseTo(9.9, 2);

  await page.locator('#subOffsetReset').click();
  await expect(page.locator('#subOffsetLabel')).toHaveText('0ms');
  expect(await page.evaluate(() => window.__auditTrack.cues[0].startTime)).toBeCloseTo(10, 2);

  await expectNoHorizontalOverflow(page);
  expect(errors, 'watch page must not raise console errors').toEqual([]);
});

test('watch-party alias exposes the same room engine as /api/party', async ({ request }) => {
  const alias = await request.get(`${BASE_URL}/api/watch-party/health`);
  expect(alias.status()).toBe(200);
  expect((await alias.json()).ok).toBe(true);

  const canonical = await request.get(`${BASE_URL}/api/party/health`);
  expect(canonical.status()).toBe(200);
  expect((await canonical.json()).ok).toBe(true);
});

test('voice search: Web Speech API wiring fills the query and submits', async ({ context, page }) => {
  await context.addInitScript(() => {
    class FakeSpeechRecognition {
      constructor() {
        window.__fakeRecognition = this;
      }
      start() {
        this.started = (this.started || 0) + 1;
        if (typeof this.onstart === 'function') this.onstart();
      }
      stop() {
        if (typeof this.onend === 'function') this.onend();
      }
    }
    Object.defineProperty(window, 'webkitSpeechRecognition', {
      value: FakeSpeechRecognition,
      configurable: true,
      writable: true
    });
    Object.defineProperty(window, 'SpeechRecognition', {
      value: undefined,
      configurable: true,
      writable: true
    });
  });

  const errors = trackErrors(page);
  await page.goto(BASE_URL + '/?noprofile=1', { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });
  await page.waitForTimeout(500);

  await page.locator('#navVoiceSearchBtn').click();
  await expect(page.locator('#navVoiceSearchBtn')).toHaveClass(/is-listening/);
  expect(await page.evaluate(() => window.__fakeRecognition && window.__fakeRecognition.started)).toBe(1);

  await page.evaluate(() => {
    const results = [{ 0: { transcript: 'inception' }, isFinal: true }];
    window.__fakeRecognition.onresult({ resultIndex: 0, results });
  });
  await expect(page).toHaveURL(/\/search\.html\?q=inception/);
  expect(errors, 'voice recognition wiring must not raise console errors').toEqual([]);
});

test('voice search: insecure LAN origin focuses the input and shows the HTTPS tooltip', async ({ context, page }) => {
  const lanOrigin = 'http://127.0.0.1:3001';
  await context.addCookies([
    {
      name: 'mh_session',
      value: SESSION_TOKEN,
      url: lanOrigin,
      httpOnly: true,
      sameSite: 'Lax'
    }
  ]);
  const errors = trackErrors(page, lanOrigin);

  await page.goto(lanOrigin + '/?noprofile=1', { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });
  await page.waitForTimeout(800);

  expect(await page.evaluate(() => window.isSecureContext)).toBe(false);
  expect(await page.evaluate(() => Boolean(window.MHVoiceSearch && window.MHVoiceSearch.attach))).toBe(true);

  await page.locator('#navVoiceSearchBtn').click();
  const tip = page.locator('.mh-voice-tip.is-visible');
  await expect(tip).toBeVisible();
  await expect(tip).toContainText('secure origin');
  await expect(tip).toContainText('HTTPS');
  expect(await page.evaluate(() => document.activeElement && document.activeElement.id)).toBe('navSearchInput');

  await expectNoHorizontalOverflow(page);
  expect(errors, 'voice fallback must not raise console errors').toEqual([]);
});

// ============================================================================
// WEB V2 — COMMAND PALETTE, TV COMPANION REMOTE & FILMOGRAPHY DRAWER
// ============================================================================

test('web v2: command palette opens on Ctrl+K, filters the catalog and closes on Escape', async ({ page }) => {
  const errors = trackErrors(page);
  await page.goto(BASE_URL + '/?noprofile=1', { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });
  await page.waitForTimeout(800);

  expect(await page.evaluate(() => Boolean(window.MHWebV2 && window.MHWebV2.version))).toBe(true);

  await page.keyboard.press('Control+k');
  const palette = page.locator('#mhPalette');
  await expect(palette).toBeVisible();
  await expect(palette).toHaveClass(/open/);

  await page.locator('#mhPaletteInput').fill('inception');
  await expect(page.locator('#mhPaletteResults .mh-palette-item').first()).toBeVisible({ timeout: 15_000 });
  expect(await page.locator('#mhPaletteResults .mh-palette-item').count()).toBeGreaterThan(0);

  // Arrow navigation must not throw.
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('ArrowUp');

  await page.keyboard.press('Escape');
  await expect(palette).toBeHidden();

  // "/" opens it too when not typing.
  await page.keyboard.press('/');
  await expect(palette).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(palette).toBeHidden();

  await expectNoHorizontalOverflow(page);
  expect(errors, 'command palette must not raise console errors').toEqual([]);
});

test('web v2: TV companion remote bar renders and the handoff bridge round-trips', async ({ page, request }) => {
  const errors = trackErrors(page);

  // Bootstrap a session from loopback, then drive the bridge with real HTTP.
  const boot = await request.post(`${BASE_URL}/api/tv/bootstrap-session`, {
    data: { username: 'admin', device: 'playwright' }
  });
  expect(boot.status()).toBe(200);
  const token = (await boot.json()).token;
  expect(token && token.length).toBeGreaterThan(32);

  const unauthCtx = await require('@playwright/test').request.newContext();
  try {
    const unauth = await unauthCtx.post(`${BASE_URL}/api/tv/remote/command`, { data: { command: 'pause' } });
    expect(unauth.status()).toBe(401);
  } finally {
    await unauthCtx.dispose();
  }

  const cookie = `mh_session=${token}`;
  const handoff = await request.post(`${BASE_URL}/api/tv/remote/command`, {
    headers: { Cookie: cookie },
    data: { command: 'play', tmdbId: 27205, mediaType: 'movie', title: 'Inception', positionSec: 2052 }
  });
  expect(handoff.status()).toBe(200);
  const handoffBody = await handoff.json();
  expect(handoffBody.ok).toBe(true);
  expect(handoffBody.state.positionSec).toBe(2052);

  const state = await request.get(`${BASE_URL}/api/tv/remote/state`, { headers: { Cookie: cookie } });
  expect(state.status()).toBe(200);
  expect((await state.json()).positionSec).toBe(2052);

  const bad = await request.post(`${BASE_URL}/api/tv/remote/command`, {
    headers: { Cookie: cookie }, data: { command: 'nonsense' }
  });
  expect(bad.status()).toBe(400);

  await page.goto(BASE_URL + '/?noprofile=1', { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });
  await page.waitForTimeout(900);

  await expect(page.locator('#mhTvBar')).toHaveCount(1);
  expect(await page.evaluate(() => Boolean(window.MHTV && typeof window.MHTV.handoff === 'function'))).toBe(true);

  // The companion bar exposes play/pause, ±100ms subtitle and search-to-TV controls.
  await expect(page.locator('#mhTvBar [data-tv-action="toggle"]')).toBeAttached();
  await expect(page.locator('#mhTvBar [data-tv-action="sub-minus"]')).toBeAttached();
  await expect(page.locator('#mhTvBar [data-tv-action="sub-plus"]')).toBeAttached();
  await expect(page.locator('#mhTvBar input[data-tv-action="search"]')).toBeAttached();

  await expectNoHorizontalOverflow(page);
  expect(errors, 'TV companion bar must not raise console errors').toEqual([]);
});

test('web v2: modal shows Play on Google TV and cast opens the in-modal filmography drawer', async ({ page }) => {
  const errors = trackErrors(page);

  await page.route('https://image.tmdb.org/t/p/w185/**', async (route) => {
    const tinyPng = Buffer.from(
      'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
      'base64'
    );
    await route.fulfill({ status: 200, contentType: 'image/png', body: tinyPng });
  });
  await page.route('**/api/media/**/enriched*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        details: {
          title: 'Filmography Fixture',
          name: 'Filmography Fixture',
          overview: 'Deterministic fixture for the V2 filmography drawer.',
          release_date: '2010-07-15',
          status: 'Released',
          runtime: 148,
          genres: [{ id: 878, name: 'Science Fiction' }],
          vote_average: 8.4,
          weightedRating: 8.3,
          vote_count: 40000
        },
        credits: {
          cast: [{ id: 6193, name: 'Leonardo DiCaprio', character: 'Cobb', profile_path: '/wo2hJpn04vbtmh0B9utCFdsQhxM.jpg' }],
          crew: [{ id: 525, name: 'Christopher Nolan', job: 'Director', profile_path: '/xuAIuYSmsUzKlUMBFGVZaWsY3DZ.jpg' }]
        },
        similar: []
      })
    });
  });
  await page.route('**/api/source/**', async (route) => {
    await route.fulfill({ status: 200, contentType: 'application/json', body: '{"sources":[]}' });
  });

  await page.goto(BASE_URL + '/?noprofile=1', { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });
  await page.waitForTimeout(900);

  await page.evaluate(() => window.openMediaModal('movie', 335984));
  const modal = page.locator('#mediaModal');
  await expect(modal).toBeVisible();
  await expect(page.locator('#modalPlayOnTvBtn')).toBeVisible();
  await expect(page.locator('#modalPlayOnTvBtn')).toContainText('Google TV');

  const cast = page.locator('#modalCastContainer .cast-pill').first();
  await expect(cast).toBeVisible();

  // Cast avatars with real profile_path must remain compact circular thumbnails (<= 36px).
  const avatarBox = await page.locator('#modalCastContainer .cast-avatar img').first().boundingBox();
  expect(avatarBox, 'cast avatar img must render').not.toBeNull();
  expect(avatarBox.width).toBeGreaterThan(0);
  expect(avatarBox.width).toBeLessThanOrEqual(36);
  expect(avatarBox.height).toBeLessThanOrEqual(36);

  await cast.click();

  const drawer = page.locator('#mhFilmographyDrawer');
  await expect(drawer).toBeVisible({ timeout: 15_000 });
  await expect(drawer.locator('#mhFilmTitle')).toContainText('Christopher Nolan');
  await expect(drawer.locator('[data-film-item]').first()).toBeVisible({ timeout: 15_000 });

  // Escape closes only the top-most (drawer), keeping the modal open.
  await page.keyboard.press('Escape');
  await expect(drawer).toBeHidden();
  await expect(modal).toBeVisible();

  expect(errors, 'filmography drawer must not raise console errors').toEqual([]);
});
