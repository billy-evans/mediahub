'use strict';

/**
 * MediaHub Web Perfection Regression Suite.
 *
 * Verifies every P0/P1 fix against staging (:3001) in real Chromium across
 * desktop and mobile viewports.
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
  const scriptPath = path.join(__dirname, '..', 'scripts', 'staging-session.js');
  const raw = execFileSync(process.execPath, [scriptPath], { encoding: 'utf8', timeout: 15_000 });
  const parsed = JSON.parse(raw.trim());
  if (!parsed || !parsed.token) throw new Error('staging-session.js did not return a token');
  try { fs.writeFileSync(TOKEN_PATH, parsed.token); } catch (_) {}
  return parsed.token;
}

const SESSION_TOKEN = loadOrMintSessionToken();

function trackErrors(page, origin = BASE_URL) {
  const errors = [];
  page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`));
  page.on('console', (msg) => {
    if (msg.type() !== 'error') return;
    const loc = (msg.location() && msg.location().url) || '';
    if (loc && !loc.startsWith(origin)) return;
    errors.push(`console: ${msg.text()}${loc ? ` @ ${loc}` : ''}`);
  });
  return errors;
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

test('icons & manifest: favicon.ico, apple-touch-icon.png, icon-192.png, icon-512.png return 200', async ({ request }) => {
  for (const asset of ['/favicon.ico', '/apple-touch-icon.png', '/icon-192.png', '/icon-512.png', '/manifest.json']) {
    const res = await request.get(`${BASE_URL}${asset}`);
    expect(res.status(), `${asset} must return HTTP 200`).toBe(200);
    const body = await res.body();
    expect(body.length, `${asset} must be non-empty`).toBeGreaterThan(100);
  }
  const manifest = await (await request.get(`${BASE_URL}/manifest.json`)).json();
  expect(manifest.background_color).toBe('#07080c');
  expect(manifest.theme_color).toBe('#07080c');
  expect(manifest.icons.some((i) => i.src === '/icon-192.png')).toBe(true);
  expect(manifest.icons.some((i) => i.src === '/icon-512.png')).toBe(true);
});

test('watch page: Handoff to Google TV sends real session payload & is styled', async ({ page }) => {
  const errors = trackErrors(page);
  let capturedCommand = null;

  await page.route('**/api/tmdb/movie/27205', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ id: 27205, title: 'Inception', release_date: '2010-07-16' })
    });
  });
  await page.route('**/api/progress/resolve/movie/27205*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        preferredHash: 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
        isLocalReady: true,
        currentTimeSec: 615
      })
    });
  });
  await page.route('**/api/stream/meta/**', async (route) => {
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ durationSec: 8880, audioTracks: [] }) });
  });
  await page.route('**/api/subtitles/**', async (route) => {
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ tracks: [] }) });
  });
  await page.route('**/api/stream/swarm/**', async (route) => {
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ source: 'local', active: false }) });
  });
  await page.route('**/api/stream/local/**', async (route) => {
    await route.fulfill({ status: 200, contentType: 'video/mp4', body: '' });
  });
  await page.route('**/api/stream/transcode/**', async (route) => {
    await route.fulfill({ status: 200, contentType: 'video/mp4', body: '' });
  });
  await page.route('**/api/tv/remote/command', async (route) => {
    capturedCommand = JSON.parse(route.request().postData() || '{}');
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ ok: true, delivered: 1, state: { online: true, title: capturedCommand.title } })
    });
  });

  await page.goto(`${BASE_URL}/watch.html?type=movie&tmdb=27205`, { waitUntil: 'domcontentloaded' });
  const btn = page.locator('#mhHandoffTvBtn');
  await expect(btn).toBeVisible({ timeout: 20_000 });

  // Button must have real styling (not unstyled browser default gray button).
  const bg = await btn.evaluate((el) => getComputedStyle(el).backgroundImage);
  expect(bg).toContain('gradient');

  await btn.click();
  await expect.poll(() => capturedCommand, { timeout: 10_000 }).not.toBeNull();
  expect(capturedCommand.command).toBe('play');
  expect(capturedCommand.tmdbId).toBe(27205);
  expect(capturedCommand.mediaType).toBe('movie');
  expect(capturedCommand.title).toBe('Inception');
  expect(capturedCommand.positionSec).toBe(615);

  await expect(page.locator('.mh-toast')).toContainText('Inception');
  expect(errors).toEqual([]);
});

