#!/usr/bin/env node
'use strict';

/**
 * Record a human-action blocker and immediately DM the operator.
 *
 *   node scripts/request-action.js "Requirement text" "Optional detail"
 *   node scripts/request-action.js --status RESOLVED "Requirement text"
 *
 * Always appends a timestamped line to requests.txt first (durable even when
 * Discord is unreachable), then attempts the DM and reports the outcome.
 */

const fs = require('fs');
const path = require('path');
const { DiscordNotifier } = require('../lib/discord-notifier');

const REQUESTS_PATH = path.join(__dirname, '..', 'requests.txt');

function appendRequest(status, requirement, details) {
  const stamp = new Date().toISOString();
  const safe = (v) => String(v || '').replace(/[\r\n]+/g, ' ').trim();
  const line = `[${stamp}] ${status} | ${safe(requirement)} | ${safe(details)}`;
  fs.appendFileSync(REQUESTS_PATH, `${line}\n`, 'utf8');
  return line;
}

(async () => {
  const args = process.argv.slice(2);
  let status = 'OPEN';
  const positional = [];
  for (let i = 0; i < args.length; i++) {
    if (args[i] === '--status') status = String(args[++i] || 'OPEN').toUpperCase();
    else positional.push(args[i]);
  }

  const requirement = positional[0];
  const details = positional.slice(1).join(' ');
  if (!requirement) {
    console.error('Usage: request-action.js [--status OPEN|RESOLVED] "<requirement>" ["<details>"]');
    process.exit(2);
  }

  const line = appendRequest(status, requirement, details);
  console.log(`[requests] ${line}`);

  if (status !== 'OPEN') return;

  try {
    const notifier = new DiscordNotifier();
    if (!notifier.configured) throw new Error('DISCORD_BOT_TOKEN not configured');
    await notifier.notifyBlocker(requirement, details);
    console.log('[requests] Discord DM delivered');
  } catch (err) {
    console.error(`[requests] Discord DM failed (request is still recorded): ${err.message}`);
    process.exitCode = 1;
  }
})();
