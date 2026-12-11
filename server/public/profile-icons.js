/* ==============================================================================
 * MediaHub — web profile icon set
 * The TV app has its own copy of this list (no visual assets are shared between
 * the two UIs); the icon *keys* are stored in user_profiles.avatar_icon, so a
 * profile looks the same on every device.
 * ============================================================================== */
(function () {
  'use strict';

  var ICONS = [
    { key: 'popcorn', label: 'Popcorn', svg: '<path d="M6 9h12l-1 11H7L6 9z"/><path d="M5 9c0-2 1.5-3 3-2.5C8.5 4.5 10 4 11 5c.8-1.2 2.6-1 3 .4 1.5-.6 3 .3 3 2.1 1.4-.4 2.5.7 2 2.5"/><path d="M10 13v4M14 13v4"/>' },
    { key: 'film', label: 'Film', svg: '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 4v16M17 4v16M3 9h4M3 15h4M17 9h4M17 15h4"/>' },
    { key: 'tv', label: 'TV', svg: '<rect x="3" y="5" width="18" height="12" rx="2"/><path d="M8 21h8M12 17v4"/>' },
    { key: 'star', label: 'Star', svg: '<polygon points="12 2 15.1 8.3 22 9.3 17 14.1 18.2 21 12 17.8 5.8 21 7 14.1 2 9.3 8.9 8.3 12 2"/>' },
    { key: 'rocket', label: 'Rocket', svg: '<path d="M4.5 16.5c-1.5 1.3-2 5-2 5s3.7-.5 5-2c.7-.8.7-2.1-.1-2.9-.8-.8-2.1-.8-2.9-.1z"/><path d="M12 15l-3-3c1.5-4 4.5-7.5 9-9-1.5 4.5-5 7.5-9 9z"/><path d="M9 12H4s.5-3 2-4c1.5-1 4 0 4 0M12 15v5s3-.5 4-2c1-1.5 0-4 0-4"/>' },
    { key: 'heart', label: 'Heart', svg: '<path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1-1.1a5.5 5.5 0 0 0-7.8 7.8l1.1 1L12 21l7.7-7.6 1.1-1a5.5 5.5 0 0 0 0-7.8z"/>' },
    { key: 'ghost', label: 'Ghost', svg: '<path d="M5 21V9a7 7 0 0 1 14 0v12l-3-2-2 2-2-2-2 2-2-2-3 2z"/><circle cx="9" cy="10" r="1"/><circle cx="15" cy="10" r="1"/>' },
    { key: 'gamepad', label: 'Games', svg: '<path d="M6 8h12a4 4 0 0 1 4 4v4a3 3 0 0 1-5.5 1.6L15 15H9l-1.5 2.6A3 3 0 0 1 2 16v-4a4 4 0 0 1 4-4z"/><path d="M7 11v4M5 13h4M16 12h.01M18 14h.01"/>' },
    { key: 'music', label: 'Music', svg: '<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>' },
    { key: 'cat', label: 'Cat', svg: '<path d="M12 5c3 0 6 2.5 6 6v3a6 6 0 0 1-12 0v-3c0-3.5 3-6 6-6z"/><path d="M6 8L4 3l4 2M18 8l2-5-4 2"/><path d="M9 11h.01M15 11h.01M11 15h2"/>' },
    { key: 'smile', label: 'Smile', svg: '<circle cx="12" cy="12" r="9"/><path d="M8 14s1.5 2 4 2 4-2 4-2M9 9h.01M15 9h.01"/>' },
    { key: 'crown', label: 'Crown', svg: '<path d="M3 7l4 4 5-7 5 7 4-4-2 12H5L3 7z"/><path d="M5 19h14"/>' },
    { key: 'bolt', label: 'Bolt', svg: '<polygon points="13 2 3 14 11 14 9 22 21 10 13 10 13 2"/>' },
    { key: 'moon', label: 'Moon', svg: '<path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"/>' },
    { key: 'planet', label: 'Planet', svg: '<circle cx="12" cy="12" r="6"/><ellipse cx="12" cy="12" rx="11" ry="4" transform="rotate(-20 12 12)"/>' },
    { key: 'sports', label: 'Sports', svg: '<circle cx="12" cy="12" r="9"/><path d="M12 3a15 15 0 0 1 0 18M3 12h18M5.5 6.5c3 2 10 2 13 0M5.5 17.5c3-2 10-2 13 0"/>' }
  ];

  var MAP = {};
  ICONS.forEach(function (i) { MAP[i.key] = i; });

  window.MH_PROFILE_ICONS = ICONS;
  window.MH_PROFILE_COLORS = ['#e50914', '#3b82f6', '#8b5cf6', '#10b981', '#f59e0b', '#ec4899', '#06b6d4', '#f97316', '#64748b'];

  window.mhProfileIcon = function (key, size) {
    var ic = MAP[String(key || '')] || ICONS[0];
    size = size || 24;
    return '<svg width="' + size + '" height="' + size + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + ic.svg + '</svg>';
  };
})();
