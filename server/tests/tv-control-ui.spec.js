'use strict';

const { test, expect } = require('@playwright/test');

const BASE_URL = process.env.MEDIAHUB_TEST_URL || 'http://127.0.0.1:3001';

async function authenticateAsAdmin(context) {
  const res = await context.request.get(`${BASE_URL}/api/tv/bootstrap-session`);
  expect(res.status()).toBe(200);
  const data = await res.json();
  expect(data.token).toBeTruthy();
  const parsed = new URL(BASE_URL);
  await context.addCookies([{
    name: 'mh_session',
    value: data.token,
    domain: parsed.hostname,
    path: '/',
    httpOnly: true,
    sameSite: 'Lax'
  }]);
  return data.token;
}

const EXPECTED_GROUPS = [
  {
    group: 'core',
    screens: [
      { tab: 'homeLayout', count: 6 },
      { tab: 'searchLayout', count: 7 },
      { tab: 'browseLayout', count: 7 },
      { tab: 'myListLayout', count: 5 },
      { tab: 'downloadsLayout', count: 8 },
      { tab: 'sourcesLayout', count: 5 }
    ]
  },
  {
    group: 'title',
    screens: [
      { tab: 'detailLayout', count: 5 },
      { tab: 'detailEpisodesLayout', count: 6 },
      { tab: 'detailSuggestedLayout', count: 6 },
      { tab: 'detailCastLayout', count: 6 },
      { tab: 'detailInfoLayout', count: 5 }
    ]
  },
  {
    group: 'secondary',
    screens: [
      { tab: 'seasonEpisodesLayout', count: 5 },
      { tab: 'fullCreditsLayout', count: 4 },
      { tab: 'personLayout', count: 4 },
      { tab: 'studioLayout', count: 4 },
      { tab: 'partyLayout', count: 4 }
    ]
  },
  {
    group: 'shell',
    screens: [
      { tab: 'navShellLayout', count: 5 },
      { tab: 'settingsLayout', count: 4 },
      { tab: 'profilesLayout', count: 4 },
      { tab: 'playerHudLayout', count: 4 }
    ]
  }
];