test('watch page: subtitle [/] shifts once (±100ms), off/on toggle does NOT double-shift, Escape closes palette without exiting', async ({ page }) => {
  const errors = trackErrors(page);

  await page.goto(`${BASE_URL}/?noprofile=1`, { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });

  const room = await page.evaluate(async () => {
    const r = await fetch('/api/watch-party/create', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ tmdbId: 335984, mediaType: 'movie', title: 'Perfection Subtitle Fixture' })
    });
    return r.json();
  });

  await page.goto(`${BASE_URL}/watch.html?party=${encodeURIComponent(room.roomId)}`, { waitUntil: 'domcontentloaded' });
  await page.locator('#subOffsetLabel').waitFor({ state: 'visible', timeout: 20_000 });

  await page.evaluate(() => {
    window.__perfTrack = document.getElementById('mhVideo').addTextTrack('subtitles', 'PerfTest', 'en');
    window.__perfTrack.mode = 'hidden';
    window.__perfTrack.addCue(new VTTCue(20, 22, 'Original timing cue'));
    window.changeSubtitleTrack(0);
  });

  // Single ']' press must shift ONCE by +100ms (not +600ms from duplicate handlers).
  await page.keyboard.press(']');
  await expect(page.locator('#subOffsetLabel')).toHaveText('+100ms');
  expect(await page.evaluate(() => window.__perfTrack.cues[0].startTime)).toBeCloseTo(20.1, 2);

  // Single '[' press returns cleanly to 0ms, second '[' goes to -100ms.
  await page.keyboard.press('[');
  await expect(page.locator('#subOffsetLabel')).toHaveText('0ms');
  await page.keyboard.press(']');
  await page.keyboard.press(']');
  await expect(page.locator('#subOffsetLabel')).toHaveText('+200ms');
  expect(await page.evaluate(() => window.__perfTrack.cues[0].startTime)).toBeCloseTo(20.2, 2);

  // Toggling subtitles OFF (-1) then ON (0) must NOT double-shift to 20.4s!
  await page.evaluate(() => {
    window.changeSubtitleTrack(-1);
    window.changeSubtitleTrack(0);
  });
  expect(await page.evaluate(() => window.__perfTrack.cues[0].startTime)).toBeCloseTo(20.2, 2);

  // Reset returns to exact 20.0s.
  await page.locator('#subOffsetReset').click();
  expect(await page.evaluate(() => window.__perfTrack.cues[0].startTime)).toBeCloseTo(20.0, 2);

  // Open command palette on watch page and press Escape: closes palette ONLY, does NOT exit watch.html.
  await page.keyboard.press('Control+k');
  await expect(page.locator('#mhPalette')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(page.locator('#mhPalette')).toBeHidden();
  await page.waitForTimeout(300);
  expect(page.url()).toContain('/watch.html');

  expect(errors).toEqual([]);
});

test('labels.html: /admin.html link, TOP 10 toggles #rankField, .card hover does not zoom/transform', async ({ page }) => {
  const errors = trackErrors(page);

  await page.goto(`${BASE_URL}/labels.html`, { waitUntil: 'domcontentloaded' });
  await page.locator('body.ready #app').waitFor({ state: 'visible', timeout: 20_000 });

  // No broken /admin link anywhere on the page; valid /admin.html link exists.
  expect(await page.locator('a[href="/admin"]').count()).toBe(0);
  expect(await page.locator('a[href="/admin.html"]').count()).toBeGreaterThan(0);

  // Initially TOP 10 is unticked so #rankField is hidden.
  const top10Box = page.locator('#sampleFacts input[data-fact="TOP 10"]');
  await expect(top10Box).toBeVisible();
  await expect(page.locator('#rankField')).toBeHidden();

  // Ticking TOP 10 shows #rankField immediately.
  await top10Box.check();
  await expect(page.locator('#rankField')).toBeVisible();

  // Unticking hides it again.
  await top10Box.uncheck();
  await expect(page.locator('#rankField')).toBeHidden();

  // Hovering an editor .card must NOT apply any transform/scale lift.
  const editorCard = page.locator('main .card').nth(1);
  await editorCard.hover();
  await page.waitForTimeout(250);
  const transform = await editorCard.evaluate((el) => getComputedStyle(el).transform);
  expect(transform).toBe('none');

  expect(errors).toEqual([]);
});

