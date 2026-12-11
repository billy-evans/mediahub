'use strict';
//
// Cast & Crew and Studios: search, and the pages behind them.
//
// The catalogue stores only ids for the studios behind a title
// (`company_ids`, `network_ids`) and only names for the people in its 14-person
// credits preview, so neither could be searched by name. Two tables fix that:
// `studios` holds companies and networks with their logos, `title_studios` joins
// them to titles, and both fill in as the background hydrator walks the
// catalogue. People come from `title_credits`, which the same worker fills.
//
// Everything here answers from the local tables first and falls back to TMDB,
// so a person or studio we have not reached yet still works — it is simply
// slower the first time.

const express = require('express');
const axios = require('axios');
const { pool } = require('./db');
const creditsLib = require('./credits');

const API = 'https://api.themoviedb.org/3';

function apiKey() {
  return process.env.TMDB_API_KEY || '';
}

// A person's filmography and a studio's titles come from TMDB and never change
// within a session; without this a repeat visit was two live round trips
// (~1.2 s measured). Ten minutes is long enough to make browsing feel local and
// short enough that a fix on TMDB appears while the viewer is still looking.
const tmdbCache = new Map();
const TMDB_TTL_MS = 10 * 60_000;

async function tmdb(path, params = {}, timeout = 20000) {
  const key = `${path}?${JSON.stringify(params)}`;
  const hit = tmdbCache.get(key);
  if (hit && Date.now() - hit.at < TMDB_TTL_MS) return hit.data;
  const { data } = await axios.get(`${API}/${path}`, {
    params: { ...params, api_key: apiKey() },
    timeout
  });
  const result = data || {};
  if (tmdbCache.size > 500) tmdbCache.clear();
  tmdbCache.set(key, { at: Date.now(), data: result });
  return result;
}

/** A title row shaped the way every other list in the app is shaped. */
function titleRow(row) {
  return {
    id: Number(row.tmdb_id),
    tmdb_id: Number(row.tmdb_id),
    media_type: row.media_type,
    title: row.title,
    name: row.title,
    poster_path: row.poster_path,
    backdrop_path: row.backdrop_path,
    release_date: row.release_date || '',
    first_air_date: row.release_date || '',
    vote_average: Number(row.vote_average || 0),
    vote_count: Number(row.vote_count || 0),
    weightedRating: Number(row.bayesian_score || 0),
    popularity: Number(row.popularity || 0),
    available: true
  };
}

/**
 * Hydrates a studio's own titles into the local tables so its page fills in over
 * time rather than being fetched on every visit.
 */
async function rememberStudio(studio) {
  if (!studio || !studio.id || !studio.name) return;
  await pool.query(
    `INSERT INTO studios (id, name, logo_path, kind)
     VALUES ($1, $2, $3, $4)
     ON CONFLICT (id) DO UPDATE SET
       name = EXCLUDED.name,
       logo_path = COALESCE(EXCLUDED.logo_path, studios.logo_path)`,
    [studio.id, studio.name, studio.logo_path || null, studio.kind || 'company']
  ).catch(() => {});
}

const popularCache = { people: { at: 0, data: null }, studios: { at: 0, data: null } };

