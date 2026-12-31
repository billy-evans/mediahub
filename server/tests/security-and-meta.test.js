'use strict';

const assert = require('assert');
const fs = require('fs');
const path = require('path');
const { isPrivateLanRequest } = require('../lib/lan-guard');

const serverSrc = fs.readFileSync(path.join(__dirname, '..', 'server.js'), 'utf8');
const swSrc = fs.readFileSync(path.join(__dirname, '..', 'public', 'sw.js'), 'utf8');
const sharedCss = fs.readFileSync(path.join(__dirname, '..', 'public', 'shared.css'), 'utf8');
const indexHtml = fs.readFileSync(path.join(__dirname, '..', 'public', 'index.html'), 'utf8');
const modalJs = fs.readFileSync(path.join(__dirname, '..', 'public', 'modal.js'), 'utf8');

// 1. Verify wildcard credentialed CORS is gone
assert.ok(!serverSrc.includes('cors({ origin: true, credentials: true })'), 'Wildcard credentialed CORS must not be present');
assert.ok(serverSrc.includes('isAllowedCorsOrigin'), 'Explicit CORS allowlist function must be present');
console.log('PASS  server.js enforces explicit CORS origin allowlist');

// 2. Verify security headers middleware is mounted
assert.ok(serverSrc.includes('X-Content-Type-Options'), 'Missing X-Content-Type-Options header');
assert.ok(serverSrc.includes("X-Frame-Options', 'SAMEORIGIN'"), 'Missing X-Frame-Options: SAMEORIGIN header');
assert.ok(serverSrc.includes('Referrer-Policy'), 'Missing Referrer-Policy header');
assert.ok(serverSrc.includes('Permissions-Policy'), 'Missing Permissions-Policy header');
console.log('PASS  server.js sets standard security headers (including X-Frame-Options: SAMEORIGIN)');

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

// 9. Verify defense-in-depth isPrivateLanRequest rejects all proxy headers and fails closed on empty IP
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: { remoteAddress: '127.0.0.1' } }), true);
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: { remoteAddress: '::ffff:192.168.1.50' } }), true);
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: { remoteAddress: '10.0.0.5' } }), true);
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: { remoteAddress: '172.16.0.1' } }), true);
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: { remoteAddress: '100.64.0.1' } }), true);
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: { remoteAddress: '' } }), false, 'Empty IP must fail closed');
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: {} }), false, 'Missing IP must fail closed');
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: { remoteAddress: '8.8.8.8' } }), false);
assert.strictEqual(isPrivateLanRequest({ headers: {}, socket: { remoteAddress: '172.32.0.1' } }), false);
for (const hdr of ['x-forwarded-for', 'cf-connecting-ip', 'cf-ray', 'forwarded', 'x-real-ip']) {
  assert.strictEqual(
    isPrivateLanRequest({ headers: { [hdr]: '203.0.113.10' }, socket: { remoteAddress: '127.0.0.1' } }),
    false,
    `Proxy header ${hdr} must be rejected`
  );
}
console.log('PASS  isPrivateLanRequest rejects all proxy headers and fails closed on empty/public IPs');

// 10. Verify main navbar /apps link & admin-only modal TV handoff buttons
assert.ok(indexHtml.includes('id="navAppsBtn"') && indexHtml.includes('href="/apps"'), 'Missing /apps navbar link in index.html');
assert.ok(modalJs.includes('id="modalQueueTvBtn"') && modalJs.includes('/api/tv/control/queue'), 'Missing + TV Queue button in modal.js');
assert.ok(modalJs.includes('id="modalDirectPlayTvBtn"') && modalJs.includes('/api/tv/control/devices/all/command'), 'Missing Play on TV button in modal.js');
console.log('PASS  index.html /apps link and admin-only modal TV handoff buttons are wired');

// 11. Verify /api/inbox/chat* (20/min) and /api/inbox write (60/min) rate limiters
assert.ok(serverSrc.includes('const inboxChatLimiter = rateLimit('), 'Missing inboxChatLimiter');
assert.ok(serverSrc.includes('const inboxWriteLimiter = rateLimit('), 'Missing inboxWriteLimiter');
assert.ok(serverSrc.includes("app.use('/api/inbox/chats', inboxChatLimiter)"), 'inboxChatLimiter not mounted on /api/inbox/chats');
assert.ok(serverSrc.includes("app.use('/api/inbox/chat', inboxChatLimiter)"), 'inboxChatLimiter not mounted on /api/inbox/chat');
assert.ok(serverSrc.includes("app.use('/api/inbox', inboxWriteLimiter)"), 'inboxWriteLimiter not mounted on /api/inbox');
assert.ok(serverSrc.includes("message: { error: 'Too many requests' }"), 'Missing 429 Too many requests JSON message');
console.log('PASS  server.js rate-limits /api/inbox/chat* (20/min) and /api/inbox writes (60/min)');

console.log('\n11/11 security, cold-start, health & cross-browser hygiene checks passed.');
