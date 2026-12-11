'use strict';

const express = require('express');
const path = require('path');
const { execFile } = require('child_process');
const execFileP = require('util').promisify(execFile);

const ONLINE_TIMEOUT_MS = 45_000;
const KEEP_ALIVE_DEVICE_MS = 20_000;
const KEEP_ALIVE_WEB_MS = 25_000;
const MAX_HISTORY_ENTRIES = 20;
const DEFAULT_ADB_PACKAGE = process.env.TV_ADB_PACKAGE || 'local.mediahub.tv';

const DEFAULT_DESIGN_CONFIG = Object.freeze({
  version: 1,
  downloadsLayout: 'accordion-expand',
  navShellLayout: 'classic-topbar',
  homeLayout: 'classic-billboard',
  detailLayout: 'classic-cinematic',
  browseLayout: 'classic-grid',
  myListLayout: 'classic-grid',
  sourcesLayout: 'enhanced-list'
});

const ALLOWED_LAYOUTS = Object.freeze({
  downloadsLayout: [
    'accordion-expand',
    'poster-inline-drawer',
    'split-inspector',
    'cinematic-banners',
    'grouped-rails',
    'technical-ledger',
    'spotlight-filmstrip',
    'grid-slide-inspector'
  ],
  navShellLayout: [
    'classic-topbar',
    'centered-pill-dock',
    'left-sidebar-rail',
    'stacked-masthead',
    'bottom-cinema-dock'
  ],
  homeLayout: [
    'classic-billboard',
    'compact-shelves-first',
    'split-hero-rails',
    'magazine-spotlight',
    'poster-grid-home'
  ],
  detailLayout: [
    'classic-cinematic',
    'split-dossier',
    'compact-actions-first',
    'tabbed-deck',
    'floating-glass-card'
  ],
  browseLayout: [
    'classic-grid',
    'landscape-grid',
    'split-sidebar-grid',
    'compact-list',
    'editorial-rows'
  ],
  myListLayout: [
    'classic-grid',
    'landscape-grid',
    'split-sidebar-grid',
    'compact-list',
    'editorial-rows'
  ],
  sourcesLayout: [
    'enhanced-list',
    'split-inspector',
    'compact-table',
    'quality-grouped'
  ]
});

const ALLOWED_SETS = Object.freeze(
  Object.fromEntries(
    Object.entries(ALLOWED_LAYOUTS).map(([k, list]) => [k, new Set(list)])
  )
);

const CATALOG_LIST_OPTIONS = [
  {
    id: 'classic-grid',
    name: 'Classic Poster Grid',
    tagline: 'Balanced 2:3 poster wall',
    description: 'Clean multi-column 2:3 poster grid with crisp focus zoom and quick filter controls.',
    highlights: ['2:3 poster cards', 'Fast D-pad grid navigation', 'Minimal chrome'],
    previewKind: 'grid-poster'
  },
  {
    id: 'landscape-grid',
    name: 'Landscape 16:9 Grid',
    tagline: 'Wide cinematic backdrop cards',
    description: '3-column 16:9 backdrop card grid with bottom gradient, title, year, rating, and media badge.',
    highlights: ['16:9 wide cards', 'Rich backdrop art', 'Rating & year pills'],
    previewKind: 'grid-landscape'
  },
  {
    id: 'split-sidebar-grid',
    name: 'Split Preview Sidebar',
    tagline: 'Live dossier left + poster grid right',
    description: 'Persistent 30% left inspector panel displaying focused title art and synopsis beside a 70% poster grid.',
    highlights: ['30/70 split pane', 'Zero-click synopsis preview', 'Strict D-pad edges'],
    previewKind: 'split-left-inspector'
  },
  {
    id: 'compact-list',
    name: 'Compact Dossier List',
    tagline: 'High-density scannable rows',
    description: 'Vertical list rows with poster thumbnail, title, release year, rating badge, and 2-line overview.',
    highlights: ['High information density', 'Fast vertical scanning', '2-line overview'],
    previewKind: 'list-compact'
  },
  {
    id: 'editorial-rows',
    name: 'Editorial Shelves',
    tagline: 'Auto-grouped horizontal rails',
    description: 'Automatically groups titles into curated horizontal rails by type, rating tier, or decade.',
    highlights: ['Grouped horizontal rails', '40dp flush edge alignment', 'Editorial pacing'],
    previewKind: 'rails-grouped'
  }
];

