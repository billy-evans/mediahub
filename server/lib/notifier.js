'use strict';

const fs = require('fs');
const path = require('path');

const DEFAULT_COOLDOWN_MS = 6 * 60 * 60 * 1000; // 6 hours
const DEFAULT_TIMEOUT_MS = 5000;
const DEFAULT_CHECK_INTERVAL_MS = 30 * 60 * 1000; // 30 minutes
const DISK_LOW_THRESHOLD_PCT = 10;
const BACKUP_STALE_HOURS = 36;

// MediaHubColors numeric equivalents for Discord embeds
const SEVERITY_COLORS = Object.freeze({
  info: 0x3b82f6,
  success: 0x10b981,
  warning: 0xf59e0b,
  error: 0xef4444
});

const NTFY_PRIORITIES = Object.freeze({
  info: 'default',
  success: 'default',
  warning: 'high',
  error: 'urgent'
});

function defaultStatDisk(mountPath) {
  try {
    if (!fs.existsSync(mountPath) || typeof fs.statfsSync !== 'function') return null;
    const st = fs.statfsSync(mountPath);
    const totalBytes = st.blocks * st.bsize;
    const freeBytes = st.bavail * st.bsize;
    return {
      path: mountPath,
      totalBytes,
      freeBytes,
      freePercent: totalBytes > 0 ? Math.round((freeBytes / totalBytes) * 100) : 0
    };
  } catch (_) {
    return null;
  }
}

function defaultLatestBackupAgeHours(backupDir, nowMs) {
  try {
    if (!fs.existsSync(backupDir)) return null;
    const dumps = fs.readdirSync(backupDir)
      .filter((f) => f.endsWith('.dump') || f.endsWith('.sql.gz'))
      .map((name) => fs.statSync(path.join(backupDir, name)).mtimeMs)
      .sort((a, b) => b - a);
    if (!dumps.length) return null;
    return Math.round(((nowMs - dumps[0]) / 3600000) * 10) / 10;
  } catch (_) {
    return null;
  }
}

/**
 * Opt-in, zero-dependency operational notifier for unattended MediaHub servers.
 * Complete no-op unless DISCORD_WEBHOOK_URL or NTFY_TOPIC is configured.
 * Never throws or blocks caller execution.
 */
