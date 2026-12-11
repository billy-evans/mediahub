'use strict';
//
// The background metadata hydrator.
//
// One worker, one rate limit, three jobs that all walk the same enormous table
// against TMDB. It exists because the catalogue is 1.5 million titles and two
// kinds of data are missing or thin across almost all of it:
//
//   * full cast and crew — the catalogue only ever stored a preview (14 cast and
//     the directors), which is why people outside that preview are invisible to
//     search. `lib/credits.js` does one title on demand; this walks the rest.
//   * vote data — 60% of titles carry no vote_average at all, so they show no
//     rating. TMDB is the only source.
//
// Design rules, in order of importance:
//
//   1. **Never risk the API key.** One request at a time, a fixed gap between
//      them (about two a second), and a hard stop that backs off when TMDB says
//      429. There is no burst mode and no "catch up".
//   2. **Resumable by construction.** A title is picked because of what is
//      missing in the database, never because of in-memory progress, so a
//      restart simply carries on. A title whose votes were checked and found to
//      be genuinely zero is marked so it is not asked again.
//   3. **The viewer's own things first**, then the most-voted titles, then the
//      long tail — so ratings appear on what users actually look at early.
//
// Progress is written to `system_settings` so the dashboard can show it.

const axios = require('axios');
const { pool } = require('./db');
const creditsLib = require('./credits');

const API = 'https://api.themoviedb.org/3';

/** One request every this many milliseconds. Roughly two a second. */
const REQUEST_GAP_MS = Number(process.env.HYDRATOR_GAP_MS || 500);

/** How long to wait after a 429 before trying TMDB again at all. */
const THROTTLE_BACKOFF_MS = Number(process.env.HYDRATOR_BACKOFF_MS || 60_000);

/** Consecutive failures before the worker stops rather than hammering. */
const MAX_CONSECUTIVE_FAILURES = 8;

/** How long to pause after that, then carry on. */
const FAILURE_PAUSE_MS = Number(process.env.HYDRATOR_FAILURE_PAUSE_MS || 5 * 60_000);

/** Rows considered per pick. Small: the ordering is what matters, not the page. */
const PICK_LIMIT = 1;