const DESIGN_CATALOG = Object.freeze({
  downloadsLayout: [
    {
      id: 'accordion-expand',
      screen: 'downloads',
      name: 'Accordion Expand',
      tagline: 'Expandable rows with full specs & episodes',
      description: 'Clean download rows that expand smoothly in-place to reveal ffprobe codec/HDR/audio specs, drive info, episodes, and safe delete.',
      highlights: ['In-place expansion', 'Full ffprobe specs', 'TV pack episode drawer'],
      previewKind: 'accordion-rows'
    },
    {
      id: 'poster-inline-drawer',
      screen: 'downloads',
      name: 'Poster Grid + Inline Drawer',
      tagline: 'Poster wall with inline detail drawer',
      description: 'Poster grid where selecting a download opens a crisp inline drawer underneath its row with specs, play, and delete actions.',
      highlights: ['Poster-first browsing', 'Inline row drawer', 'Drive & size badges'],
      previewKind: 'poster-drawer'
    },
    {
      id: 'split-inspector',
      screen: 'downloads',
      name: 'Split-Pane Inspector',
      tagline: 'Left queue list + live technical pane',
      description: 'Left compact list of downloaded titles paired with a persistent right-side technical inspector for codecs, tracks, and episodes.',
      highlights: ['Always-live inspector', 'Audio/sub track matrix', 'Fast switching'],
      previewKind: 'split-right-inspector'
    },
    {
      id: 'cinematic-banners',
      screen: 'downloads',
      name: 'Cinematic Banners',
      tagline: 'Full-width 16:9 library banners',
      description: 'Wide atmospheric backdrop banners with integrated codec pills, drive location, and instant Play / Inspect controls.',
      highlights: ['Wide 16:9 backdrops', 'Visual showcase', 'One-click play'],
      previewKind: 'banner-stack'
    },
    {
      id: 'grouped-rails',
      screen: 'downloads',
      name: 'Grouped Drive & Type Rails',
      tagline: 'Organized horizontal shelves by drive/type',
      description: 'Groups local library into horizontal rails by Movies, Series, and Storage Drive with bottom focus telemetry.',
      highlights: ['Drive-aware rails', 'Movies vs Series split', 'Quick horizontal scan'],
      previewKind: 'rails-grouped'
    },
    {
      id: 'technical-ledger',
      screen: 'downloads',
      name: 'Technical Ledger',
      tagline: 'Power-user specs & bitrate table',
      description: 'High-density aligned ledger displaying container, resolution, HDR, video/audio codecs, bitrate, drive, and permanent pin status.',
      highlights: ['Tabular alignment', 'Bitrate & codec columns', 'Maximum density'],
      previewKind: 'ledger-table'
    },
    {
      id: 'spotlight-filmstrip',
      screen: 'downloads',
      name: 'Spotlight Filmstrip',
      tagline: 'Hero specs stage + bottom filmstrip',
      description: 'Top hero stage showcasing the active download backdrop, technical badges, and episodes above a single horizontal filmstrip.',
      highlights: ['Cinema hero stage', 'Bottom filmstrip', 'Zero visual clutter'],
      previewKind: 'spotlight-strip'
    },
    {
      id: 'grid-slide-inspector',
      screen: 'downloads',
      name: 'Grid + Slide Inspector',
      tagline: 'Poster grid with side technical drawer',
      description: 'Multi-column poster grid paired with a collapsible side inspector panel revealing full ffprobe telemetry and episode list.',
      highlights: ['Poster wall + side drawer', 'Deep tech telemetry', 'Clean focus return'],
      previewKind: 'grid-side-drawer'
    }
  ],
  navShellLayout: [
    {
      id: 'classic-topbar',
      screen: 'navShell',
      name: 'Classic Topbar',
      tagline: 'Standard top navigation bar',
      description: 'MediaHub classic top horizontal bar with brand mark on the left, clean tab pills, and profile chip on the right.',
      highlights: ['Familiar top bar', 'Full-width content', 'Minimal vertical overhead'],
      previewKind: 'nav-topbar'
    },
    {
      id: 'centered-pill-dock',
      screen: 'navShell',
      name: 'Centered Pill Dock',
      tagline: 'Floating centered glass pill bar',
      description: 'Sleek floating pill navigation centered at the top with brand badge left and profile/exit chips right.',
      highlights: ['Centered floating dock', 'Balanced symmetry', 'Airy header spacing'],
      previewKind: 'nav-pill-top'
    },
    {
      id: 'left-sidebar-rail',
      screen: 'navShell',
      name: 'Left Sidebar Rail',
      tagline: 'Collapsible vertical icon & label rail',
      description: 'Vertical left rail (72dp collapsed icons, 220dp expanded on focus) that shifts content cleanly without overlap.',
      highlights: ['Vertical TV rail', 'Expands on focus', 'Unobstructed top edge'],
      previewKind: 'nav-left-rail'
    },
    {
      id: 'stacked-masthead',
      screen: 'navShell',
      name: 'Stacked Masthead',
      tagline: 'Brand header over crisp tab strip',
      description: 'Compact top brand and profile header with an elevated tab pill strip directly underneath.',
      highlights: ['Two-tier masthead', 'Elevated active pill', 'Clear visual hierarchy'],
      previewKind: 'nav-stacked'
    },
    {
      id: 'bottom-cinema-dock',
      screen: 'navShell',
      name: 'Bottom Cinema Dock',
      tagline: 'Edge-to-edge top with bottom nav dock',
      description: 'Keeps the top edge completely clear for artwork while anchoring a floating navigation dock along the bottom edge.',
      highlights: ['Full-bleed top edge', 'Bottom floating dock', 'Cinema-first framing'],
      previewKind: 'nav-bottom-dock'
    }
  ],
  homeLayout: [
    {
      id: 'classic-billboard',
      screen: 'home',
      name: 'Classic Billboard',
      tagline: 'Full hero billboard above shelves',
      description: 'Signature full-bleed hero backdrop with title wordmark, metadata, and horizontal discovery shelves below.',
      highlights: ['Full hero billboard', 'Logo wordmark', 'Horizontal discovery rows'],
      previewKind: 'home-billboard'
    },
    {
      id: 'compact-shelves-first',
      screen: 'home',
      name: 'Compact Shelves-First',
      tagline: 'Slim 210dp banner + 2.5+ visible rows',
      description: 'Tightens the top banner to 210dp so 70%+ of the viewport showcases multiple horizontal shelves simultaneously.',
      highlights: ['2.5+ rows on screen', 'Fast browsing', 'Slim top banner'],
      previewKind: 'home-compact'
    },
    {
      id: 'split-hero-rails',
      screen: 'home',
      name: 'Split Hero + Rails',
      tagline: 'Left dossier + right 16:9 still frame',
      description: 'Top 48% splits cleanly into structured left title dossier and right rounded 16:9 still over horizontal shelves.',
      highlights: ['44/56 split hero', 'Uncluttered artwork', 'Crisp typography'],
      previewKind: 'home-split'
    },
    {
      id: 'magazine-spotlight',
      screen: 'home',
      name: 'Magazine Spotlight',
      tagline: 'Editorial masthead + wide spotlight row',
      description: 'Editorial top masthead strip above a wide landscape spotlight row and standard poster shelves below.',
      highlights: ['Wide spotlight cards', 'Editorial masthead', 'Mixed card rhythms'],
      previewKind: 'home-magazine'
    },
    {
      id: 'poster-grid-home',
      screen: 'home',
      name: 'Category Chips + Poster Grid',
      tagline: 'Shelf chip selector + full poster grid',
      description: 'Horizontal category chip bar across the top driving a direct multi-column poster grid of the selected shelf.',
      highlights: ['Instant grid view', 'Shelf filter chips', 'Zero horizontal row hunting'],
      previewKind: 'home-grid'
    }
  ],
  detailLayout: [
    {
      id: 'classic-cinematic',
      screen: 'detail',
      name: 'Classic Cinematic',
      tagline: 'Full-bleed backdrop & vertical flow',
      description: 'Signature full-bleed backdrop hero with action buttons, overview, episodes, cast, and similar titles.',
      highlights: ['Full-bleed backdrop', 'Classic action row', 'Trailer preview ready'],
      previewKind: 'detail-cinematic'
    },
    {
      id: 'split-dossier',
      screen: 'detail',
      name: 'Split Poster Dossier',
      tagline: '2:3 poster left + complete dossier right',
      description: 'Anchors a crisp 2:3 poster on the left beside full title metadata, ratings, synopsis, and action buttons on the right.',
      highlights: ['Poster-anchored split', 'Structured dossier', 'Shelves underneath'],
      previewKind: 'detail-split'
    },
    {
      id: 'compact-actions-first',
      screen: 'detail',
      name: 'Compact Actions-First',
      tagline: '36% hero placing actions above the fold',
      description: 'Tight upper backdrop banner bringing Play, Sources, Watchlist, and Episodes/Cast immediately above the fold.',
      highlights: ['Actions above fold', 'Immediate episode access', 'Minimal scrolling'],
      previewKind: 'detail-compact'
    },
    {
      id: 'tabbed-deck',
      screen: 'detail',
      name: 'Tabbed Detail Deck',
      tagline: 'Hero banner + Overview/Episodes/Cast tabs',
      description: 'Upper hero banner paired with a clean horizontal tab switcher for Overview, Episodes, Cast & Crew, and More Like This.',
      highlights: ['Zero long scrolling', 'Clean tabbed panels', 'Fast section switching'],
      previewKind: 'detail-tabs'
    },
    {
      id: 'floating-glass-card',
      screen: 'detail',
      name: 'Floating Glass Card',
      tagline: 'Full backdrop + left CinemaPanel dossier',
      description: 'Unobstructed full-bleed backdrop behind a crisp left-anchored translucent panel holding logo, info, and vertical actions.',
      highlights: ['Unobstructed backdrop', 'Left glass dossier', 'Vertical action stack'],
      previewKind: 'detail-glass'
    }
  ],
  browseLayout: CATALOG_LIST_OPTIONS.map((opt) => ({ ...opt, screen: 'browse' })),
  myListLayout: CATALOG_LIST_OPTIONS.map((opt) => ({ ...opt, screen: 'myList' })),
  sourcesLayout: [
    {
      id: 'enhanced-list',
      screen: 'sources',
      name: 'Enhanced Release Cards',
      tagline: 'Upgraded cards with parsed tech badges',
      description: 'Structured release cards with HDR/codec/audio badge strips, seeder health indicators, ON DRIVE highlights, and quick actions.',
      highlights: ['Parsed release badges', 'ON DRIVE highlight', 'Quick Play & Save'],
      previewKind: 'sources-cards'
    },
    {
      id: 'split-inspector',
      screen: 'sources',
      name: 'Split-Pane Release Inspector',
      tagline: 'Left release list + live right breakdown',
      description: 'Compact release list on the left paired with an always-live right technical panel showing raw title, tracker, flags, and actions.',
      highlights: ['Full release breakdown', 'Always-live details', 'Clear Play & Save panel'],
      previewKind: 'split-right-inspector'
    },
    {
      id: 'compact-table',
      screen: 'sources',
      name: 'Compact Power-User Table',
      tagline: 'Aligned multi-column release table',
      description: 'High-density aligned columns for Quality/HDR, Codec/Audio, Size, Seeders, Release Name, and On-Drive status.',
      highlights: ['Maximum rows visible', 'Aligned spec columns', 'Fast torrent comparison'],
      previewKind: 'ledger-table'
    },
    {
      id: 'quality-grouped',
      screen: 'sources',
      name: 'Quality-Tier Grouped',
      tagline: 'Sections: On Drive, 4K UHD, 1080p, 720p',
      description: 'Automatically groups available releases into On Drive (Instant Play), 4K UHD, 1080p Full HD, and 720p & Other tiers.',
      highlights: ['Instant Play section first', 'Quality tier headers', 'Zero tier hunting'],
      previewKind: 'sources-grouped'
    }
  ]
});

