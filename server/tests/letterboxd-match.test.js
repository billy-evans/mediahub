'use strict';

/**
 * Letterboxd → TMDB matching tests.
 * Run: node tests/letterboxd-match.test.js
 *
 * The "wrong match" fixtures are real TMDB answers for real Letterboxd titles
 * (taken from a live watchlist); every one of them was previously accepted by
 * the sync's blind `results[0]` lookup.
 */

const assert = require('node:assert');
const {
  normalizeTitle,
  scoreCandidate,
  pickBestMatch,
  parseLetterboxdHtml,
  jaccard,
  ACCEPT_THRESHOLD
} = require('../lib/letterboxd-match');

const results = [];
function check(name, fn) {
  try {
    fn();
    results.push({ name, ok: true });
  } catch (err) {
    results.push({ name, ok: false, error: err.message });
  }
}

const accepts = (queryTitle, queryYear, candTitle, candYear) =>
  scoreCandidate(queryTitle, queryYear, candTitle, candYear) >= ACCEPT_THRESHOLD;
const rejects = (queryTitle, queryYear, candTitle, candYear) =>
  scoreCandidate(queryTitle, queryYear, candTitle, candYear) < ACCEPT_THRESHOLD;

// ------------------------------------------------------------------ normalisation
check('normalises × to x so "Godzilla × Kong" matches TMDB spelling', () => {
  assert.strictEqual(normalizeTitle('Godzilla × Kong: The New Empire'), normalizeTitle('Godzilla x Kong: The New Empire'));
});
check('normalises ampersands, accents and punctuation', () => {
  assert.strictEqual(normalizeTitle('Amélie & Co.'), normalizeTitle('amelie and co'));
  assert.strictEqual(normalizeTitle('Spider-Man: No Way Home'), 'spider man no way home');
});

// ------------------------------------------------------------------ exact titles
check('accepts an exact title with an exact year', () => {
  assert.ok(accepts('Casablanca', '1942', 'Casablanca', '1942'));
});
check('accepts an exact title when the years disagree (release vs festival date)', () => {
  // Kill Bill: The Whole Bloody Affair — 2004 on Letterboxd, 2011 on TMDB.
  assert.ok(accepts('Kill Bill: The Whole Bloody Affair', '2004', 'Kill Bill: The Whole Bloody Affair', '2011'));
  // The Gentlemen — 2019 on Letterboxd, 2020 on TMDB.
  assert.ok(accepts('The Gentlemen', '2019', 'The Gentlemen', '2020'));
  // Enemy — 2013 vs 2014.
  assert.ok(accepts('Enemy', '2013', 'Enemy', '2014'));
});
check('accepts the Godzilla spelling difference', () => {
  assert.ok(accepts('Godzilla × Kong: The New Empire', '2024', 'Godzilla x Kong: The New Empire', '2024'));
});

// ------------------------------------------------------------------ the real wrong matches
check('rejects "Normal People" → "Normal Porn for Normal People"', () => {
  assert.ok(rejects('Normal People', '2020', 'Normal Porn for Normal People', '2020'));
});
check('rejects "Normal People" → "Older Normal People"', () => {
  assert.ok(rejects('Normal People', '2020', 'Older Normal People', '2020'));
});
check('rejects "Chernobyl" → "Mother of Chernobyl"', () => {
  assert.ok(rejects('Chernobyl', '2019', 'Mother of Chernobyl', '2019'));
});
check('rejects "Chernobyl" → "Chernobyl: Zone of Exclusion"', () => {
  assert.ok(rejects('Chernobyl', '2019', 'Chernobyl: Zone of Exclusion', '2019'));
});
check('rejects "The Penguin" → "The Penguin Lessons"', () => {
  assert.ok(rejects('The Penguin', '2024', 'The Penguin Lessons', '2025'));
});
check('never accepts on a bare substring', () => {
  assert.ok(rejects('Alien', '1979', 'Alien vs. Predator', '2004'));
  assert.ok(rejects('It', '2017', 'It Comes at Night', '2017'));
});