test('command palette: Toggle Hide Unreleased targets #navTickUpcoming & Escape keeps #mediaModal open', async ({ page }) => {
  const errors = trackErrors(page);

  await page.route('**/api/media/**/enriched*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        details: { title: 'Stacking Test Movie', release_date: '2023-05-01', vote_average: 8.1, vote_count: 5000 },
        credits: { cast: [], crew: [] },
        similar: []
      })
    });
  });
  await page.route('**/api/source/**', async (route) => {
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ streams: [] }) });
  });

  await page.goto(`${BASE_URL}/?noprofile=1`, { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });

  // Reset checkboxes to checked first.
  const relInitial = await page.locator('#navTickReleased').isChecked();
  const upcInitial = await page.locator('#navTickUpcoming').isChecked();
  expect(relInitial).toBe(true);

  await page.keyboard.press('Control+k');
  await expect(page.locator('#mhPalette')).toBeVisible();
  await page.locator('#mhPaletteInput').fill('Hide Unreleased');
  await page.locator('#mhPaletteResults .mh-palette-item').first().click();
  await expect(page.locator('#mhPalette')).toBeHidden();

  // #navTickUpcoming must flip; #navTickReleased must remain unchanged!
  expect(await page.locator('#navTickUpcoming').isChecked()).toBe(!upcInitial);
  expect(await page.locator('#navTickReleased').isChecked()).toBe(relInitial);

  // Restore checkbox so we leave clean localStorage state.
  await page.locator('#navTickUpcoming').click();

  // Open #mediaModal, then open #mhPalette on top; Escape closes palette ONLY, keeping modal open.
  await page.evaluate(() => window.openMediaModal('movie', 27205));
  await expect(page.locator('#mediaModal')).toBeVisible();

  await page.keyboard.press('Control+k');
  await expect(page.locator('#mhPalette')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(page.locator('#mhPalette')).toBeHidden();
  await expect(page.locator('#mediaModal')).toBeVisible();

  // Focus trapping inside #mediaModal: Tabbing multiple times stays inside #mediaModal.
  for (let i = 0; i < 12; i++) {
    await page.keyboard.press('Tab');
    const insideModal = await page.evaluate(() => {
      const m = document.getElementById('mediaModal');
      return Boolean(m && m.contains(document.activeElement));
    });
    expect(insideModal, `Tab #${i + 1} must stay trapped inside #mediaModal`).toBe(true);
  }

  // Second Escape closes #mediaModal.
  await page.keyboard.press('Escape');
  await expect(page.locator('#mediaModal')).toBeHidden();

  expect(errors).toEqual([]);
});

test('search.html: empty state, non-looping 500 error state with Retry, and apostrophe recent search', async ({ page }) => {
  const errors = trackErrors(page);
  let smartSearchCalls = 0;
  let forceMode = 'empty';

  await page.route('**/api/search/smart*', async (route) => {
    smartSearchCalls++;
    if (forceMode === 'error') {
      await route.fulfill({ status: 500, contentType: 'application/json', body: JSON.stringify({ error: 'Simulated warehouse error' }) });
    } else if (forceMode === 'apostrophe') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          results: [{ id: 424, media_type: 'movie', title: "Schindler's List", release_date: '1993-12-15', vote_average: 8.6, vote_count: 15000 }],
          hasMore: false,
          timeMs: 3
        })
      });
    } else {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ results: [], hasMore: false, timeMs: 2 })
      });
    }
  });

  await page.goto(`${BASE_URL}/search.html`, { waitUntil: 'domcontentloaded' });
  await page.locator('#searchInput').waitFor({ state: 'visible', timeout: 20_000 });
  // Wait for initial boot catalog hydration so auth/watchlist init settles before testing queries.
  await expect(page.locator('#catalogGrid .media-card').first()).toBeVisible({ timeout: 20_000 });

  // 1. Empty state on 0 results
  forceMode = 'empty';
  await page.locator('#searchInput').fill('zzzznonexistenttitle999');
  await page.locator('#searchInput').press('Enter');
  await expect(page.locator('#catalogStatusBox')).toBeVisible();
  await expect(page.locator('#catalogStatusBox')).toContainText('No results found');

  // 2. Error state on 500 WITHOUT infinite 80ms retry loop
  forceMode = 'error';
  smartSearchCalls = 0;
  await page.locator('#searchInput').fill('triggererror');
  await page.locator('#searchInput').press('Enter');
  await expect(page.locator('#catalogStatusBox .mh-state-panel.is-error')).toBeVisible();
  await expect(page.locator('#catalogStatusBox button', { hasText: 'Retry' })).toBeVisible();
  await page.waitForTimeout(500);
  expect(smartSearchCalls, '500 error must NOT loop infinitely').toBe(1);

  // 3. Apostrophe recent search ("Schindler's List") works cleanly with zero SyntaxErrors
  forceMode = 'apostrophe';
  await page.evaluate(() => {
    localStorage.setItem('mh_recent_searches', JSON.stringify(["Schindler's List"]));
  });
  await page.locator('#searchInput').blur();
  await page.waitForTimeout(250);
  await page.locator('#searchInput').focus();
  const recentItem = page.locator('#recentSearchesMenu .recent-item').first();
  await expect(recentItem).toBeVisible();
  await expect(recentItem).toContainText("Schindler's List");
  await recentItem.dispatchEvent('mousedown');
  await expect(page.locator('#catalogGrid .media-card').first()).toBeVisible({ timeout: 10_000 });
  await expect(page.locator('#catalogGrid .media-card').first()).toContainText("Schindler's List");

  // Filter out only the browser's automatic network log for our intentionally mocked 500.
  const unexpectedErrors = errors.filter((e) => !e.includes('query=triggererror'));
  expect(unexpectedErrors).toEqual([]);
});