function createNotifier(options = {}) {
  const discordWebhookUrl = String(
    options.discordWebhookUrl !== undefined ? options.discordWebhookUrl : (process.env.DISCORD_WEBHOOK_URL || '')
  ).trim();
  const discordMediaHubWebhookUrl = String(
    options.discordMediaHubWebhookUrl !== undefined
      ? options.discordMediaHubWebhookUrl
      : (process.env.DISCORD_MEDIAHUB_WEBHOOK_URL || '')
  ).trim();
  const ntfyTopic = String(
    options.ntfyTopic !== undefined ? options.ntfyTopic : (process.env.NTFY_TOPIC || '')
  ).trim();
  const ntfyBaseUrl = String(
    options.ntfyBaseUrl !== undefined ? options.ntfyBaseUrl : (process.env.NTFY_BASE_URL || 'https://ntfy.sh')
  ).trim().replace(/\/+$/, '');

  const fetchFn = options.fetchFn || globalThis.fetch;
  const nowFn = options.nowFn || Date.now;
  const cooldownMs = Number.isFinite(options.cooldownMs) ? Math.max(0, options.cooldownMs) : DEFAULT_COOLDOWN_MS;
  const timeoutMs = Number.isFinite(options.timeoutMs) ? Math.max(100, options.timeoutMs) : DEFAULT_TIMEOUT_MS;
  const backupDir = options.backupDir || path.join(__dirname, '..', 'backups');
  const diskPaths = Array.isArray(options.diskPaths) ? options.diskPaths : ['/', '/mnt/media-drive'];
  const statDiskFn = options.statDiskFn || defaultStatDisk;
  const latestBackupAgeHoursFn = options.latestBackupAgeHoursFn || defaultLatestBackupAgeHours;

  const lastSentByKey = new Map();

  function isConfigured() {
    return Boolean(
      (discordWebhookUrl && /^https?:\/\//i.test(discordWebhookUrl)) ||
      (discordMediaHubWebhookUrl && /^https?:\/\//i.test(discordMediaHubWebhookUrl)) ||
      ntfyTopic
    );
  }

  function resolveDiscordWebhook(channel) {
    if (channel === 'mediahub') {
      if (discordMediaHubWebhookUrl && /^https?:\/\//i.test(discordMediaHubWebhookUrl)) {
        return discordMediaHubWebhookUrl;
      }
      if (discordWebhookUrl && /^https?:\/\//i.test(discordWebhookUrl)) {
        return discordWebhookUrl;
      }
      return '';
    }
    return (discordWebhookUrl && /^https?:\/\//i.test(discordWebhookUrl)) ? discordWebhookUrl : '';
  }

  async function sendDiscord(title, message, severity, channel = 'ops') {
    const targetUrl = resolveDiscordWebhook(channel);
    if (!targetUrl || typeof fetchFn !== 'function') {
      return { attempted: false, ok: false };
    }
    try {
      const res = await fetchFn(targetUrl, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          username: channel === 'mediahub' ? 'MediaHub Releases' : 'MediaHub Ops',
          embeds: [{
            title: String(title || 'MediaHub Alert').slice(0, 200),
            description: String(message || '').slice(0, 1800),
            color: SEVERITY_COLORS[severity] || SEVERITY_COLORS.info,
            timestamp: new Date(nowFn()).toISOString()
          }]
        }),
        signal: AbortSignal.timeout(timeoutMs)
      });
      return { attempted: true, ok: Boolean(res && res.ok), status: res?.status || 0 };
    } catch (_) {
      return { attempted: true, ok: false };
    }
  }

  async function sendNtfy(title, message, severity) {
    if (!ntfyTopic || typeof fetchFn !== 'function') {
      return { attempted: false, ok: false };
    }
    try {
      const url = `${ntfyBaseUrl}/${encodeURIComponent(ntfyTopic)}`;
      const res = await fetchFn(url, {
        method: 'POST',
        headers: {
          'Title': String(title || 'MediaHub Alert').slice(0, 200),
          'Priority': NTFY_PRIORITIES[severity] || 'default',
          'Content-Type': 'text/plain; charset=utf-8'
        },
        body: String(message || '').slice(0, 1800),
        signal: AbortSignal.timeout(timeoutMs)
      });
      return { attempted: true, ok: Boolean(res && res.ok), status: res?.status || 0 };
    } catch (_) {
      return { attempted: true, ok: false };
    }
  }

  async function notify({ key = '', title = 'MediaHub Alert', message = '', severity = 'info', channel = 'ops', cooldownMs: overrideCooldown } = {}) {
    if (!isConfigured()) {
      return { sent: false, reason: 'unconfigured' };
    }

    const now = nowFn();
    const effectiveCooldown = Number.isFinite(overrideCooldown) ? Math.max(0, overrideCooldown) : cooldownMs;
    if (key && effectiveCooldown > 0) {
      const prev = lastSentByKey.get(key);
      if (prev !== undefined && (now - prev) < effectiveCooldown) {
        return { sent: false, reason: 'cooldown' };
      }
    }

    const [discord, ntfy] = await Promise.all([
      sendDiscord(title, message, severity, channel),
      sendNtfy(title, message, severity)
    ]);

    const anyOk = Boolean(discord.ok || ntfy.ok);
    if (key && anyOk) {
      lastSentByKey.set(key, now);
    }
    return { sent: anyOk, channels: { discord, ntfy } };
  }

  async function checkHealth() {
    if (!isConfigured()) {
      return { checked: false, alerts: [] };
    }

    const alerts = [];
    for (const mountPath of diskPaths) {
      const stat = statDiskFn(mountPath);
      if (stat && typeof stat.freePercent === 'number' && stat.freePercent < DISK_LOW_THRESHOLD_PCT) {
        const freeGb = Math.round(((Number(stat.freeBytes) || 0) / 1e9) * 10) / 10;
        const result = await notify({
          key: `disk-low:${stat.path}`,
          title: 'MediaHub Low Disk Space',
          message: `Mount ${stat.path} is down to ${stat.freePercent}% free (${freeGb} GB remaining).`,
          severity: 'error',
          cooldownMs
        });
        alerts.push({ kind: 'disk-low', path: stat.path, result });
      }
    }

    const ageHours = latestBackupAgeHoursFn(backupDir, nowFn());
    if (ageHours !== null && Number.isFinite(ageHours) && ageHours > BACKUP_STALE_HOURS) {
      const result = await notify({
        key: 'backup-stale',
        title: 'MediaHub Backup Stale',
        message: `Latest database backup is ${ageHours}h old (threshold: ${BACKUP_STALE_HOURS}h).`,
        severity: 'warning',
        cooldownMs
      });
      alerts.push({ kind: 'backup-stale', ageHours, result });
    }

    return { checked: true, alerts };
  }

  async function notifyBuildPublished(channel, version, notes = '') {
    const ch = String(channel || 'app').trim().slice(0, 32);
    const ver = String(version || '').trim().slice(0, 64);
    const detail = notes ? `\n${String(notes).trim().slice(0, 500)}` : '';
    return notify({
      key: `build:${ch}:${ver}`,
      title: `MediaHub ${ch.toUpperCase()} Build Published`,
      message: `New ${ch} release ${ver || 'latest'} is now live on the OTA hub.${detail}`,
      severity: 'success',
      channel: 'mediahub',
      cooldownMs: 0
    });
  }

  function startHealthWatchdog(intervalMs = DEFAULT_CHECK_INTERVAL_MS) {
    if (!isConfigured()) return null;
    const ms = Math.max(60_000, Number(intervalMs) || DEFAULT_CHECK_INTERVAL_MS);
    const timer = setInterval(() => {
      checkHealth().catch(() => {});
    }, ms);
    if (typeof timer.unref === 'function') timer.unref();
    return timer;
  }

  return {
    isConfigured,
    notify,
    checkHealth,
    notifyBuildPublished,
    startHealthWatchdog
  };
}

module.exports = {
  createNotifier,
  DEFAULT_COOLDOWN_MS,
  DEFAULT_TIMEOUT_MS,
  DEFAULT_CHECK_INTERVAL_MS,
  DISK_LOW_THRESHOLD_PCT,
  BACKUP_STALE_HOURS
};
