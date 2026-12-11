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

test.describe('Multi-Device TV Control Panel (/tv-control.html)', () => {
  test('renders cleanly with zero console/page errors and all 32 SVG layout previews across tabs', async ({ browser }) => {
    const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
    const token = await authenticateAsAdmin(context);
    const page = await context.newPage();

    const errors = [];
    page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`));
    page.on('console', (msg) => {
      if (msg.type() === 'error') errors.push(`console.error: ${msg.text()}`);
    });

    // Register a mock TV device so multi-device UI is exercised
    const testDeviceId = `tv-pw-${Date.now()}`;
    const hb = await context.request.post(`${BASE_URL}/api/tv/control/heartbeat`, {
      headers: { Cookie: `mh_session=${token}` },
      data: {
        deviceId: testDeviceId,
        modelName: 'Google TV Streamer Test',
        appVersion: '1.47.0',
        buildCode: 147,
        currentTab: 'downloads',
        currentScreen: 'tab:downloads',
        activeProfileId: 1,
        activeProfileName: 'Test Profile'
      }
    });
    expect(hb.status()).toBe(200);

    try {
      await page.goto(`${BASE_URL}/tv-control`, { waitUntil: 'domcontentloaded' });
      await expect(page.locator('body')).toHaveClass(/ready/, { timeout: 10000 });

      // Verify device appears in fleet list
      await expect(page.locator('body')).toContainText('Google TV Streamer Test');

      // Verify all screen tabs have their expected layout cards + inline SVG previews
      const expectedTabs = [
        { tab: 'downloadsLayout', count: 8 },
        { tab: 'navShellLayout', count: 5 },
        { tab: 'homeLayout', count: 5 },
        { tab: 'detailLayout', count: 5 },
        { tab: 'browseLayout', count: 5 },
        { tab: 'sourcesLayout', count: 4 }
      ];

      for (const { tab, count } of expectedTabs) {
        const tabBtn = page.locator(`[data-screen-tab="${tab}"], [data-tab="${tab}"]`).first();
        if (await tabBtn.count()) {
          await tabBtn.click();
        }
        const cards = page.locator('.layout-card, [data-layout-id]');
        await expect(cards.first()).toBeVisible({ timeout: 5000 });
        const cardCount = await cards.count();
        expect(cardCount).toBeGreaterThanOrEqual(count);
        const svgCount = await page.locator('.layout-card svg, [data-layout-id] svg').count();
        expect(svgCount).toBeGreaterThanOrEqual(count);
      }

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
