'use strict';
// Full cast and crew for a title.
//
// The catalogue's own `credits` column holds a preview — 14 cast and the
// directors — which is all a hover card ever needed. It is not enough to answer
// "everything Bill Skarsgård has been in", because the people index is built
// from those same arrays: anyone outside the top 14 is invisible to search.
//
// So the full credit list lives here instead, fetched once per title and kept.
// Two things make it correct rather than merely bigger:
//
//   * series use `/tv/{id}/aggregate_credits`, not `/tv/{id}/credits`. The plain
//     endpoint returns the ten or so principals of a show — for "It: Welcome to
//     Derry" it omits Bill Skarsgård entirely — while the aggregate form returns
//     every credited person across every season, each with the episodes they
//     appeared in. `/movie/{id}/credits` is already complete for films.
//   * the person's roles, jobs, department and episode count are kept, so a
//     page can group crew by department and a series can say "Pennywise · 4
//     episodes" instead of just a name.

const axios = require('axios');
const { pool } = require('./db');

const API = 'https://api.themoviedb.org/3';

/** Crew jobs that count as a director, in the order the sections show them. */
const DIRECTOR_JOBS = ['Director'];

function apiKey() {
  return process.env.TMDB_API_KEY || '';
}

async function tmdbGet(path, timeout = 20000) {
  const { data } = await axios.get(`${API}/${path}`, {
    params: { api_key: apiKey() },
    timeout
  });
  return data || {};
}

/** Raw credits: the aggregate form for series, the plain one for films. */
function fetchRawCredits(mediaType, tmdbId) {
  const path = mediaType === 'tv'
    ? `tv/${tmdbId}/aggregate_credits`
    : `movie/${tmdbId}/credits`;
  return tmdbGet(path);
}

/**
 * A series has creators rather than a director, and they are the people a
 * viewer means by "who made this", so they are carried into the director
 * section as their own label.
 */
async function fetchCreators(tmdbId) {
  try {
    const data = await tmdbGet(`tv/${tmdbId}`, 12000);
    return Array.isArray(data.created_by) ? data.created_by : [];
  } catch {
    return [];
  }
}

function joinUnique(values) {
  const out = [];
  for (const v of values) {
    const t = String(v || '').trim();
    if (t && !out.includes(t)) out.push(t);
  }
  return out.join(', ');
}

/** Keeps a joined value inside a sane column size, whichever schema is live. */
function cap(value, limit = 2000) {
  const text = String(value || '');
  return text.length > limit ? text.slice(0, limit) : text;
}

/**
 * Turns TMDB's two shapes into one flat list of credit rows.
 *
 * A person can hold several jobs on the same title (director and writer, say),
 * and a series actor can play several roles, so rows are grouped per person:
 * the jobs, departments and roles are collected and joined rather than
 * producing a row each and having the page print the same face three times.
 */
