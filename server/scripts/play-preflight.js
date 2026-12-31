#!/usr/bin/env node
'use strict';

const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const MIN_TARGET_SDK = 35;

const DEFAULT_LEAK_PATTERNS = [
  /https?:\/\/192\.168\.\d{1,3}\.\d{1,3}\b/i,
  /https?:\/\/100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}\b/i,
  /https?:\/\/10\.\d{1,3}\.\d{1,3}\.\d{1,3}\b/i,
  /https?:\/\/127\.0\.0\.1\b/i,
  /https?:\/\/localhost\b/i,
  /[a-z0-9-]+\.ts\.net\b/i
];

function findAapt2() {
  const candidates = [];
  if (process.env.AAPT2_PATH) candidates.push(process.env.AAPT2_PATH);
  const sdkRoots = [
    process.env.ANDROID_HOME,
    process.env.ANDROID_SDK_ROOT,
    process.env.HOME ? path.join(process.env.HOME, 'android-sdk') : ''
  ].filter(Boolean);

  for (const root of sdkRoots) {
    const btDir = path.join(root, 'build-tools');
    if (fs.existsSync(btDir)) {
      const versions = fs.readdirSync(btDir).sort().reverse();
      for (const v of versions) {
        candidates.push(path.join(btDir, v, 'aapt2'));
      }
    }
  }
  for (const c of candidates) {
    if (fs.existsSync(c)) return c;
  }
  return 'aapt2';
}

function listArchiveEntries(artifactPath) {
  const out = execFileSync('unzip', ['-Z1', artifactPath], {
    encoding: 'utf8',
    maxBuffer: 20 * 1024 * 1024
  });
  return out.split(/\r?\n/).map((s) => s.trim()).filter(Boolean);
}

function readArchiveEntry(artifactPath, entryName) {
  return execFileSync('unzip', ['-p', artifactPath, entryName], {
    maxBuffer: 40 * 1024 * 1024
  });
}

