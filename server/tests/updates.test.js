'use strict';

const assert = require('assert');
const crypto = require('crypto');
const express = require('express');
const fs = require('fs');
const http = require('http');
const os = require('os');
const path = require('path');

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
    assert.strictEqual(m.json.channels.desktop.available, false);
    console.log('PASS  GET /api/updates/manifest returns TV, mobile & desktop channel metadata with SHA-256');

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

    console.log('\n5/5 update hub checks passed.');
  } finally {
    server.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
})();
