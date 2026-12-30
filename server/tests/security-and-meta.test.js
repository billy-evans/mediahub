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

// 7. Verify title_credits TEXT widening is guarded so prod restarts don't rebuild the 3.5M-row GIN index
assert.ok(!serverSrc.includes('ALTER TABLE title_credits ALTER COLUMN name TYPE TEXT;'), 'Unconditional ALTER COLUMN name TYPE TEXT causes ~110s cold-start index rebuild');
assert.ok(serverSrc.includes("table_name = 'title_credits'") && serverSrc.includes("data_type <> 'text'"), 'title_credits widening must be guarded via information_schema.columns');
console.log('PASS  server.js guards title_credits TEXT widening via information_schema.columns');

// 8. Verify lightweight unauthenticated GET /health endpoint with no-store & DB probe
assert.ok(serverSrc.includes("app.get('/health'") && serverSrc.includes("Cache-Control', 'no-store'") && serverSrc.includes("pool.query('SELECT 1')"), 'Missing lightweight GET /health endpoint');
console.log('PASS  server.js exposes lightweight GET /health with Cache-Control: no-store & DB check');

console.log('\n8/8 security, cold-start, health & cross-browser hygiene checks passed.');
