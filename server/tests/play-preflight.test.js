'use strict';

const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {
  runPlayPreflight,
  extractTargetSdkFromManifestBuffer,
  inspectNativeAbis
} = require('../scripts/play-preflight');

let passed = 0;
let failed = 0;

function test(name, fn) {
  try {
    fn();
    passed++;
    console.log(`PASS  ${name}`);
  } catch (err) {
    failed++;
    console.error(`FAIL  ${name}\n  ${err && err.stack ? err.stack : err}`);
  }
}

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    c ^= buf[i];
    for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xedb88320 & -(c & 1));
  }
  return (c ^ 0xffffffff) >>> 0;
}

function buildStoredZip(files) {
  const localParts = [];
  const centralParts = [];
  let offset = 0;

  for (const [name, raw] of Object.entries(files)) {
    const nameBuf = Buffer.from(name, 'utf8');
    const dataBuf = Buffer.isBuffer(raw) ? raw : Buffer.from(String(raw), 'utf8');
    const crc = crc32(dataBuf);

    const local = Buffer.alloc(30 + nameBuf.length);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(20, 4);
    local.writeUInt16LE(0, 6);
    local.writeUInt16LE(0, 8);
    local.writeUInt16LE(0, 10);
    local.writeUInt16LE(0, 12);
    local.writeUInt32LE(crc, 14);
    local.writeUInt32LE(dataBuf.length, 18);
    local.writeUInt32LE(dataBuf.length, 22);
    local.writeUInt16LE(nameBuf.length, 26);
    local.writeUInt16LE(0, 28);
    nameBuf.copy(local, 30);
    localParts.push(local, dataBuf);

    const central = Buffer.alloc(46 + nameBuf.length);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(20, 4);
    central.writeUInt16LE(20, 6);
    central.writeUInt16LE(0, 8);
    central.writeUInt16LE(0, 10);
    central.writeUInt16LE(0, 12);
    central.writeUInt16LE(0, 14);
    central.writeUInt32LE(crc, 16);
    central.writeUInt32LE(dataBuf.length, 20);
    central.writeUInt32LE(dataBuf.length, 24);
    central.writeUInt16LE(nameBuf.length, 28);
    central.writeUInt16LE(0, 30);
    central.writeUInt16LE(0, 32);
    central.writeUInt16LE(0, 34);
    central.writeUInt16LE(0, 36);
    central.writeUInt32LE(0, 38);
    central.writeUInt32LE(offset, 42);
    nameBuf.copy(central, 46);
    centralParts.push(central);

    offset += local.length + dataBuf.length;
  }

  const centralBuf = Buffer.concat(centralParts);
  const eocd = Buffer.alloc(22);
  const count = Object.keys(files).length;
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(0, 4);
  eocd.writeUInt16LE(0, 6);
  eocd.writeUInt16LE(count, 8);
  eocd.writeUInt16LE(count, 10);
  eocd.writeUInt32LE(centralBuf.length, 12);
  eocd.writeUInt32LE(offset, 16);
  eocd.writeUInt16LE(0, 20);

  return Buffer.concat([...localParts, centralBuf, eocd]);
}

function makeTempArchive(ext, files) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'mh-preflight-'));
  const archive = path.join(dir, `sample${ext}`);
  fs.writeFileSync(archive, buildStoredZip(files));
  return { dir, archive };
}

test('extractTargetSdkFromManifestBuffer parses both XML and AAB protobuf targetSdkVersion', () => {
  const xmlBuf = Buffer.from('<manifest><uses-sdk android:targetSdkVersion="35" /></manifest>', 'utf8');
  assert.strictEqual(extractTargetSdkFromManifestBuffer(xmlBuf), 35);

  const protoBuf = Buffer.concat([
    Buffer.from('prefix'),
    Buffer.from('targetSdkVersion', 'utf8'),
    Buffer.from([0x1a, 0x02]),
    Buffer.from('36', 'ascii')
  ]);
  assert.strictEqual(extractTargetSdkFromManifestBuffer(protoBuf), 36);
});

test('inspectNativeAbis extracts sorted ABI directory names from archive paths', () => {
  const abis = inspectNativeAbis([
    'base/lib/armeabi-v7a/libfoo.so',
    'base/lib/arm64-v8a/libfoo.so',
    'base/dex/classes.dex'
  ]);
  assert.deepStrictEqual(abis, ['arm64-v8a', 'armeabi-v7a']);
});

test('Clean AAB with targetSdk=35, arm64-v8a, and no forbidden permissions passes pre-flight', () => {
  const { dir, archive } = makeTempArchive('.aab', {
    'base/manifest/AndroidManifest.xml': '<manifest><uses-sdk android:targetSdkVersion="35" /></manifest>',
    'base/lib/arm64-v8a/libsample.so': Buffer.from([0x7f, 0x45, 0x4c, 0x46]),
    'base/dex/classes.dex': 'clean generic dex payload'
  });
  try {
    const res = runPlayPreflight(archive);
    assert.strictEqual(res.ok, true, `Expected clean AAB to pass: ${res.failures.join('; ')}`);
    assert.strictEqual(res.targetSdk, 35);
    assert.deepStrictEqual(res.abis, ['arm64-v8a']);
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('Flags low targetSdk, REQUEST_INSTALL_PACKAGES, missing arm64-v8a, and LAN URL leak', () => {
  const { dir, archive } = makeTempArchive('.aab', {
    'base/manifest/AndroidManifest.xml':
      '<manifest><uses-sdk android:targetSdkVersion="33" /><uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" /></manifest>',
    'base/lib/armeabi-v7a/libsample.so': Buffer.from([0x7f, 0x45, 0x4c, 0x46]),
    'base/dex/classes.dex': 'http://192.168.1.99:3000/api/test'
  });
  try {
    const res = runPlayPreflight(archive);
    assert.strictEqual(res.ok, false);
    assert.ok(res.failures.some((f) => f.includes('targetSdkVersion=33')), 'Should flag low targetSdk');
    assert.ok(res.failures.some((f) => f.includes('REQUEST_INSTALL_PACKAGES')), 'Should flag REQUEST_INSTALL_PACKAGES');
    assert.ok(res.failures.some((f) => f.includes('arm64-v8a')), 'Should flag missing arm64-v8a');
    assert.ok(res.failures.some((f) => f.includes('Potential personal/LAN leak')), 'Should flag LAN URL leak');
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

console.log(`\n${passed}/${passed + failed} play-preflight tests passed.`);
if (failed > 0) process.exit(1);
