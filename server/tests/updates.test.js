'use strict';

const assert = require('assert');
const crypto = require('crypto');
const express = require('express');
const fs = require('fs');
const http = require('http');
const os = require('os');
const path = require('path');
const vm = require('vm');

const { createUpdatesRouter } = require('../lib/updates');

function request(port, method, urlPath) {
  return new Promise((resolve, reject) => {
    const req = http.request({ hostname: '127.0.0.1', port, method, path: urlPath }, (res) => {
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        const buf = Buffer.concat(chunks);
        let json = null;
        try { json = JSON.parse(buf.toString('utf8')); } catch (_) {}
        resolve({ status: res.statusCode, headers: res.headers, buf, json });
      });
    });
    req.on('error', reject);
    req.end();
  });
}

(async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'mh-updates-test-'));
  fs.mkdirSync(path.join(tmpDir, 'builds'), { recursive: true });
  fs.mkdirSync(path.join(tmpDir, 'mobile'), { recursive: true });

  const fakeTvApk = Buffer.from('PK\x03\x04FAKE_TV_APK_PAYLOAD_151');
  const expectedTvSha = crypto.createHash('sha256').update(fakeTvApk).digest('hex');
  fs.writeFileSync(path.join(tmpDir, 'builds', 'mediahub-1.0.0-test.apk'), fakeTvApk);
  fs.writeFileSync(path.join(tmpDir, 'builds.json'), JSON.stringify([
    { version: '1.0.0', code: 151, builtAt: '2026-12-29T15:00:00Z', note: 'OTA Test Build', file: 'mediahub-1.0.0-test.apk', sizeBytes: fakeTvApk.length }
  ]));

  const fakeMobileApk = Buffer.from('PK\x03\x04FAKE_MOBILE_APK_PAYLOAD');
  const expectedMobileSha = crypto.createHash('sha256').update(fakeMobileApk).digest('hex');
  fs.writeFileSync(path.join(tmpDir, 'mobile', 'watchtower-1.1.0-release.apk'), fakeMobileApk);
  fs.writeFileSync(path.join(tmpDir, 'mobile', 'update.json'), JSON.stringify({
    versionName: '1.1.0',
    versionCode: 12,
    apk: 'watchtower-1.1.0-release.apk',
    notes: 'Cinema Redesign'
  }));

  const app = express();
  app.use(createUpdatesRouter({ distDir: tmpDir }).router);
  const server = await new Promise((resolve) => {
    const s = app.listen(0, '127.0.0.1', () => resolve(s));
  });
  const { port } = server.address();

  try {
    const m = await request(port, 'GET', '/api/updates/manifest');
    assert.strictEqual(m.status, 200);
    assert.strictEqual(m.json.ok, true);
    assert.strictEqual(m.json.channels.tv.available, true);
    assert.strictEqual(m.json.channels.tv.buildCode, 151);
    assert.strictEqual(m.json.channels.tv.sha256, expectedTvSha);
    assert.strictEqual(m.json.channels.mobile.available, true);
    assert.strictEqual(m.json.channels.mobile.buildCode, 12);
    assert.strictEqual(m.json.channels.mobile.sha256, expectedMobileSha);
    assert.strictEqual(m.json.channels.mobileCinema.available, false);
    assert.strictEqual(m.json.channels.mobileCinema.downloadPath, '/api/updates/download/mobile-cinema');
    assert.strictEqual(m.json.channels.desktop.available, false);
    console.log('PASS  GET /api/updates/manifest returns TV, mobile, mobileCinema & desktop metadata with SHA-256');

    const dlMcEmpty = await request(port, 'GET', '/api/updates/download/mobile-cinema');
    assert.strictEqual(dlMcEmpty.status, 404);

    // Publish a Mobile Cinema APK and verify streaming + SHA-256 header
    fs.mkdirSync(path.join(tmpDir, 'mobile-cinema'), { recursive: true });
    const fakeMcApk = Buffer.from('PK\x03\x04FAKE_MOBILE_CINEMA_APK');
    const expectedMcSha = crypto.createHash('sha256').update(fakeMcApk).digest('hex');
    fs.writeFileSync(path.join(tmpDir, 'mobile-cinema', 'mediahub-mobile-cinema-1.0.0.apk'), fakeMcApk);
    fs.writeFileSync(path.join(tmpDir, 'mobile-cinema', 'update.json'), JSON.stringify({
      versionName: '1.0.0',
      versionCode: 1,
      apk: 'mediahub-mobile-cinema-1.0.0.apk',
      notes: 'Initial Mobile Cinema release'
    }));
    const dlMc = await request(port, 'GET', '/api/updates/download/mobile-cinema');
    assert.strictEqual(dlMc.status, 200);
    assert.strictEqual(dlMc.headers['x-checksum-sha256'], expectedMcSha);
    assert.strictEqual(Buffer.compare(dlMc.buf, fakeMcApk), 0);
    console.log('PASS  GET /api/updates/download/mobile-cinema handles 404 fallback & streams APK with exact SHA-256');

    const ps1Path = path.join(__dirname, '..', 'public', 'downloads', 'MediaHub-Emulator.ps1');
    const ps1 = fs.readFileSync(ps1Path, 'utf8');
    assert.ok(ps1.includes('MediaHub_TV') && ps1.includes('MediaHub_Phone') && ps1.includes('X-Checksum-SHA256'));
    assert.ok(!/localhost|127\.0\.0\.1|192\.168\.\d+\.\d+/i.test(ps1), 'Emulator script must contain zero localhost or hardcoded LAN IPs');

    const appsHtml = fs.readFileSync(path.join(__dirname, '..', 'public', 'apps.html'), 'utf8');
    const scripts = [...appsHtml.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi)];
    scripts.forEach((sm, i) => new vm.Script(sm[1], { filename: `apps.html#${i + 1}` }));
    assert.ok(appsHtml.includes('id="mobileCinemaBadge"') && appsHtml.includes('MediaHub-Emulator.ps1'));
    assert.ok(appsHtml.includes('id="primaryInstallBtn"') && appsHtml.includes('id="otherPlatformsDrawer"') && appsHtml.includes('function detectPlatform()'));
    console.log('PASS  MediaHub-Emulator.ps1 (zero-leak/zero-localhost) & apps.html 1-button smart installer verified');

    const dlTv = await request(port, 'GET', '/api/updates/download/tv');
    assert.strictEqual(dlTv.status, 200);
    assert.strictEqual(dlTv.headers['x-checksum-sha256'], expectedTvSha);
    assert.strictEqual(Buffer.compare(dlTv.buf, fakeTvApk), 0);
    console.log('PASS  GET /api/updates/download/tv streams APK with exact SHA-256 header');

    const dlMob = await request(port, 'GET', '/api/updates/download/mobile');
    assert.strictEqual(dlMob.status, 200);
    assert.strictEqual(dlMob.headers['x-checksum-sha256'], expectedMobileSha);
    assert.strictEqual(Buffer.compare(dlMob.buf, fakeMobileApk), 0);
    console.log('PASS  GET /api/updates/download/mobile streams APK with exact SHA-256 header');

    const dlDesk = await request(port, 'GET', '/api/updates/download/desktop');
    assert.strictEqual(dlDesk.status, 404);
    assert.ok(dlDesk.json.githubReleasesUrl.includes('github.com'));
    console.log('PASS  GET /api/updates/download/desktop returns 404 with GitHub Releases fallback');

    const dlBad = await request(port, 'GET', '/api/updates/download/toaster');
    assert.strictEqual(dlBad.status, 400);
    console.log('PASS  GET /api/updates/download/toaster rejects invalid channel with 400');

    console.log('\n7/7 update hub, mobile-cinema & emulator script checks passed.');
  } finally {
    server.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
})();