// ------------------------------------------------------------------ subtitles and articles
check('a different subtitle for a different film is rejected', () => {
  // "Dune" and "Dune: Part Two" are separate works released three years apart.
  assert.ok(rejects('Dune', '2021', 'Dune: Part Two', '2024'));
});
check('matches on the original title when the display title differs', () => {
  const best = pickBestMatch({
    queryTitle: "Harry Potter and the Philosopher's Stone",
    queryYear: '2001',
    candidates: [{
      id: 671,
      title: "Harry Potter and the Sorcerer's Stone",
      titles: ["Harry Potter and the Sorcerer's Stone", "Harry Potter and the Philosopher's Stone"],
      year: '2001',
      mediaType: 'movie'
    }]
  });
  assert.ok(best, 'original title should match');
  assert.strictEqual(best.id, 671);
});
check('ignores leading articles', () => {
  assert.ok(jaccard(normalizeTitle('The Matrix'), normalizeTitle('Matrix')) >= 0.99);
  assert.ok(accepts('The Matrix', '1999', 'The Matrix', '1999'));
});
check('tolerates a small typo when the year agrees', () => {
  assert.ok(accepts('Schindlers List', '1993', 'Schindler\u2019s List', '1993'));
});

// ------------------------------------------------------------------ picking the best candidate
check('movie search alone yields no match, forcing a TV lookup', () => {
  const movieOnly = pickBestMatch({
    queryTitle: 'Normal People',
    queryYear: '2020',
    candidates: [
      { id: 965982, title: 'Normal Porn for Normal People', year: '2020', mediaType: 'movie', popularity: 12 },
      { id: 1286673, title: 'Older Normal People', year: '2020', mediaType: 'movie', popularity: 3 }
    ]
  });
  assert.strictEqual(movieOnly, null, 'must not fall back to a wrong movie');
});

check('prefers the TV entry when that is the real title', () => {
  const best = pickBestMatch({
    queryTitle: 'Normal People',
    queryYear: '2020',
    candidates: [
      { id: 965982, title: 'Normal Porn for Normal People', year: '2020', mediaType: 'movie', popularity: 12 },
      { id: 71448, title: 'Normal People', year: '2020', mediaType: 'tv', popularity: 40 }
    ]
  });
  assert.ok(best, 'expected the TV series to match');
  assert.strictEqual(best.id, 71448);
  assert.strictEqual(best.mediaType, 'tv');
});

check('prefers the exact year over a more popular wrong-year candidate', () => {
  const best = pickBestMatch({
    queryTitle: 'Fargo',
    queryYear: '1996',
    candidates: [
      { id: 275, title: 'Fargo', year: '1996', mediaType: 'movie', popularity: 20, vote_count: 8000 },
      { id: 60622, title: 'Fargo', year: '2014', mediaType: 'tv', popularity: 900, vote_count: 2500 }
    ]
  });
  assert.ok(best);
  assert.strictEqual(best.id, 275, 'popularity must not beat the year match');
});

check('picks the canonical entry over a TMDB stub duplicate', () => {
  // Real TMDB duplication: "Enemy" exists twice, the stub has 9 votes.
  const best = pickBestMatch({
    queryTitle: 'Enemy',
    queryYear: '2013',
    candidates: [
      { id: 522815, title: 'Enemy', year: '2013', mediaType: 'movie', popularity: 0.35, vote_count: 9 },
      { id: 181886, title: 'Enemy', year: '2014', mediaType: 'movie', popularity: 5.55, vote_count: 6707 }
    ]
  });
  assert.ok(best);
  assert.strictEqual(best.id, 181886, 'the well-voted entry should win');
});

check('high popularity never rescues a weak title', () => {
  const best = pickBestMatch({
    queryTitle: 'Chernobyl',
    queryYear: '2019',
    candidates: [
      { id: 608558, title: 'Mother of Chernobyl', year: '2019', mediaType: 'movie', popularity: 100000 },
      { id: 87108, title: 'Chernobyl', year: '2019', mediaType: 'tv', popularity: 55 }
    ]
  });
  assert.ok(best);
  assert.strictEqual(best.id, 87108);
});