test('modal.js & discovery-engine.js: Share Cancel aborts, apostrophe title works, numeric release_year safe, curated order preserved', async ({ page }) => {
  const errors = trackErrors(page);
  let shareCreateCalled = false;
  let qbitDispatchBody = null;

  await page.route('**/api/share/create', async (route) => {
    shareCreateCalled = true;
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ shareUrl: '/watch.html?share=test' }) });
  });
  await page.route('**/api/dispatch/qbittorrent', async (route) => {
    qbitDispatchBody = JSON.parse(route.request().postData() || '{}');
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ok: true }) });
  });
  await page.route('**/api/media/movie/161/enriched*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        details: {
          title: "Ocean's Eleven",
          overview: 'Danny Ocean and his eleven accomplices.',
          release_date: '2001-12-07',
          vote_average: 7.4,
          vote_count: 11000
        },
        credits: { cast: [], crew: [] },
        similar: [],
        anilist: {
          relations: [{ relationType: 'SEQUEL', title: "Ocean's Twelve" }]
        }
      })
    });
  });
  await page.route('**/api/source/movie/161/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        streams: [{
          info_hash: '1111111111111111111111111111111111111111',
          release_title: "Ocean's Eleven 2001 1080p BluRay",
          magnet_url: "magnet:?xt=urn:btih:1111111111111111111111111111111111111111&dn=Ocean's+Eleven",
          quality: '1080p',
          seeders: 42,
          size_bytes: 2_500_000_000,
          source_indexer: 'TestIndexer'
        }],
        timeMs: 5
      })
    });
  });

  await page.goto(`${BASE_URL}/?noprofile=1`, { waitUntil: 'domcontentloaded' });
  await page.locator('#appShell:not(.hidden)').waitFor({ state: 'visible', timeout: 30_000 });

  // 1. Numeric release_year in getMediaReleaseStatus must never throw TypeError
  const statusCheck = await page.evaluate(() => ({
    past: window.getMediaReleaseStatus({ release_year: 2024 }),
    future: window.getMediaReleaseStatus({ release_year: 2099 })
  }));
  expect(statusCheck.past.code).toBe('released');
  expect(statusCheck.future.code).toBe('upcoming');

  // 2. Curated row order must be preserved in applyRowRestrictions()
  const curatedOrder = await page.evaluate(() => {
    const items = [
      { id: 10, title: 'Low Votes First', release_date: '2020-01-01', vote_average: 6.0, vote_count: 10 },
      { id: 20, title: 'High Votes Second', release_date: '2020-01-01', vote_average: 9.2, vote_count: 50000 },
      { id: 30, title: 'Mid Votes Third', release_date: '2020-01-01', vote_average: 7.5, vote_count: 500 }
    ];
    const out = window.applyRowRestrictions(items, { type: 'curated', id: 'test-curated', limit: 10 });
    return out.map((x) => x.id);
  });
  expect(curatedOrder).toEqual([10, 20, 30]);

  // 3. Open modal for apostrophe title ("Ocean's Eleven"), test Save to Server & Share Cancel
  await page.evaluate(() => window.openMediaModal('movie', 161));
  await expect(page.locator('#mediaModal')).toBeVisible();
  await expect(page.locator('#modalMediaTitle')).toHaveText("Ocean's Eleven");
  await expect(page.locator('#streamListContainer .stream-row')).toHaveCount(1);

  // Dismissing the Share Link password prompt must abort and NOT POST /api/share/create.
  page.once('dialog', async (dialog) => {
    await dialog.dismiss();
  });
  await page.locator('#streamListContainer button', { hasText: 'Share 24h Link' }).click();
  await page.waitForTimeout(300);
  expect(shareCreateCalled, 'Cancelling Share prompt must NOT call /api/share/create').toBe(false);

  // Clicking "Save to Server" with an apostrophe in magnet_url must dispatch cleanly.
  await page.locator('#streamListContainer button', { hasText: 'Save to Server' }).click();
  await expect.poll(() => qbitDispatchBody, { timeout: 5_000 }).not.toBeNull();
  expect(qbitDispatchBody.magnetUrl).toContain("Ocean's+Eleven");

  expect(errors).toEqual([]);
});