function extractTargetSdkFromManifestBuffer(buf) {
  if (!buf || !buf.length) return null;

  // 1. Plain-text XML
  const utf8 = buf.toString('utf8');
  const xmlMatch = utf8.match(/targetSdkVersion\s*=\s*["'](\d+)["']/);
  if (xmlMatch) return Number(xmlMatch[1]);

  // 2. Protobuf XML inside AAB (base/manifest/AndroidManifest.xml)
  // Encodes "targetSdkVersion" followed by field 3 (tag 0x1a), length byte, ASCII digits.
  const marker = Buffer.from('targetSdkVersion', 'utf8');
  let offset = 0;
  while (offset < buf.length) {
    const idx = buf.indexOf(marker, offset);
    if (idx < 0) break;
    const after = idx + marker.length;
    if (after + 2 < buf.length && buf[after] === 0x1a) {
      const len = buf[after + 1];
      if (len >= 1 && len <= 4 && after + 2 + len <= buf.length) {
        const valStr = buf.subarray(after + 2, after + 2 + len).toString('ascii');
        if (/^\d+$/.test(valStr)) return Number(valStr);
      }
    }
    offset = after;
  }
  return null;
}

function extractTargetSdkFromApk(artifactPath) {
  try {
    const aapt2 = findAapt2();
    const out = execFileSync(aapt2, ['dump', 'badging', artifactPath], {
      encoding: 'utf8',
      stdio: ['ignore', 'pipe', 'pipe'],
      maxBuffer: 10 * 1024 * 1024
    });
    const m = out.match(/targetSdkVersion:'(\d+)'/);
    if (m) return Number(m[1]);
  } catch (_) {}
  return null;
}

function bufferContainsString(buf, needle) {
  if (!buf || !buf.length) return false;
  if (buf.includes(Buffer.from(needle, 'utf8'))) return true;
  if (buf.includes(Buffer.from(needle, 'utf16le'))) return true;
  return false;
}

function inspectNativeAbis(entries) {
  const abis = new Set();
  const soRe = /(?:^|\/)lib\/([^/]+)\/[^/]+\.so$/i;
  for (const e of entries) {
    const m = e.match(soRe);
    if (m) abis.add(m[1]);
  }
  return [...abis].sort();
}

function scanBufferForLeaks(buf, label, extraDenyPatterns = []) {
  const hits = [];
  const text = buf.toString('latin1');
  const patterns = [...DEFAULT_LEAK_PATTERNS, ...extraDenyPatterns];
  for (const pat of patterns) {
    const m = text.match(pat);
    if (m) {
      hits.push(`${label}: matched ${pat} ("${m[0].slice(0, 80)}")`);
    }
  }
  return hits;
}

function runPlayPreflight(artifactPath, options = {}) {
  const minTargetSdk = Number.isFinite(options.minTargetSdk) ? options.minTargetSdk : MIN_TARGET_SDK;
  const extraDenyPatterns = Array.isArray(options.denyPatterns) ? options.denyPatterns : [];
  const failures = [];
  const checks = [];

  if (!artifactPath || !fs.existsSync(artifactPath)) {
    return {
      ok: false,
      artifactPath: artifactPath || '',
      checks: [],
      failures: [`Artifact not found: ${artifactPath || '(empty path)'}`]
    };
  }

  const ext = path.extname(artifactPath).toLowerCase();
  if (ext !== '.aab' && ext !== '.apk') {
    failures.push(`Unsupported artifact extension "${ext}" (expected .aab or .apk)`);
  }

  let entries = [];
  try {
    entries = listArchiveEntries(artifactPath);
  } catch (err) {
    return {
      ok: false,
      artifactPath,
      checks: [],
      failures: [`Failed to inspect ZIP archive: ${err.message}`]
    };
  }

  const manifestEntry = entries.includes('base/manifest/AndroidManifest.xml')
    ? 'base/manifest/AndroidManifest.xml'
    : (entries.includes('AndroidManifest.xml') ? 'AndroidManifest.xml' : '');

  if (!manifestEntry) {
    failures.push('Missing AndroidManifest.xml in archive');
  }

  let manifestBuf = Buffer.alloc(0);
  if (manifestEntry) {
    manifestBuf = readArchiveEntry(artifactPath, manifestEntry);
  }

  // 1. targetSdkVersion >= 35
  let targetSdk = extractTargetSdkFromManifestBuffer(manifestBuf);
  if (targetSdk === null && ext === '.apk') {
    targetSdk = extractTargetSdkFromApk(artifactPath);
  }
  if (targetSdk === null) {
    failures.push('Could not determine targetSdkVersion from manifest');
  } else if (targetSdk < minTargetSdk) {
    failures.push(`targetSdkVersion=${targetSdk} is below Google Play minimum (${minTargetSdk})`);
  } else {
    checks.push(`targetSdkVersion=${targetSdk} (>= ${minTargetSdk})`);
  }

  // 2. ZERO REQUEST_INSTALL_PACKAGES
  if (bufferContainsString(manifestBuf, 'REQUEST_INSTALL_PACKAGES')) {
    failures.push('Forbidden Play Store permission found: android.permission.REQUEST_INSTALL_PACKAGES');
  } else {
    checks.push('ZERO REQUEST_INSTALL_PACKAGES permission in manifest');
  }

  // 3. 64-bit arm64-v8a presence when native .so libraries exist
  const abis = inspectNativeAbis(entries);
  if (abis.length === 0) {
    checks.push('No native .so libraries (architecture-independent)');
  } else if (abis.includes('arm64-v8a')) {
    checks.push(`64-bit native ABI present (ABIs: ${abis.join(', ')})`);
  } else {
    failures.push(`Native .so libraries found (${abis.join(', ')}) without required 64-bit arm64-v8a`);
  }

  // 4. Zero personal/LAN URLs or custom deny patterns in manifest & metadata/dex
  const scanTargets = entries.filter((e) =>
    e === manifestEntry ||
    e.endsWith('app-metadata.properties') ||
    /(?:^|\/)classes\d*\.dex$/i.test(e)
  );
  const leakHits = [];
  for (const target of scanTargets) {
    const buf = target === manifestEntry ? manifestBuf : readArchiveEntry(artifactPath, target);
    leakHits.push(...scanBufferForLeaks(buf, target, extraDenyPatterns));
  }
  if (leakHits.length > 0) {
    for (const h of leakHits) failures.push(`Potential personal/LAN leak in ${h}`);
  } else {
    checks.push(`Zero personal/LAN leaks across ${scanTargets.length} inspected entries`);
  }

  return {
    ok: failures.length === 0,
    artifactPath,
    targetSdk,
    abis,
    checks,
    failures
  };
}

function parseCliArgs(argv) {
  let artifactPath = '';
  const denyPatterns = [];
  if (process.env.PLAY_PREFLIGHT_DENY) {
    for (const token of process.env.PLAY_PREFLIGHT_DENY.split(',').map((s) => s.trim()).filter(Boolean)) {
      denyPatterns.push(new RegExp(token.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'i'));
    }
  }
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--deny' && i + 1 < argv.length) {
      const token = argv[++i].trim();
      if (token) denyPatterns.push(new RegExp(token.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'i'));
    } else if (!a.startsWith('--') && !artifactPath) {
      artifactPath = a;
    }
  }
  return { artifactPath, denyPatterns };
}

if (require.main === module) {
  const { artifactPath, denyPatterns } = parseCliArgs(process.argv.slice(2));
  if (!artifactPath) {
    console.error('Usage: node scripts/play-preflight.js <path-to-.aab-or-.apk> [--deny <token>]');
    process.exit(1);
  }
  const result = runPlayPreflight(artifactPath, { denyPatterns });
  console.log(`Play Pre-Flight Report: ${result.artifactPath}`);
  for (const c of result.checks) console.log(`  PASS  ${c}`);
  for (const f of result.failures) console.error(`  FAIL  ${f}`);
  if (result.ok) {
    console.log('RESULT: PASS (Play Store Pre-Flight Clean)');
    process.exit(0);
  } else {
    console.error(`RESULT: FAIL (${result.failures.length} issue${result.failures.length === 1 ? '' : 's'})`);
    process.exit(1);
  }
}

module.exports = {
  MIN_TARGET_SDK,
  extractTargetSdkFromManifestBuffer,
  inspectNativeAbis,
  runPlayPreflight
};