function normalise(mediaType, raw, creators = []) {
  const rows = new Map();

  const put = (personId, kind, patch) => {
    if (!personId) return;
    const key = `${kind}:${personId}`;
    const existing = rows.get(key);
    if (!existing) {
      rows.set(key, {
        person_id: Number(personId),
        kind,
        name: '',
        profile_path: null,
        character: '',
        job: '',
        department: '',
        episode_count: 0,
        billing_order: 9999,
        ...patch
      });
      return existing;
    }
    existing.name = existing.name || patch.name || '';
    existing.profile_path = existing.profile_path || patch.profile_path || null;
    existing.character = joinUnique([existing.character, patch.character]);
    existing.job = joinUnique([existing.job, patch.job]);
    existing.department = existing.department || patch.department || '';
    existing.episode_count = Math.max(existing.episode_count, patch.episode_count || 0);
    existing.billing_order = Math.min(existing.billing_order, patch.billing_order ?? 9999);
    return existing;
  };

  const cast = Array.isArray(raw.cast) ? raw.cast : [];
  cast.forEach((c, index) => {
    // Films carry a single `character`; series carry `roles` with per-role
    // episode counts.
    const roles = Array.isArray(c.roles) ? c.roles : null;
    const characters = roles
      ? roles.map((r) => r.character).filter(Boolean)
      : [c.character].filter(Boolean);
    const episodes = roles
      ? roles.reduce((max, r) => Math.max(max, Number(r.episode_count) || 0), 0)
      : 0;
    put(c.id, 'cast', {
      name: c.name || '',
      profile_path: c.profile_path || null,
      character: joinUnique(characters),
      episode_count: Number(c.total_episode_count) || episodes,
      billing_order: Number.isFinite(c.order) ? Number(c.order) : index
    });
  });

  const crew = Array.isArray(raw.crew) ? raw.crew : [];
  crew.forEach((c) => {
    const jobs = Array.isArray(c.jobs) ? c.jobs.map((j) => j.job) : [c.job];
    const episodes = Array.isArray(c.jobs)
      ? c.jobs.reduce((max, j) => Math.max(max, Number(j.episode_count) || 0), 0)
      : 0;
    put(c.id, 'crew', {
      name: c.name || '',
      profile_path: c.profile_path || null,
      job: joinUnique(jobs),
      department: c.department || c.known_for_department || '',
      episode_count: Number(c.total_episode_count) || episodes,
      billing_order: 9999
    });
  });

  // Series creators, marked so the director section can label them.
  if (mediaType === 'tv') {
    creators.forEach((c) => {
      put(c.id, 'crew', {
        name: c.name || '',
        profile_path: c.profile_path || null,
        job: 'Creator',
        department: 'Directing',
        billing_order: -1
      });
    });
  }

  const byOrder = (a, b) => a.billing_order - b.billing_order || a.name.localeCompare(b.name);
  return {
    cast: [...rows.values()].filter((r) => r.kind === 'cast').sort(byOrder),
    crew: [...rows.values()].filter((r) => r.kind === 'crew').sort(byOrder)
  };
}

function isDirector(row) {
  const job = String(row.job || '');
  return DIRECTOR_JOBS.some((want) => job.split(', ').includes(want));
}

/** Groups people into the three sections the credits page shows. */
function group(cast, crew) {
  const directors = crew.filter(isDirector);
  const others = crew.filter((r) => !isDirector(r));
  return { directors, cast, crew: others };
}

/** Reads the stored credits, or null when the title has not been fetched. */
async function readStored(mediaType, tmdbId) {
  const { rows } = await pool.query(
    `SELECT person_id, kind, name, profile_path, character, job, department,
            episode_count, billing_order
     FROM title_credits
     WHERE media_type = $1 AND tmdb_id = $2
     ORDER BY kind, billing_order, name`,
    [mediaType, tmdbId]
  );
  if (!rows.length) return null;
  return {
    cast: rows.filter((r) => r.kind === 'cast'),
    crew: rows.filter((r) => r.kind === 'crew')
  };
}

/**
 * Fetches a title's full credits and stores them permanently.
 *
 * Also rewrites the catalogue row's own cast/crew arrays with the full lists.
 * That is what makes the local people index complete — search matches on those
 * arrays, so a name absent from them cannot be found at any ranking.
 */
