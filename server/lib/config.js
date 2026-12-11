'use strict';
// Shared runtime configuration for MediaHub (web + TV).
// Both the web app and the TV app require this module so .env values stay
// identical across projects. Never commit real secrets.

const path = require('path');

const CONFIG = {
  host: process.env.HOST || '0.0.0.0',
  lanIp: process.env.LAN_IP || '127.0.0.1',
  port: parseInt(process.env.PORT || '3000', 10),
  tvPort: parseInt(process.env.TV_PORT || '3100', 10),
  tmdbApiKey: process.env.TMDB_API_KEY || '',
  prowlarrUrl: process.env.PROWLARR_URL || '',
  prowlarrApiKey: process.env.PROWLARR_API_KEY || '',
  qbitUrl: process.env.QBIT_URL || '',
  qbitUser: process.env.QBIT_USER || '',
  qbitPass: process.env.QBIT_PASS || '',
  openSubtitlesApiKey: process.env.OPENSUBTITLES_API_KEY || '',
  omdbApiKey: process.env.OMDB_API_KEY || '',
  discordWebhookUrl: process.env.DISCORD_WEBHOOK_URL || '',
  discordBotToken: process.env.DISCORD_BOT_TOKEN || '',
  manualSubsDir: path.join(__dirname, '..', 'manual-subtitles'),
  exportCacheDir: path.join(__dirname, '..', 'tmdb-exports'),
  streamCacheDir: process.env.STREAM_CACHE_DIR || path.join(__dirname, '..', 'data', 'tmp'),
  masterAdminUsername: process.env.MASTER_ADMIN_USERNAME || 'admin',
  enableTvApi: process.env.ENABLE_TV_API !== 'false',
  enableMobileApi: process.env.ENABLE_MOBILE_API !== 'false',
  // TV app reaches the web app over HTTP on the LAN. Cleartext is required
  // because Google TV's WebView does not allow plain HTTP without this flag.
  tvApiBase: process.env.TV_API_BASE || `http://${process.env.LAN_IP || '127.0.0.1'}:${parseInt(process.env.PORT || '3000', 10)}`
};

const isQbitConfigured = () => Boolean(CONFIG.qbitUrl && CONFIG.qbitUser && CONFIG.qbitPass);
const isProwlarrConfigured = () => Boolean(CONFIG.prowlarrUrl && CONFIG.prowlarrApiKey);

const missingIntegrations = [];
if (!CONFIG.tmdbApiKey) missingIntegrations.push('TMDB_API_KEY');
if (!isProwlarrConfigured()) missingIntegrations.push('PROWLARR_URL/PROWLARR_API_KEY');
if (!isQbitConfigured()) missingIntegrations.push('QBIT_URL/QBIT_USER/QBIT_PASS');
if (!CONFIG.omdbApiKey) missingIntegrations.push('OMDB_API_KEY');
if (!CONFIG.openSubtitlesApiKey) missingIntegrations.push('OPENSUBTITLES_API_KEY');
if (missingIntegrations.length) {
  console.warn(`[CONFIG] Not configured (features disabled): ${missingIntegrations.join(', ')}`);
}

const fs = require('fs');
for (const dir of [CONFIG.manualSubsDir, CONFIG.exportCacheDir, CONFIG.streamCacheDir]) {
  if (!fs.existsSync(dir)) fs.mkdirSync(dir, { recursive: true });
}

module.exports = { CONFIG, isQbitConfigured, isProwlarrConfigured };