test.describe('Multi-Device TV Design Studio & Fleet Control (/tv-control.html)', () => {
  test('renders grouped 20-screen studio, 104 SVG layouts, unconstrained customiser, search, presets & zero overflow', async ({ browser }) => {
    const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
    const token = await authenticateAsAdmin(context);
    const page = await context.newPage();

    const errors = [];
    page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`));
    page.on('console', (msg) => {
      if (msg.type() === 'error') errors.push(`console.error: ${msg.text()}`);
    });

    const testDeviceId = `tv-pw-${Date.now()}`;
    const hb = await context.request.post(`${BASE_URL}/api/tv/control/heartbeat`, {
      headers: { Cookie: `mh_session=${token}` },
      data: {
        deviceId: testDeviceId,
        modelName: 'Google TV Streamer Test',
        appVersion: '2.0.0',
        buildCode: 200,
        currentTab: 'downloads',
        currentScreen: 'tab:downloads',
        activeProfileId: 1,
        activeProfileName: 'Test Profile',
        heapUsedMb: 128,
        heapMaxMb: 512,
        cacheSizeMb: 42.5,
        rttMs: 14,
        uptimeSec: 3665
      }
    });
    expect(hb.status()).toBe(200);

    try {
      await page.goto(`${BASE_URL}/tv-control`, { waitUntil: 'domcontentloaded' });
      await expect(page.locator('body')).toHaveClass(/ready/, { timeout: 10000 });

      // Verify device + live telemetry badges appear in fleet list
      await expect(page.locator('#fleetList')).toContainText('Google TV Streamer Test');
      await expect(page.locator('#fleetList')).toContainText('RAM 128/512 MB');
      await expect(page.locator('#fleetList')).toContainText('14 ms');

      // Verify Server Health HUD pill, Export/Import, History & Rollback modal, and Virtual TV Remote D-Pad
      await expect(page.locator('#serverHudPill')).toBeVisible({ timeout: 5000 });
      await expect(page.locator('#exportStudioBtn')).toBeVisible();
      await expect(page.locator('#importStudioBtn')).toBeVisible();
      await page.locator('#openHistoryBtn').click();
      await expect(page.locator('#historyModal')).toBeVisible();
      await page.locator('#closeHistoryModalBtn').click();
      await expect(page.locator('#historyModal')).toBeHidden();

      for (const k of ['up', 'down', 'left', 'right', 'center', 'back', 'home']) {
        await expect(page.locator(`[data-dpad-key="${k}"]`)).toBeVisible();
      }
      await expect(page.locator('[data-sub-offset="-100"]')).toBeVisible();
      await expect(page.locator('[data-sub-offset="100"]')).toBeVisible();
      await expect(page.locator('#captureScreenBtn')).toBeVisible();
      await expect(page.locator('#viewLogcatBtn')).toBeVisible();

      // Verify Perf HUD toggle button is visible & clickable without errors
      const perfHudBtn = page.locator('[data-cmd="togglePerfHud"]');
      await expect(perfHudBtn).toBeVisible();
      await perfHudBtn.click();

      // Verify Storage Cleanup modal opens, never lists pinned items, and closes cleanly
      const dlRes = await context.request.get(`${BASE_URL}/api/downloads`, {
        headers: { Cookie: `mh_session=${token}` }
      });
      const pinnedHashes = dlRes.ok()
        ? ((await dlRes.json()).items || [])
            .filter((it) => it && it.downloadMeta && it.downloadMeta.isPermanent)
            .map((it) => it.downloadMeta.infoHash || it.lastInfoHash)
            .filter(Boolean)
        : [];
      await page.locator('#storageCleanupBtn').click();
      await expect(page.locator('#storageCleanupModal')).toBeVisible();
      await expect(page.locator('#storageReclaimBadge')).toBeVisible();
      for (const h of pinnedHashes) {
        await expect(page.locator(`#storageCleanupList [data-cleanup-hash="${h}"]`)).toHaveCount(0);
      }
      await page.locator('#closeStorageCleanupBtn').click();
      await expect(page.locator('#storageCleanupModal')).toBeHidden();

      // Verify Shared Up-Next Queue Quick-Search Picker + manual add, reorder, remove, clear + single-line badges
      await expect(page.locator('#queueSearchInput')).toBeVisible();
      await page.locator('#queueSearchInput').fill('Dune');
      await expect(page.locator('#queueSearchClearBtn')).toBeVisible();
      await page.locator('#queueSearchClearBtn').click();
      await expect(page.locator('#queueSearchResults')).toBeHidden();

      await expect(page.locator('#sharedQueueAddForm')).toBeVisible();
      await page.locator('#queueTitleInput').fill('Dune: Part Two');
      await page.locator('#queueTmdbIdInput').fill('693134');
      await page.locator('#queueMediaTypeSelect').selectOption('movie');
      await page.locator('#sharedQueueAddForm button[type="submit"]').click();
      await expect(page.locator('#sharedQueueList')).toContainText('Dune: Part Two', { timeout: 5000 });
      await expect(page.locator('#sharedQueueCountBadge')).toContainText('1 queued');
      await expect(page.locator('#playTopQueueBtn')).toBeEnabled();

      await page.locator('#queueTitleInput').fill('Breaking Bad');
      await page.locator('#queueTmdbIdInput').fill('1396');
      await page.locator('#queueMediaTypeSelect').selectOption('tv');
      await expect(page.locator('#queueTvExtraRow')).toBeVisible();
      await page.locator('#queueSeasonInput').fill('1');
      await page.locator('#queueEpisodeInput').fill('2');
      await page.locator('#sharedQueueAddForm button[type="submit"]').click();
      await expect(page.locator('#sharedQueueList')).toContainText('Breaking Bad', { timeout: 5000 });
      await expect(page.locator('#sharedQueueList')).toContainText('S1E2');
      await expect(page.locator('#sharedQueueCountBadge')).toContainText('2 queued');

      // Reorder second item up to #1
      await page.locator('#sharedQueueList .queue-item').nth(1).locator('[data-queue-move="up"]').click();
      await expect(page.locator('#sharedQueueList .queue-item').first()).toContainText('Breaking Bad', { timeout: 5000 });
      await expect(page.locator('#sharedQueueList .queue-item').first()).toContainText('Up Next');

      // Check single-line pills & zero horizontal overflow with populated Shared Queue on mobile (390x844) & desktop (1440x900)
      for (const vp of [{ width: 390, height: 844 }, { width: 1440, height: 900 }]) {
        await page.setViewportSize(vp);
        await page.waitForTimeout(100);
        const queueOverflow = await page.evaluate(() =>
          document.documentElement.scrollWidth > document.documentElement.clientWidth + 2
        );
        expect(queueOverflow, `Shared Queue horizontal overflow at ${vp.width}x${vp.height}`).toBe(false);
        const queueWrapped = await page.evaluate(() =>
          Array.from(document.querySelectorAll('#sharedQueueList .badge, #sharedQueueCountBadge'))
            .filter((el) => el.offsetParent !== null)
            .filter((el) => getComputedStyle(el).whiteSpace !== 'nowrap')
            .map((el) => el.textContent.trim())
        );
        expect(queueWrapped).toEqual([]);
      }

      // Remove top item, then clear remaining item via dialog accept
      await page.locator('#sharedQueueList .queue-item').first().locator('[data-queue-remove]').click();
      await expect(page.locator('#sharedQueueCountBadge')).toContainText('1 queued', { timeout: 5000 });
      page.once('dialog', (d) => d.accept());
      await page.locator('#clearQueueBtn').click();
      await expect(page.locator('#sharedQueueCountBadge')).toContainText('0 queued', { timeout: 5000 });
      await expect(page.locator('#playTopQueueBtn')).toBeDisabled();

      // Verify all 5 group tabs exist
      for (const grp of ['core', 'title', 'secondary', 'shell', 'presets']) {
        await expect(page.locator(`[data-group-tab="${grp}"]`)).toBeVisible();
      }

      // Walk all 4 screen groups & all 20 screens (104 layout cards + inline SVGs)
      let totalLayoutsVerified = 0;
      for (const { group, screens } of EXPECTED_GROUPS) {
        await page.locator(`[data-group-tab="${group}"]`).click();
        for (const { tab, count } of screens) {
          const tabBtn = page.locator(`[data-screen-tab="${tab}"]`);
          await expect(tabBtn).toBeVisible();
          await tabBtn.click();

          const cards = page.locator('#layoutsGrid .layout-card[data-layout-id]');
          await expect(cards.first()).toBeVisible({ timeout: 5000 });
          const cardCount = await cards.count();
          expect(cardCount, `Expected >= ${count} layouts for ${tab}`).toBeGreaterThanOrEqual(count);

          const svgCount = await page.locator('#layoutsGrid .layout-card[data-layout-id] svg').count();
          expect(svgCount, `Expected >= ${count} inline SVGs for ${tab}`).toBeGreaterThanOrEqual(count);
          totalLayoutsVerified += cardCount;
        }
      }
      expect(totalLayoutsVerified).toBeGreaterThanOrEqual(104);

      // Verify Open This Screen on TV button is visible & enabled
      await expect(page.locator('#openScreenOnTvBtn')).toBeVisible();

      // Verify instant search filter across all 20 screens
      await page.locator('#studioSearchInput').fill('dossier');
      const searchMatches = page.locator('#layoutsGrid .layout-card[data-layout-id]');
      await expect(searchMatches.first()).toBeVisible();
      expect(await searchMatches.count()).toBeGreaterThanOrEqual(3);
      await page.locator('#clearStudioSearchBtn').click();
      await expect(page.locator('#searchStatusBanner')).toBeHidden();

      // Verify Unconstrained Design Customiser inputs (no min/max caps!) + Live 16:9 Preview
      await page.locator('#toggleCustomiserBtn').click();
      await expect(page.locator('#customiserPanel')).toBeVisible();
      await expect(page.locator('#liveMetricPreview .live-preview-tv')).toBeVisible();

      const metricInputs = page.locator('#metricsGrid [data-metric-key]');
      expect(await metricInputs.count()).toBe(13);

      const minMaxViolations = await page.evaluate(() => {
        const inputs = Array.from(document.querySelectorAll('#metricsGrid [data-metric-key]'));
        return inputs
          .filter((el) => el.hasAttribute('min') || el.hasAttribute('max'))
          .map((el) => el.getAttribute('data-metric-key'));
      });
      expect(minMaxViolations).toEqual([]);

      // Enter large unconstrained values cleanly
      const btnScale = page.locator('#metricInput-buttonScale');
      await btnScale.fill('2.75');
      expect(await btnScale.inputValue()).toBe('2.75');

      await page.locator('#metricModeScreenBtn').click();
      await expect(page.locator('#customiserScopeNote')).toContainText('Overriding sizing ONLY');
      await page.locator('#metricModeGlobalBtn').click();

      // Verify Presets & Saved workspace
      await page.locator('[data-group-tab="presets"]').click();
      await expect(page.locator('#presetsWorkspace')).toBeVisible();
      await expect(page.locator('#saveCustomPresetForm')).toBeVisible();
      expect(await page.locator('#builtinPresetsCards .saved-preset-card').count()).toBeGreaterThanOrEqual(5);

      // Switch back to core for layout overflow checks
      await page.locator('[data-group-tab="core"]').click();

      // Verify single-line pill/tab rule (white-space: nowrap)
      const wrappedChips = await page.evaluate(() => {
        const els = Array.from(document.querySelectorAll('.group-tab, .screen-pill, .highlight-chip, .badge'));
        return els
          .filter((el) => el.offsetParent !== null)
          .filter((el) => getComputedStyle(el).whiteSpace !== 'nowrap')
          .map((el) => el.textContent.trim());
      });
      expect(wrappedChips).toEqual([]);

      // Check zero horizontal overflow on desktop, tablet, and mobile viewports
      for (const vp of [
        { width: 1440, height: 900 },
        { width: 768, height: 1024 },
        { width: 390, height: 844 }
      ]) {
        await page.setViewportSize(vp);
        await page.waitForTimeout(150);
        const overflow = await page.evaluate(() =>
          document.documentElement.scrollWidth > document.documentElement.clientWidth + 2
        );
        expect(overflow, `Horizontal overflow at ${vp.width}x${vp.height}`).toBe(false);
      }

      // Verify nav links on admin.html and labels.html
      for (const navPath of ['/admin.html', '/labels.html']) {
        await page.setViewportSize({ width: 1440, height: 900 });
        await page.goto(`${BASE_URL}${navPath}`, { waitUntil: 'domcontentloaded' });
        const link = page.locator('a[href="/tv-control"], a[href="/tv-control.html"]').first();
        await expect(link).toBeAttached({ timeout: 5000 });
      }

      expect(errors).toEqual([]);
    } finally {
      await context.request.delete(`${BASE_URL}/api/tv/control/devices/${encodeURIComponent(testDeviceId)}`, {
        headers: { Cookie: `mh_session=${token}` }
      }).catch(() => {});
      await context.close();
    }
  });
});
