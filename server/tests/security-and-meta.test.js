'use strict';

const assert = require('assert');
const fs = require('fs');
const path = require('path');

const serverSrc = fs.readFileSync(path.join(__dirname, '..', 'server.js'), 'utf8');
const swSrc = fs.readFileSync(path.join(__dirname, '..', 'public', 'sw.js'), 'utf8');
const sharedCss = fs.readFileSync(path.join(__dirname, '..', 'public', 'shared.css'), 'utf8');

// 1. Verify wildcard credentialed CORS is gone
assert.ok(!serverSrc.includes('cors({ origin: true, credentials: true })'), 'Wildcard credentialed CORS must not be present');
assert.ok(serverSrc.includes('isAllowedCorsOrigin'), 'Explicit CORS allowlist function must be present');
console.log('PASS  server.js enforces explicit CORS origin allowlist');

// 2. Verify security headers middleware is mounted
assert.ok(serverSrc.includes('X-Content-Type-Options'), 'Missing X-Content-Type-Options header');
assert.ok(serverSrc.includes('Referrer-Policy'), 'Missing Referrer-Policy header');
assert.ok(serverSrc.includes('Permissions-Policy'), 'Missing Permissions-Policy header');
console.log('PASS  server.js sets standard security headers');

// 3. Verify gzip compression skips streaming and SSE routes
assert.ok(serverSrc.includes("p.startsWith('/api/stream/')"), 'Gzip middleware must skip /api/stream/');
assert.ok(serverSrc.includes("p.includes('/events')"), 'Gzip middleware must skip SSE /events');
console.log('PASS  server.js gzip middleware excludes streaming and SSE routes');

// 4. Verify chapter intro detection is wired in /api/stream/meta
assert.ok(serverSrc.includes('hasIntroChapter') && serverSrc.includes('introStartSec') && serverSrc.includes('introEndSec'));
console.log('PASS  /api/stream/meta extracts intro chapter boundaries');

// 5. Verify Service Worker never caches navigation / HTML documents
assert.ok(swSrc.includes("request.mode === 'navigate'") && swSrc.includes("url.pathname.endsWith('.html')"));
console.log('PASS  sw.js excludes navigation & HTML routes from runtime cache');

// 6. Verify Safari -webkit-backdrop-filter pairing in shared.css
const bfCount = (sharedCss.match(/(?<!-webkit-)backdrop-filter:/g) || []).length;
const webkitCount = (sharedCss.match(/-webkit-backdrop-filter:/g) || []).length;
assert.strictEqual(bfCount, webkitCount, `Expected every backdrop-filter (${bfCount}) to have -webkit-backdrop-filter (${webkitCount})`);
console.log(`PASS  shared.css pairs all ${bfCount} backdrop-filter rules with -webkit-backdrop-filter`);

console.log('\n6/6 security, compression & cross-browser hygiene checks passed.');
