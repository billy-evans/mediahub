/* ==============================================================================
 * MEDIAHUB ROW CONFIGURATION GUIDE (public/rows.js)
 * ==============================================================================
 *
 * This file is the single source of truth for your Discovery Homepage.
 * Add, remove, reorder, or customise objects inside ROW_DEFINITIONS below.
 * Zero HTML or DOM code is needed here — public/discovery-engine.js reads this
 * list automatically and builds the entire interface on boot.
 *
 * ------------------------------------------------------------------------------
 * 1. OFFICIAL TMDB API & ID DIRECTORIES (FOR BUILDING CUSTOM ENDPOINTS)
 * ------------------------------------------------------------------------------
 * - Full Movie Discover Parameters:
 *   https://developer.themoviedb.org/reference/discover-movie
 * - Full TV Discover Parameters:
 *   https://developer.themoviedb.org/reference/discover-tv
 * - Official Movie Genre IDs:
 *   https://developer.themoviedb.org/reference/genre-movie-list
 * - Official TV Genre IDs:
 *   https://developer.themoviedb.org/reference/genre-tv-list
 * - Find Company / Studio IDs (Look at the number in the URL on TMDB):
 *   https://www.themoviedb.org/company (e.g. Marvel=420, A24=41077, Warner=174, HBO=3268)
 * - Find Person (Director / Actor) IDs (Look at the number in the URL on TMDB):
 *   https://www.themoviedb.org/person (e.g. Christopher Nolan=525, Tarantino=138, Fincher=7467)
 * - Find Keyword IDs:
 *   https://www.themoviedb.org/keyword (e.g. Time Travel=4379, Cyberpunk=12190, Dystopia=4565)
 * - Find Watch Provider IDs:
 *   https://developer.themoviedb.org/reference/watch-providers-movie-list
 *
 * ------------------------------------------------------------------------------
 * 2. ROW TYPES (type)
 * ------------------------------------------------------------------------------
 *   'local-progress'       : Continue Watching rail synced with PostgreSQL.
 *   'local-watchlist'      : Personal Watchlist rail (includes Letterboxd syncs).
 *   'algo-recommendations' : Broad "Recommended For You" rail weighted by vote count.
 *   'tmdb-feed'            : Standard TMDB query using any `endpoint` string.
 *   'collection-curated'   : Interactive row with a header dropdown to switch `collections`.
 *
 * ------------------------------------------------------------------------------
 * 3. COMMON GENRE IDs QUICK REFERENCE
 * ------------------------------------------------------------------------------
 *   MOVIE GENRES:
 *     Action: 28       | Adventure: 12    | Animation: 16    | Comedy: 35
 *     Crime: 80        | Documentary: 99  | Drama: 18        | Family: 10751
 *     Fantasy: 14      | History: 36      | Horror: 27       | Music: 10402
 *     Mystery: 9648    | Romance: 10749   | Sci-Fi: 878      | Thriller: 53
 *     War: 10752       | Western: 37
 *
 *   TV GENRES:
 *     Action & Adv: 10759 | Animation: 16 | Comedy: 35       | Crime: 80
 *     Documentary: 99     | Drama: 18     | Mystery: 9648    | Sci-Fi & Fantasy: 10765
 *
 *   COMBINING GENRES IN ENDPOINTS:
 *     Comma (,) = AND  -> with_genres=28,878 (Must be BOTH Action AND Sci-Fi)
 *     Pipe  (|) = OR   -> with_genres=28|878 (Either Action OR Sci-Fi)
 *
 * ------------------------------------------------------------------------------
 * 4. USEFUL TMDB ENDPOINT QUERY PARAMETERS
 * ------------------------------------------------------------------------------
 *   sort_by=vote_count.desc            (Prioritises universally known, high-vote titles)
 *   sort_by=popularity.desc            (Current global traction)
 *   sort_by=primary_release_date.desc  (Newest films first)
 *   vote_count.gte=1500                (Minimum vote count floor on TMDB side)
 *   vote_count.lte=5000                (Maximum vote count ceiling)
 *   vote_average.gte=7.2               (Minimum raw TMDB rating)
 *   primary_release_date.gte=1990-01-01(Released on or after date)
 *   primary_release_date.lte=1999-12-31(Released on or before date)
 *   with_original_language=en          (ISO 639-1 language code: en, ko, ja, fr, es)
 *   with_runtime.gte=90                (Minimum runtime in minutes)
 *   with_runtime.lte=130               (Maximum runtime in minutes)
 *   with_companies=420                 (Studio ID)
 *   with_crew=525                      (Director / Writer ID)
 *   with_cast=6193                     (Actor ID)
 *   with_keywords=4379                 (Keyword ID)
 *   without_genres=10749               (Exclude specific genres)
 *
 * ------------------------------------------------------------------------------
 * 5. BUILT-IN ALGORITHMS & PROCESSORS (processor)
 *    Defined in public/discovery-engine.js (you can also write your own there!)
 * ------------------------------------------------------------------------------
 *   'applyBayesianSort'  : Calculates true IMDB-style Bayesian Weighted Rating (WR)
 *                          so 1-vote 10.0 titles are penalised and high-vote classics win.
 *   'prioritiseVoteCount': Strictly sorts by total vote_count descending, breaking ties
 *                          with Bayesian Weighted Rating.
 *   'acclaimedBalanced'  : Balances high vote count with high critical rating (7.3+ floor).
 *   'velocitySort'       : Highlights recent releases accumulating votes rapidly.
 *   'shuffleRandom'      : Randomly shuffles the valid results on every page load.
 *
 * ------------------------------------------------------------------------------
 * 6. OPTIONAL ROW RESTRICTIONS & UI OVERRIDES
 * ------------------------------------------------------------------------------
 *   mediaType     : 'movie' | 'tv'        (Forces card badge & modal type if TMDB omits it)
 *   releaseStatus : 'in_cinemas' | 'upcoming' | 'new_release' | 'released'
 *                                         (Filters row by theatrical/release window)
 *   minVotes      : 1000                  (Client-side hard floor: drops anything with fewer votes)
 *   maxVotes      : 25000                 (Client-side hard ceiling)
 *   minRating     : 7.0                   (Client-side hard floor for weighted rating)
 *   excludeGenres : [10749, 10402]        (Array of genre IDs to strip out)
 *   limit         : 20                    (Max number of cards to render in the row)
 *   cardSize      : 'small' | 'medium' | 'large'  (Controls poster width scaling)
 *   showRankings  : true | false          (Overlays sleek 1-10 rank badges on cards)
 *   hideTitles    : true | false          (Poster-only minimalist view)
 *   viewAllLink   : '/search.html?...'    (Adds a "View All" link in the row header)
 * ============================================================================== */

