'use strict';

const { defineConfig, devices } = require('@playwright/test');

const BASE_URL = process.env.MH_BASE_URL || 'http://127.0.0.1:3001';

module.exports = defineConfig({
  testDir: './tests',
  // Anchored so only our staging audit & perfection specs run; stray zz-*
  // debug specs that hit production :3000 must never be collected.
  testMatch: /(^|\/)(ui-audit|web-perfection|tv-control-ui|app-smoke|ops-inbox-ui)\.spec\.js$/,
  timeout: 90_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  forbidOnly: true,
  reporter: [['list']],
  use: {
    baseURL: BASE_URL,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off'
  },
  projects: [
    {
      name: 'desktop-1920',
      use: { ...devices['Desktop Chrome'], viewport: { width: 1920, height: 1080 } }
    },
    {
      name: 'desktop-1366',
      use: { ...devices['Desktop Chrome'], viewport: { width: 1366, height: 768 } }
    },
    {
      name: 'mobile-390',
      use: { ...devices['Desktop Chrome'], viewport: { width: 390, height: 844 }, isMobile: false }
    }
  ]
});