async function hydrateCredits(mediaType, tmdbId, { force = false } = {}) {
  if (!force) {
    const stored = await readStored(mediaType, tmdbId);
    if (stored) {
      // Rows written before the insert carried billing_order all kept the
      // 9999 default, which left every cast rail alphabetical — a nobody
      // could outrank the lead. When a title's cast is entirely unsorted,
      // fetch it again once so the real billing order lands in the table.
      const castRows = stored.cast;
      const sorted = castRows.some((r) => Number(r.billing_order) !== 9999);
      if (!castRows.length || sorted) return stored;
    }
  }

  const [raw, creators] = await Promise.all([
    fetchRawCredits(mediaType, tmdbId),
    mediaType === 'tv' ? fetchCreators(tmdbId) : Promise.resolve([])
  ]);
  const { cast, crew } = normalise(mediaType, raw, creators);
  const all = [...cast, ...crew];
  if (!all.length) {
    // Nothing credited at all. Remember that the question was answered, or it
    // would be asked again every second for ever.
    await pool.query(
      `UPDATE local_media_catalog SET credits_full_at = CURRENT_TIMESTAMP
        WHERE media_type = $1 AND tmdb_id = $2`,
      [mediaType, tmdbId]
    ).catch(() => {});
    return { cast: [], crew: [] };
  }

  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    await client.query(
      'DELETE FROM title_credits WHERE media_type = $1 AND tmdb_id = $2',
      [mediaType, tmdbId]
    );

    // Multi-row inserts, in chunks. One statement per title was the original
    // shape, but a long-running series can have thousands of credited people:
    // "Law & Order" has 8,003, which at ten parameters each is 80,030 bind
    // parameters — past PostgreSQL's 65,535 limit, and the insert failed with
    // "bind message has ... parameter formats but 0 parameters". A thousand
    // rows per statement keeps it well inside the limit and still costs only a
    // handful of round trips.
    const CREDIT_INSERT_CHUNK = 1000;
    for (let start = 0; start < all.length; start += CREDIT_INSERT_CHUNK) {
      const slice = all.slice(start, start + CREDIT_INSERT_CHUNK);
      const values = [];
      const params = [];
      slice.forEach((r) => {
        const base = params.length;
        values.push(`($${base + 1},$${base + 2},$${base + 3},$${base + 4},$${base + 5},$${base + 6},$${base + 7},$${base + 8},$${base + 9},$${base + 10},$${base + 11})`);
        params.push(
          mediaType, tmdbId, r.person_id, r.kind, cap(r.name, 200),
          r.profile_path, cap(r.character, 4000), cap(r.job, 1000), cap(r.department, 200),
          r.episode_count,
          Number.isFinite(r.billing_order) ? r.billing_order : 9999
        );
      });
      await client.query(
        `INSERT INTO title_credits
           (media_type, tmdb_id, person_id, kind, name, profile_path,
            character, job, department, episode_count, billing_order)
         VALUES ${values.join(',')}
         ON CONFLICT (media_type, tmdb_id, person_id, kind) DO NOTHING`,
        params
      );
    }

    // The people index reads these arrays, so they are refreshed with everyone
    // rather than the preview fourteen.
    await client.query(
      `UPDATE local_media_catalog
          SET cast_ids = $3::int[], cast_names = $4::text[],
              crew_ids = $5::int[], director_names = $6::text[],
              credits_full_at = CURRENT_TIMESTAMP
        WHERE media_type = $1 AND tmdb_id = $2`,
      [
        mediaType, tmdbId,
        cast.map((r) => r.person_id),
        cast.map((r) => r.name).filter(Boolean),
        crew.map((r) => r.person_id),
        crew.filter(isDirector).map((r) => r.name).filter(Boolean)
      ]
    );
    await client.query('COMMIT');
  } catch (err) {
    await client.query('ROLLBACK').catch(() => {});
    throw err;
  } finally {
    client.release();
  }

  return { cast, crew };
}

/** The three sections, fetched or read from store. */
async function getCredits(mediaType, tmdbId, { force = false } = {}) {
  const { cast, crew } = await hydrateCredits(mediaType, tmdbId, { force });
  const grouped = group(cast, crew);
  const departments = [];
  for (const r of grouped.crew) {
    if (r.department && !departments.includes(r.department)) departments.push(r.department);
  }
  // Directing leads the crew list, the way a viewer expects; the rest follow
  // alphabetically so the jump menu is predictable.
  departments.sort((a, b) => {
    const lead = ['Directing', 'Writing', 'Production'];
    const ai = lead.indexOf(a); const bi = lead.indexOf(b);
    if (ai !== -1 || bi !== -1) return (ai === -1 ? 99 : ai) - (bi === -1 ? 99 : bi);
    return a.localeCompare(b);
  });
  return { ...grouped, departments };
}

module.exports = { getCredits, hydrateCredits, fetchRawCredits, normalise, isDirector };
