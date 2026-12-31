'use strict';

const crypto = require('crypto');
const express = require('express');
const fs = require('fs');
const path = require('path');

/**
 * Unified self-hosted OTA Update Hub for MediaHub TV, Mobile, and Desktop apps.
 *
 * Serves:
 *   GET /api/updates/manifest          - Latest versions, SHA-256 checksums, release notes & download URLs
 *   GET /api/updates/download/:channel - Direct binary download (tv | mobile | desktop) with X-Checksum-SHA256
 *
 * Falls back cleanly when no local dist artifacts exist (e.g. fresh self-hosted install or CI),
 * pointing clients to GitHub Releases.
 */
function createUpdatesRouter(options = {}) {
  const router = express.Router();
  const distDir = options.distDir || process.env.MEDIAHUB_DIST_DIR || path.resolve(__dirname, '..', '..', 'mediahub-dist');
  const githubRepo = options.githubRepo || process.env.MEDIAHUB_GITHUB_REPO || 'mediahub-project/mediahub';
  const shaCache = new Map();
  const shaPending = new Map();

  async function computeSha256Cached(filePath) {
    try {
      const st = await fs.promises.stat(filePath);
      const key = `${filePath}|${st.size}|${Math.floor(st.mtimeMs)}`;
      if (shaCache.has(key)) {
        return { sha256: shaCache.get(key), sizeBytes: st.size, mtimeIso: new Date(st.mtimeMs).toISOString() };
      }
      if (!shaPending.has(key)) {
        const p = new Promise((resolve, reject) => {
          const hash = crypto.createHash('sha256');
          const stream = fs.createReadStream(filePath);
          stream.on('data', (chunk) => hash.update(chunk));
          stream.on('end', () => {
            const digest = hash.digest('hex');
            if (shaCache.size > 64) shaCache.clear();
            shaCache.set(key, digest);
            resolve(digest);
          });
          stream.on('error', reject);
        }).finally(() => shaPending.delete(key));
        shaPending.set(key, p);
      }
      const digest = await shaPending.get(key);
      return { sha256: digest, sizeBytes: st.size, mtimeIso: new Date(st.mtimeMs).toISOString() };
    } catch (_) {
      return null;
    }
  }

  function safeReadJson(filePath) {
    try {
      if (!fs.existsSync(filePath)) return null;
      return JSON.parse(fs.readFileSync(filePath, 'utf8'));
    } catch (_) {
      return null;
    }
  }

  async function resolveTvRelease() {
    const builds = safeReadJson(path.join(distDir, 'builds.json'));
    const latest = Array.isArray(builds) && builds.length > 0 ? builds[0] : null;
    let filePath = null;
    let fileName = 'mediahub-tv-latest.apk';

    if (latest && latest.file) {
      const candidate = path.join(distDir, 'builds', path.basename(String(latest.file)));
      if (fs.existsSync(candidate)) {
        filePath = candidate;
        fileName = path.basename(candidate);
      }
    }
    if (!filePath) {
      const fallbackApk = path.join(distDir, 'mediahub-latest.apk');
      if (fs.existsSync(fallbackApk)) {
        filePath = fallbackApk;
        fileName = 'mediahub-latest.apk';
      }
    }

    const meta = filePath ? await computeSha256Cached(filePath) : null;
    return {
      channel: 'tv',
      available: Boolean(filePath && meta),
      versionName: String(latest?.version || '1.0.0'),
      buildCode: Number(latest?.code) || 0,
      notes: String(latest?.note || 'Latest MediaHub TV release'),
      publishedAt: String(latest?.builtAt || meta?.mtimeIso || ''),
      fileName,
      filePath,
      sizeBytes: meta?.sizeBytes || Number(latest?.sizeBytes) || 0,
      sha256: meta?.sha256 || '',
      downloadPath: '/api/updates/download/tv',
      githubReleasesUrl: `https://github.com/${githubRepo}/releases/latest`
    };
  }

  async function resolveMobileRelease() {
    const mobileDir = path.join(distDir, 'mobile');
    const info = safeReadJson(path.join(mobileDir, 'update.json'));
    let filePath = null;
    let fileName = 'mediahub-mobile-latest.apk';

    if (info && info.apk) {
      const candidate = path.join(mobileDir, path.basename(String(info.apk)));
      if (fs.existsSync(candidate)) {
        filePath = candidate;
        fileName = path.basename(candidate);
      }
    }
    if (!filePath && fs.existsSync(mobileDir)) {
      const apks = fs.readdirSync(mobileDir)
        .filter((f) => f.endsWith('-release.apk') || f.endsWith('.apk'))
        .sort((a, b) => (a.includes('release') ? -1 : 1) - (b.includes('release') ? -1 : 1));
      if (apks.length > 0) {
        filePath = path.join(mobileDir, apks[0]);
        fileName = apks[0];
      }
    }

    const meta = filePath ? await computeSha256Cached(filePath) : null;
    return {
      channel: 'mobile',
      available: Boolean(filePath && meta),
      versionName: String(info?.versionName || info?.version || '1.0.0'),
      buildCode: Number(info?.versionCode || info?.code) || 1,
      notes: String(info?.notes || info?.changelog || 'Latest MediaHub Mobile release'),
      publishedAt: String(info?.builtAt || info?.releasedAt || meta?.mtimeIso || ''),
      fileName,
      filePath,
      sizeBytes: meta?.sizeBytes || Number(info?.sizeBytes) || 0,
      sha256: meta?.sha256 || String(info?.sha256 || ''),
      downloadPath: '/api/updates/download/mobile',
      githubReleasesUrl: `https://github.com/${githubRepo}/releases/latest`
    };
  }

  async function resolveMobileCinemaRelease() {
    const mcDir = path.join(distDir, 'mobile-cinema');
    const info = safeReadJson(path.join(mcDir, 'update.json'));
    let filePath = null;
    let fileName = 'mediahub-mobile-cinema-latest.apk';

    if (info && info.apk) {
      const candidate = path.join(mcDir, path.basename(String(info.apk)));
      if (fs.existsSync(candidate)) {
        filePath = candidate;
        fileName = path.basename(candidate);
      }
    }
    if (!filePath && fs.existsSync(mcDir)) {
      const apks = fs.readdirSync(mcDir)
        .filter((f) => f.endsWith('-release.apk') || f.endsWith('.apk'))
        .sort((a, b) => (a.includes('release') ? -1 : 1) - (b.includes('release') ? -1 : 1));
      if (apks.length > 0) {
        filePath = path.join(mcDir, apks[0]);
        fileName = apks[0];
      }
    }

    const meta = filePath ? await computeSha256Cached(filePath) : null;
    return {
      channel: 'mobile-cinema',
      available: Boolean(filePath && meta),
      versionName: String(info?.versionName || info?.version || '1.0.0'),
      buildCode: Number(info?.versionCode || info?.code) || 1,
      notes: String(info?.notes || info?.changelog || 'Latest MediaHub Mobile Cinema release'),
      publishedAt: String(info?.builtAt || info?.releasedAt || meta?.mtimeIso || ''),
      fileName,
      filePath,
      sizeBytes: meta?.sizeBytes || Number(info?.sizeBytes) || 0,
      sha256: meta?.sha256 || String(info?.sha256 || ''),
      downloadPath: '/api/updates/download/mobile-cinema',
      githubReleasesUrl: `https://github.com/${githubRepo}/releases/latest`
    };
  }

  async function resolveDesktopRelease() {
    const desktopDir = path.join(distDir, 'desktop');
    const info = safeReadJson(path.join(desktopDir, 'update.json'));
    let filePath = null;
    let fileName = String(info?.file || 'mediahub-launcher-latest.AppImage');
    if (info && info.file) {
      const candidate = path.join(desktopDir, path.basename(String(info.file)));
      if (fs.existsSync(candidate)) {
        filePath = candidate;
        fileName = path.basename(candidate);
      }
    }
    const meta = filePath ? await computeSha256Cached(filePath) : null;
    return {
      channel: 'desktop',
      available: Boolean(filePath && meta),
      versionName: String(info?.version || '1.0.0'),
      buildCode: Number(info?.code) || 1,
      notes: String(info?.notes || 'MediaHub Desktop Launcher'),
      publishedAt: String(info?.builtAt || meta?.mtimeIso || ''),
      fileName,
      filePath,
      sizeBytes: meta?.sizeBytes || 0,
      sha256: meta?.sha256 || '',
      downloadPath: '/api/updates/download/desktop',
      githubReleasesUrl: `https://github.com/${githubRepo}/releases/latest`
    };
  }

  function stripInternal(entry) {
    const { filePath: _omit, ...pub } = entry;
    return pub;
  }

  router.get('/api/updates/manifest', async (_req, res) => {
    const [tv, mobile, mobileCinema, desktop] = await Promise.all([
      resolveTvRelease(),
      resolveMobileRelease(),
      resolveMobileCinemaRelease(),
      resolveDesktopRelease()
    ]);
    res.setHeader('Cache-Control', 'no-store');
    res.json({
      ok: true,
      serverTime: Date.now(),
      githubRepo,
      channels: {
        tv: stripInternal(tv),
        mobile: stripInternal(mobile),
        mobileCinema: stripInternal(mobileCinema),
        desktop: stripInternal(desktop)
      }
    });
  });

  router.get('/api/updates/download/:channel', async (req, res) => {
    const channel = String(req.params.channel || '').trim().toLowerCase();
    const entry = channel === 'tv'
      ? await resolveTvRelease()
      : channel === 'mobile'
        ? await resolveMobileRelease()
        : (channel === 'mobile-cinema' || channel === 'mobilecinema')
          ? await resolveMobileCinemaRelease()
          : channel === 'desktop'
            ? await resolveDesktopRelease()
            : null;

    if (!entry) {
      return res.status(400).json({ error: 'Unknown update channel. Expected tv, mobile, mobile-cinema, or desktop.' });
    }
    if (!entry.available || !entry.filePath || !fs.existsSync(entry.filePath)) {
      return res.status(404).json({
        error: `No local ${channel} build published yet`,
        githubReleasesUrl: entry.githubReleasesUrl
      });
    }

    res.setHeader('Cache-Control', 'no-store');
    if (entry.sha256) res.setHeader('X-Checksum-SHA256', entry.sha256);
    if (entry.sizeBytes > 0) res.setHeader('Content-Length', String(entry.sizeBytes));
    const mime = entry.fileName.endsWith('.apk')
      ? 'application/vnd.android.package-archive'
      : 'application/octet-stream';
    res.setHeader('Content-Type', mime);
    res.setHeader('Content-Disposition', `attachment; filename="${entry.fileName.replace(/"/g, '')}"`);

    const stream = fs.createReadStream(entry.filePath);
    stream.on('error', () => {
      if (!res.headersSent) res.status(500).json({ error: 'Failed to stream update artifact' });
    });
    stream.pipe(res);
  });

  return { router, resolveTvRelease, resolveMobileRelease, resolveMobileCinemaRelease, resolveDesktopRelease };
}

module.exports = { createUpdatesRouter };