const TV_CONTROL_COMMANDS = new Set([
  'restart',
  'refresh',
  'clearImageCache',
  'navigate',
  'switchProfile',
  'toast',
  'setIntro',
  'syncLabels',
  'play',
  'resume',
  'pause',
  'toggle',
  'seek',
  'stop',
  'openDetails',
  'search',
  'subtitleOffset',
  'subtitleTrack',
  'audioTrack',
  'ping',
  'setVolume',
  'mute'
]);

function normalizeDesignConfig(input, fallback = DEFAULT_DESIGN_CONFIG) {
  const base = fallback && typeof fallback === 'object' ? fallback : DEFAULT_DESIGN_CONFIG;
  const src = input && typeof input === 'object' ? input : {};
  const out = {
    version: Number.isFinite(Number(src.version)) && Number(src.version) > 0
      ? Math.trunc(Number(src.version))
      : (Number(base.version) || 1)
  };
  for (const field of Object.keys(ALLOWED_LAYOUTS)) {
    const allowed = ALLOWED_SETS[field];
    const candidate = typeof src[field] === 'string' ? src[field].trim() : '';
    if (allowed.has(candidate)) {
      out[field] = candidate;
    } else if (allowed.has(base[field])) {
      out[field] = base[field];
    } else {
      out[field] = DEFAULT_DESIGN_CONFIG[field];
    }
  }
  return out;
}

function normalizeDesignOverride(input) {
  if (!input || typeof input !== 'object') return null;
  const override = {};
  for (const field of Object.keys(ALLOWED_LAYOUTS)) {
    if (typeof input[field] === 'string' && ALLOWED_SETS[field].has(input[field].trim())) {
      override[field] = input[field].trim();
    }
  }
  return Object.keys(override).length > 0 ? override : null;
}

function mergeEffectiveDesign(globalDesign, deviceOverride) {
  const normGlobal = normalizeDesignConfig(globalDesign, DEFAULT_DESIGN_CONFIG);
  const normOverride = normalizeDesignOverride(deviceOverride);
  if (!normOverride) return normGlobal;
  return normalizeDesignConfig({ ...normGlobal, ...normOverride }, normGlobal);
}

/**
 * Strictly validate LAN ADB target (`RFC1918_IPv4:port`) to prevent command injection
 * and block any non-private or malformed addresses.
 */
function isValidLanAdbTarget(target) {
  if (typeof target !== 'string') return false;
  const trimmed = target.trim();
  const m = trimmed.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3}):(\d{1,5})$/);
  if (!m) return false;
  const o1 = Number(m[1]);
  const o2 = Number(m[2]);
  const o3 = Number(m[3]);
  const o4 = Number(m[4]);
  const port = Number(m[5]);
  if ([o1, o2, o3, o4].some((o) => !Number.isInteger(o) || o < 0 || o > 255)) return false;
  if (!Number.isInteger(port) || port < 1 || port > 65535) return false;
  if (o1 === 10) return true;
  if (o1 === 192 && o2 === 168) return true;
  if (o1 === 172 && o2 >= 16 && o2 <= 31) return true;
  return false;
}

function sanitizeDeviceId(raw) {
  const clean = String(raw || '').trim().replace(/[^a-zA-Z0-9._-]/g, '').slice(0, 64);
  return clean || '';
}

function cleanRequestIp(req) {
  const fwd = req?.headers?.['x-forwarded-for'];
  const raw = (typeof fwd === 'string' && fwd.split(',')[0].trim()) || req?.socket?.remoteAddress || '';
  return String(raw).replace(/^::ffff:/, '').slice(0, 64);
}

function cleanNum(val, fallback = 0) {
  const n = Number(val);
  return Number.isFinite(n) ? n : fallback;
}

