'use strict';

/**
 * Unit-level verification for the Watchtower mobile aggregation layer.
 *
 * These tests exercise the pure helpers that guard the API surface — redaction,
 * key masking, the state machine and trigger formatting — without touching the
 * live database or the network. Run: node tests/mobile.test.js
 */

const assert = require('node:assert');
const { redact, redactDeep, maskKey, summarizeToolInput, humanDuration, deriveState, humanTrigger } = require('../lib/mobile');

let passed = 0;
function test(name, fn) {
  try {
    fn();
    passed += 1;
    console.log(`  ok  ${name}`);
  } catch (err) {
    console.error(`FAIL  ${name}`);
    console.error(`      ${err.message}`);
    process.exitCode = 1;
  }
}

console.log('mobile.redact');

test('masks OpenRouter keys', () => {
  const key = 'sk-or-v1-abcdefghijklmnopqrstuvwxyz0123456789';
  const out = redact(`key=${key}`);
  assert.ok(!out.includes(key), 'raw key must not survive');
  assert.ok(out.includes('…'), 'mask marker expected');
});

test('masks OpenAI-style keys', () => {
  const key = 'sk-abcdefghijklmnopqrstuvwxyz';
  const out = redact(`Authorization: Bearer ${key}`);
  assert.ok(!out.includes(key));
  assert.ok(out.includes('Bearer ••••'));
});

test('masks GitHub tokens', () => {
  const token = 'ghp_' + 'a'.repeat(36);
  const out = redact(`token=${token}`);
  assert.ok(!out.includes(token));
});

test('masks Discord webhook secrets', () => {
  const url = 'https://discord.com/api/webhooks/123456789012345678/abcdefghijklmnop';
  const out = redact(url);
  assert.ok(!out.includes('abcdefghijklmnop'));
  assert.ok(out.includes('https://discord.com/api/webhooks/123456789012345678/••••'));
});

test('masks password assignments', () => {
  const out = redact('password=hunter2secret');
  assert.ok(!out.includes('hunter2secret'));
  assert.ok(out.includes('password=••••'));
});

test('masks PEM blocks', () => {
  const pem = '-----BEGIN RSA PRIVATE KEY-----\nMIIEow\n-----END RSA PRIVATE KEY-----';
  assert.strictEqual(redact(pem), '-----BEGIN REDACTED-----');
});

test('leaves ordinary text alone', () => {
  assert.strictEqual(redact('Warehouse is 92% hydrated'), 'Warehouse is 92% hydrated');
});

test('passes through null and undefined', () => {
  assert.strictEqual(redact(null), null);
  assert.strictEqual(redact(undefined), undefined);
});

console.log('mobile.redactDeep');

test('masks credential-named object keys', () => {
  const out = redactDeep({ apiKey: 'sk-or-v1-abcdefghijklmnop', password: 'hunter2secret', note: 'ok' });
  assert.strictEqual(out.apiKey, '••••');
  assert.strictEqual(out.password, '••••');
  assert.strictEqual(out.note, 'ok');
});

test('recurses through arrays and objects', () => {
  const out = redactDeep({ keys: [{ token: 'sk-or-v1-abcdefghijklmnop' }] });
  assert.strictEqual(out.keys[0].token, '••••');
});

test('caps arrays at 200 entries', () => {
  const out = redactDeep(Array.from({ length: 500 }, (_, i) => i));
  assert.strictEqual(out.length, 200);
});

console.log('mobile.maskKey');

test('masks short values entirely', () => {
  assert.strictEqual(maskKey('short'), '••••');
});

test('keeps head and tail of long values', () => {
  const out = maskKey('sk-or-v1-abcdefghijklmnop');
  assert.ok(out.startsWith('sk-or-v'));
  assert.ok(out.endsWith('mnop'));
  assert.ok(out.includes('…'));
});

console.log('mobile.summarizeToolInput');

test('summarises shell commands to the first line', () => {
  assert.strictEqual(summarizeToolInput('shell', { command: 'ls -la\necho two' }), 'ls -la');
});

test('summarises read paths', () => {
  assert.strictEqual(summarizeToolInput('read', { filePath: '/home/admin/notes.md' }), '/home/admin/notes.md');
});

test('summarises grep patterns', () => {
  assert.strictEqual(summarizeToolInput('grep', { pattern: 'TODO' }), 'TODO');
});

test('handles missing input', () => {
  assert.strictEqual(summarizeToolInput('shell', null), '');
});

console.log('mobile.humanDuration');

test('formats seconds, minutes, hours and days', () => {
  assert.strictEqual(humanDuration(45), '45s');
  assert.strictEqual(humanDuration(90), '1m 30s');
  assert.strictEqual(humanDuration(3700), '1h 1m');
  assert.strictEqual(humanDuration(90000), '1d 1h');
});

test('clamps negatives to zero', () => {
  assert.strictEqual(humanDuration(-5), '0s');
});

console.log('mobile.deriveState');

const NOW = Date.now();
const base = { timeBusy: 10, timeIdle: 5, lastActivityAt: NOW - 5000 };

test('running tool is working', () => {
  assert.strictEqual(deriveState({ ...base, runningTool: 'shell' }, NOW).state, 'working');
});

test('running tool with no activity is stalled', () => {
  const s = { ...base, runningTool: 'shell', lastActivityAt: NOW - 11 * 60 * 1000 };
  assert.strictEqual(deriveState(s, NOW).state, 'stalled');
});

test('busy session is working', () => {
  assert.strictEqual(deriveState(base, NOW).state, 'working');
});

test('busy session with no activity is stalled', () => {
  const s = { ...base, lastActivityAt: NOW - 6 * 60 * 1000 };
  assert.strictEqual(deriveState(s, NOW).state, 'stalled');
});

test('failed outcome is failed', () => {
  const s = { timeBusy: 0, timeIdle: 10, lastActivityAt: NOW - 60 * 1000, outcome: 'failed' };
  assert.strictEqual(deriveState(s, NOW).state, 'failed');
});

test('idle with no activity is idle', () => {
  const s = { timeBusy: 0, timeIdle: 10, lastActivityAt: NOW - 60 * 60 * 1000 };
  assert.strictEqual(deriveState(s, NOW).state, 'idle');
});

console.log('mobile.humanTrigger');

test('describes each trigger type', () => {
  assert.strictEqual(humanTrigger({ type: 'every', every: '5m' }), 'every 5m');
  assert.strictEqual(humanTrigger({ type: 'cron', cron: '0 * * * *' }), 'cron 0 * * * *');
  assert.strictEqual(humanTrigger({ type: 'at', at: '2026-11-27T09:00' }), 'at 2026-11-27T09:00');
  assert.strictEqual(humanTrigger({ type: 'event', server: 'browse', event: 'tick' }), 'on browse/tick');
});

test('handles missing trigger', () => {
  assert.strictEqual(humanTrigger(null), 'unknown');
});

console.log(`\n${passed} checks passed`);
if (process.exitCode) process.exit(process.exitCode);
