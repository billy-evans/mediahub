'use strict';

const express = require('express');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { execFile } = require('child_process');
const execFileP = require('util').promisify(execFile);

const ONLINE_TIMEOUT_MS = 45_000;
const KEEP_ALIVE_DEVICE_MS = 20_000;
const KEEP_ALIVE_WEB_MS = 25_000;
const MAX_HISTORY_ENTRIES = 20;
const MAX_SHARED_QUEUE_ITEMS = 50;
const DEFAULT_ADB_PACKAGE = process.env.TV_ADB_PACKAGE || 'local.mediahub.tv';

const DEFAULT_DESIGN_METRICS = Object.freeze({
  buttonScale: 1.0,
  buttonPaddingH: 18,
  buttonPaddingV: 10,
  chipScale: 1.0,
  cardScale: 1.0,
  cardGap: 14,
  cardCornerRadius: 10,
  textScale: 1.0,
  previewPanelRatio: 0.42,
  sectionSpacing: 16,
  screenPaddingH: 40,
  headerHeightScale: 1.0,
  gridColumns: 0
});

const ZERO_ALLOWED_METRICS = new Set([
  'buttonPaddingH',
  'buttonPaddingV',
  'cardGap',
  'cardCornerRadius',
  'sectionSpacing',
  'screenPaddingH',
  'gridColumns'
]);

const DESIGN_METRICS_SCHEMA = Object.freeze([
  {
    key: 'buttonScale',
    label: 'Button Size Scale',
    unit: 'x',
    defaultValue: 1.0,
    description: 'Multiplier for button dimensions and label scaling across screens.',
    step: 0.05
  },
  {
    key: 'buttonPaddingH',
    label: 'Button Horizontal Padding',
    unit: 'dp',
    defaultValue: 18,
    description: 'Horizontal inner padding inside TV action buttons.',
    step: 1
  },
  {
    key: 'buttonPaddingV',
    label: 'Button Vertical Padding',
    unit: 'dp',
    defaultValue: 10,
    description: 'Vertical inner padding inside TV action buttons.',
    step: 1
  },
  {
    key: 'chipScale',
    label: 'Tag / Chip / Pill Scale',
    unit: 'x',
    defaultValue: 1.0,
    description: 'Multiplier for filter chips, badges, and status pills.',
    step: 0.05
  },
  {
    key: 'cardScale',
    label: 'Card Size Scale',
    unit: 'x',
    defaultValue: 1.0,
    description: 'Multiplier for poster, backdrop, and episode card sizes.',
    step: 0.05
  },
  {
    key: 'cardGap',
    label: 'Spacing Between Cards',
    unit: 'dp',
    defaultValue: 14,
    description: 'Gap between adjacent cards in horizontal rails and grids.',
    step: 1
  },
  {
    key: 'cardCornerRadius',
    label: 'Corner Roundness',
    unit: 'dp',
    defaultValue: 10,
    description: 'Corner radius applied to cards, panels, and buttons.',
    step: 1
  },
  {
    key: 'textScale',
    label: 'Typography Scale',
    unit: 'x',
    defaultValue: 1.0,
    description: 'Multiplier for body, title, and metadata typography sizes.',
    step: 0.05
  },
  {
    key: 'previewPanelRatio',
    label: 'Details / Preview Panel Width Ratio',
    unit: 'ratio',
    defaultValue: 0.42,
    description: 'Share of screen width allocated to split details or inspector panels.',
    step: 0.02
  },
  {
    key: 'sectionSpacing',
    label: 'Spacing Between Sections',
    unit: 'dp',
    defaultValue: 16,
    description: 'Vertical spacing between shelves and layout sections.',
    step: 2
  },
  {
    key: 'screenPaddingH',
    label: 'Screen Outer Margin',
    unit: 'dp',
    defaultValue: 40,
    description: 'Horizontal overscan padding along left and right edges.',
    step: 2
  },
  {
    key: 'headerHeightScale',
    label: 'Header / Hero Height Scale',
    unit: 'x',
    defaultValue: 1.0,
    description: 'Multiplier for hero banner and masthead header heights.',
    step: 0.05
  },
  {
    key: 'gridColumns',
    label: 'Grid Columns (0 = Auto)',
    unit: 'cols',
    defaultValue: 0,
    description: 'Fixed column count for card grids; 0 selects columns automatically.',
    step: 1
  }
]);

const DEFAULT_DESIGN_CONFIG = Object.freeze({
  version: 2,
  downloadsLayout: 'accordion-expand',
  navShellLayout: 'classic-topbar',
  homeLayout: 'classic-billboard',
  detailLayout: 'classic-cinematic',
  detailEpisodesLayout: 'episodes-rail',
  detailSuggestedLayout: 'suggested-backdrop-rail',
  detailCastLayout: 'cast-portrait-rail',
  detailInfoLayout: 'info-classic-split',
  searchLayout: 'search-full-dossier',
  browseLayout: 'classic-grid',
  myListLayout: 'classic-grid',
  sourcesLayout: 'enhanced-list',
  seasonEpisodesLayout: 'season-list-classic',
  fullCreditsLayout: 'credits-classic',
  personLayout: 'person-classic',
  studioLayout: 'studio-classic',
  settingsLayout: 'settings-classic',
  partyLayout: 'party-classic',
  profilesLayout: 'profiles-classic',
  playerHudLayout: 'player-classic',
  metrics: Object.freeze({ ...DEFAULT_DESIGN_METRICS }),
  screenMetrics: Object.freeze({})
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
    'poster-grid-home',
    'home-editorial-stack'
  ],
  detailLayout: [
    'classic-cinematic',
    'split-dossier',
    'compact-actions-first',
    'tabbed-deck',
    'floating-glass-card'
  ],
  detailEpisodesLayout: [
    'episodes-rail',
    'episodes-split-list',
    'episodes-wide-grid',
    'episodes-spotlight-strip',
    'episodes-accordion-expand',
    'episodes-poster-deck'
  ],
  detailSuggestedLayout: [
    'suggested-backdrop-rail',
    'suggested-poster-rail',
    'suggested-split-grid',
    'suggested-cinematic-cards',
    'suggested-poster-wall',
    'suggested-spotlight-strip'
  ],
  detailCastLayout: [
    'cast-portrait-rail',
    'cast-split-crew',
    'cast-avatar-spotlight',
    'cast-two-row-grid',
    'cast-directory-list',
    'cast-editorial-cards'
  ],
  detailInfoLayout: [
    'info-classic-split',
    'info-bento-grid',
    'info-editorial-dossier',
    'info-three-col-spec',
    'info-poster-facts'
  ],
  searchLayout: [
    'search-full-dossier',
    'search-cinema-split',
    'search-top-banner',
    'search-sidebar-studio',
    'search-landscape-list',
    'search-spotlight-filmstrip',
    'search-classic'
  ],
  browseLayout: [
    'classic-grid',
    'landscape-grid',
    'split-sidebar-grid',
    'compact-list',
    'editorial-rows',
    'browse-left-filters',
    'browse-top-spotlight'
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
    'quality-grouped',
    'sources-cards-grid'
  ],
  seasonEpisodesLayout: [
    'season-list-classic',
    'season-split-inspector',
    'season-wide-grid',
    'season-spotlight-strip',
    'season-accordion-list'
  ],
  fullCreditsLayout: [
    'credits-classic',
    'credits-portrait-grid',
    'credits-split-spotlight',
    'credits-two-col'
  ],
  personLayout: [
    'person-classic',
    'person-hero-rails',
    'person-split-sidebar',
    'person-tabs-landscape'
  ],
  studioLayout: [
    'studio-classic',
    'studio-banner-preview',
    'studio-rails',
    'studio-landscape-grid'
  ],
  settingsLayout: [
    'settings-classic',
    'settings-sidebar-categories',
    'settings-top-tabs',
    'settings-split-preview'
  ],
  partyLayout: [
    'party-classic',
    'party-centered-card',
    'party-horizontal-dock',
    'party-split-wide'
  ],
  profilesLayout: [
    'profiles-classic',
    'profiles-cinema-row',
    'profiles-split-list',
    'profiles-compact-dock'
  ],
  playerHudLayout: [
    'player-classic',
    'player-minimal-pill',
    'player-split-hud',
    'player-theater-deck'
  ]
});

const DESIGN_SCREEN_GROUPS = Object.freeze({
  core: ['homeLayout', 'searchLayout', 'browseLayout', 'myListLayout', 'downloadsLayout', 'sourcesLayout'],
  title: ['detailLayout', 'detailEpisodesLayout', 'detailSuggestedLayout', 'detailCastLayout', 'detailInfoLayout'],
  secondary: ['seasonEpisodesLayout', 'fullCreditsLayout', 'personLayout', 'studioLayout', 'partyLayout'],
  shell: ['navShellLayout', 'settingsLayout', 'profilesLayout', 'playerHudLayout']
});

