'use strict';

const PROXY_HEADERS = Object.freeze([
  'x-forwarded-for',
  'cf-connecting-ip',
  'cf-ray',
  'forwarded',
  'x-real-ip'
]);

/**
 * Defense-in-depth locality check for LAN-only endpoints (e.g. TV bootstrap).
 * Rejects any request carrying reverse-proxy / Cloudflare Tunnel headers, and
 * fails closed when socket.remoteAddress is missing or empty.
 */
function isPrivateLanRequest(req) {
  const headers = req && req.headers;
  if (headers && typeof headers === 'object') {
    for (const h of PROXY_HEADERS) {
      if (headers[h] !== undefined && String(headers[h]).trim() !== '') {
        return false;
      }
    }
  }
  const rawIp = req && req.socket && req.socket.remoteAddress;
  if (typeof rawIp !== 'string') return false;
  const ip = rawIp.trim().replace(/^::ffff:/, '');
  if (!ip) return false;
  if (ip === '::1' || ip === '127.0.0.1' || ip === 'localhost') return true;
  if (ip.startsWith('192.168.') || ip.startsWith('10.')) return true;
  const m = ip.match(/^172\.(\d{1,3})\./);
  if (m) {
    const oct = parseInt(m[1], 10);
    if (oct >= 16 && oct <= 31) return true;
  }
  if (ip.startsWith('100.')) return true; // Tailscale CGNAT range
  return false;
}

module.exports = {
  PROXY_HEADERS,
  isPrivateLanRequest
};