function studioRouter() {
  const router = express.Router();

  /**
   * Studios matching a name: production companies and TV networks, mixed.
   *
   * Local table first — it is instant and gets better as the hydrator runs —
   * then TMDB, so a studio we have never seen is still findable.
   */
  router.get('/search', async (req, res) => {
    const query = String(req.query.query || '').trim();
    if (query.length < 2) return res.json({ results: [] });
    try {
      // Order by how much the studio actually holds, not by name alone. TMDB
      // carries duplicate company records — "A24" exists twice, and one of the
      // two links to a single film — so an alphabetical pick can open a page
      // with one poster and look broken. The duplicate with the real catalogue
      // behind it leads, and the emptier twin is dropped below.
      const local = await pool.query(
        `SELECT s.id, s.name, s.logo_path, s.kind,
                count(t.studio_id)::int AS titles
           FROM studios s
           LEFT JOIN title_studios t ON t.studio_id = s.id
          WHERE lmc_fold(s.name) LIKE ('%' || lmc_fold($1) || '%')
          GROUP BY s.id, s.name, s.logo_path, s.kind
          ORDER BY (lmc_fold(s.name) = lmc_fold($1)) DESC,
                   titles DESC,
                   length(s.name) ASC,
                   s.name ASC
          LIMIT 40`,
        [query]
      ).catch(() => ({ rows: [] }));

      // One card per name: the same studio twice reads as a bug, and the viewer
      // only wants the page that has the films on it.
      const byName = new Map();
      for (const r of local.rows) {
        // Keyed on the name alone, not name-and-kind: TMDB carries the same
        // name as a company and as a network ("HBO"), and two identical cards
        // read as a bug. The one with more behind it wins; its own kind decides
        // which page opens.
        const key = r.name.toLowerCase();
        const existing = byName.get(key);
        if (!existing) {
          byName.set(key, { ...r, titles: Number(r.titles) || 0 });
        } else if ((Number(r.titles) || 0) > existing.titles) {
          byName.set(key, { ...r, titles: Number(r.titles) || 0 });
        }
      }
      const results = [...byName.values()].slice(0, 20).map((r) => ({
        id: r.id,
        name: r.name,
        logo_path: r.logo_path,
        kind: r.kind
      }));

      if (results.length < 6 && apiKey()) {
        const found = await tmdb('search/company', { query }).catch(() => ({ results: [] }));
        // Skip by name as well as id: TMDB carries duplicate company records,
        // so the fallback used to re-add the "A24" the local table already had
        // and show it twice.
        const seenNames = new Set(results.map((r) => String(r.name).toLowerCase()));
        const folded = String(query).toLowerCase()
          .normalize('NFD').replace(/[\u0300-\u036f]/g, '');
        // TMDB's own company search is a fuzzy match and returned "A25", "A2A",
        // "N24" for "a24" — a page of near-misses with the one real studio at the
        // top. Only names that begin with the query, or contain it as a whole
        // word, are worth adding, and only a handful of them.
        const wordStart = new RegExp(`(^|[^a-z0-9])${folded.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}`);
        let added = 0;
        for (const c of found.results || []) {
          if (added >= 4) break;
          if (results.some((r) => r.id === c.id)) continue;
          const name = String(c.name || '');
          const nameKey = name.toLowerCase();
          if (seenNames.has(nameKey)) continue;
          const nameFolded = nameKey.normalize('NFD').replace(/[\u0300-\u036f]/g, '');
          if (!nameFolded.startsWith(folded) && !wordStart.test(nameFolded)) continue;
          seenNames.add(nameKey);
          added += 1;
          results.push({
            id: c.id,
            name,
            logo_path: c.logo_path || null,
            kind: 'company'
          });
          await rememberStudio({ ...c, kind: 'company' });
        }
      }
      // Exact name first, then names that start with it, then the rest. The
      // sort is stable, so inside a tier the local order (most titles first)
      // stands and the TMDB additions keep their relevance order.
      const folded = String(query).toLowerCase()
        .normalize('NFD').replace(/[\u0300-\u036f]/g, '');
      const rank = (r) => {
        const n = String(r.name || '').toLowerCase()
          .normalize('NFD').replace(/[\u0300-\u036f]/g, '');
        return n === folded ? 0 : (n.startsWith(folded) ? 1 : 2);
      };
      results.sort((a, b) => rank(a) - rank(b));

      res.setHeader('Cache-Control', 'no-store');
      res.json({ results: results.slice(0, 20) });
    } catch (err) {
      res.status(502).json({ error: err.message });
    }
  });

  /**
   * One studio and its titles: most popular first, films and series together,
   * exactly as agreed. Local joins first, TMDB discover to fill the rest.
   */
  // The studios with the most titles, for an empty search bar.
  router.get('/popular', async (req, res) => {
    const limit = Math.min(Math.max(Number(req.query.limit) || 10, 1), 50);
    try {
      if (popularCache.studios.data && Date.now() - popularCache.studios.at < 300000) {
        return res.json(popularCache.studios.data);
      }
      const { rows } = await pool.query(
        `SELECT s.id, s.name, s.logo_path, s.kind,
                count(t.studio_id)::int AS titles
           FROM studios s
           JOIN title_studios t ON t.studio_id = s.id
          GROUP BY s.id, s.name, s.logo_path, s.kind
          ORDER BY titles DESC, s.name ASC
          LIMIT $1`,
        [limit]
      );
      const payload = {
        results: rows.map((r) => ({
          id: Number(r.id),
          name: r.name,
          logo_path: r.logo_path,
          kind: r.kind || 'company',
          titles: Number(r.titles) || 0
        }))
      };
      popularCache.studios = { at: Date.now(), data: payload };
      res.json(payload);
    } catch (err) {
      res.status(502).json({ error: err.message });
    }
  });

  router.get('/:id', async (req, res) => {
    const id = parseInt(req.params.id, 10);
    const kind = req.query.kind === 'network' ? 'network' : 'company';
    if (!id) return res.status(400).json({ error: 'Bad studio id' });
    try {
      const meta = await pool.query('SELECT * FROM studios WHERE id = $1', [id])
        .catch(() => ({ rows: [] }));

      const local = await pool.query(
        `SELECT c.tmdb_id, c.media_type, c.title, c.poster_path, c.backdrop_path,
                c.release_date, c.vote_average, c.vote_count, c.bayesian_score, c.popularity
           FROM title_studios s
           JOIN local_media_catalog c
             ON c.tmdb_id = s.tmdb_id AND c.media_type = s.media_type
          WHERE s.studio_id = $1
          ORDER BY c.bayesian_score DESC, c.vote_count DESC
          LIMIT 200`,
        [id]
      ).catch(() => ({ rows: [] }));

      let titles = local.rows.map(titleRow);
      let name = meta.rows[0]?.name || '';
      let logo = meta.rows[0]?.logo_path || null;

      if (titles.length < 8 && apiKey()) {
        // TMDB knows companies properly (`with_companies`) and networks through
        // discover, which is the one asymmetry between the two kinds.
        const path = kind === 'network' ? 'discover/tv' : 'discover/movie';
        const params = kind === 'network'
          ? { with_networks: id, sort_by: 'popularity.desc' }
          : { with_companies: id, sort_by: 'popularity.desc' };
        const found = await tmdb(path, params).catch(() => ({ results: [] }));
        for (const item of found.results || []) {
          titles.push({
            id: item.id,
            tmdb_id: item.id,
            media_type: kind === 'network' ? 'tv' : 'movie',
            title: item.title || item.name || '',
            name: item.title || item.name || '',
            poster_path: item.poster_path,
            backdrop_path: item.backdrop_path,
            release_date: item.release_date || item.first_air_date || '',
            first_air_date: item.release_date || item.first_air_date || '',
            vote_average: Number(item.vote_average || 0),
            vote_count: Number(item.vote_count || 0),
            weightedRating: 0,
            popularity: Number(item.popularity || 0),
            available: false
          });
        }
        if (!name) {
          const detail = await tmdb(kind === 'network' ? `network/${id}` : `company/${id}`)
            .catch(() => ({}));
          name = detail.name || '';
          logo = detail.logo_path || null;
        }
      }

      // The local ones are playable; anything only TMDB knew about is marked so
      // the page can say so.
      const seen = new Set();
      const unique = [];
      for (const t of titles) {
        const key = `${t.media_type}:${t.tmdb_id}`;
        if (!t.tmdb_id || seen.has(key)) continue;
        seen.add(key);
        unique.push(t);
      }
      unique.sort((a, b) => (b.weightedRating || b.popularity) - (a.weightedRating || a.popularity));

      res.setHeader('Cache-Control', 'no-store');
      res.json({ id, name, logo_path: logo, kind, titles: unique.slice(0, 200) });
    } catch (err) {
      res.status(502).json({ error: err.message });
    }
  });

  return router;
}