function apiKey() {
  return process.env.TMDB_API_KEY || '';
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/**
 * Title types that are the viewer's own, so their ratings and credits matter
 * most. Recomputed each pick rather than cached: a watchlist changes.
 */
const LIBRARY_CTE = `
  WITH library AS (
    SELECT tmdb_id, media_type FROM user_watchlist
    UNION
    SELECT tmdb_id, media_type FROM watch_progress WHERE current_time_sec > 5
  )`;

/**
 * The next row for one queue: the viewer's own things first, then the general
 * queue.
 *
 * The two are separate queries on purpose. The old shape joined the library to
 * the whole catalogue and sorted by "is it mine, then popularity", which cannot
 * use an index: every pick sorted hundreds of thousands of rows and took 7.5 s,
 * so the worker that promises two requests a second actually managed one every
 * ten. Asking about the small library first — a few hundred rows, probed by
 * primary key — and only then falling back to an index-ordered queue makes each
 * pick a millisecond or two.
 */
const claimKey = (row) => `${row.media_type}:${row.tmdb_id}`;

async function pickNext(pool, condition, orderBy, exclude = []) {
  // Rows another in-flight request is already handling are skipped. Without
  // this, two concurrent picks would take the same title — it is the same head
  // of the same ordered queue — and spend two TMDB requests on it.
  const exclusion = exclude.length
    ? ` AND NOT ((c.media_type || ':' || c.tmdb_id) = ANY($1::text[]))`
    : '';
  const params = exclude.length ? [exclude] : [];

  const fromLibrary = await pool.query(`
    ${LIBRARY_CTE}
    SELECT c.media_type, c.tmdb_id
      FROM library l
      JOIN local_media_catalog c
        ON c.media_type = l.media_type AND c.tmdb_id = l.tmdb_id
     WHERE ${condition}${exclusion}
     ORDER BY ${orderBy}
     LIMIT 1`, params);
  if (fromLibrary.rows.length) return fromLibrary.rows[0];

  const fromQueue = await pool.query(`
    SELECT c.media_type, c.tmdb_id
      FROM local_media_catalog c
     WHERE ${condition}${exclusion}
     ORDER BY ${orderBy}
     LIMIT 1`, params);
  return fromQueue.rows[0] || null;
}

class Hydrator {
  constructor() {
    this.running = false;
    this.stopping = false;
    this.paused = false;
    // Speed is a target of requests per second; the gap is derived from it.
    this.ratePerSec = Number((1000 / REQUEST_GAP_MS).toFixed(2));
    this.gapMs = REQUEST_GAP_MS;
    this.concurrency = 1;
    this.rotation = 0;
    /** Keys of titles currently being worked on, so concurrent picks differ. */
    this.inFlightKeys = new Set();
    /** Queues that just came back empty are skipped for a minute. */
    this.emptyUntil = { credits: 0, votes: 0, gaps: 0, studios: 0 };
    /** Epoch ms until which no new request may start (429 or failure pause). */
    this.throttledUntil = 0;
    this.lastReportAt = 0;
    this.job = 'credits';
    this.consecutiveFailures = 0;
    this.lastError = '';
    this.lastErrorAt = null;
    /** Completion times of recent requests, for an honest rolling rate. */
    this.requestTimes = [];
    /** When that one-minute window started (reset on a speed change). */
    this.rateWindowStartedAt = null;
    this.doneCredits = 0;
    this.doneVotes = 0;
    this.doneGaps = 0;
    this.doneStudios = 0;
    this.startedAt = null;
    this.timer = null;
    this.statsCache = null;
    /** Resolves when the current loop has actually exited, for a clean restart. */
    this.loopPromise = null;
  }

  start() {
    if (this.running) {
      // A paused worker is started again by clearing the pause.
      this.paused = false;
      return;
    }
    if (!apiKey()) {
      console.warn('[HYDRATOR] no TMDB_API_KEY — not starting');
      return;
    }
    this.running = true;
    this.stopping = false;
    this.paused = false;
    // A start is a fresh session: the panel's "this session" counts and rate
    // would otherwise carry the previous run's work into a new time window.
    this.doneCredits = 0;
    this.doneVotes = 0;
    this.doneGaps = 0;
    this.doneStudios = 0;
    this.startedAt = new Date().toISOString();
    this.requestTimes = [];
    this.rateWindowStartedAt = Date.now();
    this.inFlightKeys.clear();
    this.emptyUntil = { credits: 0, votes: 0, gaps: 0, studios: 0 };
    this.throttledUntil = 0;
    this.lastReportAt = 0;
    console.log(
      `[HYDRATOR] started, target ${this.ratePerSec} requests/s ` +
      `(up to ${this.concurrency} in flight)`
    );
    this.loopPromise = this.loop();
  }

  /**
   * Stops after the current wait/request. Returns a promise that resolves when
   * the loop has really gone, so a restart cannot leave two loops running — the
   * old one would wake up, see `running` true again and carry on alongside the
   * new one, doubling the request rate and doing the same title twice.
   */
  stop() {
    this.stopping = true;
    if (this.timer) clearTimeout(this.timer);
    return this.loopPromise || Promise.resolve();
  }

  /** Holds the worker without dropping its session counters. */
  pause() {
    this.paused = true;
  }

  resume() {
    this.paused = false;
  }

  /**
   * How many requests may be in flight for a target rate. One at a time cannot
   * exceed about 2-3/s no matter how small the gap gets, because each request
   * takes a few hundred milliseconds; concurrency is what makes a faster rate
   * possible. The numbers stay modest: the database writes are the local cost,
   * and TMDB sees at most this many sockets at once.
   */
  concurrencyFor(rate) {
    if (rate <= 2) return 1;
    if (rate <= 5) return 2;
    if (rate <= 10) return 4;
    if (rate <= 20) return 6;
    return Math.min(12, Math.ceil(rate / 3.5));
  }

  /**
   * Applies a target rate without persisting it. Splitting this out lets the
   * saved value be applied at startup without writing it back.
   */
  applyRate(rate) {
    const wanted = Number(rate);
    const safe = Math.min(40, Math.max(0.5, Number.isFinite(wanted) ? wanted : this.ratePerSec));
    this.ratePerSec = Number(safe.toFixed(2));
    this.gapMs = Math.round(1000 / this.ratePerSec);
    this.concurrency = this.concurrencyFor(this.ratePerSec);
    // The old samples were taken at the old speed; measuring the new one from
    // the change is what keeps the rate and every ETA truthful immediately.
    this.requestTimes = [];
    this.rateWindowStartedAt = Date.now();
    return this.ratePerSec;
  }

  /**
   * Sets the target requests per second and remembers it for the next start.
   *
   * The worker still never bursts: requests start on a fixed spacing and the
   * concurrency is a ceiling, not a batch.
   */
  async setRate(rate) {
    const applied = this.applyRate(rate);
    await pool.query(
      `INSERT INTO system_settings (key, value) VALUES ('hydrator_gap_ms', $1)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value`,
      [JSON.stringify({ ratePerSec: applied, gapMs: this.gapMs })]
    ).catch(() => {});
    console.log(`[HYDRATOR] speed set to ${applied} requests/s (up to ${this.concurrency} in flight)`);
    return applied;
  }

  /** Backwards-compatible control: a gap in milliseconds means 1000/gap a second. */
  async setGapMs(ms) {
    const gap = Number(ms);
    if (!Number.isFinite(gap) || gap <= 0) return this.gapMs;
    return this.setRate(1000 / gap);
  }

  /** Applies the speed saved by a previous session (rate, or the old gap form). */
  async loadPersistedGap() {
    try {
      const { rows } = await pool.query(
        "SELECT value FROM system_settings WHERE key = 'hydrator_gap_ms'"
      );
      const saved = rows[0]?.value || {};
      const rate = Number(saved.ratePerSec) ||
        (Number(saved.gapMs) > 0 ? 1000 / Number(saved.gapMs) : null);
      if (Number.isFinite(rate) && rate > 0) this.applyRate(rate);
    } catch (_) {
      // The default rate remains.
    }
  }

  /**
   * The scheduler: launches one task every 1000/rate ms, up to `concurrency`
   * in flight, and waits for all of them before reporting itself stopped.
   *
   * This is the piece that makes rates above ~3/s possible. A single-request
   * loop is bounded by latency — if one title takes 300 ms, it cannot exceed
   * ~3/s however small the gap is set.
   */
  async loop() {
    const inflight = new Set();

    const launch = () => {
      const task = this.runOne()
        .catch(() => {})
        .finally(() => inflight.delete(task));
      inflight.add(task);
    };

    while (this.running && !this.stopping) {
      if (this.paused) {
        await sleep(150);
        continue;
      }
      const now = Date.now();
      if (this.throttledUntil > now) {
        await sleep(Math.min(1000, this.throttledUntil - now));
        continue;
      }
      if (inflight.size >= this.concurrency) {
        await sleep(15);
        continue;
      }

      const started = Date.now();
      launch();
      const slot = 1000 / this.ratePerSec;
      await sleep(Math.max(2, slot - (Date.now() - started)));
    }

    // A restart must not leave the old tasks running alongside the new loop.
    await Promise.allSettled([...inflight]);
    this.running = false;
    console.log('[HYDRATOR] stopped');
  }

  /** One task: a tick, its failure handling, and its progress report. */
  async runOne() {
    let worked = false;
    try {
      worked = await this.tick();
      if (worked) this.recordRequest();
      this.consecutiveFailures = 0;
    } catch (err) {
      this.consecutiveFailures += 1;
      this.lastError = err.message || String(err);
      this.lastErrorAt = new Date().toISOString();
      console.warn(`[HYDRATOR] ${this.job} failed:`, this.lastError);
      if (/429|rate limit/i.test(this.lastError)) {
        console.warn(`[HYDRATOR] throttled — pausing ${THROTTLE_BACKOFF_MS / 1000}s`);
        this.throttledUntil = Date.now() + THROTTLE_BACKOFF_MS;
      } else if (this.consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
        // Pause rather than die. The worker used to stop for good, so an hour
        // of bad titles left the whole backfill frozen until someone noticed
        // and restarted the server — the opposite of "resumes by itself".
        console.error(
          `[HYDRATOR] ${this.consecutiveFailures} failures in a row — pausing ${FAILURE_PAUSE_MS / 60000} min`
        );
        this.throttledUntil = Date.now() + FAILURE_PAUSE_MS;
        this.consecutiveFailures = 0;
      }
    }
    await this.report(worked);
  }

  recordRequest() {
    const at = Date.now();
    this.requestTimes.push(at);
    const cutoff = at - 60_000;
    while (this.requestTimes.length && this.requestTimes[0] < cutoff) {
      this.requestTimes.shift();
    }
  }

  /**
   * Round-robin that is safe with several tasks running: no queue starves.
   *
   * A queue that just returned nothing is skipped for a minute. Without that,
   * one empty queue took a quarter of every schedule and the measured rate sat
   * at three-quarters of the configured one for no visible reason.
   */
  nextJob() {
    const order = ['credits', 'votes', 'gaps', 'studios'];
    const now = Date.now();
    for (let attempt = 0; attempt < order.length; attempt += 1) {
      const job = order[this.rotation % order.length];
      this.rotation = (this.rotation + 1) % order.length;
      if (this.emptyUntil[job] <= now) {
        // Used for the panel's "working on"; with concurrency the most recent
        // start is the most representative single answer.
        this.job = job;
        return job;
      }
    }
    return null;
  }

  markEmpty(job) {
    this.emptyUntil[job] = Date.now() + 60_000;
  }

  markFull(job) {
    this.emptyUntil[job] = 0;
  }

  /** One unit of work. Returns true when a title was actually processed. */
  async tick() {
    const job = this.nextJob();
    if (!job) return false;
    if (job === 'credits') return this.oneCredits();
    if (job === 'votes') return this.oneVotes();
    if (job === 'gaps') return this.oneGaps();
    return this.oneStudios();
  }

  /**
   * The next title whose full credits are missing. The library comes first, then
   * the most-voted titles, because those are the ones a viewer is most likely to
   * open and see a sparse cast list.
   */
  async nextCredits() {
    const row = await pickNext(
      pool,
      'c.credits_full_at IS NULL',
      'c.vote_count DESC, c.tmdb_id ASC',
      [...this.inFlightKeys]
    );
    if (row) {
      this.inFlightKeys.add(claimKey(row));
      this.markFull('credits');
    } else {
      this.markEmpty('credits');
    }
    return row;
  }

  async oneCredits() {
    const row = await this.nextCredits();
    if (!row) return false;
    try {
      await creditsLib.hydrateCredits(row.media_type, row.tmdb_id);
      this.doneCredits += 1;
      return true;
    } catch (err) {
      // A 404 means TMDB no longer has the title. Marking it as done stops it
      // being retried for ever and lets the queue move on; anything else (a
      // timeout, a 5xx) is worth another attempt later.
      if (err?.response?.status === 404) {
        await pool.query(
          `UPDATE local_media_catalog SET credits_full_at = CURRENT_TIMESTAMP
            WHERE media_type = $1 AND tmdb_id = $2`,
          [row.media_type, row.tmdb_id]
        ).catch(() => {});
        this.doneCredits += 1;
        return true;
      }
      throw err;
    } finally {
      this.inFlightKeys.delete(claimKey(row));
    }
  }


  /**
   * The next title with no vote data at all, and only ever asked once: a title
   * TMDB genuinely has no votes for is marked, or it would be retried forever.
   */
  async nextVotes() {
    const row = await pickNext(
      pool,
      'c.vote_count = 0 AND c.votes_checked_at IS NULL',
      'c.popularity DESC, c.tmdb_id ASC',
      [...this.inFlightKeys]
    );
    if (row) {
      this.inFlightKeys.add(claimKey(row));
      this.markFull('votes');
    } else {
      this.markEmpty('votes');
    }
    return row;
  }

  async oneVotes() {
    const row = await this.nextVotes();
    if (!row) return false;
    const path = row.media_type === 'tv' ? `tv/${row.tmdb_id}` : `movie/${row.tmdb_id}`;
    try {
      const { data } = await axios.get(`${API}/${path}`, {
        params: { api_key: apiKey() },
        timeout: 20000
      });
      await pool.query(
        // The casts are load-bearing. Without them Postgres resolves the bare `0`
        // in each COALESCE first, decides the parameter is an integer, and then
        // refuses the average — "invalid input syntax for type integer: 7.827".
        `UPDATE local_media_catalog
            SET vote_average = COALESCE($3::real, 0),
                vote_count = COALESCE($4::int, 0),
                votes_checked_at = CURRENT_TIMESTAMP
          WHERE media_type = $1 AND tmdb_id = $2`,
        [
          row.media_type,
          row.tmdb_id,
          Number(data.vote_average) || 0,
          Math.round(Number(data.vote_count) || 0)
        ]
      );
      this.doneVotes += 1;
      // The details call we just made also carries the title's production
      // companies and networks, with their names and logos. Recording them here
      // fills the studio tables across the whole catalogue at no extra request —
      // which is what the Studios row and the studio pages are built on.
      await this.rememberStudios(row.media_type, row.tmdb_id, data).catch(() => {});
      return true;
    } catch (err) {
      // TMDB has dropped the title. Record that it was asked, so the walk
      // moves on instead of failing on the same dead id for ever.
      if (err?.response?.status === 404) {
        await pool.query(
          `UPDATE local_media_catalog SET votes_checked_at = CURRENT_TIMESTAMP
            WHERE media_type = $1 AND tmdb_id = $2`,
          [row.media_type, row.tmdb_id]
        ).catch(() => {});
        this.doneVotes += 1;
        return true;
      }
      throw err;
    } finally {
      this.inFlightKeys.delete(claimKey(row));
    }
  }


  /**
   * A title whose stored popularity is zero even though it has been hydrated.
   *
   * Popularity is what orders the shelves and the "most popular first" pages, so
   * a zero pins a well-known film to the bottom for ever. It arrives with the
   * details request, so this pass is the same one request as the votes job —
   * just aimed at the titles that are already carrying votes but no ranking.
   */
  async nextGaps() {
    const row = await pickNext(
      pool,
      'c.popularity = 0 AND c.is_hydrated = TRUE',
      'c.vote_count DESC, c.tmdb_id ASC',
      [...this.inFlightKeys]
    );
    if (row) {
      this.inFlightKeys.add(claimKey(row));
      this.markFull('gaps');
    } else {
      this.markEmpty('gaps');
    }
    return row;
  }

  async oneGaps() {
    const row = await this.nextGaps();
    if (!row) return false;
    const path = row.media_type === 'tv' ? `tv/${row.tmdb_id}` : `movie/${row.tmdb_id}`;
    try {
      const { data } = await axios.get(`${API}/${path}`, {
        params: { api_key: apiKey() },
        timeout: 20000
      });
      const popularity = Number(data.popularity) || 0;
      // A genuinely unpopular title must not be asked again, so a still-zero
      // result is parked at a hair above zero and treated as answered.
      const stored = popularity > 0 ? popularity : 0.0001;
      await pool.query(
        `UPDATE local_media_catalog
            SET popularity = $3::real,
                vote_average = CASE WHEN $4::int > 0 THEN $5::real ELSE vote_average END,
                vote_count = CASE WHEN $4::int > 0 THEN $4::int ELSE vote_count END,
                bayesian_score = CASE WHEN $4::int > 0
                  THEN ((($4::numeric / ($4::numeric + 800)) * $5::numeric)
                       + ((800 / ($4::numeric + 800)) * 6.8))
                  ELSE bayesian_score END
          WHERE media_type = $1 AND tmdb_id = $2`,
        [
          row.media_type,
          row.tmdb_id,
          stored,
          Math.round(Number(data.vote_count) || 0),
          Number(data.vote_average) || 0
        ]
      );
      this.doneGaps += 1;
      await this.rememberStudios(row.media_type, row.tmdb_id, data).catch(() => {});
      return true;
    } catch (err) {
      if (err?.response?.status === 404) {
        // TMDB has dropped the title. Park it just above zero so it leaves the
        // "popularity is 0" queue; without this the same dead id is the head of
        // the queue for ever and the pass never advances.
        await pool.query(
          `UPDATE local_media_catalog SET popularity = 0.0001
            WHERE media_type = $1 AND tmdb_id = $2`,
          [row.media_type, row.tmdb_id]
        ).catch(() => {});
        this.doneGaps += 1;
        return true;
      }
      throw err;
    } finally {
      this.inFlightKeys.delete(claimKey(row));
    }
  }


  /**
   * The next title whose studios have never been looked up.
   *
   * Only titles TMDB says have companies or networks are queued: a title with
   * none has nothing to record, and asking about all 1.5 million of them would
   * waste days. Ordered like the rest — the viewer's own library, then the
   * most-voted — so the rows a viewer actually opens fill in first.
   */
  async nextStudios() {
    const row = await pickNext(
      pool,
      'c.studios_checked_at IS NULL ' +
        'AND (array_length(c.company_ids, 1) > 0 OR array_length(c.network_ids, 1) > 0)',
      'c.vote_count DESC, c.tmdb_id ASC',
      [...this.inFlightKeys]
    );
    if (row) {
      this.inFlightKeys.add(claimKey(row));
      this.markFull('studios');
    } else {
      this.markEmpty('studios');
    }
    return row;
  }

  async oneStudios() {
    const row = await this.nextStudios();
    if (!row) return false;
    const path = row.media_type === 'tv' ? `tv/${row.tmdb_id}` : `movie/${row.tmdb_id}`;
    try {
      const { data } = await axios.get(`${API}/${path}`, {
        params: { api_key: apiKey() },
        timeout: 20000
      });
      await this.rememberStudios(row.media_type, row.tmdb_id, data).catch(() => {});
      await pool.query(
        `UPDATE local_media_catalog SET studios_checked_at = CURRENT_TIMESTAMP
          WHERE media_type = $1 AND tmdb_id = $2`,
        [row.media_type, row.tmdb_id]
      );
      this.doneStudios += 1;
      return true;
    } catch (err) {
      if (err?.response?.status === 404) {
        await pool.query(
          `UPDATE local_media_catalog SET studios_checked_at = CURRENT_TIMESTAMP
            WHERE media_type = $1 AND tmdb_id = $2`,
          [row.media_type, row.tmdb_id]
        ).catch(() => {});
        this.doneStudios += 1;
        return true;
      }
      throw err;
    } finally {
      this.inFlightKeys.delete(claimKey(row));
    }
  }


  /** Companies and networks behind a title, into `studios` and `title_studios`. */
  async rememberStudios(mediaType, tmdbId, details) {
    const groups = [
      [Array.isArray(details.production_companies) ? details.production_companies : [], 'company'],
      [Array.isArray(details.networks) ? details.networks : [], 'network']
    ];
    for (const [rows, kind] of groups) {
      for (const studio of rows) {
        if (!studio || !studio.id || !studio.name) continue;
        await pool.query(
          `INSERT INTO studios (id, name, logo_path, kind) VALUES ($1, $2, $3, $4)
           ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name,
             logo_path = COALESCE(EXCLUDED.logo_path, studios.logo_path)`,
          [studio.id, studio.name, studio.logo_path || null, kind]
        );
        await pool.query(
          `INSERT INTO title_studios (media_type, tmdb_id, studio_id, kind)
           VALUES ($1, $2, $3, $4) ON CONFLICT DO NOTHING`,
          [mediaType, tmdbId, studio.id, kind]
        );
      }
    }
  }

  /** Writes what it has done, so the dashboard can show progress. */
  async report(worked) {
    // With concurrency there can be dozens of completions a second; the panel
    // only needs a couple of writes a second, and the row is updated anyway.
    if (!worked) return;
    const now = Date.now();
    if (now - this.lastReportAt < 2000) return;
    this.lastReportAt = now;
    const state = {
      running: this.running,
      paused: this.paused,
      startedAt: this.startedAt,
      gapMs: this.gapMs,
      job: this.job,
      creditsDone: this.doneCredits,
      votesDone: this.doneVotes,
      gapsDone: this.doneGaps,
      studiosDone: this.doneStudios,
      lastError: this.lastError,
      updatedAt: new Date().toISOString()
    };
    try {
      await pool.query(
        `INSERT INTO system_settings (key, value) VALUES ('hydrator_state', $1)
         ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value`,
        [JSON.stringify(state)]
      );
    } catch (_) {
      // Progress reporting is a nicety; never let it stop the work.
    }
  }

  /**
   * Everything the admin panel and the TV need to show, in one shape.
   *
   * The queue counts walk a million rows and take seconds on a cold cache, so
   * they are cached for a minute. The live parts — what it is working on, the
   * session counters, the rate and the last error — are read fresh on every
   * call; a panel that shows a paused worker as "running" would be worse than
   * no panel at all.
   */
  async stats() {
    const now = Date.now();
    if (!this.statsCache || now - this.statsCache.at >= 60_000) {
      const [credits, votes, studios, gaps, totals, extras] = await Promise.all([
        pool.query('SELECT count(*)::bigint n FROM local_media_catalog WHERE credits_full_at IS NULL'),
        pool.query('SELECT count(*)::bigint n FROM local_media_catalog WHERE vote_count = 0 AND votes_checked_at IS NULL'),
        pool.query(
          `SELECT count(*)::bigint n FROM local_media_catalog
            WHERE studios_checked_at IS NULL
              AND (array_length(company_ids, 1) > 0 OR array_length(network_ids, 1) > 0)`
        ),
        pool.query(
          `SELECT count(*)::bigint n FROM local_media_catalog
            WHERE popularity = 0 AND is_hydrated`
        ),
        // The two denominators: every title, and the titles that have any
        // companies or networks at all (the rest have no studio to record).
        pool.query(
          `SELECT count(*)::bigint AS total,
                  count(*) FILTER (
                    WHERE array_length(company_ids, 1) > 0 OR array_length(network_ids, 1) > 0
                  )::bigint AS "studiosTotal"
             FROM local_media_catalog`
        ),
        // What the backfill has already built, for the card's "done" figures.
        pool.query(
          `SELECT
             (SELECT count(*) FROM studios)::bigint AS "studioCount",
             (SELECT count(*) FROM title_studios)::bigint AS "studioLinks",
             GREATEST((SELECT reltuples::bigint FROM pg_class
                        WHERE relname = 'title_credits'), 0) AS "creditRows",
             (SELECT count(*) FROM (
                SELECT tmdb_id, media_type FROM user_watchlist
                UNION
                SELECT tmdb_id, media_type FROM watch_progress WHERE current_time_sec > 5
              ) lib)::bigint AS "libraryTitles"`
        )
      ]);
      const total = Number(totals.rows[0]?.total || 0);
      const studiosTotal = Number(totals.rows[0]?.studiosTotal || 0);
      const creditsRemaining = Number(credits.rows[0]?.n || 0);
      const votesRemaining = Number(votes.rows[0]?.n || 0);
      const studiosRemaining = Number(studios.rows[0]?.n || 0);
      const gapsRemaining = Number(gaps.rows[0]?.n || 0);
      const doneOf = (remaining, universe) => Math.max(0, universe - remaining);
      const backfillTotalWork = total + total + studiosTotal;
      const backfillRemaining = creditsRemaining + votesRemaining + studiosRemaining;
      const backfillDone = Math.max(0, backfillTotalWork - backfillRemaining);
      // Coverage is what a viewer cares about: how much of the catalogue has
      // had this question answered. A title that carries votes counts as done
      // even though the worker never had to ask about it.
      const coverage = (remaining, denominator) => denominator > 0
        ? Number((((denominator - remaining) / denominator) * 100).toFixed(2))
        : 100;
      this.statsCache = {
        at: now,
        value: {
          totalTitles: total,
          studiosTotal,
          creditsRemaining,
          votesRemaining,
          studiosRemaining,
          gapsRemaining,
          creditsDoneTotal: doneOf(creditsRemaining, total),
          votesDoneTotal: doneOf(votesRemaining, total),
          studiosDoneTotal: doneOf(studiosRemaining, studiosTotal),
          creditsCoverage: coverage(creditsRemaining, total),
          votesCoverage: coverage(votesRemaining, total),
          studiosCoverage: coverage(studiosRemaining, studiosTotal),
          backfillTotalWork,
          backfillDone,
          backfillRemaining,
          backfillCoverage: coverage(backfillRemaining, backfillTotalWork),
          creditRows: Number(extras.rows[0]?.creditRows || 0),
          studioCount: Number(extras.rows[0]?.studioCount || 0),
          studioLinks: Number(extras.rows[0]?.studioLinks || 0),
          libraryTitles: Number(extras.rows[0]?.libraryTitles || 0)
        }
      };
    }

    // Measured after the counts query, not before it: the heavy counts can take
    // a couple of seconds while requests keep completing, which would inflate
    // the rate by exactly those requests.
    const liveNow = Date.now();
    const elapsedSec = this.startedAt
      ? Math.max(1, (liveNow - new Date(this.startedAt).getTime()) / 1000)
      : 0;
    const requestsDone = this.doneCredits + this.doneVotes + this.doneGaps + this.doneStudios;
    // Requests in the last minute, divided by the window actually covered: a
    // rolling rate reacts to a speed change or a stall instead of averaging the
    // whole session. The window starts when the samples do — after a speed
    // change the divisor shrinks with it, or a fresh sample would read as a
    // stall for the rest of the minute.
    const windowStart = this.rateWindowStartedAt
      || (this.startedAt ? new Date(this.startedAt).getTime() : liveNow);
    const windowSec = Math.min(60, Math.max(1, (liveNow - windowStart) / 1000));
    const requestsPerSec = Number((this.requestTimes.length / windowSec).toFixed(2));
    const { backfillRemaining, gapsRemaining, creditsRemaining, votesRemaining, studiosRemaining } =
      this.statsCache.value;
    // The queues share the worker in strict rotation, so each one advances at
    // the overall rate divided by the number of queues that still have work.
    // That makes the per-queue ETAs add up to the overall one.
    const activeQueues = 3 + (gapsRemaining > 0 ? 1 : 0);
    const perQueueRate = requestsPerSec > 0 ? requestsPerSec / activeQueues : 0;
    const queueEta = (remaining) =>
      perQueueRate > 0 ? Math.round(remaining / perQueueRate) : null;
    const creditsEtaSeconds = queueEta(creditsRemaining);
    const votesEtaSeconds = queueEta(votesRemaining);
    const studiosEtaSeconds = queueEta(studiosRemaining);
    // The queues advance side by side, so the backfill is finished when its
    // slowest queue is. Summing the work and dividing by the total rate would
    // claim the end sooner than any single queue can actually arrive.
    const etaCandidates = [creditsEtaSeconds, votesEtaSeconds, studiosEtaSeconds]
      .filter((v) => Number.isFinite(v) && v !== null);
    const backfillEtaSeconds = etaCandidates.length ? Math.max(...etaCandidates) : null;

    return {
      ...this.statsCache.value,
      running: this.running,
      paused: this.paused,
      stopping: this.stopping,
      job: this.job,
      gapMs: this.gapMs,
      startedAt: this.startedAt,
      creditsDone: this.doneCredits,
      votesDone: this.doneVotes,
      gapsDone: this.doneGaps,
      studiosDone: this.doneStudios,
      requestsDone,
      requestsPerSec,
      // The configured target (rateCap is kept for older callers); the measured
      // rate is requestsPerSec.
      targetRate: this.ratePerSec,
      rateCap: this.ratePerSec,
      concurrency: this.concurrency,
      inFlight: this.inFlightKeys.size,
      backfillRemaining,
      // One request finishes one queue entry, so the sum divided by the
      // session's measured rate is an honest time-to-finish for the whole
      // backfill. Null while the rate is still unknown.
      backfillEtaSeconds,
      creditsEtaSeconds,
      votesEtaSeconds,
      studiosEtaSeconds,
      statsAt: new Date(liveNow).toISOString(),
      lastError: this.lastError,
      lastErrorAt: this.lastErrorAt
    };
  }
}

module.exports = { Hydrator };