const DESIGN_SCREENS_META = Object.freeze({
  homeLayout: {
    key: 'homeLayout',
    label: 'Home',
    group: 'core',
    description: 'Landing billboard, spotlight shelves, and primary discovery layout.',
    navigateAction: { command: 'navigate', tab: 'home' }
  },
  searchLayout: {
    key: 'searchLayout',
    label: 'Search',
    group: 'core',
    description: 'Search input, mode selectors, results grid, and details inspector.',
    navigateAction: { command: 'navigate', tab: 'search' }
  },
  browseLayout: {
    key: 'browseLayout',
    label: 'Browse',
    group: 'core',
    description: 'Full catalog browsing with filter bar, sort controls, and preview pane.',
    navigateAction: { command: 'navigate', tab: 'browse' }
  },
  myListLayout: {
    key: 'myListLayout',
    label: 'My List',
    group: 'core',
    description: 'Saved watchlist presentation across grids, compact rows, or shelves.',
    navigateAction: { command: 'navigate', tab: 'list' }
  },
  downloadsLayout: {
    key: 'downloadsLayout',
    label: 'Downloads',
    group: 'core',
    description: 'Offline library view with ffprobe codec telemetry, drives, and episodes.',
    navigateAction: { command: 'navigate', tab: 'downloads' }
  },
  sourcesLayout: {
    key: 'sourcesLayout',
    label: 'Sources',
    group: 'core',
    description: 'Available stream and torrent releases with quality, HDR, and audio specs.',
    navigateAction: { command: 'navigate', screen: 'sampleSources' }
  },
  detailLayout: {
    key: 'detailLayout',
    label: 'Title Page Shell',
    group: 'title',
    description: 'Overall Title Detail hero presentation, actions placement, and section container.',
    navigateAction: { command: 'navigate', screen: 'sampleDetail' }
  },
  detailEpisodesLayout: {
    key: 'detailEpisodesLayout',
    label: 'Title · Episodes',
    group: 'title',
    description: 'Episodes section layout inside the Title Detail screen.',
    navigateAction: { command: 'navigate', screen: 'sampleDetail', detailTab: 'episodes' }
  },
  detailSuggestedLayout: {
    key: 'detailSuggestedLayout',
    label: 'Title · Suggested',
    group: 'title',
    description: 'More Like This / Suggested titles section inside Title Detail.',
    navigateAction: { command: 'navigate', screen: 'sampleDetail', detailTab: 'suggested' }
  },
  detailCastLayout: {
    key: 'detailCastLayout',
    label: 'Title · Cast & Crew',
    group: 'title',
    description: 'Cast portraits and key crew credits section inside Title Detail.',
    navigateAction: { command: 'navigate', screen: 'sampleDetail', detailTab: 'cast' }
  },
  detailInfoLayout: {
    key: 'detailInfoLayout',
    label: 'Title · Details',
    group: 'title',
    description: 'Ratings, synopsis, production facts, and studios section inside Title Detail.',
    navigateAction: { command: 'navigate', screen: 'sampleDetail', detailTab: 'details' }
  },
  seasonEpisodesLayout: {
    key: 'seasonEpisodesLayout',
    label: 'Season Episodes',
    group: 'secondary',
    description: 'Dedicated full-screen Season Episodes browser.',
    navigateAction: { command: 'navigate', screen: 'sampleSeasonEpisodes' }
  },
  fullCreditsLayout: {
    key: 'fullCreditsLayout',
    label: 'Full Credits',
    group: 'secondary',
    description: 'Complete department-grouped cast and crew directory.',
    navigateAction: { command: 'navigate', screen: 'sampleFullCredits' }
  },
  personLayout: {
    key: 'personLayout',
    label: 'Person Filmography',
    group: 'secondary',
    description: 'Actor/creator biography, portraits, and department filmography.',
    navigateAction: { command: 'navigate', screen: 'samplePerson' }
  },
  studioLayout: {
    key: 'studioLayout',
    label: 'Studio / Network',
    group: 'secondary',
    description: 'Studio or network showcase with catalog filters and shelves.',
    navigateAction: { command: 'navigate', screen: 'sampleStudio' }
  },
  partyLayout: {
    key: 'partyLayout',
    label: 'Watch Party',
    group: 'secondary',
    description: 'Room code entry keypad and synchronized Watch Party lobby.',
    navigateAction: { command: 'navigate', tab: 'party' }
  },
  navShellLayout: {
    key: 'navShellLayout',
    label: 'Navigation Shell',
    group: 'shell',
    description: 'Primary TV navigation chrome placement across top, side, or bottom dock.',
    navigateAction: { command: 'navigate', tab: 'home' }
  },
  settingsLayout: {
    key: 'settingsLayout',
    label: 'Settings',
    group: 'shell',
    description: 'Subtitles live preview, intro tunes, server connection, and app settings.',
    navigateAction: { command: 'navigate', screen: 'settings' }
  },
  profilesLayout: {
    key: 'profilesLayout',
    label: 'Profiles Gate',
    group: 'shell',
    description: 'Profile switcher and welcome gate presentation.',
    navigateAction: { command: 'navigate', screen: 'profiles' }
  },
  playerHudLayout: {
    key: 'playerHudLayout',
    label: 'Player HUD',
    group: 'shell',
    description: 'Video playback overlay controls, scrubber, and track indicators.',
    navigateAction: { command: 'navigate', screen: 'player' }
  }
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
    },
    {
      id: 'home-editorial-stack',
      screen: 'home',
      name: 'Editorial Hero Stack',
      tagline: 'Asymmetric hero card + dual-density shelves',
      description: 'Editorial hero card with prominent wordmark, metadata pills, and side-cropped still above wide landscape and poster shelves.',
      highlights: ['Asymmetric hero card', 'Wide spotlight first row', '40dp edge-aligned rails'],
      previewKind: 'home-editorial'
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
  detailEpisodesLayout: [
    {
      id: 'episodes-rail',
      screen: 'detailEpisodes',
      name: 'Classic Episode Rail',
      tagline: 'Horizontal episode strip + bottom synopsis',
      description: 'Season chip bar above a smooth horizontal episode rail with a focused episode synopsis panel underneath.',
      highlights: ['Horizontal rail', 'Season chips', 'Live episode synopsis'],
      previewKind: 'episodes-rail'
    },
    {
      id: 'episodes-split-list',
      screen: 'detailEpisodes',
      name: 'Split Season + Rich Rows',
      tagline: 'Left season column + right detailed episode rows',
      description: 'Vertical season selector on the left paired with rich horizontal episode rows displaying 16:9 stills, runtime, rating, and overview.',
      highlights: ['Vertical season rail', 'Rich episode rows', 'Progress & rating pills'],
      previewKind: 'episodes-split'
    },
    {
      id: 'episodes-wide-grid',
      screen: 'detailEpisodes',
      name: 'Wide 2-Column Episode Grid',
      tagline: '2-column landscape episode cards',
      description: 'Season chips over a crisp 2-column wide landscape episode grid with inline overview, progress bar, and runtime.',
      highlights: ['2-column wide grid', 'Inline synopsis', 'Strict D-pad grid'],
      previewKind: 'episodes-grid'
    },
    {
      id: 'episodes-spotlight-strip',
      screen: 'detailEpisodes',
      name: 'Spotlight Hero + Filmstrip',
      tagline: 'Large focused episode stage + bottom strip',
      description: 'Expansive 16:9 focused episode spotlight hero at top with full 4-line overview above a compact bottom episode filmstrip.',
      highlights: ['Large episode hero', '4-line full overview', 'Bottom filmstrip'],
      previewKind: 'episodes-spotlight'
    },
    {
      id: 'episodes-accordion-expand',
      screen: 'detailEpisodes',
      name: 'Accordion Expand Rows',
      tagline: 'Compact rows that expand in-place on OK',
      description: 'Scannable compact episode rows that expand smoothly in-place to show large still, full overview, Play, and Mark Watched actions.',
      highlights: ['In-place expand', 'Play & Watched actions', 'Back collapses cleanly'],
      previewKind: 'episodes-accordion'
    },
    {
      id: 'episodes-poster-deck',
      screen: 'detailEpisodes',
      name: 'Tall Editorial Poster Deck',
      tagline: 'Watermark episode cards with progress bars',
      description: 'Tall editorial cards combining top 16:9 still, bold episode number watermark, runtime, rating, and watch-progress bar.',
      highlights: ['Editorial card layout', 'Episode watermark', 'Full progress bar'],
      previewKind: 'episodes-deck'
    }
  ],
  detailSuggestedLayout: [
    {
      id: 'suggested-backdrop-rail',
      screen: 'detailSuggested',
      name: 'Classic Backdrop Rail',
      tagline: '16:9 backdrop cards + bottom synopsis',
      description: 'Horizontal 16:9 backdrop shelf of similar titles with focused metadata and synopsis underneath.',
      highlights: ['16:9 backdrop rail', 'Bottom synopsis bar', 'Fast horizontal scan'],
      previewKind: 'suggested-backdrop'
    },
    {
      id: 'suggested-poster-rail',
      screen: 'detailSuggested',
      name: 'Tall Poster Rail',
      tagline: '2:3 poster cards + metadata strip',
      description: 'Classic 2:3 vertical poster rail showing more recommendations across the row with a clean bottom synopsis strip.',
      highlights: ['2:3 poster framing', 'Higher horizontal count', 'Bottom metadata strip'],
      previewKind: 'suggested-poster'
    },
    {
      id: 'suggested-split-grid',
      screen: 'detailSuggested',
      name: 'Split Grid + Live Preview',
      tagline: 'Left 2-row poster grid + right dossier panel',
      description: 'Compact 2-row poster grid on the left paired with a live right-hand backdrop, ratings, genres, and multi-line overview.',
      highlights: ['Split preview pane', 'Always-live synopsis', '2-row poster grid'],
      previewKind: 'suggested-split'
    },
    {
      id: 'suggested-cinematic-cards',
      screen: 'detailSuggested',
      name: 'Cinematic Synopsis Cards',
      tagline: 'Large 16:9 cards with inline overview',
      description: 'Oversized 16:9 recommendation cards displaying title, year, star rating, genre pill, and 2-line overview right on each card.',
      highlights: ['Inline overview', 'Large 16:9 art', 'Zero extra panel needed'],
      previewKind: 'suggested-cinematic'
    },
    {
      id: 'suggested-poster-wall',
      screen: 'detailSuggested',
      name: 'Dense 2-Row Poster Wall',
      tagline: 'Multi-column 2-row poster wall',
      description: 'Dense 2-row multi-column poster grid revealing twice as many similar titles at a glance with strict D-pad navigation.',
      highlights: ['2x visible titles', 'Clean poster wall', 'Strict D-pad move'],
      previewKind: 'suggested-wall'
    },
    {
      id: 'suggested-spotlight-strip',
      screen: 'detailSuggested',
      name: 'Spotlight Banner + Filmstrip',
      tagline: 'Top spotlight hero + compact bottom rail',
      description: 'Focused recommendation spotlight banner at top showing backdrop, ratings, and full overview over a compact filmstrip rail.',
      highlights: ['Top hero spotlight', 'Full overview', 'Compact bottom rail'],
      previewKind: 'suggested-spotlight'
    }
  ],
  detailCastLayout: [
    {
      id: 'cast-portrait-rail',
      screen: 'detailCast',
      name: 'Classic Portrait Rail',
      tagline: 'Vertical cast & crew portrait shelf',
      description: 'Horizontal rail of 2:3 cast and crew portraits with role labels and quick link to Full Credits.',
      highlights: ['2:3 portrait cards', 'Role subtitle', 'Full credits tile'],
      previewKind: 'cast-rail'
    },
    {
      id: 'cast-split-crew',
      screen: 'detailCast',
      name: 'Cast Rail + Key Crew Dossier',
      tagline: 'Left cast portraits + right key crew panel',
      description: 'Prominent cast portrait rail on the left paired with a structured right Key Crew dossier for Directors, Writers, and Music.',
      highlights: ['Split cast & crew', 'Focusable crew roles', 'Direct person jump'],
      previewKind: 'cast-split'
    },
    {
      id: 'cast-avatar-spotlight',
      screen: 'detailCast',
      name: 'Circular Avatars + Spotlight',
      tagline: 'Circular headshots + live person spotlight',
      description: 'Sleek circular headshot rail above an enlarged live focused-person panel with role, department, and episode count.',
      highlights: ['Circular avatars', 'Live person dossier', 'Episode count badge'],
      previewKind: 'cast-avatar'
    },
    {
      id: 'cast-two-row-grid',
      screen: 'detailCast',
      name: '2-Row Portrait Grid',
      tagline: '10-12 cast & crew visible at once',
      description: 'Dense 2-row portrait grid displaying up to a dozen cast and crew members immediately alongside a See All tile.',
      highlights: ['10-12 cards visible', '2-row grid', 'Instant scanning'],
      previewKind: 'cast-grid'
    },
    {
      id: 'cast-directory-list',
      screen: 'detailCast',
      name: 'Two-Column Role Directory',
      tagline: 'Structured 2-col avatar & role list',
      description: 'Crisp two-column role directory rows with circular avatar, actor name, character or job, and episode count pill.',
      highlights: ['2-column directory', 'High text clarity', 'Episode count pills'],
      previewKind: 'cast-directory'
    },
    {
      id: 'cast-editorial-cards',
      screen: 'detailCast',
      name: 'Editorial Gradient Cards',
      tagline: 'Large portraits with dark bottom scrim',
      description: 'Large vertical portrait cards featuring a bottom dark gradient scrim, bold name, and single-line role pill.',
      highlights: ['Editorial portraits', 'Gradient overlay', 'Single-line role pill'],
      previewKind: 'cast-editorial'
    }
  ],
  detailInfoLayout: [
    {
      id: 'info-classic-split',
      screen: 'detailInfo',
      name: 'Classic Split Facts',
      tagline: 'Synopsis & ratings left + facts right',
      description: 'Balanced two-column details section pairing synopsis and ratings with release, duration, genres, and studio links.',
      highlights: ['Balanced 2-column', 'Clickable studios', 'Clear metadata'],
      previewKind: 'info-classic'
    },
    {
      id: 'info-bento-grid',
      screen: 'detailInfo',
      name: 'Modular Bento Grid',
      tagline: 'Framed cards for ratings, synopsis & facts',
      description: 'Modular Bento grid of CinemaPanel cards separating Ratings Scoreboard, Synopsis & Tagline, Production Facts, and Studios.',
      highlights: ['Bento card grid', 'Ratings scoreboard', 'Studio chip rail'],
      previewKind: 'info-bento'
    },
    {
      id: 'info-editorial-dossier',
      screen: 'detailInfo',
      name: 'Editorial Magazine Dossier',
      tagline: 'Italic pull-quote + stat pills + studio rail',
      description: 'Magazine dossier opening with an italic tagline pull-quote, full synopsis, single-line stat pills, and studio logo cards.',
      highlights: ['Tagline pull-quote', 'Single-line stat strip', 'Prominent studio rail'],
      previewKind: 'info-editorial'
    },
    {
      id: 'info-three-col-spec',
      screen: 'detailInfo',
      name: 'Three-Column Spec Sheet',
      tagline: 'Overview | Release & Ratings | Creators & Studios',
      description: 'Three balanced columns keeping overview, release/runtime/ratings, and creators/awards/studios all readable without truncation.',
      highlights: ['3 balanced columns', 'Zero fact truncation', 'High information scan'],
      previewKind: 'info-threecol'
    },
    {
      id: 'info-poster-facts',
      screen: 'detailInfo',
      name: 'Poster-Anchored Facts',
      tagline: '2:3 poster left + complete facts & studios right',
      description: 'Anchors the title 2:3 poster on the left beside full synopsis, ratings bar, awards banner, facts grid, and studio rail.',
      highlights: ['2:3 poster anchor', 'Awards & ratings bar', 'Complete studio rail'],
      previewKind: 'info-poster'
    }
  ],
  searchLayout: [
    {
      id: 'search-full-dossier',
      screen: 'search',
      name: 'Full-Height Right Dossier',
      tagline: '58% search & grid + 42% full-height details',
      description: 'Expands the Details panel to span the entire height from top to bottom on the right, eliminating dead space and doubling synopsis room.',
      highlights: ['Full-height dossier', '2x taller preview', 'Zero top-right dead space'],
      previewKind: 'search-full-dossier'
    },
    {
      id: 'search-cinema-split',
      screen: 'search',
      name: 'Single-Row Header + Cinema Split',
      tagline: 'Unified top search bar + 55/45 split below',
      description: 'Combines title, search input, and Titles/Cast/Studios chips on one compact top row to open a huge 55/45 results and details split.',
      highlights: ['Single-row header', '+110dp vertical space', '55/45 cinema split'],
      previewKind: 'search-cinema-split'
    },
    {
      id: 'search-top-banner',
      screen: 'search',
      name: 'Top Spotlight Banner + Full Grid',
      tagline: 'Full-width details banner over 6-col grid',
      description: 'Compact search bar above a spacious full-width horizontal Details Spotlight Banner and a wide 6-column results grid underneath.',
      highlights: ['Full-width spotlight', '6-column results grid', 'Wide horizontal reading'],
      previewKind: 'search-top-banner'
    },
    {
      id: 'search-sidebar-studio',
      screen: 'search',
      name: 'Left Sidebar Studio',
      tagline: 'Left controls + middle grid + full-height dossier',
      description: 'Three-pane studio layout with left search input, mode stack, and quick suggestions, middle results grid, and full-height right dossier.',
      highlights: ['3-pane studio layout', 'Left quick suggestions', 'Full-height right dossier'],
      previewKind: 'search-sidebar-studio'
    },
    {
      id: 'search-landscape-list',
      screen: 'search',
      name: 'Full-Width Landscape Dossier List',
      tagline: 'Rich horizontal rows with inline synopsis',
      description: 'Full-width horizontal result rows displaying poster/backdrop art, rating, runtime, genre pills, offline badge, and 3-line synopsis inline.',
      highlights: ['Full-width rows', '3-line inline synopsis', 'Zero side panel needed'],
      previewKind: 'search-landscape-list'
    },
    {
      id: 'search-spotlight-filmstrip',
      screen: 'search',
      name: 'Hero Spotlight + Bottom Filmstrip',
      tagline: 'Focused hero stage + horizontal bottom rail',
      description: 'Compact search bar above a large focused-title Hero Spotlight with a sleek horizontal results filmstrip along the bottom.',
      highlights: ['Hero spotlight stage', 'Bottom filmstrip rail', 'Minimal visual clutter'],
      previewKind: 'search-spotlight-filmstrip'
    },
    {
      id: 'search-classic',
      screen: 'search',
      name: 'Classic Stacked Search',
      tagline: 'Original stacked header with upgraded preview',
      description: 'Familiar stacked search header and mode chips over a results grid and upgraded right-hand preview panel.',
      highlights: ['Classic search layout', 'Upgraded preview ratio', 'Familiar D-pad flow'],
      previewKind: 'search-classic'
    }
  ],
  browseLayout: [
    ...CATALOG_LIST_OPTIONS.map((opt) => ({ ...opt, screen: 'browse' })),
    {
      id: 'browse-left-filters',
      screen: 'browse',
      name: 'Left Filter Sidebar + Full Grid',
      tagline: 'Scrollable left filter rail + full-height grid',
      description: 'Persistent vertical filter and sort sidebar on the left paired with a full-height poster grid and spacious right details panel.',
      highlights: ['Persistent filter sidebar', 'Full-height grid', 'Zero modal hopping'],
      previewKind: 'browse-left-filters'
    },
    {
      id: 'browse-top-spotlight',
      screen: 'browse',
      name: 'Filter Strip + Spotlight Hero + Grid',
      tagline: 'Focused hero banner over wide 6-col grid',
      description: 'Compact single-line filter strip above a full-width focused title spotlight hero and a wide 6-column poster wall underneath.',
      highlights: ['Top spotlight hero', '6-column wide grid', 'Compact filter strip'],
      previewKind: 'browse-top-spotlight'
    }
  ],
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
    },
    {
      id: 'sources-cards-grid',
      screen: 'sources',
      name: '2-Column Release Cards Grid',
      tagline: 'Structured 2-column technical release grid',
      description: '2-column grid of structured release cards displaying single-line quality/HDR/codec/audio/size/seeders pills and Play/Save actions.',
      highlights: ['2-column card grid', 'Single-line tech pills', 'Direct Play & Save'],
      previewKind: 'sources-grid'
    }
  ],
  seasonEpisodesLayout: [
    {
      id: 'season-list-classic',
      screen: 'seasonEpisodes',
      name: 'Classic Episode Cards',
      tagline: 'Full-width vertical episode cards',
      description: 'Classic vertical list of season episodes with still thumbnail, air date, runtime, progress, and overview.',
      highlights: ['Classic vertical list', 'Full episode cards', 'Quick Play & Watched'],
      previewKind: 'season-classic'
    },
    {
      id: 'season-split-inspector',
      screen: 'seasonEpisodes',
      name: 'Split Episode Inspector',
      tagline: 'Left episode list + right 16:9 still & controls',
      description: 'Compact episode list on the left paired with a spacious right 16:9 still, full title, runtime, rating, overview, and Play/Watched buttons.',
      highlights: ['Spacious 16:9 inspector', 'Right-pane actions', 'Fast episode browsing'],
      previewKind: 'season-split'
    },
    {
      id: 'season-wide-grid',
      screen: 'seasonEpisodes',
      name: 'Wide 2-Column Episode Grid',
      tagline: '2-column landscape still & overview grid',
      description: 'Two-column wide landscape episode grid displaying crisp stills, runtime/rating badges, and inline episode overview.',
      highlights: ['2-column wide grid', 'Inline overview', 'Strict D-pad move'],
      previewKind: 'season-grid'
    },
    {
      id: 'season-spotlight-strip',
      screen: 'seasonEpisodes',
      name: 'Spotlight Stage + Filmstrip',
      tagline: 'Focused episode hero + bottom horizontal strip',
      description: 'Large focused episode spotlight hero at the top paired with a horizontal episode filmstrip along the bottom.',
      highlights: ['Top spotlight stage', 'Horizontal filmstrip', 'Cinema focus'],
      previewKind: 'season-spotlight'
    },
    {
      id: 'season-accordion-list',
      screen: 'seasonEpisodes',
      name: 'Accordion Expandable List',
      tagline: 'Compact rows expanding in-place on OK',
      description: 'Clean compact vertical rows; pressing OK expands the episode in-place to show full still, overview, Play, and Mark Watched.',
      highlights: ['In-place expansion', 'Compact scan', 'Back collapses cleanly'],
      previewKind: 'season-accordion'
    }
  ],
  fullCreditsLayout: [
    {
      id: 'credits-classic',
      screen: 'fullCredits',
      name: 'Classic Jump Menu + List',
      tagline: 'Department jump sidebar + vertical list',
      description: 'Left department jump menu paired with the classic full cast and crew credits list.',
      highlights: ['Department jump rail', 'Complete credits', 'Classic list flow'],
      previewKind: 'credits-classic'
    },
    {
      id: 'credits-portrait-grid',
      screen: 'fullCredits',
      name: 'Department Tabs + Portrait Grid',
      tagline: 'Top department tabs + multi-column portrait wall',
      description: 'Horizontal department selector tabs across the top driving a multi-column portrait card grid underneath.',
      highlights: ['Top department tabs', 'Portrait card wall', 'Strict D-pad grid'],
      previewKind: 'credits-grid'
    },
    {
      id: 'credits-split-spotlight',
      screen: 'fullCredits',
      name: 'Split Credits + Person Spotlight',
      tagline: 'Left credits list + right enlarged portrait dossier',
      description: 'Scrollable credits list on the left paired with an enlarged portrait, full name, department, role, and episode count panel on the right.',
      highlights: ['Enlarged portrait pane', 'Live role dossier', 'Episode count badge'],
      previewKind: 'credits-split'
    },
    {
      id: 'credits-two-col',
      screen: 'fullCredits',
      name: 'Dense 2-Column Directory',
      tagline: 'Two-column role directory with headers',
      description: 'High-density two-column role directory with crisp department section headers for rapid scanning.',
      highlights: ['2-column density', 'Department headers', 'Clean typography'],
      previewKind: 'credits-twocol'
    }
  ],
  personLayout: [
    {
      id: 'person-classic',
      screen: 'person',
      name: 'Classic Jump Menu + Grid',
      tagline: 'Left portrait & department rail + poster grid',
      description: 'Classic person screen with left portrait, department jump menu, and filmography poster grid.',
      highlights: ['Left department jump', '2:3 poster grid', 'Familiar navigation'],
      previewKind: 'person-classic'
    },
    {
      id: 'person-hero-rails',
      screen: 'person',
      name: 'Hero Portrait + Department Shelves',
      tagline: 'Top hero banner + horizontal department rails',
      description: 'Top person portrait and stats banner above horizontal filmography shelves grouped by Acting, Directing, and Writing.',
      highlights: ['Top portrait banner', 'Department shelves', '40dp edge-aligned rails'],
      previewKind: 'person-rails'
    },
    {
      id: 'person-split-sidebar',
      screen: 'person',
      name: '3-Pane Sidebar + Live Preview',
      tagline: 'Left portrait rail + grid + right title preview',
      description: 'Sticky left portrait and department jump sidebar, middle filmography poster grid, and live right focused title preview panel.',
      highlights: ['3-pane layout', 'Live title preview', 'Sticky portrait sidebar'],
      previewKind: 'person-split'
    },
    {
      id: 'person-tabs-landscape',
      screen: 'person',
      name: 'Department Tabs + 16:9 Grid',
      tagline: 'Top department tabs + 3-col landscape cards',
      description: 'Horizontal department tabs across the top over a 3-column 16:9 wide landscape filmography card grid.',
      highlights: ['Top department tabs', '3-col 16:9 cards', 'Wide backdrop art'],
      previewKind: 'person-landscape'
    }
  ],
  studioLayout: [
    {
      id: 'studio-classic',
      screen: 'studio',
      name: 'Classic Studio Grid',
      tagline: 'Studio header + 2:3 poster wall',
      description: 'Clean studio header and filter chips above a classic multi-column 2:3 poster grid.',
      highlights: ['Studio header', '2:3 poster wall', 'Quick filter chips'],
      previewKind: 'studio-classic'
    },
    {
      id: 'studio-banner-preview',
      screen: 'studio',
      name: 'Brand Banner + Live Preview',
      tagline: 'Studio banner + poster grid + right preview',
      description: 'Brand header banner paired with a poster grid and spacious right-side Details Preview Panel.',
      highlights: ['Brand banner', 'Live details pane', 'Split grid layout'],
      previewKind: 'studio-split'
    },
    {
      id: 'studio-rails',
      screen: 'studio',
      name: 'Curated Studio Shelves',
      tagline: 'Horizontal rails: Top Rated, Films, Series, Recent',
      description: 'Organizes studio catalog into curated horizontal shelves for Top Rated, Films, TV Series, and Recent Releases.',
      highlights: ['Curated horizontal rails', '40dp edge alignment', 'Instant genre browsing'],
      previewKind: 'studio-rails'
    },
    {
      id: 'studio-landscape-grid',
      screen: 'studio',
      name: 'Landscape 16:9 Showcase Grid',
      tagline: '3-column 16:9 backdrop showcase',
      description: 'Three-column wide 16:9 backdrop showcase grid with crisp rating, year, and media-type pills.',
      highlights: ['3-col 16:9 backdrops', 'Rating & year pills', 'Rich visual grid'],
      previewKind: 'studio-landscape'
    }
  ],
  settingsLayout: [
    {
      id: 'settings-classic',
      screen: 'settings',
      name: 'Classic Vertical + Sticky Preview',
      tagline: 'Vertical settings stack + sticky subtitle box',
      description: 'Classic vertical settings list paired with a sticky live subtitle preview box.',
      highlights: ['Sticky subtitle preview', 'Vertical scroll flow', 'All settings intact'],
      previewKind: 'settings-classic'
    },
    {
      id: 'settings-sidebar-categories',
      screen: 'settings',
      name: 'Left Category Rail',
      tagline: 'Subtitles | Intro & Tunes | Server | About',
      description: 'Left vertical category rail paired with a spacious single-category panel and live subtitle preview with zero long scrolling.',
      highlights: ['Zero long scrolling', 'Category sidebar', 'Dedicated category panel'],
      previewKind: 'settings-sidebar'
    },
    {
      id: 'settings-top-tabs',
      screen: 'settings',
      name: 'Top Category Tabs + 2-Col Controls',
      tagline: 'Horizontal tabs + spacious 2-column grid',
      description: 'Horizontal category tabs across the top driving a balanced two-column control layout underneath.',
      highlights: ['Top category tabs', '2-column controls', 'Balanced viewport'],
      previewKind: 'settings-tabs'
    },
    {
      id: 'settings-split-preview',
      screen: 'settings',
      name: 'Split Settings + Persistent Dock',
      tagline: 'Left compact list + right live preview & telemetry',
      description: 'Compact scrollable settings list on the left paired with a persistent right-hand Live Subtitle Preview and Device Telemetry dock.',
      highlights: ['Persistent preview dock', 'Live telemetry card', 'Fast setting scan'],
      previewKind: 'settings-split'
    }
  ],
  partyLayout: [
    {
      id: 'party-classic',
      screen: 'party',
      name: 'Classic Split Info + Keypad',
      tagline: 'Left instructions + right 3x4 keypad',
      description: 'Classic Watch Party lobby with explanatory info on the left and 6-digit code keypad on the right.',
      highlights: ['Classic split lobby', '3x4 numeric keypad', '6-digit code slots'],
      previewKind: 'party-classic'
    },
    {
      id: 'party-centered-card',
      screen: 'party',
      name: 'Centered Cinema Pass Card',
      tagline: 'Oversized code slots + centered keypad below',
      description: 'Centered Cinema Pass card featuring oversized 6-digit code slots, crisp 3x4 tactile keypad directly below, and compact step strip.',
      highlights: ['Centered Cinema Pass', 'Oversized code slots', 'Compact step strip'],
      previewKind: 'party-centered'
    },
    {
      id: 'party-horizontal-dock',
      screen: 'party',
      name: 'Full-Width Horizontal Key Strip',
      tagline: 'Top 6-slot code + single-row 0-9 key dock',
      description: 'Full-width top 6-slot code display and Join button above a wide horizontal single-row 0-9 + Backspace + Clear key strip.',
      highlights: ['Single-row key strip', 'Left/Right D-pad entry', 'Wide code display'],
      previewKind: 'party-dock'
    },
    {
      id: 'party-split-wide',
      screen: 'party',
      name: 'Wide Split Code + Large Keypad',
      tagline: 'Left oversized code & steps + right large keypad',
      description: 'Oversized code display and live status/steps panel on the left paired with a generously spaced 3x4 keypad on the right.',
      highlights: ['Oversized code display', 'Live status panel', 'Spacious 3x4 keypad'],
      previewKind: 'party-wide'
    }
  ],
  profilesLayout: [
    {
      id: 'profiles-classic',
      screen: 'profiles',
      name: 'Classic Centered Avatar Grid',
      tagline: 'Centered profile cards with quick actions',
      description: 'Classic centered profile avatar grid with Create, Manage, Settings, and Sign Out controls.',
      highlights: ['Centered avatar grid', 'Quick manage hold', 'Clean greeting'],
      previewKind: 'profiles-classic'
    },
    {
      id: 'profiles-cinema-row',
      screen: 'profiles',
      name: 'Large Cinema Profile Row',
      tagline: 'Tall rounded horizontal profile showcase cards',
      description: 'Large tall rounded cinema profile cards arranged horizontally with oversized avatar emblems, names, and active badges.',
      highlights: ['Tall cinema cards', 'Horizontal row focus', 'Active profile badge'],
      previewKind: 'profiles-row'
    },
    {
      id: 'profiles-split-list',
      screen: 'profiles',
      name: 'Split Greeting + Vertical List',
      tagline: 'Left greeting & clock + right Up/Down profile list',
      description: 'Left MediaHub greeting, clock, and status banner paired with a clean vertical profile list for instant D-pad Up/Down selection.',
      highlights: ['Up/Down list selection', 'Clock & status banner', 'Fast switching'],
      previewKind: 'profiles-split'
    },
    {
      id: 'profiles-compact-dock',
      screen: 'profiles',
      name: 'Minimal Header + Bottom Pill Dock',
      tagline: 'Sleek bottom-anchored profile pill dock',
      description: 'Minimal top greeting with a sleek bottom-anchored profile pill dock and quick action buttons.',
      highlights: ['Bottom profile dock', 'Minimalist top canvas', 'Quick action pills'],
      previewKind: 'profiles-dock'
    }
  ],
  playerHudLayout: [
    {
      id: 'player-classic',
      screen: 'playerHud',
      name: 'Classic Cinema HUD',
      tagline: 'Signature full cinema playback bar',
      description: 'Classic full-featured MediaHub cinema playback HUD with top title header and bottom transport controls.',
      highlights: ['Classic transport bar', 'Subtitle & audio pills', 'Full scrub preview'],
      previewKind: 'player-classic'
    },
    {
      id: 'player-minimal-pill',
      screen: 'playerHud',
      name: 'Minimal Floating Pill',
      tagline: 'Ultra-clean pill bar + edge-to-edge scrubber',
      description: 'Translucent floating pill control bar paired with a slim edge-to-edge progress scrubber for minimal clutter over video.',
      highlights: ['Ultra-clean overlay', 'Floating pill controls', 'Edge-to-edge scrubber'],
      previewKind: 'player-pill'
    },
    {
      id: 'player-split-hud',
      screen: 'playerHud',
      name: 'Split Top Header + Bottom Dock',
      tagline: 'Top title & track pills + low-profile bottom dock',
      description: 'Crisp top header bar for title, episode, clock, and track pills paired with a sleek low-profile bottom scrubber and transport dock.',
      highlights: ['Top metadata header', 'Low-profile scrubber', 'Clear video center'],
      previewKind: 'player-split'
    },
    {
      id: 'player-theater-deck',
      screen: 'playerHud',
      name: 'Framed Theater Deck',
      tagline: 'Structured bottom CinemaPanel deck',
      description: 'Structured framed CinemaPanel bottom theater deck with clearly separated transport buttons, timecodes, and active audio/subtitle badges.',
      highlights: ['Framed theater panel', 'Separated transport', 'Active track badges'],
      previewKind: 'player-deck'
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
  'mute',
  'dpad',
  'checkUpdate',
  'installUpdate',
  'togglePerfHud',
  'playNextQueued'
]);