check('returns null instead of guessing when nothing fits', () => {
  assert.strictEqual(
    pickBestMatch({
      queryTitle: 'Every Living Breathing Moment',
      queryYear: '2025',
      candidates: []
    }),
    null
  );
});

check('ignores malformed candidates', () => {
  const best = pickBestMatch({
    queryTitle: 'Wicked',
    queryYear: '2024',
    candidates: [null, { title: 'No id' }, { id: 402431, title: 'Wicked', year: '2024', mediaType: 'movie' }]
  });
  assert.ok(best);
  assert.strictEqual(best.id, 402431);
});

// ------------------------------------------------------------------ list parsing
check('parses the current Letterboxd watchlist markup with years', () => {
  const html = `
    <ul class="poster-list">
      <li><div class="film-poster" data-item-slug="moonlight-2016" data-item-name="Moonlight (2016)" data-item-link="/film/moonlight-2016/"></div></li>
      <li><div class="film-poster" data-item-slug="rocky-v" data-item-name="Rocky V (1990)"></div></li>
      <li><div class="film-poster" data-item-slug="first-man" data-item-name="First Man (2018)"></div></li>
    </ul>`;
  const films = parseLetterboxdHtml(html);
  assert.deepStrictEqual(films.map(f => `${f.title}|${f.year}`), ['Moonlight|2016', 'Rocky V|1990', 'First Man|2018']);
  assert.strictEqual(films[0].slug, 'moonlight-2016');
});

check('parses the legacy data-film-slug + alt markup', () => {
  const html = `<div data-film-slug="moonlight-2016"><img alt="Moonlight" /></div>
                <div data-film-slug="wicked-2024"><img alt="Wicked" /></div>`;
  const films = parseLetterboxdHtml(html);
  assert.deepStrictEqual(films.map(f => f.title), ['Moonlight', 'Wicked']);
  assert.strictEqual(films[0].year, '', 'legacy markup carries no year');
});

check('keeps duplicate titles in different years but drops exact repeats', () => {
  const html = `
    <div data-item-slug="dune-2021" data-item-name="Dune (2021)"></div>
    <div data-item-slug="dune-2021" data-item-name="Dune (2021)"></div>
    <div data-item-slug="dune-1984" data-item-name="Dune (1984)"></div>`;
  const films = parseLetterboxdHtml(html);
  assert.deepStrictEqual(films.map(f => f.year), ['2021', '1984']);
});

check('decodes HTML entities in titles', () => {
  const html = `
    <div data-item-slug="dont-worry-darling-2022" data-item-name="Don&#039;t Worry Darling (2022)"></div>
    <div data-item-slug="angels-demons-2009" data-item-name="Angels &amp; Demons (2009)"></div>
    <div data-item-slug="monty-pythons-the-meaning-of-life-1983" data-item-name="Monty Python&#x27;s The Meaning of Life (1983)"></div>`;
  const films = parseLetterboxdHtml(html);
  assert.deepStrictEqual(films.map(f => f.title), [
    "Don't Worry Darling",
    'Angels & Demons',
    "Monty Python's The Meaning of Life"
  ]);
  // The whole point: the decoded title is what gets searched on TMDB.
  assert.strictEqual(films[0].year, '2022');
});

check('handles an empty or unrecognised page', () => {
  assert.deepStrictEqual(parseLetterboxdHtml(''), []);
  assert.deepStrictEqual(parseLetterboxdHtml('<html><body>Nothing here</body></html>'), []);
});

// ------------------------------------------------------------------ report
let failed = 0;
for (const r of results) {
  if (r.ok) console.log(`PASS  ${r.name}`);
  else { failed += 1; console.log(`FAIL  ${r.name}\n      ${r.error}`); }
}
console.log(`\n${results.length - failed}/${results.length} passed`);
process.exit(failed ? 1 : 0);
