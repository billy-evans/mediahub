'use strict';

/**
 * Letterboxd → TMDB title matching.
 * ============================================================================
 * Letterboxd watchlists are plain lists of titles and years. Turning one into
 * MediaHub rows means finding the right TMDB entry, and doing that badly is how
 * a watchlist ends up full of films nobody asked for.
 *
 * The two failure modes this module exists to prevent:
 *
 *   1. Trusting `results[0]`. TMDB movie search answers "Normal People" with
 *      "Normal Porn for Normal People" and "Chernobyl" with "Mother of
 *      Chernobyl", because the titles those queries refer to are TV series and
 *      a movie-only search has to guess.
 *
 *   2. Substring matching. "Chernobyl" IS a substring of "Mother of Chernobyl",
 *      so a naive `includes()` check happily accepts the wrong film. Every rule
 *      here is designed so that extra words in the candidate never make it a
 *      better match than the exact title.
 *
 * So: exact normalised titles win outright, near-duplicates must also agree on
 * the year, and a caller that gets `null` should skip the entry rather than
 * guess. A missing title is a much smaller problem than a wrong one.
 */

/** Fold the typography that differs between Letterboxd and TMDB. */
function normalizeTitle(value) {
  return String(value == null ? '' : value)
    // "Godzilla × Kong" (Letterboxd) vs "Godzilla x Kong" (TMDB)
    .replace(/×/g, 'x')
    .replace(/&/g, ' and ')
    .normalize('NFKD')
    .replace(/[\u0300-\u036f]/g, '') // strip accents (é → e)
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
}

/** Distinct words that carry meaning; "and"/"the" carry none. */
const STOP_WORDS = new Set(['a', 'an', 'and', 'of', 'the']);
function tokenSet(normalized) {
  const out = new Set();
  for (const word of String(normalized || '').split(' ')) {
    if (word && !STOP_WORDS.has(word)) out.add(word);
  }
  return out;
}

/** Jaccard similarity of the meaningful words (1 when identical). */
function jaccard(a, b) {
  const setA = a instanceof Set ? a : tokenSet(a);
  const setB = b instanceof Set ? b : tokenSet(b);
  if (!setA.size || !setB.size) return 0;
  let shared = 0;
  for (const word of setA) if (setB.has(word)) shared += 1;
  return shared / (setA.size + setB.size - shared);
}

/** Dice coefficient over character bigrams: tolerant of small typos only. */
function diceCoefficient(a, b) {
  const left = String(a || '').replace(/ /g, '');
  const right = String(b || '').replace(/ /g, '');
  if (!left || !right) return 0;
  if (left === right) return 1;
  if (left.length < 2 || right.length < 2) return 0;
  const bigrams = new Map();
  for (let i = 0; i < left.length - 1; i += 1) {
    const gram = left.slice(i, i + 2);
    bigrams.set(gram, (bigrams.get(gram) || 0) + 1);
  }
  let shared = 0;
  for (let i = 0; i < right.length - 1; i += 1) {
    const gram = right.slice(i, i + 2);
    const count = bigrams.get(gram) || 0;
    if (count > 0) {
      bigrams.set(gram, count - 1);
      shared += 1;
    }
  }
  return (2 * shared) / (left.length - 1 + right.length - 1);
}

function yearFactor(queryYear, candidateYear) {
  const q = Number(queryYear);
  const c = Number(candidateYear);
  // Without both years there is nothing to disagree about.
  if (!q || !c) return 0.75;
  const distance = Math.abs(q - c);
  if (distance === 0) return 1;
  if (distance === 1) return 0.85; // festival vs wide release
  if (distance <= 2) return 0.55;
  if (distance <= 5) return 0.4;
  return 0.3;
}

/**
 * Confidence (0 to 1) that `candidateTitle` is the same work as the query.
 * Anything below ACCEPT_THRESHOLD must be treated as "no match".
 */
function scoreCandidate(queryTitle, queryYear, candidateTitle, candidateYear) {
  const q = normalizeTitle(queryTitle);
  const c = normalizeTitle(candidateTitle);
  if (!q || !c) return 0;

  if (q === c) {
    // An exact title is the strongest signal there is, and it has to survive a
    // year disagreement ("Kill Bill: The Whole Bloody Affair" is 2004 on
    // Letterboxd and 2011 on TMDB). Floating-point noise keeps a tie between
    // two identical titles from being a coin flip.
    return 0.8 + 0.2 * yearFactor(queryYear, candidateYear);
  }

  const factor = yearFactor(queryYear, candidateYear);
  // Fuzzy matches are only believable when the years line up; this is what
  // stops "Chernobyl" from drifting onto "Mother of Chernobyl" (1979) or
  // "Normal People" onto "Normal Porn for Normal People".
  if (factor < 0.85) return 0;

  const words = jaccard(q, c);
  if (words >= 0.75) return (0.7 + (words - 0.75) * 1.2) * factor; // 0.70 .. 0.99

  const chars = diceCoefficient(q, c);
  if (chars >= 0.9) return (0.6 + (chars - 0.9) * 3) * factor; // 0.60 .. 0.90

  return 0;
}

const ACCEPT_THRESHOLD = 0.7;

/**
 * How far below the best title score a candidate may sit and still be treated
 * as "the same title". This exists for TMDB duplicates: the Villeneuve film
 * "Enemy" is both id 181886 (2014, 6.7k votes) and id 522815 (2013, 9 votes).
 * Both are spelled "Enemy", so only reputation can tell the real entry apart
 * from the stub — and it must not be allowed to overturn a genuinely
 * better title, which is why the band is narrow and the year factor still
 * counts for more than this.
 */
