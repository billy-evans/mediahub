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

test.describe('Interactive Ops Inbox E2E (/inbox)', () => {
  test('submits Quick Note, persists across reload, deletes cleanly, and has zero overflow/errors on desktop & mobile', async ({ browser }) => {
    const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
    await authenticateAsAdmin(context);
    const page = await context.newPage();

    const errors = [];
    page.on('pageerror', (err) => errors.push(`pageerror: ${err.message}`));
    page.on('console', (msg) => {
      if (msg.type() === 'error') errors.push(`console.error: ${msg.text()}`);
    });

    const uniqueText = `Playwright E2E note ${Date.now()}-${Math.random().toString(36).slice(2, 6)}`;

    try {
      await page.goto(`${BASE_URL}/inbox`, { waitUntil: 'domcontentloaded' });
      await expect(page.locator('#inboxMain')).toBeVisible({ timeout: 10000 });
      await expect(page.locator('#authGate')).toBeHidden();
      await expect(page.locator('#liveStatusPill')).toContainText('Live', { timeout: 5000 });

      // Submit Quick Note
      await page.locator('#quickNoteInput').fill(uniqueText);
      await page.locator('#quickNoteSendBtn').click();
      const noteRow = page.locator('#notesList .note-row', { hasText: uniqueText });
      await expect(noteRow).toBeVisible({ timeout: 5000 });
      await expect(noteRow).toContainText('Pending');

      // Reload page and confirm persistence from PostgreSQL
      await page.reload({ waitUntil: 'domcontentloaded' });
      await expect(page.locator('#inboxMain')).toBeVisible({ timeout: 10000 });
      const persistedRow = page.locator('#notesList .note-row', { hasText: uniqueText });
      await expect(persistedRow).toBeVisible({ timeout: 5000 });

      // Verify Updates All / Optional Only filter pills and Refresh button
      await expect(page.locator('#filterUpdatesAllBtn')).toHaveAttribute('aria-pressed', 'true');
      await page.locator('#filterUpdatesOptionalBtn').click();
      await expect(page.locator('#filterUpdatesOptionalBtn')).toHaveAttribute('aria-pressed', 'true');
      await expect(page.locator('#filterUpdatesAllBtn')).toHaveAttribute('aria-pressed', 'false');
      await page.locator('#filterUpdatesAllBtn').click();
      await expect(page.locator('#filterUpdatesAllBtn')).toHaveAttribute('aria-pressed', 'true');
      await page.locator('#refreshInboxBtn').click();
      await expect(page.locator('#liveStatusPill')).toContainText('synced', { timeout: 5000 });

      // Verify single-line pills & zero horizontal overflow on desktop (1440x900) and mobile (390x844)
      for (const vp of [{ width: 1440, height: 900 }, { width: 390, height: 844 }]) {
        await page.setViewportSize(vp);
        await page.waitForTimeout(120);
        const overflow = await page.evaluate(() =>
          document.documentElement.scrollWidth > document.documentElement.clientWidth + 2
        );
        expect(overflow, `Horizontal overflow on /inbox at ${vp.width}x${vp.height}`).toBe(false);

        const wrappedPills = await page.evaluate(() =>
          Array.from(document.querySelectorAll('.pill, .reply-chip'))
            .filter((el) => el.offsetParent !== null)
            .filter((el) => getComputedStyle(el).whiteSpace !== 'nowrap')
            .map((el) => el.textContent.trim())
        );
        expect(wrappedPills).toEqual([]);
      }

      // Delete the test note cleanly so staging DB stays spotless
      await page.setViewportSize({ width: 1440, height: 900 });
      await persistedRow.locator('[data-delete-note]').click();
      await expect(page.locator('#notesList .note-row', { hasText: uniqueText })).toHaveCount(0, { timeout: 5000 });

      expect(errors).toEqual([]);
    } finally {
      await context.close();
    }
  });
});