const ROW_DEFINITIONS = [
  {
    id: 'continue-watching',
    title: 'Continue Watching',
    type: 'local-progress',
    cardSize: 'medium'
  },
  {
    id: 'watchlist',
    title: 'My Watchlist',
    type: 'local-watchlist',
    cardSize: 'medium'
  },
  {
    id: 'for-you',
    title: 'Recommended For You',
    type: 'algo-recommendations',
    processor: 'applyBayesianSort',
    limit: 40
  },

  /* ---- Daily curated filmophile rows (03:30 cache, /api/discovery/rows) ---- */
  {
    id: 'trending-weighted',
    title: 'Trending Now',
    type: 'curated',
    feedKey: 'trending',
    cardSize: 'medium',
    showRankings: true,
    limit: 40
  },
  {
    id: 'in-cinemas-now',
    title: 'In Cinemas & Recent Releases',
    type: 'curated',
    feedKey: 'new_releases',
    limit: 40
  },
  {
    id: 'most-voted-all-time',
    title: 'All-Time Box Office Giants',
    type: 'curated',
    feedKey: 'box_office_giants',
    limit: 40
  },
  {
    id: 'top-blockbusters',
    title: 'Critically Acclaimed Masterpieces',
    type: 'curated',
    feedKey: 'acclaimed',
    limit: 40
  },
  {
    id: 'underrated-high-vote',
    title: 'Cult Classics & Overlooked Hits',
    type: 'curated',
    feedKey: 'cult_classics',
    limit: 40
  },
  {
    id: 'acclaimed-tv',
    title: 'Essential Prestige Television',
    type: 'curated',
    feedKey: 'essential_tv',
    limit: 40
  },

  /* ---- Director spotlights ---- */
  {
    id: 'spotlight-nolan',
    title: 'Christopher Nolan',
    type: 'curated',
    feedKey: 'nolan',
    cardSize: 'medium',
    limit: 40
  },
  {
    id: 'spotlight-tarantino',
    title: 'Quentin Tarantino',
    type: 'curated',
    feedKey: 'tarantino',
    limit: 40
  },
  {
    id: 'spotlight-villeneuve',
    title: 'Denis Villeneuve',
    type: 'curated',
    feedKey: 'villeneuve',
    limit: 40
  },
  {
    id: 'spotlight-fincher',
    title: 'David Fincher',
    type: 'curated',
    feedKey: 'fincher',
    limit: 40
  },
  {
    id: 'spotlight-scorsese',
    title: 'Martin Scorsese',
    type: 'curated',
    feedKey: 'scorsese',
    limit: 40
  },

  /* ---- Studio / network spotlights ---- */
  {
    id: 'spotlight-mcu',
    title: 'Marvel Cinematic Universe',
    type: 'curated',
    feedKey: 'mcu',
    limit: 40
  },
  {
    id: 'spotlight-a24',
    title: 'A24 Collection',
    type: 'curated',
    feedKey: 'a24',
    limit: 40
  },
  {
    id: 'spotlight-hbo',
    title: 'HBO Prestige Collection',
    type: 'curated',
    feedKey: 'hbo',
    limit: 40
  },

  /* ---- Genre deep-dives ---- */
  {
    id: 'genre-scifi',
    title: 'Sci-Fi & Cyberpunk',
    type: 'curated',
    feedKey: 'scifi',
    limit: 40
  },
  {
    id: 'genre-crime-thriller',
    title: 'Crime & Neo-Noir',
    type: 'curated',
    feedKey: 'crime',
    limit: 40
  },
  {
    id: 'genre-action',
    title: 'High-Octane Action',
    type: 'curated',
    feedKey: 'action',
    limit: 40
  },
  {
    id: 'genre-comedy',
    title: 'Sharp Comedy',
    type: 'curated',
    feedKey: 'comedy',
    limit: 40
  },
  {
    id: 'genre-horror',
    title: 'Elevated Horror & Thriller',
    type: 'curated',
    feedKey: 'horror',
    limit: 40
  }
];

window.ROW_DEFINITIONS = ROW_DEFINITIONS;