const TIE_BAND = 0.06;

/**
 * Pick the single best candidate, or null when nothing is convincing.
 *
 * candidates: [{ id, title, titles?, year, mediaType, popularity, vote_count }]
 *
 * `titles` lets a caller pass every name TMDB knows for an entry (the display
 * title plus original_title/original_name). Letterboxd and TMDB genuinely
 * disagree on some films — "Harry Potter and the Philosopher's Stone" is stored
 * in TMDB as "…Sorcerer's Stone" with the Philosopher title kept as the
 * original title — and matching against both is how those resolve exactly
 * instead of by fuzz.
 *
 * Returns the winning candidate plus its `score`, or null.
 */
function pickBestMatch({ queryTitle, queryYear, candidates }) {
  const scored = [];
  for (const candidate of Array.isArray(candidates) ? candidates : []) {
    if (!candidate || candidate.id == null) continue;
    const names = Array.isArray(candidate.titles) && candidate.titles.length
      ? candidate.titles
      : [candidate.title];
    let score = 0;
    for (const name of names) {
      const s = scoreCandidate(queryTitle, queryYear, name, candidate.year);
      if (s > score) score = s;
    }
    if (score > 0) scored.push({ ...candidate, score });
  }
  if (!scored.length) return null;

  const top = Math.max(...scored.map((c) => c.score));
  if (top < ACCEPT_THRESHOLD) return null;

  // Among titles that are effectively identical, the entry with the most votes
  // is the canonical one; a stub duplicate never wins on popularity alone
  // because it is not in the band to begin with.
  const band = scored.filter((c) => c.score >= top - TIE_BAND);
  band.sort((a, b) => {
    const votes = (Number(b.vote_count) || 0) - (Number(a.vote_count) || 0);
    if (votes) return votes;
    const pop = (Number(b.popularity) || 0) - (Number(a.popularity) || 0);
    if (pop) return pop;
    return b.score - a.score;
  });
  return band[0];
}

const NAMED_ENTITIES = {
  amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ',
  hellip: '…', mdash: '—', ndash: '–',
  lsquo: '‘', rsquo: '’', ldquo: '“', rdquo: '”'
};

/**
 * Decode the HTML entities Letterboxd puts in titles.
 *
 * This matters more than it looks: the markup ships `Don&#039;t Worry
 * Darling`, and searching TMDB for the literal string "Don&#039;t Worry
 * Darling" finds nothing. Those titles then vanished from the watchlist
 * silently, which is exactly the kind of "missing/failing to match" report
 * this whole module exists to fix.
 */
function decodeEntities(value) {
  return String(value == null ? '' : value).replace(/&(#x?[0-9a-fA-F]+|[a-zA-Z]+);/g, (whole, code) => {
    if (code[0] === '#') {
      const isHex = code[1] === 'x' || code[1] === 'X';
      const point = parseInt(isHex ? code.slice(2) : code.slice(1), isHex ? 16 : 10);
      return Number.isFinite(point) && point > 0 ? String.fromCodePoint(point) : whole;
    }
    return Object.prototype.hasOwnProperty.call(NAMED_ENTITIES, code) ? NAMED_ENTITIES[code] : whole;
  });
}

/**
 * Pull `{ title, year, slug }` entries out of one Letterboxd list page.
 *
 * Letterboxd has changed this markup before, so both generations are handled:
 * the current `data-item-name="Title (Year)"` on each poster, and the older
 * `data-film-slug` + poster `alt` pairing. Results are deduped because a
 * watchlist can legitimately show the same film twice (different formats).
 */
function parseLetterboxdHtml(html) {
  const source = String(html || '');
  const items = [];

  // Match the whole opening tag, then read the attributes out of it, so the
  // order Letterboxd emits them in never matters.
  const tagRe = /<[^>]*data-item-name="[^"]*"[^>]*>/gi;
  let match;
  while ((match = tagRe.exec(source)) !== null) {
    const tag = match[0];
    const nameMatch = /data-item-name="([^"]+)"/i.exec(tag);
    const slugMatch = /data-item-slug="([^"]+)"/i.exec(tag);
    if (nameMatch) items.push({ raw: nameMatch[1], slug: slugMatch ? slugMatch[1] : null });
  }
  if (!items.length) {
    const altRe = /data-film-slug="([^"]+)"[^>]*>[\s\S]{0,400}?alt="([^"]+)"/gi;
    while ((match = altRe.exec(source)) !== null) {
      items.push({ raw: match[2], slug: match[1] });
    }
  }

  const out = [];
  const seenSlugs = new Set();
  const seenTitles = new Set();
  for (const item of items) {
    const raw = decodeEntities(item.raw).trim();
    if (!raw) continue;
    const yearMatch = raw.match(/^(.*)\s+\((\d{4})\)$/);
    const title = (yearMatch ? yearMatch[1] : raw).trim();
    const year = yearMatch ? yearMatch[2] : '';
    if (!title) continue;
    if (item.slug) {
      if (seenSlugs.has(item.slug)) continue;
      seenSlugs.add(item.slug);
    }
    const key = `${title.toLowerCase()}|${year}`;
    if (seenTitles.has(key)) continue;
    seenTitles.add(key);
    out.push({ title, year, slug: item.slug || null });
  }
  return out;
}

module.exports = {
  normalizeTitle,
  decodeEntities,
  tokenSet,
  jaccard,
  diceCoefficient,
  scoreCandidate,
  pickBestMatch,
  parseLetterboxdHtml,
  ACCEPT_THRESHOLD
};