function createTvControlPlane(deps = {}) {
  const pool = deps.pool;
  const requireAuth = deps.requireAuth || ((_req, _res, next) => next());
  const requireAdmin = deps.requireAdmin || ((_req, _res, next) => next());
  const tvResolveAuth = deps.tvResolveAuth || (async (req) => req.user || null);
  const isPrivateLanRequest = deps.isPrivateLanRequest || (() => false);
  const logAuditEvent = deps.logAuditEvent || (async () => {});
  const execFileFn = deps.execFileFn || execFileP;
  const adbPackage = deps.adbPackage || DEFAULT_ADB_PACKAGE;
  const publicDir = deps.publicDir || path.join(__dirname, '..', 'public');

  // Active SSE connections
  const deviceStreams = new Map(); // deviceId -> Set<res>
  const webSubscribers = new Set(); // Set<res>
  const lastSeenMem = new Map(); // deviceId -> epochMs
  const lastDisconnectMem = new Map(); // deviceId -> epochMs

  async function ensureSchema(clientOrPool = pool) {
    if (!clientOrPool) return;
    await clientOrPool.query(`
      CREATE TABLE IF NOT EXISTS tv_control_devices (
        device_id TEXT PRIMARY KEY,
        friendly_name TEXT NOT NULL DEFAULT '',
        model_name TEXT NOT NULL DEFAULT '',
        app_version TEXT NOT NULL DEFAULT '',
        build_code INTEGER NOT NULL DEFAULT 0,
        flavour TEXT NOT NULL DEFAULT 'native-tv',
        adb_target TEXT NOT NULL DEFAULT '',
        last_ip TEXT NOT NULL DEFAULT '',
        user_id INTEGER,
        username TEXT NOT NULL DEFAULT '',
        active_profile_id INTEGER NOT NULL DEFAULT 0,
        active_profile_name TEXT NOT NULL DEFAULT '',
        design_override JSONB,
        settings_override JSONB,
        last_state JSONB NOT NULL DEFAULT '{}'::jsonb,
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
        last_seen_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
    `);

    await clientOrPool.query(`
      CREATE TABLE IF NOT EXISTS tv_control_logs (
        id SERIAL PRIMARY KEY,
        device_id TEXT NOT NULL,
        device_name TEXT NOT NULL DEFAULT '',
        command TEXT NOT NULL,
        payload JSONB,
        issued_by TEXT NOT NULL DEFAULT '',
        status TEXT NOT NULL DEFAULT 'sent',
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
    `);

    await clientOrPool.query(
      `INSERT INTO system_settings (key, value)
       VALUES ('tv_control_global_design', $1::jsonb)
       ON CONFLICT (key) DO NOTHING`,
      [JSON.stringify(DEFAULT_DESIGN_CONFIG)]
    );
  }

  async function getGlobalDesignState() {
    if (!pool) return { globalDesign: { ...DEFAULT_DESIGN_CONFIG }, updatedAt: null };
    try {
      const { rows } = await pool.query(
        "SELECT value, updated_at FROM system_settings WHERE key = 'tv_control_global_design' LIMIT 1"
      );
      if (rows.length && rows[0].value) {
        return {
          globalDesign: normalizeDesignConfig(rows[0].value, DEFAULT_DESIGN_CONFIG),
          updatedAt: rows[0].updated_at || null
        };
      }
    } catch (_) {}
    return { globalDesign: { ...DEFAULT_DESIGN_CONFIG }, updatedAt: null };
  }

  async function saveGlobalDesign(designInput, savedBy = 'Admin') {
    const { globalDesign: current } = await getGlobalDesignState();
    const next = normalizeDesignConfig(designInput, current);
    const nowIso = new Date().toISOString();

    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('tv_control_global_design', $1::jsonb, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(next)]
    );

    try {
      const histRes = await pool.query(
        "SELECT value FROM system_settings WHERE key = 'tv_control_design_history' LIMIT 1"
      );
      const prevHist = Array.isArray(histRes.rows[0]?.value) ? histRes.rows[0].value : [];
      const nextHist = [
        { savedAt: nowIso, savedBy: String(savedBy || 'Admin'), design: next },
        ...prevHist
      ].slice(0, MAX_HISTORY_ENTRIES);
      await pool.query(
        `INSERT INTO system_settings (key, value, updated_at)
         VALUES ('tv_control_design_history', $1::jsonb, CURRENT_TIMESTAMP)
         ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
        [JSON.stringify(nextHist)]
      );
    } catch (_) {}

    return { globalDesign: next, updatedAt: nowIso };
  }

  function isDeviceOnline(row) {
    const id = row.device_id;
    const streams = deviceStreams.get(id);
    if (streams && streams.size > 0) return true;
    const dbSeen = row.last_seen_at ? new Date(row.last_seen_at).getTime() : 0;
    const memSeen = lastSeenMem.get(id) || 0;
    const lastSeen = Math.max(dbSeen, memSeen);
    if (!lastSeen) return false;
    const lastDisc = lastDisconnectMem.get(id) || 0;
    if (lastDisc > lastSeen) return false;
    return (Date.now() - lastSeen) <= ONLINE_TIMEOUT_MS;
  }

  function formatDeviceRow(row, globalDesign) {
    const override = normalizeDesignOverride(row.design_override);
    return {
      deviceId: row.device_id,
      friendlyName: row.friendly_name || row.model_name || row.device_id,
      modelName: row.model_name || '',
      appVersion: row.app_version || '',
      buildCode: Number(row.build_code) || 0,
      flavour: row.flavour || 'native-tv',
      adbTarget: row.adb_target || '',
      lastIp: row.last_ip || '',
      userId: row.user_id || null,
      username: row.username || '',
      activeProfileId: Number(row.active_profile_id) || 0,
      activeProfileName: row.active_profile_name || '',
      designOverride: override,
      hasOverride: Boolean(override),
      effectiveDesign: mergeEffectiveDesign(globalDesign, override),
      settingsOverride: row.settings_override || null,
      lastState: row.last_state && typeof row.last_state === 'object' ? row.last_state : {},
      online: isDeviceOnline(row),
      createdAt: row.created_at || null,
      lastSeenAt: row.last_seen_at || null
    };
  }

  async function listControlState() {
    const [{ globalDesign, updatedAt }, devRes, logRes, profRes] = await Promise.all([
      getGlobalDesignState(),
      pool.query('SELECT * FROM tv_control_devices ORDER BY last_seen_at DESC, device_id ASC'),
      pool.query('SELECT * FROM tv_control_logs ORDER BY created_at DESC, id DESC LIMIT 50').catch(() => ({ rows: [] })),
      pool.query(
        `SELECT p.id, p.user_id, p.name, p.avatar_color, p.is_default, u.username
           FROM user_profiles p
           JOIN users u ON u.id = p.user_id
          ORDER BY u.id ASC, p.is_default DESC, p.id ASC`
      ).catch(() => ({ rows: [] }))
    ]);
    const devices = (devRes.rows || []).map((r) => formatDeviceRow(r, globalDesign));
    return {
      globalDesign,
      updatedAt,
      devices,
      recentLogs: logRes.rows || [],
      profiles: profRes.rows || []
    };
  }

  function broadcastWeb(payload) {
    if (webSubscribers.size === 0) return;
    const frame = `data: ${JSON.stringify(payload)}\n\n`;
    for (const client of webSubscribers) {
      try {
        client.write(frame);
      } catch (_) {
        webSubscribers.delete(client);
      }
    }
  }

  async function broadcastDevicesUpdate() {
    if (webSubscribers.size === 0) return;
    try {
      const state = await listControlState();
      broadcastWeb({
        type: 'devices-update',
        globalDesign: state.globalDesign,
        devices: state.devices,
        recentLogs: state.recentLogs,
        serverTime: Date.now()
      });
    } catch (_) {}
  }

  function sendToDevice(deviceId, payload) {
    const streams = deviceStreams.get(deviceId);
    if (!streams || streams.size === 0) return 0;
    const frame = `data: ${JSON.stringify(payload)}\n\n`;
    let delivered = 0;
    for (const res of streams) {
      try {
        res.write(frame);
        delivered++;
      } catch (_) {
        streams.delete(res);
      }
    }
    if (streams.size === 0) deviceStreams.delete(deviceId);
    return delivered;
  }

  async function pushConfigToAllOnlineDevices(globalDesign) {
    if (deviceStreams.size === 0) return 0;
    const { rows } = await pool.query(
      'SELECT device_id, friendly_name, design_override, settings_override FROM tv_control_devices'
    ).catch(() => ({ rows: [] }));
    const rowById = new Map(rows.map((r) => [r.device_id, r]));

    let totalDelivered = 0;
    for (const deviceId of [...deviceStreams.keys()]) {
      const row = rowById.get(deviceId) || { device_id: deviceId };
      const override = normalizeDesignOverride(row.design_override);
      const effectiveDesign = mergeEffectiveDesign(globalDesign, override);
      totalDelivered += sendToDevice(deviceId, {
        type: 'config-update',
        deviceId,
        friendlyName: row.friendly_name || deviceId,
        effectiveDesign,
        globalDesign,
        hasOverride: Boolean(override),
        settingsOverride: row.settings_override || null,
        serverTime: Date.now()
      });
    }
    return totalDelivered;
  }

  async function pushConfigToDevice(deviceId, globalDesign, row) {
    const override = normalizeDesignOverride(row?.design_override);
    const effectiveDesign = mergeEffectiveDesign(globalDesign, override);
    return sendToDevice(deviceId, {
      type: 'config-update',
      deviceId,
      friendlyName: row?.friendly_name || row?.model_name || deviceId,
      effectiveDesign,
      globalDesign,
      hasOverride: Boolean(override),
      settingsOverride: row?.settings_override || null,
      serverTime: Date.now()
    });
  }

  async function runAdbRestart(target) {
    if (!isValidLanAdbTarget(target)) {
      throw new Error('Invalid LAN ADB target (expected RFC1918 IPv4:port)');
    }
    await execFileFn('adb', ['-s', target, 'shell', 'am', 'force-stop', adbPackage], { timeout: 8000 });
    await execFileFn('adb', ['-s', target, 'shell', 'am', 'start', '-n', `${adbPackage}/.MainActivity`], { timeout: 8000 });
  }

  async function requireTvOrWebAuth(req, res, next) {
    try {
      const user = await tvResolveAuth(req);
      if (!user) return res.status(401).json({ error: 'Authentication required' });
      req.user = user;
      next();
    } catch (_) {
      res.status(500).json({ error: 'Internal authentication error' });
    }
  }

  function sanitizeCommandPayload(command, body = {}) {
    const payload = { command };
    if (body.requestId) payload.requestId = String(body.requestId).slice(0, 64);

    switch (command) {
      case 'restart':
        payload.mode = body.mode === 'adb' ? 'adb' : 'in-app';
        if (body.adbFallback !== undefined) payload.adbFallback = Boolean(body.adbFallback);
        break;
      case 'navigate':
        if (body.tab) payload.tab = String(body.tab).slice(0, 32);
        if (body.screen) payload.screen = String(body.screen).slice(0, 32);
        break;
      case 'switchProfile':
        payload.profileId = Math.max(0, Math.trunc(cleanNum(body.profileId, 0)));
        break;
      case 'toast':
        payload.message = String(body.message || '').slice(0, 300);
        payload.kind = ['info', 'success', 'error', 'warning'].includes(body.kind) ? body.kind : 'info';
        break;
      case 'setIntro':
        if (body.enabled !== undefined) payload.enabled = Boolean(body.enabled);
        if (body.introId !== undefined) payload.introId = String(body.introId).slice(0, 64);
        if (body.preview !== undefined) payload.preview = Boolean(body.preview);
        break;
      case 'play':
        if (body.tmdbId !== undefined) payload.tmdbId = body.tmdbId;
        if (body.mediaType !== undefined) payload.mediaType = String(body.mediaType).slice(0, 16);
        if (body.title !== undefined) payload.title = String(body.title).slice(0, 300);
        if (body.season !== undefined) payload.season = Math.max(0, Math.trunc(cleanNum(body.season, 0)));
        if (body.episode !== undefined) payload.episode = Math.max(0, Math.trunc(cleanNum(body.episode, 0)));
        if (body.infoHash !== undefined) payload.infoHash = String(body.infoHash || '').slice(0, 64);
        if (body.isLocal !== undefined) payload.isLocal = Boolean(body.isLocal);
        payload.positionSec = Math.max(0, cleanNum(body.positionSec ?? body.startPositionSec, 0));
        break;
      case 'openDetails':
        if (body.tmdbId !== undefined) payload.tmdbId = body.tmdbId;
        if (body.mediaType !== undefined) payload.mediaType = String(body.mediaType).slice(0, 16);
        if (body.title !== undefined) payload.title = String(body.title).slice(0, 300);
        break;
      case 'seek':
        payload.positionSec = Math.max(0, cleanNum(body.positionSec, 0));
        break;
      case 'search':
        payload.query = String(body.query || '').slice(0, 200);
        break;
      case 'subtitleOffset':
        if (body.valueMs !== undefined) {
          payload.valueMs = Math.max(-60000, Math.min(60000, Math.round(cleanNum(body.valueMs, 0))));
        }
        if (body.deltaMs !== undefined) {
          payload.deltaMs = Math.max(-60000, Math.min(60000, Math.round(cleanNum(body.deltaMs, 0))));
        }
        break;
      case 'subtitleTrack':
      case 'audioTrack':
        payload.trackId = body.trackId === undefined ? null : body.trackId;
        break;
      case 'setVolume':
        payload.volume = Math.max(0, Math.min(100, cleanNum(body.volume, 100)));
        break;
      case 'mute':
        if (body.muted !== undefined) payload.muted = Boolean(body.muted);
        break;
      default:
        break;
    }
    return payload;
  }

  function applyCommandToLastState(prevState = {}, command, payload = {}) {
    const next = { ...(prevState && typeof prevState === 'object' ? prevState : {}) };
    if (command === 'play') {
      if (payload.title !== undefined) next.title = payload.title;
      if (payload.tmdbId !== undefined) next.tmdbId = payload.tmdbId;
      if (payload.mediaType !== undefined) next.mediaType = payload.mediaType;
      if (payload.positionSec !== undefined) next.positionSec = payload.positionSec;
      next.isPlaying = true;
      next.playbackState = 'playing';
    } else if (command === 'resume') {
      next.isPlaying = true;
      next.playbackState = 'playing';
    } else if (command === 'pause') {
      next.isPlaying = false;
      next.playbackState = 'paused';
    } else if (command === 'toggle') {
      next.isPlaying = !next.isPlaying;
      next.playbackState = next.isPlaying ? 'playing' : 'paused';
    } else if (command === 'seek') {
      next.positionSec = payload.positionSec;
    } else if (command === 'stop') {
      next.isPlaying = false;
      next.playbackState = 'idle';
      next.positionSec = 0;
    } else if (command === 'navigate') {
      if (payload.tab) next.currentTab = payload.tab;
      if (payload.screen) next.currentScreen = payload.screen;
    } else if (command === 'openDetails') {
      if (payload.title !== undefined) next.title = payload.title;
      if (payload.tmdbId !== undefined) next.tmdbId = payload.tmdbId;
      if (payload.mediaType !== undefined) next.mediaType = payload.mediaType;
      next.currentScreen = 'detail';
    }
    return next;
  }

  const router = express.Router();

  // HTML Control Panel page
  router.get('/tv-control', (_req, res) => {
    res.sendFile(path.join(publicDir, 'tv-control.html'));
  });

  // Design catalog (authenticated web or TV)
  router.get('/api/tv/control/catalog', requireTvOrWebAuth, (_req, res) => {
    res.json({
      catalog: DESIGN_CATALOG,
      defaults: DEFAULT_DESIGN_CONFIG
    });
  });

  // List fleet devices, global design, recent logs, and profiles
  router.get('/api/tv/control/devices', requireAdmin, async (_req, res) => {
    try {
      const state = await listControlState();
      res.json(state);
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Effective config for a TV device (or global if no deviceId)
  router.get('/api/tv/control/config', requireTvOrWebAuth, async (req, res) => {
    try {
      const deviceId = sanitizeDeviceId(req.query.deviceId);
      const { globalDesign, updatedAt } = await getGlobalDesignState();
      let row = null;
      if (deviceId) {
        const devRes = await pool.query(
          'SELECT * FROM tv_control_devices WHERE device_id = $1 LIMIT 1',
          [deviceId]
        );
        row = devRes.rows[0] || null;
      }
      const override = normalizeDesignOverride(row?.design_override);
      res.json({
        deviceId: deviceId || '',
        friendlyName: row?.friendly_name || row?.model_name || deviceId || '',
        effectiveDesign: mergeEffectiveDesign(globalDesign, override),
        globalDesign,
        hasOverride: Boolean(override),
        settingsOverride: row?.settings_override || null,
        updatedAt: row?.last_seen_at || updatedAt || new Date().toISOString()
      });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Update Global Default design and push live to all connected TVs
  router.put('/api/tv/control/global-design', requireAdmin, async (req, res) => {
    try {
      const rawDesign = req.body?.design && typeof req.body.design === 'object' ? req.body.design : req.body;
      const saved = await saveGlobalDesign(rawDesign, req.user?.username);
      const delivered = await pushConfigToAllOnlineDevices(saved.globalDesign);
      await broadcastDevicesUpdate();
      await logAuditEvent(req, 'TV_CONTROL_GLOBAL_DESIGN', 'Updated global TV design layout configuration').catch(() => {});
      res.json({
        ok: true,
        globalDesign: saved.globalDesign,
        updatedAt: saved.updatedAt,
        delivered
      });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Push design to all TVs, optionally clearing per-device overrides
  router.post('/api/tv/control/push-all', requireAdmin, async (req, res) => {
    try {
      const clearOverrides = req.body?.clearOverrides !== false;
      const rawDesign = req.body?.design && typeof req.body.design === 'object'
        ? req.body.design
        : (await getGlobalDesignState()).globalDesign;

      const saved = await saveGlobalDesign(rawDesign, req.user?.username);
      if (clearOverrides) {
        await pool.query('UPDATE tv_control_devices SET design_override = NULL');
      }
      const delivered = await pushConfigToAllOnlineDevices(saved.globalDesign);
      await broadcastDevicesUpdate();
      await logAuditEvent(
        req,
        'TV_CONTROL_PUSH_ALL',
        `Pushed TV design to all devices (clearOverrides=${clearOverrides})`
      ).catch(() => {});

      res.json({
        ok: true,
        globalDesign: saved.globalDesign,
        clearedOverrides: clearOverrides,
        delivered,
        updatedAt: saved.updatedAt
      });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Update per-device properties / overrides
  router.put('/api/tv/control/devices/:deviceId', requireAdmin, async (req, res) => {
    try {
      const deviceId = sanitizeDeviceId(req.params.deviceId);
      if (!deviceId) return res.status(400).json({ error: 'Invalid deviceId' });

      const existingRes = await pool.query(
        'SELECT * FROM tv_control_devices WHERE device_id = $1 LIMIT 1',
        [deviceId]
      );
      if (!existingRes.rows.length) {
        return res.status(404).json({ error: 'Device not found' });
      }
      const current = existingRes.rows[0];
      const b = req.body || {};

      const friendlyName = b.friendlyName !== undefined
        ? String(b.friendlyName || '').trim().slice(0, 80)
        : current.friendly_name;

      let adbTarget = current.adb_target || '';
      if (b.adbTarget !== undefined) {
        const nextAdb = String(b.adbTarget || '').trim();
        if (nextAdb !== '' && !isValidLanAdbTarget(nextAdb)) {
          return res.status(400).json({ error: 'Invalid LAN ADB target (must be RFC1918 IPv4:port, e.g. 192.168.1.50:5555)' });
        }
        adbTarget = nextAdb;
      }

      let designOverride = current.design_override;
      if (b.resetOverride === true || b.designOverride === null) {
        designOverride = null;
      } else if (b.designOverride !== undefined) {
        designOverride = normalizeDesignOverride(b.designOverride);
      }

      let settingsOverride = current.settings_override;
      if (b.settingsOverride === null) {
        settingsOverride = null;
      } else if (b.settingsOverride && typeof b.settingsOverride === 'object') {
        settingsOverride = b.settingsOverride;
      }

      const { rows: updatedRows } = await pool.query(
        `UPDATE tv_control_devices
            SET friendly_name = $2,
                adb_target = $3,
                design_override = $4::jsonb,
                settings_override = $5::jsonb
          WHERE device_id = $1
          RETURNING *`,
        [
          deviceId,
          friendlyName,
          adbTarget,
          designOverride ? JSON.stringify(designOverride) : null,
          settingsOverride ? JSON.stringify(settingsOverride) : null
        ]
      );

      const { globalDesign } = await getGlobalDesignState();
      const updatedRow = updatedRows[0];
      await pushConfigToDevice(deviceId, globalDesign, updatedRow);
      await broadcastDevicesUpdate();
      await logAuditEvent(req, 'TV_CONTROL_DEVICE_UPDATE', `Updated TV device "${friendlyName || deviceId}"`).catch(() => {});

      res.json({
        ok: true,
        device: formatDeviceRow(updatedRow, globalDesign)
      });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Delete stale TV device
  router.delete('/api/tv/control/devices/:deviceId', requireAdmin, async (req, res) => {
    try {
      const deviceId = sanitizeDeviceId(req.params.deviceId);
      if (!deviceId) return res.status(400).json({ error: 'Invalid deviceId' });

      const { rowCount } = await pool.query(
        'DELETE FROM tv_control_devices WHERE device_id = $1',
        [deviceId]
      );
      if (!rowCount) return res.status(404).json({ error: 'Device not found' });

      const streams = deviceStreams.get(deviceId);
      if (streams) {
        for (const s of streams) {
          try { s.end(); } catch (_) {}
        }
        deviceStreams.delete(deviceId);
      }
      lastSeenMem.delete(deviceId);
      lastDisconnectMem.delete(deviceId);

      await broadcastDevicesUpdate();
      await logAuditEvent(req, 'TV_CONTROL_DEVICE_DELETE', `Removed TV device "${deviceId}"`).catch(() => {});
      res.json({ ok: true, deviceId });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Send command to one TV device or 'all'
  router.post('/api/tv/control/devices/:deviceId/command', requireAdmin, async (req, res) => {
    try {
      const rawId = String(req.params.deviceId || '').trim();
      const isAll = rawId.toLowerCase() === 'all';
      const deviceId = isAll ? 'all' : sanitizeDeviceId(rawId);
      if (!deviceId) return res.status(400).json({ error: 'Invalid deviceId' });

      const b = req.body || {};
      const command = String(b.command || '').trim();
      if (!TV_CONTROL_COMMANDS.has(command)) {
        return res.status(400).json({ error: `Unsupported TV control command: ${command || '(empty)'}` });
      }

      const payload = sanitizeCommandPayload(command, b);
      const envelope = { type: 'tv-command', issuedAt: Date.now(), ...payload };

      let delivered = 0;
      let adbFallbackUsed = false;
      let targetDeviceName = isAll ? 'All TVs' : deviceId;
      let nextState = {};

      if (isAll) {
        for (const id of [...deviceStreams.keys()]) {
          delivered += sendToDevice(id, envelope);
        }
        if (command === 'restart' && (b.mode === 'adb' || (b.adbFallback && delivered === 0))) {
          const { rows } = await pool.query(
            "SELECT device_id, adb_target FROM tv_control_devices WHERE adb_target <> ''"
          );
          for (const r of rows) {
            if (isValidLanAdbTarget(r.adb_target)) {
              await runAdbRestart(r.adb_target).catch(() => {});
              adbFallbackUsed = true;
            }
          }
        }
      } else {
        const devRes = await pool.query(
          'SELECT * FROM tv_control_devices WHERE device_id = $1 LIMIT 1',
          [deviceId]
        );
        const deviceRow = devRes.rows[0] || null;
        if (deviceRow) {
          targetDeviceName = deviceRow.friendly_name || deviceRow.model_name || deviceId;
          nextState = applyCommandToLastState(deviceRow.last_state, command, payload);
        } else {
          nextState = applyCommandToLastState({}, command, payload);
        }

        if (!(command === 'restart' && b.mode === 'adb')) {
          delivered = sendToDevice(deviceId, envelope);
        }

        if (command === 'restart' && (b.mode === 'adb' || (b.adbFallback && delivered === 0))) {
          const target = String(deviceRow?.adb_target || '').trim();
          if (!isValidLanAdbTarget(target)) {
            if (b.mode === 'adb') {
              return res.status(400).json({ error: 'No valid LAN ADB target configured for this device.' });
            }
          } else {
            await runAdbRestart(target);
            adbFallbackUsed = true;
          }
        }

        if (deviceRow) {
          await pool.query(
            'UPDATE tv_control_devices SET last_state = $2::jsonb WHERE device_id = $1',
            [deviceId, JSON.stringify(nextState)]
          ).catch(() => {});
        }
      }

      const logStatus = adbFallbackUsed
        ? 'adb-restarted'
        : (delivered > 0 ? 'delivered' : 'queued');

      const logRes = await pool.query(
        `INSERT INTO tv_control_logs (device_id, device_name, command, payload, issued_by, status)
         VALUES ($1, $2, $3, $4::jsonb, $5, $6)
         RETURNING *`,
        [
          deviceId,
          targetDeviceName,
          command,
          JSON.stringify(payload),
          req.user?.username || 'Admin',
          logStatus
        ]
      ).catch(() => ({ rows: [] }));

      const logEntry = logRes.rows[0] || {
        device_id: deviceId,
        device_name: targetDeviceName,
        command,
        payload,
        issued_by: req.user?.username || 'Admin',
        status: logStatus,
        created_at: new Date().toISOString()
      };

      broadcastWeb({ type: 'command-log', log: logEntry, serverTime: Date.now() });
      await broadcastDevicesUpdate();

      if (command !== 'ping') {
        await logAuditEvent(
          req,
          'TV_CONTROL_COMMAND',
          `Sent "${command}" to ${targetDeviceName} (${logStatus})`
        ).catch(() => {});
      }

      res.json({
        ok: true,
        delivered,
        adbFallbackUsed,
        command,
        deviceId,
        state: nextState
      });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Device heartbeat (TV -> server)
  router.post('/api/tv/control/heartbeat', async (req, res) => {
    try {
      const user = await tvResolveAuth(req);
      if (!user && !isPrivateLanRequest(req)) {
        return res.status(401).json({ error: 'Authentication required' });
      }

      const b = req.body || {};
      const deviceId = sanitizeDeviceId(b.deviceId) || 'default-tv';
      const friendlyNameInput = typeof b.friendlyName === 'string' ? b.friendlyName.trim().slice(0, 80) : '';
      const modelName = typeof b.modelName === 'string' ? b.modelName.trim().slice(0, 80) : '';
      const appVersion = typeof b.appVersion === 'string' ? b.appVersion.trim().slice(0, 32) : '';
      const buildCode = Math.max(0, Math.trunc(cleanNum(b.buildCode, 0)));
      const flavour = typeof b.flavour === 'string' && b.flavour.trim()
        ? b.flavour.trim().slice(0, 32)
        : 'native-tv';
      const activeProfileId = Math.max(0, Math.trunc(cleanNum(b.activeProfileId ?? user?.activeProfileId, 0)));
      const activeProfileName = typeof b.activeProfileName === 'string' ? b.activeProfileName.trim().slice(0, 64) : '';
      const lastIp = cleanRequestIp(req);

      const rawState = (b.lastState && typeof b.lastState === 'object')
        ? b.lastState
        : (b.state && typeof b.state === 'object' ? b.state : {});

      const stateFields = {
        ...(rawState.currentTab !== undefined || b.currentTab !== undefined
          ? { currentTab: String(rawState.currentTab ?? b.currentTab ?? '').slice(0, 32) } : {}),
        ...(rawState.currentScreen !== undefined || b.currentScreen !== undefined
          ? { currentScreen: String(rawState.currentScreen ?? b.currentScreen ?? '').slice(0, 64) } : {}),
        ...(rawState.title !== undefined || b.title !== undefined
          ? { title: String(rawState.title ?? b.title ?? '').slice(0, 300) } : {}),
        ...(rawState.tmdbId !== undefined || b.tmdbId !== undefined
          ? { tmdbId: rawState.tmdbId ?? b.tmdbId } : {}),
        ...(rawState.mediaType !== undefined || b.mediaType !== undefined
          ? { mediaType: rawState.mediaType ?? b.mediaType } : {}),
        ...(rawState.season !== undefined || b.season !== undefined
          ? { season: Math.max(0, Math.trunc(cleanNum(rawState.season ?? b.season, 0))) } : {}),
        ...(rawState.episode !== undefined || b.episode !== undefined
          ? { episode: Math.max(0, Math.trunc(cleanNum(rawState.episode ?? b.episode, 0))) } : {}),
        ...(rawState.infoHash !== undefined || b.infoHash !== undefined
          ? { infoHash: String(rawState.infoHash ?? b.infoHash ?? '').slice(0, 64) } : {}),
        ...(rawState.playbackState !== undefined || b.playbackState !== undefined
          ? { playbackState: String(rawState.playbackState ?? b.playbackState ?? 'idle').slice(0, 24) } : {}),
        ...(rawState.isPlaying !== undefined || b.isPlaying !== undefined
          ? { isPlaying: Boolean(rawState.isPlaying ?? b.isPlaying) } : {}),
        ...(rawState.positionSec !== undefined || b.positionSec !== undefined
          ? { positionSec: Math.max(0, cleanNum(rawState.positionSec ?? b.positionSec, 0)) } : {}),
        ...(rawState.durationSec !== undefined || b.durationSec !== undefined
          ? { durationSec: Math.max(0, cleanNum(rawState.durationSec ?? b.durationSec, 0)) } : {}),
        ...(rawState.subtitleOffsetMs !== undefined || b.subtitleOffsetMs !== undefined
          ? { subtitleOffsetMs: Math.round(cleanNum(rawState.subtitleOffsetMs ?? b.subtitleOffsetMs, 0)) } : {})
      };

      const { rows } = await pool.query(
        `INSERT INTO tv_control_devices (
           device_id, friendly_name, model_name, app_version, build_code, flavour,
           last_ip, user_id, username, active_profile_id, active_profile_name, last_state, last_seen_at
         ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12::jsonb, CURRENT_TIMESTAMP)
         ON CONFLICT (device_id) DO UPDATE SET
           friendly_name = CASE WHEN tv_control_devices.friendly_name = '' AND EXCLUDED.friendly_name <> '' THEN EXCLUDED.friendly_name ELSE tv_control_devices.friendly_name END,
           model_name = CASE WHEN EXCLUDED.model_name <> '' THEN EXCLUDED.model_name ELSE tv_control_devices.model_name END,
           app_version = CASE WHEN EXCLUDED.app_version <> '' THEN EXCLUDED.app_version ELSE tv_control_devices.app_version END,
           build_code = CASE WHEN EXCLUDED.build_code > 0 THEN EXCLUDED.build_code ELSE tv_control_devices.build_code END,
           flavour = CASE WHEN EXCLUDED.flavour <> '' THEN EXCLUDED.flavour ELSE tv_control_devices.flavour END,
           last_ip = CASE WHEN EXCLUDED.last_ip <> '' THEN EXCLUDED.last_ip ELSE tv_control_devices.last_ip END,
           user_id = COALESCE(EXCLUDED.user_id, tv_control_devices.user_id),
           username = CASE WHEN EXCLUDED.username <> '' THEN EXCLUDED.username ELSE tv_control_devices.username END,
           active_profile_id = CASE WHEN EXCLUDED.active_profile_id > 0 THEN EXCLUDED.active_profile_id ELSE tv_control_devices.active_profile_id END,
           active_profile_name = CASE WHEN EXCLUDED.active_profile_name <> '' THEN EXCLUDED.active_profile_name ELSE tv_control_devices.active_profile_name END,
           last_state = COALESCE(tv_control_devices.last_state, '{}'::jsonb) || EXCLUDED.last_state,
           last_seen_at = CURRENT_TIMESTAMP
         RETURNING *`,
        [
          deviceId,
          friendlyNameInput || modelName || deviceId,
          modelName,
          appVersion,
          buildCode,
          flavour,
          lastIp,
          user?.id || null,
          user?.username || '',
          activeProfileId,
          activeProfileName,
          JSON.stringify(stateFields)
        ]
      );

      lastSeenMem.set(deviceId, Date.now());
      const { globalDesign } = await getGlobalDesignState();
      const row = rows[0];
      const formatted = formatDeviceRow(row, globalDesign);

      broadcastWeb({
        type: 'device-presence',
        deviceId,
        online: true,
        lastSeenAt: formatted.lastSeenAt,
        device: formatted,
        serverTime: Date.now()
      });
      await broadcastDevicesUpdate();

      res.json({
        ok: true,
        deviceId,
        friendlyName: formatted.friendlyName,
        effectiveDesign: formatted.effectiveDesign,
        serverTime: Date.now()
      });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // SSE stream for both TV devices (role=device) and Web Control Panel (role=web)
  router.get('/api/tv/control/events', async (req, res) => {
    const role = String(req.query.role || 'web').toLowerCase();

    if (role === 'device') {
      const user = await tvResolveAuth(req);
      if (!user && !isPrivateLanRequest(req)) {
        return res.status(401).json({ error: 'Authentication required' });
      }

      const deviceId = sanitizeDeviceId(req.query.deviceId) || 'default-tv';
      const friendlyNameInput = typeof req.query.friendlyName === 'string' ? req.query.friendlyName.trim().slice(0, 80) : '';
      const modelName = typeof req.query.modelName === 'string' ? req.query.modelName.trim().slice(0, 80) : '';
      const appVersion = typeof req.query.appVersion === 'string' ? req.query.appVersion.trim().slice(0, 32) : '';
      const buildCode = Math.max(0, Math.trunc(cleanNum(req.query.buildCode, 0)));
      const flavour = typeof req.query.flavour === 'string' && req.query.flavour.trim()
        ? req.query.flavour.trim().slice(0, 32)
        : 'native-tv';
      const lastIp = cleanRequestIp(req);

      let deviceRow = null;
      try {
        const upsertRes = await pool.query(
          `INSERT INTO tv_control_devices (
             device_id, friendly_name, model_name, app_version, build_code, flavour,
             last_ip, user_id, username, active_profile_id, last_seen_at
           ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, CURRENT_TIMESTAMP)
           ON CONFLICT (device_id) DO UPDATE SET
             friendly_name = CASE WHEN tv_control_devices.friendly_name = '' AND EXCLUDED.friendly_name <> '' THEN EXCLUDED.friendly_name ELSE tv_control_devices.friendly_name END,
             model_name = CASE WHEN EXCLUDED.model_name <> '' THEN EXCLUDED.model_name ELSE tv_control_devices.model_name END,
             app_version = CASE WHEN EXCLUDED.app_version <> '' THEN EXCLUDED.app_version ELSE tv_control_devices.app_version END,
             build_code = CASE WHEN EXCLUDED.build_code > 0 THEN EXCLUDED.build_code ELSE tv_control_devices.build_code END,
             flavour = CASE WHEN EXCLUDED.flavour <> '' THEN EXCLUDED.flavour ELSE tv_control_devices.flavour END,
             last_ip = CASE WHEN EXCLUDED.last_ip <> '' THEN EXCLUDED.last_ip ELSE tv_control_devices.last_ip END,
             user_id = COALESCE(EXCLUDED.user_id, tv_control_devices.user_id),
             username = CASE WHEN EXCLUDED.username <> '' THEN EXCLUDED.username ELSE tv_control_devices.username END,
             last_seen_at = CURRENT_TIMESTAMP
           RETURNING *`,
          [
            deviceId,
            friendlyNameInput || modelName || deviceId,
            modelName,
            appVersion,
            buildCode,
            flavour,
            lastIp,
            user?.id || null,
            user?.username || '',
            user?.activeProfileId || 0
          ]
        );
        deviceRow = upsertRes.rows[0] || null;
      } catch (_) {}

      const { globalDesign } = await getGlobalDesignState();
      const override = normalizeDesignOverride(deviceRow?.design_override);
      const effectiveDesign = mergeEffectiveDesign(globalDesign, override);
      const friendlyName = deviceRow?.friendly_name || friendlyNameInput || modelName || deviceId;

      res.writeHead(200, {
        'Content-Type': 'text/event-stream',
        'Cache-Control': 'no-cache, no-transform',
        'Connection': 'keep-alive',
        'X-Accel-Buffering': 'no'
      });
      res.flushHeaders?.();

      if (!deviceStreams.has(deviceId)) deviceStreams.set(deviceId, new Set());
      deviceStreams.get(deviceId).add(res);
      lastSeenMem.set(deviceId, Date.now());

      res.write(
        `data: ${JSON.stringify({
          type: 'tv-hello',
          deviceId,
          friendlyName,
          effectiveDesign,
          globalDesign,
          hasOverride: Boolean(override),
          settingsOverride: deviceRow?.settings_override || null,
          serverTime: Date.now()
        })}\n\n`
      );

      broadcastWeb({
        type: 'device-presence',
        deviceId,
        online: true,
        lastSeenAt: new Date().toISOString(),
        serverTime: Date.now()
      });
      broadcastDevicesUpdate();

      const keepAlive = setInterval(() => {
        lastSeenMem.set(deviceId, Date.now());
        try {
          res.write(': keep-alive\n\n');
        } catch (_) {}
        pool.query('UPDATE tv_control_devices SET last_seen_at = CURRENT_TIMESTAMP WHERE device_id = $1', [deviceId]).catch(() => {});
      }, KEEP_ALIVE_DEVICE_MS);

      req.on('close', () => {
        clearInterval(keepAlive);
        const set = deviceStreams.get(deviceId);
        if (set) {
          set.delete(res);
          if (set.size === 0) {
            deviceStreams.delete(deviceId);
            lastDisconnectMem.set(deviceId, Date.now());
            broadcastWeb({
              type: 'device-presence',
              deviceId,
              online: false,
              lastSeenAt: new Date(lastSeenMem.get(deviceId) || Date.now()).toISOString(),
              serverTime: Date.now()
            });
            broadcastDevicesUpdate();
          }
        }
      });
      return;
    }

    // Web Control Panel subscriber (admin only)
    const user = await tvResolveAuth(req);
    if (!user) return res.status(401).json({ error: 'Authentication required' });
    if (!user.isAdmin) return res.status(403).json({ error: 'Administrator privileges required' });

    res.writeHead(200, {
      'Content-Type': 'text/event-stream',
      'Cache-Control': 'no-cache, no-transform',
      'Connection': 'keep-alive',
      'X-Accel-Buffering': 'no'
    });
    res.flushHeaders?.();
    webSubscribers.add(res);

    try {
      const snapshot = await listControlState();
      res.write(
        `data: ${JSON.stringify({
          type: 'control-snapshot',
          globalDesign: snapshot.globalDesign,
          devices: snapshot.devices,
          recentLogs: snapshot.recentLogs,
          profiles: snapshot.profiles,
          serverTime: Date.now()
        })}\n\n`
      );
    } catch (_) {
      res.write(
        `data: ${JSON.stringify({
          type: 'control-snapshot',
          globalDesign: DEFAULT_DESIGN_CONFIG,
          devices: [],
          recentLogs: [],
          serverTime: Date.now()
        })}\n\n`
      );
    }

    const keepAlive = setInterval(() => {
      try { res.write(': keep-alive\n\n'); } catch (_) {}
    }, KEEP_ALIVE_WEB_MS);

    req.on('close', () => {
      clearInterval(keepAlive);
      webSubscribers.delete(res);
    });
  });

  return {
    router,
    ensureSchema,
    normalizeDesignConfig,
    normalizeDesignOverride,
    mergeEffectiveDesign,
    isValidLanAdbTarget,
    getGlobalDesignState,
    saveGlobalDesign,
    deviceStreams,
    webSubscribers
  };
}

module.exports = {
  createTvControlPlane,
  DEFAULT_DESIGN_CONFIG,
  ALLOWED_LAYOUTS,
  DESIGN_CATALOG,
  TV_CONTROL_COMMANDS,
  normalizeDesignConfig,
  normalizeDesignOverride,
  mergeEffectiveDesign,
  isValidLanAdbTarget
};