function peopleRouter() {
  const router = express.Router();

  /**
   * People matching a name. Local `title_credits` first, then TMDB, so a name
   * outside the titles we have reached is still found.
   */
  router.get('/search', async (req, res) => {
    const query = String(req.query.query || '').trim();
    if (query.length < 2) return res.json({ results: [] });
    try {
      const local = await pool.query(
        `SELECT person_id AS id, max(name) AS name,
                max(profile_path) AS profile_path,
                count(*)::int AS credits,
                max(kind) AS kind
           FROM title_credits
          WHERE lmc_fold(name) LIKE ('%' || lmc_fold($1) || '%')
          GROUP BY person_id
          ORDER BY (lmc_fold(max(name)) = lmc_fold($1)) DESC, credits DESC
          LIMIT 20`,
        [query]
      ).catch(() => ({ rows: [] }));

      const results = local.rows.map((r) => ({
        id: Number(r.id),
        name: r.name,
        profile_path: r.profile_path,
        known_for: r.kind,
        credits: r.credits
      }));

      if (results.length < 6 && apiKey()) {
        const found = await tmdb('search/person', { query }).catch(() => ({ results: [] }));
        for (const p of found.results || []) {
          if (results.some((r) => r.id === p.id)) continue;
          results.push({
            id: p.id,
            name: p.name,
            profile_path: p.profile_path,
            known_for: p.known_for_department || '',
            credits: 0
          });
        }
      }
      res.setHeader('Cache-Control', 'no-store');
      res.json({ results: results.slice(0, 20) });
    } catch (err) {
      res.status(502).json({ error: err.message });
    }
  });

  // The most-credited actors with a portrait, for an empty search bar.
  router.get('/popular', async (req, res) => {
    const limit = Math.min(Math.max(Number(req.query.limit) || 10, 1), 50);
    try {
      if (popularCache.people.data && Date.now() - popularCache.people.at < 300000) {
        return res.json(popularCache.people.data);
      }
      const { rows } = await pool.query(
        `WITH top_titles AS (
           SELECT tmdb_id, media_type
             FROM local_media_catalog
            WHERE trending_rank < 999999
            ORDER BY trending_rank ASC
            LIMIT 300
         )
         SELECT tc.person_id AS id, max(tc.name) AS name,
                max(tc.profile_path) AS profile_path,
                count(*)::int AS credits,
                max(tc.kind) AS kind
           FROM top_titles tt
           JOIN title_credits tc
             ON tc.tmdb_id = tt.tmdb_id AND tc.media_type = tt.media_type
          WHERE tc.profile_path IS NOT NULL AND tc.kind = 'cast'
          GROUP BY tc.person_id
          ORDER BY credits DESC
          LIMIT $1`,
        [limit]
      );
      const payload = {
        results: rows.map((r) => ({
          id: Number(r.id),
          name: r.name,
          profile_path: r.profile_path,
          known_for: r.kind,
          credits: Number(r.credits) || 0
        }))
      };
      popularCache.people = { at: Date.now(), data: payload };
      res.json(payload);
    } catch (err) {
      res.status(502).json({ error: err.message });
    }
  });

  /**
   * A person's filmography: every credit they have, grouped by department, most
   * popular first inside each group. TMDB's combined credits are the complete
   * list, and each title is marked with whether the catalogue has it.
   */
  router.get('/:id', async (req, res) => {
    const id = parseInt(req.params.id, 10);
    if (!id) return res.status(400).json({ error: 'Bad person id' });
    try {
      const [person, combined] = await Promise.all([
        tmdb(`person/${id}`).catch(() => ({})),
        tmdb(`person/${id}/combined_credits`).catch(() => ({ cast: [], crew: [] }))
      ]);

      const credits = [
        ...(combined.cast || []).map((c) => ({
          id: c.id,
          media_type: c.media_type,
          title: c.title || c.name || '',
          poster_path: c.poster_path,
          backdrop_path: c.backdrop_path,
          release_date: c.release_date || c.first_air_date || '',
          vote_average: Number(c.vote_average || 0),
          vote_count: Number(c.vote_count || 0),
          popularity: Number(c.popularity || 0),
          role: c.character || '',
          department: 'Acting'
        })),
        ...(combined.crew || []).map((c) => ({
          id: c.id,
          media_type: c.media_type,
          title: c.title || c.name || '',
          poster_path: c.poster_path,
          backdrop_path: c.backdrop_path,
          release_date: c.release_date || c.first_air_date || '',
          vote_average: Number(c.vote_average || 0),
          vote_count: Number(c.vote_count || 0),
          popularity: Number(c.popularity || 0),
          role: c.job || '',
          department: c.department || 'Crew'
        }))
      ].filter((c) => c.id && c.media_type);

      // Which of these the catalogue actually holds, so the page can mark the
      // rest. Absence is worth seeing: it means the importer has a gap.
      const ids = credits.map((c) => c.id);
      const held = new Set();
      if (ids.length) {
        const rows = await pool.query(
          `SELECT tmdb_id, media_type FROM local_media_catalog
            WHERE tmdb_id = ANY($1::int[])`,
          [ids]
        ).catch(() => ({ rows: [] }));
        rows.rows.forEach((r) => held.add(`${r.media_type}:${r.tmdb_id}`));
      }

      // A credit the catalogue does not hold is a real gap — the catalogue is
      // meant to hold everything TMDB does — and this is the moment it is
      // discovered. Rather than only dimming it, record a stub from the data
      // already in hand: the title, art, date and votes come free with the
      // credit, and the hydrator fills the rest (and the title page hydrates it
      // on demand). No extra request is made here, so this cannot flood TMDB;
      // it only ever adds titles somebody actually looked at.
      const stubs = new Map();
      for (const c of credits) {
        const key = `${c.media_type}:${c.id}`;
        if (held.has(key) || stubs.has(key)) continue;
        stubs.set(key, c);
      }
      if (stubs.size) {
        const values = [];
        const params = [];
        for (const c of stubs.values()) {
          const date = c.release_date || '';
          const base = params.length;
          values.push(
            `($${base + 1},$${base + 2},$${base + 3},$${base + 4},$${base + 5},` +
            `$${base + 6},$${base + 7},$${base + 8},$${base + 9},$${base + 10},` +
            `$${base + 11},$${base + 12},$${base + 13})`
          );
          params.push(
            c.id,
            c.media_type,
            c.title || 'Untitled',
            c.title || 'Untitled',
            date,
            date ? parseInt(date.slice(0, 4), 10) || null : null,
            c.poster_path || null,
            c.backdrop_path || null,
            Number(c.vote_average) || 0,
            Math.round(Number(c.vote_count) || 0),
            Number(c.popularity) || 0,
            false, // is_adult
            false  // is_hydrated — the title page fills it in when opened
          );
        }
        const recorded = await pool.query(
          `INSERT INTO local_media_catalog (
             tmdb_id, media_type, title, original_title, release_date, release_year,
             poster_path, backdrop_path, vote_average, vote_count, popularity,
             is_adult, is_hydrated
           ) VALUES ${values.join(',')}
           ON CONFLICT (media_type, tmdb_id) DO NOTHING`,
          params
        ).then(() => true).catch((err) => {
          console.warn('[people] could not record catalogue gap:', err.message);
          return false;
        });
        // Only claim the credit is available when it really is in the table.
        if (recorded) stubs.forEach((_c, key) => held.add(key));
      }

      const groups = new Map();
      for (const c of credits) {
        const key = c.department || 'Crew';
        if (!groups.has(key)) groups.set(key, []);
        const dup = groups.get(key).find(
          (x) => x.id === c.id && x.media_type === c.media_type
        );
        if (dup) {
          if (c.role && !dup.role.includes(c.role)) dup.role = `${dup.role}, ${c.role}`;
          continue;
        }
        groups.get(key).push({
          ...c,
          available: held.has(`${c.media_type}:${c.id}`)
        });
      }

      const sections = [...groups.entries()]
        .map(([department, items]) => ({
          department,
          count: items.length,
          titles: items.sort((a, b) => (b.popularity || 0) - (a.popularity || 0))
        }))
        .sort((a, b) => {
          const lead = ['Acting', 'Directing', 'Writing', 'Production'];
          const ai = lead.indexOf(a.department);
          const bi = lead.indexOf(b.department);
          if (ai !== -1 || bi !== -1) return (ai === -1 ? 99 : ai) - (bi === -1 ? 99 : bi);
          return a.department.localeCompare(b.department);
        });

      res.setHeader('Cache-Control', 'no-store');
      res.json({
        id,
        name: person.name || '',
        profile_path: person.profile_path || null,
        biography: person.biography || '',
        known_for: person.known_for_department || '',
        birthday: person.birthday || '',
        sections,
        counts: {
          total: credits.length,
          available: credits.filter((c) => held.has(`${c.media_type}:${c.id}`)).length
        }
      });
    } catch (err) {
      res.status(502).json({ error: err.message });
    }
  });

  return router;
}

/** The studios behind one title, for the new row on the title page. */
async function titleStudios(mediaType, tmdbId) {
  const { rows } = await pool.query(
    `SELECT s.id, s.name, s.logo_path, s.kind
       FROM title_studios t
       JOIN studios s ON s.id = t.studio_id
      WHERE t.media_type = $1 AND t.tmdb_id = $2
      ORDER BY (t.kind = 'company') DESC, s.name ASC`,
    [mediaType, tmdbId]
  ).catch(() => ({ rows: [] }));
  return rows;
}

module.exports = { studioRouter, peopleRouter, titleStudios, rememberStudio };
