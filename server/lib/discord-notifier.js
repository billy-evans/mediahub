'use strict';

/**
 * MediaHub — Discord notification bridge
 * ============================================================================
 * Sends status updates / blocker requests to a single human operator via a
 * bot DM. Deliberately dependency-free: uses the Discord REST v10 API with
 * Node's built-in fetch so the production install never grows a heavy SDK.
 *
 * Credential loading order:
 *   1. process.env (systemd EnvironmentFile / --env-file)
 *   2. <repo>/.env.discord  (mode 600, line based KEY="value")
 *
 * Resolution of the target user (DISCORD_TARGET_USERNAME):
 *   1. DISCORD_TARGET_USER_ID
 *   2. <repo>/data/discord-target.json   (cache written after first lookup)
 *   3. GET /users/@me/guilds  -> GET /guilds/:id/members/search?query=...
 *   4. GET /guilds/:id/members?limit=1000 (paged) fallback when the privileged
 *      GUILD_MEMBERS intent is not available to the bot.
 *
 * Everything is logged with the [DISCORD] prefix; failures are surfaced to the
 * caller (never silently swallowed) so an unreachable operator is visible.
 */

const fs = require('fs');
const path = require('path');

const API_BASE = 'https://discord.com/api/v10';
const ROOT = path.join(__dirname, '..');
const ENV_DISCORD_PATH = path.join(ROOT, '.env.discord');
const TARGET_CACHE_PATH = path.join(ROOT, 'data', 'discord-target.json');
const REQUEST_TIMEOUT_MS = 15000;

function parseEnvFile(filePath) {
  const out = {};
  if (!fs.existsSync(filePath)) return out;
  const raw = fs.readFileSync(filePath, 'utf8');
  for (const line of raw.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eq = trimmed.indexOf('=');
    if (eq === -1) continue;
    const key = trimmed.slice(0, eq).trim();
    let value = trimmed.slice(eq + 1).trim();
    if ((value.startsWith('"') && value.endsWith('"')) || (value.startsWith("'") && value.endsWith("'"))) {
      value = value.slice(1, -1);
    }
    if (key) out[key] = value;
  }
  return out;
}

const fileEnv = parseEnvFile(ENV_DISCORD_PATH);

function envValue(key) {
  const fromProcess = process.env[key];
  if (fromProcess !== undefined && fromProcess !== '') return String(fromProcess);
  if (fileEnv[key] !== undefined && fileEnv[key] !== '') return String(fileEnv[key]);
  return '';
}

function readTargetCache() {
  try {
    const parsed = JSON.parse(fs.readFileSync(TARGET_CACHE_PATH, 'utf8'));
    if (parsed && parsed.id && parsed.username) return parsed;
  } catch (_) {}
  return null;
}

function writeTargetCache(entry) {
  try {
    fs.mkdirSync(path.dirname(TARGET_CACHE_PATH), { recursive: true, mode: 0o700 });
    fs.writeFileSync(TARGET_CACHE_PATH, JSON.stringify(entry, null, 2), { mode: 0o600 });
  } catch (err) {
    console.warn(`[DISCORD] could not cache target user: ${err.message}`);
  }
}

class DiscordNotifier {
  constructor(options = {}) {
    // An explicitly supplied (including empty) option wins over the env file so
    // tests and embedding callers can prove the misconfiguration path.
    this.token = options.token !== undefined ? String(options.token) : envValue('DISCORD_BOT_TOKEN');
    this.targetUsername = options.targetUsername || envValue('DISCORD_TARGET_USERNAME') || '';
    this.targetUserId = options.targetUserId !== undefined
      ? String(options.targetUserId)
      : envValue('DISCORD_TARGET_USER_ID');
    this.logger = options.logger || console;
    this.dmChannelId = null;
    this.resolvedUser = null;
  }

  get configured() {
    return Boolean(this.token);
  }

  headers(extra = {}) {
    return {
      Authorization: `Bot ${this.token}`,
      'User-Agent': 'MediaHub/5.0 (https://github.com/media-hub)',
      ...extra
    };
  }

  async request(method, endpoint, body) {
    if (!this.token) throw new Error('DISCORD_BOT_TOKEN is not configured (.env.discord missing or empty)');

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
    let response;
    try {
      response = await fetch(`${API_BASE}${endpoint}`, {
        method,
        headers: this.headers(body ? { 'Content-Type': 'application/json' } : {}),
        body: body ? JSON.stringify(body) : undefined,
        signal: controller.signal
      });
    } catch (err) {
      clearTimeout(timer);
      if (err.name === 'AbortError') throw new Error(`Discord ${method} ${endpoint} timed out after ${REQUEST_TIMEOUT_MS}ms`);
      throw new Error(`Discord ${method} ${endpoint} network error: ${err.message}`);
    }
    clearTimeout(timer);

    const text = await response.text();
    let parsed = null;
    try {
      parsed = text ? JSON.parse(text) : null;
    } catch (_) {
      parsed = { raw: text };
    }

    if (!response.ok) {
      const message = parsed?.message || response.statusText || 'unknown error';
      const err = new Error(`Discord ${method} ${endpoint} failed (HTTP ${response.status}): ${message}`);
      err.status = response.status;
      err.body = parsed;
      throw err;
    }
    return parsed;
  }

