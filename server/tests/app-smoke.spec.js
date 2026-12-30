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

const SMOKE_ROUTES = ['/', '/apps', '/search.html', '/account.html', '/watch.html', '/privacy', '/tv-control', '/inbox'];
const VIEWPORTS = [
  { name: 'desktop-1440', width: 1440, height: 900 },
  { name: 'mobile-390', width: 390, height: 844 }
];

test.describe('Cross-Page App Smoke & Health Suite', () => {
  test('GET /health returns 200 with ok, uptimeSec, dbOk and Cache-Control: no-store', async ({ request }) => {
    const res = await request.get(`${BASE_URL}/health`);
    expect(res.status()).toBe(200);
    expect(res.headers()['cache-control']).toContain('no-store');
    const body = await res.json();
    expect(body.ok).toBe(true);
    expect(body.dbOk).toBe(true);
    expect(typeof body.uptimeSec).toBe('number');
  });

  test('Core routes load cleanly with zero uncaught errors and zero horizontal overflow on desktop & mobile', async ({ browser }) => {
    const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
    await authenticateAsAdmin(context);
    const page = await context.newPage();

    const errors = [];
    page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`));
    page.on('console', (msg) => {
      if (msg.type() === 'error') errors.push(`console.error: ${msg.text()}`);
    });

    try {
      for (const route of SMOKE_ROUTES) {
        for (const vp of VIEWPORTS) {
          await page.setViewportSize({ width: vp.width, height: vp.height });
          const resp = await page.goto(`${BASE_URL}${route}`, { waitUntil: 'domcontentloaded' });
          expect(resp && resp.status(), `HTTP status for ${route}`).toBeLessThan(400);
          await page.waitForTimeout(350);

          const overflow = await page.evaluate(() =>
            document.documentElement.scrollWidth > document.documentElement.clientWidth + 2
          );
          expect(overflow, `Horizontal overflow on ${route} at ${vp.name}`).toBe(false);
        }
      }
      expect(errors).toEqual([]);
    } finally {
      await context.close();
    }
  });
});