function cloneDefaultDesignConfig() {
  return {
    ...DEFAULT_DESIGN_CONFIG,
    metrics: { ...DEFAULT_DESIGN_METRICS },
    screenMetrics: {}
  };
}

function normalizeMetricValue(key, raw, fallback) {
  if (raw === null || raw === undefined || raw === '' || typeof raw === 'boolean') {
    return fallback;
  }
  const n = Number(raw);
  if (!Number.isFinite(n)) return fallback;
  if (ZERO_ALLOWED_METRICS.has(key)) {
    if (n < 0) return fallback;
    return key === 'gridColumns' ? Math.trunc(n) : n;
  }
  if (n <= 0) return fallback;
  return n;
}

function normalizeMetrics(input, fallback = DEFAULT_DESIGN_METRICS) {
  const base = fallback && typeof fallback === 'object' ? fallback : DEFAULT_DESIGN_METRICS;
  const src = input && typeof input === 'object' && !Array.isArray(input) ? input : {};
  const out = {};
  for (const key of Object.keys(DEFAULT_DESIGN_METRICS)) {
    const baseVal = normalizeMetricValue(key, base[key], DEFAULT_DESIGN_METRICS[key]);
    out[key] = normalizeMetricValue(key, src[key], baseVal);
  }
  return out;
}