  async identify() {
    const me = await this.request('GET', '/users/@me');
    return { id: me.id, username: me.username };
  }

  async listGuilds() {
    return (await this.request('GET', '/users/@me/guilds')) || [];
  }

  async searchGuildMembers(guildId) {
    const query = encodeURIComponent(this.targetUsername);
    const results = await this.request('GET', `/guilds/${guildId}/members/search?query=${query}&limit=25`);
    return Array.isArray(results) ? results : [];
  }

  async listGuildMembersPage(guildId, after = '0') {
    const members = await this.request('GET', `/guilds/${guildId}/members?limit=1000&after=${after}`);
    return Array.isArray(members) ? members : [];
  }

  matchesTarget(member) {
    const user = member?.user || member;
    if (!user) return false;
    const names = [user.username, user.global_name, member?.nick].filter(Boolean).map((n) => String(n).toLowerCase());
    return names.includes(this.targetUsername.toLowerCase());
  }

  async resolveTargetUser() {
    if (this.resolvedUser) return this.resolvedUser;

    if (this.targetUserId) {
      this.resolvedUser = { id: String(this.targetUserId), username: this.targetUsername, source: 'env' };
      return this.resolvedUser;
    }

    const cached = readTargetCache();
    if (cached) {
      this.resolvedUser = { ...cached, source: 'cache' };
      return this.resolvedUser;
    }

    const guilds = await this.listGuilds();
    const errors = [];
    for (const guild of guilds) {
      try {
        const hits = await this.searchGuildMembers(guild.id);
        const match = hits.find((m) => this.matchesTarget(m));
        if (match) {
          const user = match.user || match;
          this.resolvedUser = { id: String(user.id), username: user.username, guildId: guild.id, source: 'member_search' };
          writeTargetCache(this.resolvedUser);
          return this.resolvedUser;
        }
      } catch (err) {
        errors.push(`search ${guild.id}: ${err.message}`);
      }
    }

    // Privileged-intent fallback: enumerate members in 1000-row pages.
    for (const guild of guilds) {
      let after = '0';
      try {
        for (let page = 0; page < 20; page++) {
          const members = await this.listGuildMembersPage(guild.id, after);
          if (!members.length) break;
          const match = members.find((m) => this.matchesTarget(m));
          if (match) {
            const user = match.user || match;
            this.resolvedUser = { id: String(user.id), username: user.username, guildId: guild.id, source: 'member_page' };
            writeTargetCache(this.resolvedUser);
            return this.resolvedUser;
          }
          after = members[members.length - 1].user?.id || members[members.length - 1].id || after;
          if (members.length < 1000) break;
        }
      } catch (err) {
        errors.push(`list ${guild.id}: ${err.message}`);
      }
    }

    throw new Error(
      `Could not resolve Discord user "${this.targetUsername}" in any shared guild ` +
      `(${guilds.length} guild(s)). ${errors.slice(0, 4).join('; ')}. ` +
      'Set DISCORD_TARGET_USER_ID in .env.discord to bypass lookup.'
    );
  }

  async ensureDMChannel() {
    if (this.dmChannelId) return this.dmChannelId;
    const target = await this.resolveTargetUser();
    const channel = await this.request('POST', '/users/@me/channels', { recipient_id: target.id });
    if (!channel?.id) throw new Error('Discord did not return a DM channel id');
    this.dmChannelId = channel.id;
    return this.dmChannelId;
  }

  /**
   * Send a plain-text (optionally embedded) DM to the operator.
   * @param {string} content  message body (max 2000 chars, auto-split)
   * @param {{embeds?: object[], username?: string}} [options]
   */
  async send(content, options = {}) {
    const text = String(content || '').trim();
    if (!text && !(options.embeds && options.embeds.length)) {
      throw new Error('Refusing to send an empty Discord DM');
    }

    const channelId = await this.ensureDMChannel();
    const chunks = [];
    for (let i = 0; i < text.length; i += 1900) chunks.push(text.slice(i, i + 1900));
    if (!chunks.length) chunks.push('');

    let last = null;
    for (const chunk of chunks) {
      last = await this.request('POST', `/channels/${channelId}/messages`, {
        content: chunk,
        embeds: options.embeds && options.embeds.length ? options.embeds : undefined
      });
    }
    this.logger.log(`[DISCORD] DM delivered to ${this.targetUsername} (${channelId})`);
    return last;
  }

  /** Convenience wrapper used by blocker handling. */
  async notifyBlocker(requirement, details = '') {
    const body = [
      '🛑 **MediaHub needs human action**',
      '',
      `**Requirement:** ${requirement}`,
      details ? `\n**Details:** ${details}` : '',
      '',
      `_Logged ${new Date().toISOString()} — see data/requests.txt_`
    ].filter(Boolean).join('\n');
    return this.send(body);
  }
}

let singleton = null;
function getNotifier(options = {}) {
  if (!singleton) singleton = new DiscordNotifier(options);
  return singleton;
}

module.exports = { DiscordNotifier, getNotifier, parseEnvFile, envValue, ENV_DISCORD_PATH };