function normalizePartialMetrics(input) {
  if (!input || typeof input !== 'object' || Array.isArray(input)) return null;
  const out = {};
  for (const key of Object.keys(DEFAULT_DESIGN_METRICS)) {
    if (!Object.prototype.hasOwnProperty.call(input, key)) continue;
    const val = normalizeMetricValue(key, input[key], undefined);
    if (val !== undefined) out[key] = val;
  }
  return Object.keys(out).length > 0 ? out : null;
}

function normalizeScreenMetricsMap(input) {
  if (!input || typeof input !== 'object' || Array.isArray(input)) return {};
  const out = {};
  for (const [screenKey, rawMetrics] of Object.entries(input)) {
    if (!Object.prototype.hasOwnProperty.call(ALLOWED_LAYOUTS, screenKey)) continue;
    const partial = normalizePartialMetrics(rawMetrics);
    if (partial) out[screenKey] = partial;
  }
  return out;
}

function normalizeDesignConfig(input, fallback = DEFAULT_DESIGN_CONFIG) {
  const base = fallback && typeof fallback === 'object' ? fallback : DEFAULT_DESIGN_CONFIG;
  const src = input && typeof input === 'object' ? input : {};
  const out = {
    version: Number.isFinite(Number(src.version)) && Number(src.version) > 0
      ? Math.trunc(Number(src.version))
      : (Number(base.version) || 2)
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
  const baseMetrics = normalizeMetrics(base.metrics, DEFAULT_DESIGN_METRICS);
  out.metrics = normalizeMetrics(src.metrics, baseMetrics);
  if (Object.prototype.hasOwnProperty.call(src, 'screenMetrics')) {
    out.screenMetrics = normalizeScreenMetricsMap(src.screenMetrics);
  } else {
    out.screenMetrics = normalizeScreenMetricsMap(base.screenMetrics);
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
  const metricsOverride = normalizePartialMetrics(input.metrics);
  if (metricsOverride) override.metrics = metricsOverride;
  const screenMetricsOverride = normalizeScreenMetricsMap(input.screenMetrics);
  if (Object.keys(screenMetricsOverride).length > 0) {
    override.screenMetrics = screenMetricsOverride;
  }
  return Object.keys(override).length > 0 ? override : null;
}

function mergeEffectiveDesign(globalDesign, deviceOverride) {
  const normGlobal = normalizeDesignConfig(globalDesign, DEFAULT_DESIGN_CONFIG);
  const normOverride = normalizeDesignOverride(deviceOverride);

  const mergedLayouts = { version: normGlobal.version };
  for (const field of Object.keys(ALLOWED_LAYOUTS)) {
    mergedLayouts[field] = (normOverride && normOverride[field]) || normGlobal[field];
  }

  const mergedMetrics = normalizeMetrics(
    { ...normGlobal.metrics, ...(normOverride?.metrics || {}) },
    normGlobal.metrics
  );

  const allScreenKeys = new Set([
    ...Object.keys(normGlobal.screenMetrics || {}),
    ...Object.keys(normOverride?.screenMetrics || {})
  ]);
  const mergedScreenMetrics = {};
  for (const screenKey of allScreenKeys) {
    mergedScreenMetrics[screenKey] = normalizeMetrics(
      {
        ...mergedMetrics,
        ...(normGlobal.screenMetrics?.[screenKey] || {}),
        ...(normOverride?.screenMetrics?.[screenKey] || {})
      },
      mergedMetrics
    );
  }

  return {
    ...mergedLayouts,
    metrics: mergedMetrics,
    screenMetrics: mergedScreenMetrics
  };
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

    await clientOrPool.query(
      `INSERT INTO system_settings (key, value)
       VALUES ('tv_control_presets', '[]'::jsonb)
       ON CONFLICT (key) DO NOTHING`
    );

    await clientOrPool.query(
      `INSERT INTO system_settings (key, value)
       VALUES ('tv_control_shared_queue', '[]'::jsonb)
       ON CONFLICT (key) DO NOTHING`
    );
  }

  async function getGlobalDesignState() {
    if (!pool) return { globalDesign: cloneDefaultDesignConfig(), updatedAt: null };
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
    return { globalDesign: cloneDefaultDesignConfig(), updatedAt: null };
  }

  function sanitizePresetId(raw) {
    return String(raw || '')
      .trim()
      .toLowerCase()
      .replace(/[^a-z0-9_-]+/g, '-')
      .replace(/^-+|-+$/g, '')
      .slice(0, 64);
  }

  async function getSavedPresets() {
    if (!pool) return [];
    try {
      const { rows } = await pool.query(
        "SELECT value FROM system_settings WHERE key = 'tv_control_presets' LIMIT 1"
      );
      const raw = rows[0]?.value;
      if (!Array.isArray(raw)) return [];
      return raw
        .filter((item) => item && typeof item === 'object' && item.id && item.name)
        .map((item) => ({
          id: String(item.id).slice(0, 64),
          name: String(item.name).slice(0, 80),
          description: typeof item.description === 'string' ? item.description.slice(0, 240) : '',
          design: normalizeDesignConfig(item.design, DEFAULT_DESIGN_CONFIG),
          createdAt: item.createdAt || null,
          updatedAt: item.updatedAt || null,
          createdBy: typeof item.createdBy === 'string' ? item.createdBy.slice(0, 64) : ''
        }));
    } catch (_) {
      return [];
    }
  }

  async function persistSavedPresets(presets) {
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('tv_control_presets', $1::jsonb, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(presets)]
    );
  }

  function sanitizeQueueItemId(raw) {
    return String(raw || '')
      .trim()
      .toLowerCase()
      .replace(/[^a-z0-9_-]+/g, '-')
      .replace(/^-+|-+$/g, '')
      .slice(0, 64);
  }

  function normalizeQueueItem(raw, fallbackAddedBy = 'Admin') {
    if (!raw || typeof raw !== 'object') return null;
    const title = typeof raw.title === 'string' ? raw.title.trim().slice(0, 200) : '';
    const tmdbNum = Number(raw.tmdbId);
    const tmdbId = Number.isInteger(tmdbNum) && tmdbNum > 0 ? tmdbNum : null;
    if (!title || !tmdbId) return null;
    const mediaType = String(raw.mediaType || '').trim().toLowerCase() === 'tv' ? 'tv' : 'movie';
    const season = mediaType === 'tv' ? Math.max(0, Math.trunc(cleanNum(raw.season, 0))) : 0;
    const episode = mediaType === 'tv' ? Math.max(0, Math.trunc(cleanNum(raw.episode, 0))) : 0;
    const id = sanitizeQueueItemId(raw.id) || `q-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
    return {
      id,
      tmdbId,
      mediaType,
      title,
      ...(season > 0 ? { season } : {}),
      ...(episode > 0 ? { episode } : {}),
      addedBy: typeof raw.addedBy === 'string' && raw.addedBy.trim()
        ? raw.addedBy.trim().slice(0, 64)
        : String(fallbackAddedBy || 'Admin').slice(0, 64),
      addedAt: typeof raw.addedAt === 'string' && raw.addedAt ? raw.addedAt : new Date().toISOString()
    };
  }

  async function getSharedQueue() {
    if (!pool) return [];
    try {
      const { rows } = await pool.query(
        "SELECT value FROM system_settings WHERE key = 'tv_control_shared_queue' LIMIT 1"
      );
      const raw = rows[0]?.value;
      if (!Array.isArray(raw)) return [];
      return raw
        .map((item) => normalizeQueueItem(item, item?.addedBy || 'Admin'))
        .filter(Boolean)
        .slice(0, MAX_SHARED_QUEUE_ITEMS);
    } catch (_) {
      return [];
    }
  }

  async function persistSharedQueue(queue) {
    const clean = (Array.isArray(queue) ? queue : []).slice(0, MAX_SHARED_QUEUE_ITEMS);
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('tv_control_shared_queue', $1::jsonb, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(clean)]
    );
    broadcastWeb({ type: 'queue-update', queue: clean, serverTime: Date.now() });
    return clean;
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
        if (body.tab) payload.tab = String(body.tab).trim().slice(0, 32);
        if (body.screen) payload.screen = String(body.screen).trim().slice(0, 48);
        if (body.detailTab) payload.detailTab = String(body.detailTab).trim().slice(0, 32);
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
      case 'dpad': {
        const k = String(body.key || '').trim().toLowerCase();
        payload.key = ['up', 'down', 'left', 'right', 'center', 'back', 'home', 'menu'].includes(k) ? k : 'center';
        break;
      }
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
      if (payload.detailTab) next.detailTab = payload.detailTab;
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
      defaults: cloneDefaultDesignConfig(),
      metricsDefaults: { ...DEFAULT_DESIGN_METRICS },
      metricsSchema: DESIGN_METRICS_SCHEMA,
      screenGroups: DESIGN_SCREEN_GROUPS,
      screensMeta: DESIGN_SCREENS_META
    });
  });

  // Custom saved design presets (admin only)
  router.get('/api/tv/control/presets', requireAdmin, async (_req, res) => {
    try {
      const presets = await getSavedPresets();
      res.json({ presets });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  router.post('/api/tv/control/presets', requireAdmin, async (req, res) => {
    try {
      const b = req.body || {};
      const name = typeof b.name === 'string' ? b.name.trim().slice(0, 80) : '';
      if (!name) {
        return res.status(400).json({ error: 'Preset name is required' });
      }
      if (!b.design || typeof b.design !== 'object' || Array.isArray(b.design)) {
        return res.status(400).json({ error: 'Preset design object is required' });
      }
      const description = typeof b.description === 'string' ? b.description.trim().slice(0, 240) : '';
      const design = normalizeDesignConfig(b.design, DEFAULT_DESIGN_CONFIG);
      const requestedId = sanitizePresetId(b.id);
      const derivedId = requestedId || sanitizePresetId(name) || `preset-${Date.now()}`;
      const nowIso = new Date().toISOString();

      const existing = await getSavedPresets();
      const idx = existing.findIndex((p) =>
        (requestedId && p.id === requestedId) ||
        p.id === derivedId ||
        p.name.toLowerCase() === name.toLowerCase()
      );

      let savedPreset;
      let nextPresets;
      if (idx >= 0) {
        const prev = existing[idx];
        savedPreset = {
          id: prev.id,
          name,
          description,
          design,
          createdAt: prev.createdAt || nowIso,
          updatedAt: nowIso,
          createdBy: prev.createdBy || req.user?.username || 'Admin'
        };
        nextPresets = [...existing];
        nextPresets[idx] = savedPreset;
      } else {
        savedPreset = {
          id: derivedId,
          name,
          description,
          design,
          createdAt: nowIso,
          updatedAt: nowIso,
          createdBy: req.user?.username || 'Admin'
        };
        nextPresets = [savedPreset, ...existing];
      }

      await persistSavedPresets(nextPresets);
      await logAuditEvent(req, 'TV_CONTROL_PRESET_SAVE', `Saved TV design preset "${name}"`).catch(() => {});
      res.json({ ok: true, preset: savedPreset, presets: nextPresets });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  router.delete('/api/tv/control/presets/:id', requireAdmin, async (req, res) => {
    try {
      const targetId = sanitizePresetId(req.params.id) || String(req.params.id || '').trim();
      if (!targetId) {
        return res.status(400).json({ error: 'Invalid preset id' });
      }
      const existing = await getSavedPresets();
      const nextPresets = existing.filter((p) => p.id !== targetId);
      if (nextPresets.length === existing.length) {
        return res.status(404).json({ error: 'Preset not found' });
      }
      await persistSavedPresets(nextPresets);
      await logAuditEvent(req, 'TV_CONTROL_PRESET_DELETE', `Deleted TV design preset "${targetId}"`).catch(() => {});
      res.json({ ok: true, presets: nextPresets });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Multi-TV Shared Up-Next Queue (persisted in system_settings)
  router.get('/api/tv/control/queue', requireTvOrWebAuth, async (_req, res) => {
    try {
      const queue = await getSharedQueue();
      res.setHeader('Cache-Control', 'no-store');
      res.json({ queue });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  router.post('/api/tv/control/queue', requireAdmin, async (req, res) => {
    try {
      const b = req.body || {};
      const existing = await getSharedQueue();

      // Reorder existing queue items by id list
      if (Array.isArray(b.order)) {
        const byId = new Map(existing.map((item) => [item.id, item]));
        const reordered = [];
        const seen = new Set();
        for (const rawId of b.order) {
          const id = sanitizeQueueItemId(rawId);
          if (id && byId.has(id) && !seen.has(id)) {
            reordered.push(byId.get(id));
            seen.add(id);
          }
        }
        for (const item of existing) {
          if (!seen.has(item.id)) reordered.push(item);
        }
        const saved = await persistSharedQueue(reordered);
        await logAuditEvent(req, 'TV_CONTROL_QUEUE_REORDER', `Reordered Multi-TV Shared Queue (${saved.length} items)`).catch(() => {});
        return res.json({ ok: true, queue: saved });
      }

      const item = normalizeQueueItem(
        {
          id: b.id,
          tmdbId: b.tmdbId,
          mediaType: b.mediaType,
          title: b.title,
          season: b.season,
          episode: b.episode,
          addedBy: req.user?.username || 'Admin',
          addedAt: new Date().toISOString()
        },
        req.user?.username || 'Admin'
      );
      if (!item) {
        return res.status(400).json({ error: 'Valid positive integer tmdbId and non-empty title are required' });
      }

      const nextQueue = b.prepend ? [item, ...existing] : [...existing, item];
      const saved = await persistSharedQueue(nextQueue);
      await logAuditEvent(req, 'TV_CONTROL_QUEUE_ADD', `Queued "${item.title}" (${item.mediaType} #${item.tmdbId})`).catch(() => {});
      res.json({ ok: true, item, queue: saved });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  router.delete('/api/tv/control/queue', requireAdmin, async (req, res) => {
    try {
      const targetId = sanitizeQueueItemId(req.query.id);
      if (targetId) {
        const existing = await getSharedQueue();
        const nextQueue = existing.filter((item) => item.id !== targetId);
        if (nextQueue.length === existing.length) {
          return res.status(404).json({ error: 'Queue item not found' });
        }
        const saved = await persistSharedQueue(nextQueue);
        await logAuditEvent(req, 'TV_CONTROL_QUEUE_REMOVE', `Removed item "${targetId}" from Multi-TV Shared Queue`).catch(() => {});
        return res.json({ ok: true, removedId: targetId, queue: saved });
      }

      const saved = await persistSharedQueue([]);
      await logAuditEvent(req, 'TV_CONTROL_QUEUE_CLEAR', 'Cleared Multi-TV Shared Queue').catch(() => {});
      res.json({ ok: true, queue: saved });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  router.delete('/api/tv/control/queue/:id', requireAdmin, async (req, res) => {
    try {
      const targetId = sanitizeQueueItemId(req.params.id);
      if (!targetId) {
        return res.status(400).json({ error: 'Invalid queue item id' });
      }
      const existing = await getSharedQueue();
      const nextQueue = existing.filter((item) => item.id !== targetId);
      if (nextQueue.length === existing.length) {
        return res.status(404).json({ error: 'Queue item not found' });
      }
      const saved = await persistSharedQueue(nextQueue);
      await logAuditEvent(req, 'TV_CONTROL_QUEUE_REMOVE', `Removed item "${targetId}" from Multi-TV Shared Queue`).catch(() => {});
      res.json({ ok: true, removedId: targetId, queue: saved });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Idempotent consume of top queued item (TV-callable so non-admin TVs can auto-advance without double-pop)
  router.post('/api/tv/control/queue/consume', requireTvOrWebAuth, async (req, res) => {
    try {
      const targetId = sanitizeQueueItemId(req.body?.id);
      if (!targetId) {
        return res.status(400).json({ error: 'Valid queue item id is required' });
      }
      const existing = await getSharedQueue();
      if (existing.length > 0 && existing[0].id === targetId) {
        const consumedItem = existing[0];
        const saved = await persistSharedQueue(existing.slice(1));
        await logAuditEvent(
          req,
          'TV_CONTROL_QUEUE_CONSUME',
          `Consumed top queued item "${consumedItem.title}" (${consumedItem.mediaType} #${consumedItem.tmdbId})`
        ).catch(() => {});
        return res.json({ ok: true, consumed: true, item: consumedItem, queue: saved });
      }
      return res.json({ ok: true, consumed: false, queue: existing });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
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

  // History & instant rollback (last 20 global design saves)
  router.get('/api/tv/control/history', requireAdmin, async (_req, res) => {
    try {
      const [{ globalDesign }, histRes] = await Promise.all([
        getGlobalDesignState(),
        pool.query("SELECT value FROM system_settings WHERE key = 'tv_control_design_history' LIMIT 1").catch(() => ({ rows: [] }))
      ]);
      const raw = Array.isArray(histRes.rows[0]?.value) ? histRes.rows[0].value : [];
      const history = raw.map((entry, index) => {
        const snap = normalizeDesignConfig(entry?.design || DEFAULT_DESIGN_CONFIG);
        const changedFields = Object.keys(ALLOWED_LAYOUTS).filter((k) => snap[k] !== globalDesign[k]);
        if (JSON.stringify(snap.metrics) !== JSON.stringify(globalDesign.metrics)) changedFields.push('metrics');
        if (JSON.stringify(snap.screenMetrics) !== JSON.stringify(globalDesign.screenMetrics)) changedFields.push('screenMetrics');
        return {
          index,
          savedAt: entry?.savedAt || null,
          by: entry?.by || 'admin',
          design: snap,
          changedFields
        };
      });
      res.setHeader('Cache-Control', 'no-store');
      res.json({ history, current: globalDesign });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  router.post('/api/tv/control/history/:index/restore', requireAdmin, async (req, res) => {
    try {
      const idx = parseInt(req.params.index, 10);
      const histRes = await pool.query(
        "SELECT value FROM system_settings WHERE key = 'tv_control_design_history' LIMIT 1"
      ).catch(() => ({ rows: [] }));
      const raw = Array.isArray(histRes.rows[0]?.value) ? histRes.rows[0].value : [];
      if (!Number.isInteger(idx) || idx < 0 || idx >= raw.length) {
        return res.status(404).json({ error: 'History snapshot not found' });
      }
      const targetDesign = raw[idx]?.design;
      if (!targetDesign || typeof targetDesign !== 'object') {
        return res.status(400).json({ error: 'Invalid history snapshot' });
      }
      const saved = await saveGlobalDesign(targetDesign, req.user?.username);
      const delivered = await pushConfigToAllOnlineDevices(saved.globalDesign);
      await broadcastDevicesUpdate();
      await logAuditEvent(req, 'TV_CONTROL_HISTORY_RESTORE', `Restored global TV design from history snapshot #${idx}`).catch(() => {});
      res.json({ ok: true, globalDesign: saved.globalDesign, updatedAt: saved.updatedAt, delivered });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Portable JSON Export / Import (Global Design + Presets + Device Overrides)
  router.get('/api/tv/control/export', requireAdmin, async (_req, res) => {
    try {
      const [{ globalDesign }, presets, devRes] = await Promise.all([
        getGlobalDesignState(),
        getSavedPresets(),
        pool.query('SELECT device_id, friendly_name, design_override, settings_override FROM tv_control_devices ORDER BY created_at ASC').catch(() => ({ rows: [] }))
      ]);
      res.setHeader('Cache-Control', 'no-store');
      res.json({
        exportedAt: new Date().toISOString(),
        version: 2,
        globalDesign,
        presets,
        devices: (devRes.rows || []).map((r) => ({
          deviceId: r.device_id,
          friendlyName: r.friendly_name || '',
          designOverride: r.design_override || null,
          settingsOverride: r.settings_override || null
        }))
      });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  router.post('/api/tv/control/import', requireAdmin, async (req, res) => {
    try {
      const b = req.body || {};
      let globalDesign = null;
      let delivered = 0;
      if (b.globalDesign && typeof b.globalDesign === 'object') {
        const saved = await saveGlobalDesign(b.globalDesign, req.user?.username);
        globalDesign = saved.globalDesign;
        delivered = await pushConfigToAllOnlineDevices(globalDesign);
      } else {
        globalDesign = (await getGlobalDesignState()).globalDesign;
      }

      let importedPresets = 0;
      if (Array.isArray(b.presets)) {
        const existing = await getSavedPresets();
        const byId = new Map(existing.map((p) => [p.id, p]));
        for (const item of b.presets.slice(0, 50)) {
          if (!item || typeof item !== 'object' || !String(item.name || '').trim()) continue;
          const id = String(item.id || `preset-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`).slice(0, 64);
          byId.set(id, {
            id,
            name: String(item.name).trim().slice(0, 64),
            description: String(item.description || '').trim().slice(0, 200),
            design: normalizeDesignConfig(item.design || DEFAULT_DESIGN_CONFIG),
            updatedAt: new Date().toISOString(),
            by: req.user?.username || 'admin'
          });
          importedPresets++;
        }
        await persistSavedPresets([...byId.values()]);
      }

      await broadcastDevicesUpdate();
      await logAuditEvent(req, 'TV_CONTROL_IMPORT', `Imported TV control configuration (${importedPresets} preset(s))`).catch(() => {});
      res.json({ ok: true, globalDesign, importedPresets, delivered });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Live Server Health & Backup Telemetry HUD
  router.get('/api/tv/control/server-health', requireAdmin, async (_req, res) => {
    try {
      const totalMem = os.totalmem();
      const freeMem = os.freemem();
      const usedMem = Math.max(0, totalMem - freeMem);
      const loadAvg = os.loadavg();

      const statDisk = (mountPath) => {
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
      };

      let latestBackup = null;
      try {
        const backupDir = path.join(__dirname, '..', 'backups');
        if (fs.existsSync(backupDir)) {
          const dumps = fs.readdirSync(backupDir)
            .filter((f) => f.endsWith('.dump') || f.endsWith('.sql.gz'))
            .map((name) => {
              const st = fs.statSync(path.join(backupDir, name));
              return { name, sizeBytes: st.size, mtimeMs: st.mtimeMs };
            })
            .sort((a, b) => b.mtimeMs - a.mtimeMs);
          if (dumps.length) {
            const d = dumps[0];
            latestBackup = {
              name: d.name,
              sizeBytes: d.sizeBytes,
              ageHours: Math.round(((Date.now() - d.mtimeMs) / 3600000) * 10) / 10,
              count: dumps.length
            };
          }
        }
      } catch (_) {}

      res.setHeader('Cache-Control', 'no-store');
      res.json({
        ok: true,
        serverTime: Date.now(),
        uptimeSec: Math.round(process.uptime()),
        loadAvg1m: Math.round((loadAvg[0] || 0) * 100) / 100,
        cpus: os.cpus().length,
        memory: {
          totalBytes: totalMem,
          freeBytes: freeMem,
          usedBytes: usedMem,
          usedPercent: totalMem > 0 ? Math.round((usedMem / totalMem) * 100) : 0
        },
        disks: [statDisk('/'), statDisk('/mnt/media-drive')].filter(Boolean),
        sse: {
          onlineDevices: deviceStreams.size,
          webClients: webSubscribers.size
        },
        latestBackup
      });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Live TV Screenshot Capture via validated LAN ADB target (admin only)
  router.get('/api/tv/control/devices/:deviceId/screenshot', requireAdmin, async (req, res) => {
    try {
      const deviceId = String(req.params.deviceId || '').trim();
      const { rows } = await pool.query('SELECT * FROM tv_control_devices WHERE device_id = $1 LIMIT 1', [deviceId]);
      const row = rows[0];
      if (!row) return res.status(404).json({ error: 'TV device not found' });
      const target = String(row.adb_target || '').trim();
      if (!isValidLanAdbTarget(target)) {
        return res.status(400).json({ error: 'No valid LAN ADB target configured for this TV. Set it in Device Settings first.' });
      }
      await execFileFn('adb', ['connect', target], { timeout: 5000 }).catch(() => {});
      const out = await execFileFn('adb', ['-s', target, 'exec-out', 'screencap', '-p'], {
        encoding: 'buffer',
        maxBuffer: 12 * 1024 * 1024,
        timeout: 12000
      });
      const buf = Buffer.isBuffer(out) ? out : (out && Buffer.isBuffer(out.stdout) ? out.stdout : Buffer.from(out?.stdout || ''));
      if (!buf || buf.length < 32) {
        return res.status(502).json({ error: 'TV returned empty screenshot buffer' });
      }
      res.setHeader('Content-Type', 'image/png');
      res.setHeader('Cache-Control', 'no-store');
      res.send(buf);
    } catch (err) {
      res.status(502).json({ error: `Screenshot capture failed: ${err.message}` });
    }
  });

  // Live TV Logcat Viewer via validated LAN ADB target (admin only)
  router.get('/api/tv/control/devices/:deviceId/logcat', requireAdmin, async (req, res) => {
    try {
      const deviceId = String(req.params.deviceId || '').trim();
      const { rows } = await pool.query('SELECT * FROM tv_control_devices WHERE device_id = $1 LIMIT 1', [deviceId]);
      const row = rows[0];
      if (!row) return res.status(404).json({ error: 'TV device not found' });
      const target = String(row.adb_target || '').trim();
      if (!isValidLanAdbTarget(target)) {
        return res.status(400).json({ error: 'No valid LAN ADB target configured for this TV. Set it in Device Settings first.' });
      }
      const tail = Math.min(300, Math.max(20, Number(req.query.lines) || 100));
      await execFileFn('adb', ['connect', target], { timeout: 5000 }).catch(() => {});
      const out = await execFileFn('adb', ['-s', target, 'logcat', '-d', '-t', String(tail), '-v', 'time'], {
        maxBuffer: 2 * 1024 * 1024,
        timeout: 8000
      });
      const text = typeof out === 'string' ? out : String(out?.stdout || '');
      const lines = text.split(/\r?\n/).filter(Boolean);
      res.setHeader('Cache-Control', 'no-store');
      res.json({ ok: true, deviceId, target, count: lines.length, lines });
    } catch (err) {
      res.status(502).json({ error: `Logcat fetch failed: ${err.message}` });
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

      let payload;
      let envelope;
      let playedQueueItem = null;
      let remainingQueue = null;
      let stateCommand = command;

      if (command === 'playNextQueued') {
        const currentQueue = await getSharedQueue();
        if (!currentQueue.length) {
          return res.status(400).json({ error: 'Shared Up-Next Queue is empty' });
        }
        playedQueueItem = currentQueue[0];
        const nextQueue = b.keepInQueue ? currentQueue : currentQueue.slice(1);
        remainingQueue = b.keepInQueue ? currentQueue : await persistSharedQueue(nextQueue);
        const playPayload = sanitizeCommandPayload('play', {
          tmdbId: playedQueueItem.tmdbId,
          mediaType: playedQueueItem.mediaType,
          title: playedQueueItem.title,
          ...(playedQueueItem.season ? { season: playedQueueItem.season } : {}),
          ...(playedQueueItem.episode ? { episode: playedQueueItem.episode } : {}),
          positionSec: 0
        });
        payload = {
          ...playPayload,
          command: 'playNextQueued',
          queueItemId: playedQueueItem.id,
          remainingCount: remainingQueue.length
        };
        envelope = { type: 'tv-command', issuedAt: Date.now(), ...playPayload };
        stateCommand = 'play';
      } else {
        payload = sanitizeCommandPayload(command, b);
        envelope = { type: 'tv-command', issuedAt: Date.now(), ...payload };
      }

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
          nextState = applyCommandToLastState(deviceRow.last_state, stateCommand, payload);
        } else {
          nextState = applyCommandToLastState({}, stateCommand, payload);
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
        ...(playedQueueItem ? { played: playedQueueItem, queue: remainingQueue } : {}),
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
          ? { subtitleOffsetMs: Math.round(cleanNum(rawState.subtitleOffsetMs ?? b.subtitleOffsetMs, 0)) } : {}),
        ...(rawState.heapUsedMb !== undefined || b.heapUsedMb !== undefined
          ? { heapUsedMb: Math.max(0, Math.round(cleanNum(rawState.heapUsedMb ?? b.heapUsedMb, 0))) } : {}),
        ...(rawState.heapMaxMb !== undefined || b.heapMaxMb !== undefined
          ? { heapMaxMb: Math.max(0, Math.round(cleanNum(rawState.heapMaxMb ?? b.heapMaxMb, 0))) } : {}),
        ...(rawState.cacheSizeMb !== undefined || b.cacheSizeMb !== undefined
          ? { cacheSizeMb: Math.max(0, Math.round(cleanNum(rawState.cacheSizeMb ?? b.cacheSizeMb, 0) * 10) / 10) } : {}),
        ...(rawState.uptimeSec !== undefined || b.uptimeSec !== undefined
          ? { uptimeSec: Math.max(0, Math.trunc(cleanNum(rawState.uptimeSec ?? b.uptimeSec, 0))) } : {}),
        ...(rawState.rttMs !== undefined || b.rttMs !== undefined
          ? { rttMs: Math.max(0, Math.round(cleanNum(rawState.rttMs ?? b.rttMs, 0))) } : {}),
        ...(rawState.playerEngine !== undefined || b.playerEngine !== undefined
          ? { playerEngine: String(rawState.playerEngine ?? b.playerEngine ?? '').slice(0, 24) } : {}),
        ...(rawState.videoResolution !== undefined || b.videoResolution !== undefined
          ? { videoResolution: String(rawState.videoResolution ?? b.videoResolution ?? '').slice(0, 32) } : {}),
        ...(rawState.videoCodec !== undefined || b.videoCodec !== undefined
          ? { videoCodec: String(rawState.videoCodec ?? b.videoCodec ?? '').slice(0, 32) } : {}),
        ...(rawState.audioCodec !== undefined || b.audioCodec !== undefined
          ? { audioCodec: String(rawState.audioCodec ?? b.audioCodec ?? '').slice(0, 32) } : {})
      };

      const { rows } = await pool.query(
        `INSERT INTO tv_control_devices (
           device_id, friendly_name, model_name, app_version, build_code, flavour,
           last_ip, user_id, username, active_profile_id, active_profile_name, last_state, last_seen_at
         ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12::jsonb, CURRENT_TIMESTAMP)
         ON CONFLICT (device_id) DO UPDATE SET
           friendly_name = CASE
             WHEN (tv_control_devices.friendly_name = '' OR tv_control_devices.friendly_name = tv_control_devices.device_id)
                  AND EXCLUDED.friendly_name <> '' AND EXCLUDED.friendly_name <> tv_control_devices.device_id
             THEN EXCLUDED.friendly_name
             ELSE tv_control_devices.friendly_name
           END,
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
          globalDesign: cloneDefaultDesignConfig(),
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
    normalizeMetrics,
    normalizeScreenMetricsMap,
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
  DEFAULT_DESIGN_METRICS,
  DESIGN_METRICS_SCHEMA,
  DESIGN_SCREEN_GROUPS,
  DESIGN_SCREENS_META,
  ALLOWED_LAYOUTS,
  DESIGN_CATALOG,
  TV_CONTROL_COMMANDS,
  normalizeDesignConfig,
  normalizeDesignOverride,
  normalizeMetrics,
  normalizeScreenMetricsMap,
  mergeEffectiveDesign,
  isValidLanAdbTarget
};
