package local.mediahub.tv.ui

import android.app.Application
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import coil.imageLoader
import local.mediahub.tv.core.ApiException
import local.mediahub.tv.core.AppContainer
import local.mediahub.tv.core.DeleteDownloadResponseDto
import local.mediahub.tv.core.DownloadSpecsResponseDto
import local.mediahub.tv.core.MeResponse
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.ProfileDto
import local.mediahub.tv.core.ProfilesResponse
import local.mediahub.tv.core.RowDto
import local.mediahub.tv.core.SharedQueueItemDto
import local.mediahub.tv.core.TvControlClient
import local.mediahub.tv.core.TvDesignConfigDto
import local.mediahub.tv.ui.components.ToastState
import local.mediahub.tv.ui.components.BackdropTargetHeight
import local.mediahub.tv.ui.components.BackdropTargetWidth
import local.mediahub.tv.ui.components.HeroTargetHeight
import local.mediahub.tv.ui.components.HeroTargetWidth
import local.mediahub.tv.ui.components.LogoBitmapCache
import local.mediahub.tv.ui.components.detailLogoDrawSize
import local.mediahub.tv.ui.components.logoDrawSize
import local.mediahub.tv.ui.components.prefetchArtwork

/** Title details fetched at once while warming a shelf. */
private const val HoverConcurrency = 4

/**
 * The size asked of the artwork CDN for a landscape still.
 *
 * The wide tile on a shelf is 600 px and the billboard is 1920 px, so this one
 * request has to satisfy both; anything smaller than the billboard is upscaled
 * before it is drawn (see docs/DEVICE.md).
 */
// The Home billboard draws the same TMDB size the shelf card's landscape still
// draws (w1280), so the card's whole-row prefetch already put these bytes on
// disk and the billboard only pays its own decode. `original` would be a
// separate, much heavier fetch for no visible gain on a 1920px surface.
private const val BackdropArtSize = "w1280"

/** Titles warmed before Home is shown, per shelf, counting from the top. */
private const val WarmPerShelf = 8

/** Titles warmed across the first shelves. Two shelves covers a screen. */
private const val WarmShelves = 2

/** A warm-up may not hold the screen longer than this. */
private const val WarmTimeoutMs = 4_000L

enum class SessionPhase { Booting, SignedOut, Ready, Failed }

/**
 * Owns the things that must outlive a screen: the session, the profile, the
 * navigation stack and the toast queue. Everything else is screen-local state.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    val container = AppContainer(app)
    val api = container.api
    val hub = container.hub

    // Title logo artwork, fetched once per title per run. A null value is cached
    // too, so a title TMDB has no logo for is not asked about again and simply
    // keeps its text name.
    private val titleLogoCache = mutableMapOf<String, String?>()

    /**
     * The URL for a logo path the server already sent with the title.
     *
     * This is the fast route: no extra request, no images call, and the card
     * can start the download on the frame its payload arrives. The server
     * normalises SVG artwork to the PNG TMDB serves at the same hash, because
     * an original SVG can be over a megabyte and decoding it on the TV costs a
     * visible beat.
     */
    fun logoUrlFor(path: String?): String? {
        val clean = path?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return if (clean.endsWith(".svg", ignoreCase = true)) {
            // A path that reached us before normalisation still has a PNG
            // sibling; prefer it, and fall back to Coil's SVG decoder.
            "https://image.tmdb.org/t/p/w500" + clean.removeSuffix(".svg") + ".png"
        } else {
            api.imageUrl(clean, "w500")
        }
    }

    /**
     * Synchronous logo lookup from the row payload or the session cache so
     * [HeroBlock] starts the Coil request on frame 0 without waiting for a
     * LaunchedEffect tick.
     */
    fun cachedTitleLogoUrl(mediaType: String, tmdbId: Int, knownPath: String? = null): String? {
        logoUrlFor(knownPath)?.let { return it }
        return titleLogoCache["$mediaType:$tmdbId"]
    }

    /**
     * Decodes and caches a Home hero wordmark into [LogoBitmapCache] off the
     * main thread so vertical and horizontal shelf moves render it on frame 0.
     */
    fun prefetchLogo(url: String?) {
        if (url.isNullOrBlank() || LogoBitmapCache.get(url) != null) return
        val app = getApplication<Application>()
        val (w, h) = logoDrawSize(app.resources.displayMetrics.density)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { LogoBitmapCache.prefetch(app, url, w, h) }
        }
    }

    suspend fun titleLogoUrl(mediaType: String, tmdbId: Int, knownPath: String? = null): String? {
        logoUrlFor(knownPath)?.let { url ->
            prefetchLogo(url)
            return url
        }
        val key = "$mediaType:$tmdbId"
        if (titleLogoCache.containsKey(key)) {
            val cached = titleLogoCache[key]
            prefetchLogo(cached)
            return cached
        }
        val url = runCatching {
            val images = hub.titleImages(mediaType, tmdbId)
            val best = images.logos
                .filter { !it.filePath.isNullOrBlank() }
                .sortedWith(
                    compareByDescending<local.mediahub.tv.core.TmdbImageFileDto> {
                        it.language == "en"
                    }
                        .thenByDescending { it.voteAverage }
                        .thenByDescending { it.width }
                )
                .firstOrNull()
            best?.filePath?.let { logoUrlFor(it) }
        }.getOrNull()
        titleLogoCache[key] = url
        prefetchLogo(url)
        return url
    }

    val toasts = ToastState()

    /* ---------------------------------------------------------- hover details */

    // Discovery rows are deliberately thin — continue-watching and watchlist
    // entries have no synopsis, genres, score or runtime. A focused tile asks
    // for those once, and the result is cached for the session so moving back
    // along a row is instant.
    //
    // Two details matter for the picture arriving on time. The work is a queue,
    // not a single job: it used to be one debounced job that cancelled whatever
    // was in flight, so running along a shelf threw away every fetch but the
    // last and the card the viewer stopped on started loading from scratch.
    // And every title's landscape still is fetched as soon as its path is
    // known, so the wide tile and the billboard find it already decoded.
    private val hoverDetails = mutableStateMapOf<String, MediaItemDto>()
    private val hoverInflight = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** Detail fetches allowed at once. Enough to stay ahead of a scroll, few
     *  enough that a fast run does not open a hundred sockets. */
    private val hoverSlots = Semaphore(HoverConcurrency)

    fun hoverDetailsFor(item: MediaItemDto): MediaItemDto =
        hoverDetails[hoverKey(item)] ?: item

    /** Warms a run of titles, so moving along a shelf never waits. */
    fun prefetchHoverDetails(items: List<MediaItemDto>) {
        items.forEach { prefetchHoverDetails(it) }
    }

    fun prefetchHoverDetails(item: MediaItemDto) {
        viewModelScope.launch { ensureHoverDetails(item) }
    }

    /**
     * Resolves a title's details and its artwork, suspending until both are
     * cached. Safe to call for the same title repeatedly.
     */
    private suspend fun ensureHoverDetails(item: MediaItemDto) {
        if (item.hasHoverDetails()) {
            // A rich row item needs nothing fetched, only its still warmed.
            warmArtwork(item)
            return
        }
        val key = hoverKey(item)
        if (hoverDetails.containsKey(key) || !hoverInflight.add(key)) return
        hoverSlots.acquire()
        try {
            val tmdbId = item.tmdbId.takeIf { it > 0 } ?: item.id
            // Fetch AND decode off the main thread. `getAs` only puts the HTTP
            // call on IO; the JSON decode of the response happens on the
            // caller's dispatcher, and this caller is `viewModelScope` (Main).
            // A shelf step warms several titles, so a run along a row decoded
            // several enriched payloads on the UI thread and dropped whole
            // frames (~300 ms stalls on the panel during the first pass).
            // The map write below stays on Main, where it is read from.
            val enriched = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                hub.enriched(item.mediaType, tmdbId)
            }
            val detailed = item.withDetails(
                enriched.details,
                rated = enriched.omdb?.rated.orEmpty()
            )
            hoverDetails[key] = detailed
            warmArtwork(detailed)
        } catch (_: Exception) {
            // A hover panel is not worth an error state: the thin card still
            // reads fine and the next visit can try again.
        } finally {
            hoverSlots.release()
            hoverInflight.remove(key)
        }
    }

    /**
     * Fetches the title's landscape still.
     *
     * One size serves both the shelf's wide tile and the full-screen billboard,
     * so a single image warms both and neither surface pays a second fetch when
     * the two swap.
     */
    private fun warmArtwork(item: MediaItemDto) {
        val app = getApplication<Application>()
        app.prefetchArtwork(
            api.imageUrl(item.backdropPath ?: item.posterPath, BackdropArtSize),
            BackdropTargetWidth,
            BackdropTargetHeight
        )
        // The hero and title page draw the logo the moment the title changes.
        // Warming it alongside the still means the artwork is already decoded
        // by then, so there is no text-to-logo pop-in on a vertical move or a
        // title-page open.
        // Warm the logo at EXACTLY the box each surface draws it in, with the
        // same Scale.FIT, so the draw is a cache hit (see logoDrawSize).
        logoUrlFor(item.logoPath)?.let { url -> prefetchLogo(url) }
    }

    /**
     * Warms the title page's own artwork for the card the remote is on.
     *
     * The page's hero is a different surface AND a different TMDB size (w1920
     * decoded at 1920x1080) from the billboard's w1280 at 1280x720, so the
     * billboard warm is never a cache hit for it. This must run for ONE title at
     * a time: doing it from the hover path warmed nine titles per shelf move,
     * which is most of a gigabyte of decodes and visibly slowed the shelf on the
     * television. The focused card is the only title the viewer can open next.
     */
    fun warmTitlePageArt(item: MediaItemDto) {
        val app = getApplication<Application>()
        app.prefetchArtwork(
            api.imageUrl(item.backdropPath ?: item.posterPath, "w1920"),
            HeroTargetWidth,
            HeroTargetHeight
        )
        logoUrlFor(item.logoPath)?.let { url ->
            val (detailW, detailH) = detailLogoDrawSize(app.resources.displayMetrics.density)
            app.prefetchArtwork(url, detailW, detailH, coil.size.Scale.FIT)
        }
    }

    /** The same still + title logo, decoded at billboard size for the full-screen surface. */
    private suspend fun warmBillboard(item: MediaItemDto) {
        ensureHoverDetails(item)
        // ensureHoverDetails returns at once when another caller already has
        // this title in flight, so wait for the result rather than warming the
        // billboard with the poster fallback.
        val resolved = awaitHoverDetails(item)
        val app = getApplication<Application>()
        app.prefetchArtwork(
            api.imageUrl(resolved.backdropPath ?: resolved.posterPath, BackdropArtSize),
            BackdropTargetWidth,
            BackdropTargetHeight
        )
        val logoUrl = logoUrlFor(resolved.logoPath)
            ?: titleLogoUrl(resolved.mediaType, resolved.tmdbId.takeIf { it > 0 } ?: resolved.id)
        prefetchLogo(logoUrl)
    }

    /** Blocks until [item]'s details are cached, or the wait runs out. */
    private suspend fun awaitHoverDetails(item: MediaItemDto, timeoutMs: Long = 2_500L): MediaItemDto {
        if (item.hasHoverDetails()) return item
        val key = hoverKey(item)
        if (hoverDetails.containsKey(key)) return hoverDetailsFor(item)
        withTimeoutOrNull(timeoutMs) {
            while (hoverDetails[key] == null) delay(30)
        }
        return hoverDetailsFor(item)
    }

    private fun hoverKey(item: MediaItemDto): String =
        "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}"

    /* ------------------------------------------------------------- search cache */

    // Typing is the same handful of queries over and over, and each one is a
    // round-trip to a full-warehouse scan. A small session cache lets a repeat
    // query paint the instant it is recognised, with the refresh running
    // underneath. Bounded and insertion-ordered so it cannot grow forever.
    private val searchCache = LinkedHashMap<String, List<MediaItemDto>>()
    private val searchCacheLimit = 40

    fun cachedSearch(term: String): List<MediaItemDto>? = searchCache[term.lowercase()]

    fun rememberSearch(term: String, results: List<MediaItemDto>) {
        val key = term.lowercase()
        searchCache.remove(key)
        searchCache[key] = results
        while (searchCache.size > searchCacheLimit) {
            val oldest = searchCache.keys.firstOrNull() ?: break
            searchCache.remove(oldest)
        }
    }

    // Trending for the empty search bar, fetched once per session so returning
    // to the tab is instant instead of another round-trip.
    var trendingItems by mutableStateOf<List<MediaItemDto>?>(null)
        private set

    suspend fun trendingOrForYou(): List<MediaItemDto> {
        trendingItems?.let { return it }
        val trending = runCatching { hub.trending() }.getOrNull()
            ?.results?.filter { it.posterPath != null }.orEmpty()
        val items = if (trending.isNotEmpty()) {
            trending
        } else {
            runCatching { hub.forYou() }.getOrNull()
                ?.results?.filter { it.posterPath != null }.orEmpty()
        }
        trendingItems = items
        return items
    }

    var phase by mutableStateOf(SessionPhase.Booting)
        private set
    var me by mutableStateOf<MeResponse?>(null)
        private set
    var profiles by mutableStateOf<ProfilesResponse?>(null)
        private set
    var bootError by mutableStateOf<String?>(null)
        private set
    var serverUrl by mutableStateOf("")
        private set
    var fallbackServerUrl by mutableStateOf("")
        private set
    var showProfileGate by mutableStateOf(false)
        private set

    /**
     * Which kind of thing Search looks for, kept on the profile in the server
     * so it follows the viewer between televisions. One of "titles", "cast" or
     * "studios"; Titles is the default when nothing has been chosen.
     */
    var searchMode by mutableStateOf("titles")
        private set

    /**
     * True when the app has been closed long enough that the welcome-back boot
     * screen should greet the user. Set once during [boot] and cleared when the
     * user continues, switches profile or follows a deep link.
     */
    var showWelcome by mutableStateOf(false)
        private set

    /** The previous launch time, used by the welcome screen to say how long it's been. */
    var lastOpenedAtMs by mutableStateOf(0L)
        private set

    /**
     * Whether the cold-start intro should play. `null` until the stored
     * preference has been read — the shell holds on black for that moment rather
     * than flashing the boot screen and then covering it up.
     */
    var introWanted by mutableStateOf<Boolean?>(null)
        private set

    /** Set once the intro has run or been skipped, so it never replays. */
    var introDone by mutableStateOf(false)
        private set

    var tab by mutableStateOf("home")
        private set

    /** Pushed screens, topmost last. Tabs stay alive underneath. */
    val stack = androidx.compose.runtime.mutableStateListOf<Route>()

    val activeProfile: ProfileDto?
        get() {
            val all = profiles?.profiles.orEmpty()
            val id = profiles?.activeProfileId ?: me?.user?.activeProfileId ?: 0
            return all.firstOrNull { it.id == id } ?: all.firstOrNull()
        }

    /** The chosen intro spec id; resolved to the classic backup by the catalogue. */
    var introId by mutableStateOf(local.mediahub.tv.intro.IntroCatalogue.CLASSIC_ID)
        private set

    /* ---------------------------------------------------------- tv control plane */

    var designConfig by mutableStateOf(TvDesignConfigDto())
        private set
    var deviceFriendlyName by mutableStateOf("")
        private set
    var controlConnected by mutableStateOf(false)
        private set
    var showPerfHud by mutableStateOf(false)
    var availableUpdate by mutableStateOf<local.mediahub.tv.core.AppUpdateInfo?>(null)
        private set
    var isDemoMode by mutableStateOf(false)
        private set
    var updateChecking by mutableStateOf(false)
        private set
    var updateDownloading by mutableStateOf(false)
        private set
    var updateProgress by mutableIntStateOf(0)
        private set
    var remotePlaybackAction by mutableStateOf<Pair<Long, JsonObject>?>(null)
        private set
    var openSettingsTick by mutableIntStateOf(0)
        private set
    var closeSettingsTick by mutableIntStateOf(0)
        private set
    var pendingDetailTab by mutableStateOf<String?>(null)
        private set

    fun consumePendingDetailTab(): String? {
        val tab = pendingDetailTab ?: return null
        pendingDetailTab = null
        return tab
    }
    var onRestartRequested: (() -> Unit)? = null
    var onDpadKeyRequested: ((String) -> Unit)? = null
    var sharedQueue by mutableStateOf<List<SharedQueueItemDto>>(emptyList())
        private set
    var imageCacheBytes by mutableStateOf(0L)
        private set

    private var cachedDeviceId: String = ""

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    private val controlClient = TvControlClient(
        api = api,
        hub = hub,
        scope = viewModelScope,
        onDesignConfig = { design, friendly ->
            designConfig = design
            if (friendly.isNotBlank()) deviceFriendlyName = friendly
        },
        onCommand = { cmdObj -> handleRemoteCommand(cmdObj) },
        onConnectionChanged = { connected -> controlConnected = connected },
        onQueueUpdated = { refreshSharedQueue() },
        cacheSizeBytesProvider = {
            runCatching { getApplication<Application>().imageLoader.diskCache?.size ?: 0L }.getOrDefault(0L)
        }
    )

    fun refreshSharedQueue() {
        viewModelScope.launch {
            val items = runCatching { api.getSharedQueue() }.getOrNull() ?: return@launch
            sharedQueue = SharedQueueShelfPolicy.visibleItems(items)
        }
    }

    fun playSharedQueueItem(item: SharedQueueItemDto) {
        val (season, episode) = UpNextPolicy.quickPlaySeasonEpisode(item)
        sharedQueue = sharedQueue.filterNot { it.id == item.id }
        viewModelScope.launch {
            runCatching { api.consumeSharedQueueItem(item.id) }
        }
        quickPlay(item.mediaType, item.tmdbId, season, episode)
    }

    fun queueTitle(
        mediaType: String,
        tmdbId: Int,
        title: String,
        season: Int? = null,
        episode: Int? = null
    ) {
        if (tmdbId <= 0 || title.isBlank()) return
        viewModelScope.launch {
            try {
                val updated = api.addSharedQueueItem(mediaType, tmdbId, title, season, episode)
                sharedQueue = SharedQueueShelfPolicy.visibleItems(updated)
                toasts.show("Added to Shared Queue")
            } catch (e: local.mediahub.tv.core.ApiException) {
                val msg = if (e.status == 403 || e.status == 401) {
                    "Admin access required for Shared Queue"
                } else {
                    e.message ?: "Could not add to Shared Queue"
                }
                toasts.error(msg)
            } catch (e: Exception) {
                toasts.error(e.message ?: "Could not add to Shared Queue")
            }
        }
    }

    init {
        // Resolve the intro preference up front so the shell can decide whether
        // to hold on black for it. A read failure defaults to "play it".
        //
        // `introId` must be declared above this block: `viewModelScope` is
        // Dispatchers.Main.immediate, so a settings read that completes without
        // suspending runs this coroutine inside the constructor — before a
        // property declared lower in the class has had its initializer run,
        // which made the assignment below a NullPointerException on a warm
        // start and killed the app at launch.
        viewModelScope.launch {
            introWanted = runCatching { container.settings.introEnabledOnce() }.getOrDefault(true)
            introId = runCatching { container.settings.introIdOnce() }
                .getOrDefault(local.mediahub.tv.intro.IntroCatalogue.CLASSIC_ID)
                .let { local.mediahub.tv.intro.IntroCatalogue.byId(it).id }
            fallbackServerUrl = runCatching { container.settings.fallbackServerUrlOnce() }.getOrDefault("")
        }
    }

    /** Called by the intro when it finishes or is skipped. */
    fun finishIntro() {
        introDone = true
    }

    fun setIntroEnabled(enabled: Boolean) {
        viewModelScope.launch { runCatching { container.settings.setIntroEnabled(enabled) } }
    }

    fun chooseIntro(id: String) {
        val safe = local.mediahub.tv.intro.IntroCatalogue.byId(id).id
        introId = safe
        viewModelScope.launch { runCatching { container.settings.setIntroId(safe) } }
    }

    /**
     * Plays the intro again, for the Settings preview. It behaves exactly like a
     * cold start: any key skips, and the app returns where it was when it ends.
     */
    fun previewIntro() {
        introDone = false
        introWanted = true
    }

    fun boot() {
        viewModelScope.launch {
            phase = SessionPhase.Booting
            bootError = null
            api.initialise()
            serverUrl = api.currentBaseUrl()
            fallbackServerUrl = api.currentFallbackBaseUrl()
            try {
                // One second chance for a transient 401: a server restart or a
                // session row being refreshed can answer the first call before
                // the cookie is accepted, and showing the link-code screen for
                // that is what lost the TV's sign-in.
                val firstTry = runCatching { hub.me() }
                val response = if (firstTry.isSuccess) {
                    firstTry.getOrThrow()
                } else {
                    val failure = firstTry.exceptionOrNull()
                    if (failure is ApiException && failure.status == 401) {
                        kotlinx.coroutines.delay(700)
                        hub.me()
                    } else {
                        throw failure ?: ApiException(0, "Could not reach the server")
                    }
                }
                me = response
                profiles = api.getAs("/api/profiles", timeoutSeconds = 20)
                syncSearchMode()
                // The cover-label settings come from the hub; fetching them
                // here means the first Home already draws with them, and the
                // poll keeps a browser save from needing a TV restart.
                loadLabelConfig()
                startLabelPolling()
                initTvControl()
                phase = SessionPhase.Ready

                // Decide whether to greet the user. The comparison uses the
                // value from the *previous* launch, so it must be read before
                // this launch's timestamp is written.
                val previousOpen = runCatching { container.settings.lastOpenedAtOnce() }
                    .getOrDefault(0L)
                val now = System.currentTimeMillis()
                lastOpenedAtMs = previousOpen
                // Every launch opens on the profile chooser, after the intro.
                // It is not time-gated any more: picking the wrong profile by
                // accident (because the app silently resumed the last one) is
                // worse than one extra press at launch.
                showWelcome = (profiles?.profiles?.isNotEmpty() == true)
                // The chooser owns profile selection while it is up.
                showProfileGate = false
                runCatching { container.settings.setLastOpenedAt(now) }
            } catch (e: ApiException) {
                if (e.status == 401) {
                    phase = SessionPhase.SignedOut
                } else {
                    bootError = e.message
                    phase = SessionPhase.Failed
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("MediaHub", "boot failed", e)
                bootError = e.message ?: e.toString()
                phase = SessionPhase.Failed
            }
        }
    }

    fun retry() = boot()

    fun signIn(username: String, password: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                hub.login(username.trim(), password)
                afterSignIn()
                onDone(null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                onDone(e.message ?: "Sign in failed")
            }
        }
    }

    fun finishLinkSignIn(onDone: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                afterSignIn()
                onDone(null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                onDone(e.message ?: "Sign in failed")
            }
        }
    }

    private suspend fun afterSignIn() {
        val response = hub.me()
        me = response
        profiles = api.getAs("/api/profiles", timeoutSeconds = 20)
        syncSearchMode()
        loadLabelConfig()
        startLabelPolling()
        initTvControl()
        phase = SessionPhase.Ready
        // Signing in is an explicit "I'm here" action, so never greet with the
        // welcome screen on top of it.
        showWelcome = false
        showProfileGate = (profiles?.profiles?.size ?: 0) > 1
        tab = "home"
        stack.clear()
        runCatching { container.settings.setLastOpenedAt(System.currentTimeMillis()) }
    }

    fun enterDemoMode() {
        isDemoMode = true
        bootError = null
        showWelcome = false
        showProfileGate = false
        tab = "home"
        stack.clear()
        homeError = null
        homeLoading = false
        homeWarming = false
        homeRows = local.mediahub.tv.core.TvDemoCatalog.buildDemoRows()
        homeLoaded = true
        phase = SessionPhase.Ready
        toasts.info("Demo Mode — open-source cinema showcase")
    }

    fun signOut() {
        viewModelScope.launch {
            isDemoMode = false
            controlClient.stop()
            hub.logout()
            me = null
            profiles = null
            stack.clear()
            tab = "home"
            showWelcome = false
            phase = SessionPhase.SignedOut
        }
    }

    fun switchProfile(profileId: Int) {
        viewModelScope.launch {
            try {
                me = hub.switchProfile(profileId)
                profiles = api.getAs("/api/profiles", timeoutSeconds = 20)
                syncSearchMode()
                showProfileGate = false
                // Picking a profile is the welcome screen's whole purpose, so a
                // switch always dismisses it.
                showWelcome = false
                stack.clear()
                tab = "home"
                // Always the top row of Home, even when the same profile is
                // chosen again: the exit menu's Switch profile is a way back to
                // the beginning, not a no-op.
                homeTopTick++
                // Every row on Home is profile-specific, so nothing cached from
                // the previous profile may survive the switch.
                resetHome()
                loadHome(force = true)
                controlClient.updateTelemetry(sendImmediately = true) { snap ->
                    snap.copy(
                        currentTab = "home",
                        currentScreen = "home",
                        activeProfileId = activeProfile?.id ?: 0,
                        activeProfileName = activeProfile?.name.orEmpty()
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                toasts.error(e.message ?: "Could not switch profile")
            }
        }
    }

    fun refreshProfiles() {
        viewModelScope.launch {
            runCatching {
                profiles = api.getAs("/api/profiles", timeoutSeconds = 20)
                syncSearchMode()
            }
        }
    }

    /** Takes the profile's saved search mode into the screen state. */
    private fun syncSearchMode() {
        searchMode = activeProfile?.prefs?.searchMode
            ?.takeIf { it == "titles" || it == "cast" || it == "studios" }
            ?: "titles"
    }

    /**
     * Remembers the search mode for the active profile. The screen changes at
     * once; the server write is fire-and-forget so a slow network never makes
     * the toggle feel sticky.
     */
    fun rememberSearchMode(mode: String) {
        val safe = mode.takeIf { it == "titles" || it == "cast" || it == "studios" } ?: return
        if (searchMode == safe) return
        searchMode = safe
        val profileId = activeProfile?.id ?: return
        viewModelScope.launch {
            runCatching {
                hub.saveProfilePrefs(
                    profileId,
                    kotlinx.serialization.json.buildJsonObject {
                        put("searchMode", safe)
                    }
                )
            }
        }
    }

    /** Re-reads the signed-in user, e.g. after their subtitle preferences change. */
    fun refreshMe() {
        viewModelScope.launch {
            runCatching { me = hub.me() }
        }
    }

    fun openProfileGate() {
        showProfileGate = true
    }

    fun closeProfileGate() {
        showProfileGate = false
    }

    /** Continue with the current profile, dismissing the welcome screen. */
    fun dismissWelcome() {
        showWelcome = false
    }

    /**
     * Records that the app is in use right now. Called when the app goes to the
     * background so the next launch measures "time since last used" rather than
     * "time since last launched".
     */
    fun recordLastOpenedAt() {
        viewModelScope.launch {
            runCatching { container.settings.setLastOpenedAt(System.currentTimeMillis()) }
        }
    }

    /* ------------------------------------------------------------ deep links */

    /**
     * A query for the Search tab to pick up, set by a voice search or a
     * `mediahub://search?q=` link. Cleared by the screen once it has used it.
     */
    var pendingSearchQuery by mutableStateOf<String?>(null)
        private set

    /**
     * Bumped for every mic press the system delivers. Search listens on it, and
     * the player listens on it too so a press during playback pauses and
     * shows the listening panel instead of leaving the film talking over the
     * viewer.
     */
    var voiceRequestId by mutableIntStateOf(0)
        private set

    /**
     * The title page to return to after a voice search started over playback.
     * By design, Back on the results to land on the page for the film that
     * was playing, not on Home.
     */
    var voiceReturnDetail by mutableStateOf<Route.Detail?>(null)

    fun requestVoiceSearch() {
        voiceRequestId++
    }

    /**
     * True while the remote's mic has the floor. The player watches this: a
     * voice search pauses the film where it is, and a cancelled one carries on
     * from the same frame. Nothing else on screen changes until words arrive.
     */
    var voiceSessionActive by mutableStateOf(false)
        private set

    /**
     * Opens a voice session. If a film is playing, its title page is
     * remembered first, so Back from the results lands there rather than on
     * Home.
     */
    fun beginVoiceSession() {
        val player = stack.lastOrNull() as? Route.Player
        if (player != null) {
            voiceReturnDetail = Route.Detail(
                mediaType = player.mediaType,
                tmdbId = player.tmdbId,
                title = player.title,
                posterPath = player.posterPath,
                backdropPath = player.backdropPath,
                season = player.season,
                episode = player.episode
            )
        }
        voiceSessionActive = true
    }

    fun endVoiceSession(keepReturn: Boolean = false) {
        voiceSessionActive = false
        // A cancelled search must not leave a stale "Back goes to this title
        // page" instruction behind; a successful one keeps it for Back.
        if (!keepReturn) voiceReturnDetail = null
    }

    fun sendVoiceQuery(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        pendingSearchQuery = clean
        selectTab("search")
    }

    fun consumeVoiceReturn(): Route.Detail? {
        val detail = voiceReturnDetail ?: return null
        voiceReturnDetail = null
        return detail
    }

    fun consumeSearchQuery() {
        pendingSearchQuery = null
    }

    /**
     * Handles `mediahub://` links from Watch Next cards, the TV launcher and
     * the Assistant. Formats come from the gateway's feed:
     * `mediahub://play?type=&tmdb=[&season=&episode=]`, `mediahub://title?...`,
     * `mediahub://search?q=` and `mediahub://home`.
     */
    fun handleDeepLink(raw: String) {
        val uri = runCatching { android.net.Uri.parse(raw) }.getOrNull() ?: return
        // A link means the user asked for something specific — never keep the
        // welcome screen in the way.
        showWelcome = false
        val kind = (uri.host ?: uri.path?.trimStart('/') ?: "").lowercase()
        android.util.Log.d("MediaHub", "deep link: kind=$kind raw=$raw")
        val mediaType = if (uri.getQueryParameter("type") == "tv") "tv" else "movie"
        val tmdbId = uri.getQueryParameter("tmdb")?.toIntOrNull() ?: 0
        val season = uri.getQueryParameter("season")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val episode = uri.getQueryParameter("episode")?.toIntOrNull()?.coerceAtLeast(1) ?: 1

        when {
            // "Play <title> on MediaHub" from the Assistant. The query has no
            // tmdb id, so resolve it and start the best match.
            kind == "play" && tmdbId <= 0 && !uri.getQueryParameter("q").isNullOrBlank() -> {
                selectTab("home")
                resolveAndPlay(uri.getQueryParameter("q").orEmpty())
            }

            kind == "play" && tmdbId > 0 -> {
                selectTab("home")
                quickPlay(mediaType, tmdbId, season, episode)
            }

            kind == "title" && tmdbId > 0 -> {
                selectTab("home")
                push(
                    Route.Detail(
                        mediaType = mediaType,
                        tmdbId = tmdbId,
                        title = "",
                        season = season,
                        episode = episode
                    )
                )
            }

            kind == "search" -> {
                // A mic press is not a navigation. The app stays exactly where
                // it is — a film keeps its frame, a page keeps its focus — and
                // the listening panel opens over it. Only real words move the
                // viewer, and they move them to the results.
                if (uri.getQueryParameter("voice") == "1") {
                    requestVoiceSearch()
                } else {
                    pendingSearchQuery = uri.getQueryParameter("q").orEmpty()
                    selectTab("search")
                }
            }

            kind == "list" || kind == "mylist" -> {
                selectTab("list")
            }

            kind == "browse" -> {
                selectTab("browse")
            }

            else -> selectTab("home")
        }
    }

    /**
     * Resolves a spoken title ("play The Matrix") to a catalogue entry and
     * starts it. If nothing matches, the app falls back to the search screen
     * with the query already typed, so the request is never a dead end.
     */
    fun resolveAndPlay(query: String) {
        val term = query.trim()
        if (term.isEmpty()) return
        viewModelScope.launch {
            val best = runCatching { hub.search(term, limit = 5) }.getOrNull()
                ?.results
                ?.firstOrNull { it.posterPath != null || it.backdropPath != null }
            if (best != null) {
                quickPlay(best.mediaType, best.id, 1, 1)
            } else {
                toasts.show("No direct match for \"$term\"")
                pendingSearchQuery = term
                selectTab("search")
            }
        }
    }

    /**
     * Starts playback from a deep link: pick the best source, then jump
     * straight to the player at the stored resume point.
     */
    /**
     * Fetches the title's trailer into the server cache and waits for it. A
     * cached trailer answers on the first call; a cold one takes the few
     * seconds yt-dlp needs, with the Trailer button showing progress.
     */
    suspend fun prepareTrailer(mediaType: String, tmdbId: Int): Boolean {
        repeat(40) {
            val state = runCatching { hub.prepareTrailer(mediaType, tmdbId) }.getOrNull()
            if (state?.ready == true) return true
            kotlinx.coroutines.delay(700)
        }
        return false
    }

    /**
     * Makes a source that is not on the server yet playable: hands it to
     * qBittorrent in sequential order and waits for a small head start.
     *
     * The app's own in-process torrent client stalls on most swarms, which is
     * why streaming "never worked" while downloads did. Every Play path uses
     * this, so a film starts in seconds and the player's own buffer rides the
     * download from there. True once the file is (partly) on the server.
     */
    suspend fun prepareStream(
        stream: local.mediahub.tv.core.StreamDto,
        tmdbId: Int,
        mediaType: String,
        title: String
    ): Boolean {
        if (stream.infoHash.isBlank()) return false
        runCatching {
            hub.saveToServer(stream.magnetUrl, stream.infoHash, tmdbId, mediaType, title)
        }
        var waited = 0
        while (waited < 20) {
            kotlinx.coroutines.delay(1000)
            waited++
            val info = runCatching { hub.qbitStatus() }.getOrNull()
                ?.firstOrNull { it.hash.equals(stream.infoHash, ignoreCase = true) }
                ?: continue
            // Registered is enough: the server's local stream waits for the
            // file to appear and then serves it as it downloads, so opening the
            // player now costs a couple of seconds, not a "Preparing…" screen.
            if (info.isReady() || info.progress * (info.size / 1_073_741_824.0) >= 0.012) return true
            if (waited >= 8) return true
        }
        return false
    }

    fun quickPlay(mediaType: String, tmdbId: Int, season: Int, episode: Int) {
        val demo = local.mediahub.tv.core.TvDemoCatalog.byId(tmdbId)
        if (demo != null) {
            push(
                Route.Player(
                    mediaType = "movie",
                    tmdbId = demo.id,
                    title = demo.title,
                    infoHash = "demo-${demo.id}",
                    isLocal = false,
                    posterPath = demo.posterUrl,
                    backdropPath = demo.backdropUrl,
                    trailerUrl = demo.streamUrl
                )
            )
            return
        }
        viewModelScope.launch {
            try {
                val details = runCatching { hub.enriched(mediaType, tmdbId) }.getOrNull()?.details
                val progress = runCatching { hub.resolveProgress(mediaType, tmdbId, season, episode) }.getOrNull()
                val title = details?.resolvedTitle.orEmpty()
                val playable = PlaybackResolver(hub).resolve(mediaType, tmdbId, season, episode, title = title)

                if (playable == null) {
                    if (local.mediahub.tv.BuildConfig.IS_PLAY_STORE) {
                        toasts.show("Title is not available on your connected server")
                        return@launch
                    }
                    toasts.show("No sources yet — pick one in Sources")
                    push(
                        Route.Sources(
                            mediaType = mediaType,
                            tmdbId = tmdbId,
                            title = title,
                            season = season,
                            episode = episode,
                            posterPath = details?.posterPath,
                            backdropPath = details?.backdropPath
                        )
                    )
                    return@launch
                }

                // Play always plays — from anywhere (by design). A source that is
                // not on the server yet is handed to qBittorrent in sequential
                // order and playback starts as soon as the front of the file
                // is there. The app's own torrent client, which this used to
                // fall back on, stalls on most swarms: downloads are the
                // reliable path, so Play uses the same one.
                val local = playable.isLocal ||
                    prepareStream(playable.stream, tmdbId, mediaType, title)

                push(
                    Route.Player(
                        mediaType = mediaType,
                        tmdbId = tmdbId,
                        title = title,
                        season = season,
                        episode = episode,
                        infoHash = playable.stream.infoHash,
                        isLocal = local,
                        posterPath = details?.posterPath,
                        backdropPath = details?.backdropPath,
                        resumeSec = progress?.currentTimeSec ?: 0.0
                    )
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                toasts.error(e.message ?: "Could not start playback")
            }
        }
    }

    fun selectTab(id: String) {
        if (stack.isNotEmpty()) stack.clear()
        tab = id
    }

    /**
     * Tapping a cast or crew member opens Search with their name. The stack is
     * cleared so the remote lands on the search results instead of the detail
     * page they came from.
     */
    fun searchPerson(name: String) {
        val person = name.trim()
        if (person.isEmpty()) return
        pendingSearchQuery = person
        selectTab("search")
    }

    fun push(route: Route) {
        if (isDemoMode && route is Route.Detail) {
            val demo = local.mediahub.tv.core.TvDemoCatalog.byId(route.tmdbId)
            if (demo != null) {
                stack.pushCollapsing(
                    Route.Player(
                        mediaType = "movie",
                        tmdbId = demo.id,
                        title = demo.title,
                        infoHash = "demo-${demo.id}",
                        isLocal = false,
                        posterPath = demo.posterUrl,
                        backdropPath = demo.backdropUrl,
                        trailerUrl = demo.streamUrl
                    )
                )
                return
            }
        }
        // Collapse loops: going back to a page that is already on the stack
        // discards everything from the earlier visit onwards, so Back walks
        // c → b → a rather than repeating c → b → c → b → a.
        stack.pushCollapsing(route)
    }

    fun replaceTop(route: Route) {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        push(route)
    }

    fun pop(): Boolean {
        if (stack.isEmpty()) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    fun popToRoot() {
        stack.clear()
    }

    suspend fun updateServerUrl(url: String): String? {
        return try {
            api.setBaseUrl(url)
            api.clearSession()
            serverUrl = api.currentBaseUrl()
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message
        }
    }

    suspend fun updateFallbackServerUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isNotEmpty() &&
            !trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return "Fallback server URL must start with http:// or https://"
        }
        return try {
            val clean = trimmed.trimEnd('/')
            container.settings.setFallbackServerUrl(clean)
            api.setFallbackBaseUrl(clean)
            fallbackServerUrl = api.currentFallbackBaseUrl()
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: "Could not save fallback server URL"
        }
    }

    fun refreshSessionInBackground() {
        viewModelScope.launch {
            runCatching {
                me = hub.me()
                profiles = api.getAs("/api/profiles", timeoutSeconds = 20)
            }
        }
    }

    val deviceName: String
        get() = (Build.MODEL ?: "Google TV").take(60)

    /* ------------------------------------------------------------------ home */

    var homeRows by mutableStateOf<List<local.mediahub.tv.core.RowDto>>(emptyList())
        private set
    var homeLoading by mutableStateOf(true)
        private set
    var homeError by mutableStateOf<String?>(null)
        private set
    var homeLoaded by mutableStateOf(false)
        private set

    /**
     * True while the first screenful of artwork is being fetched.
     *
     * Home holds its loading screen on this so the very first hover already has
     * its picture, instead of the viewer watching the art arrive. Bounded by
     * [WarmTimeoutMs]: a slow network must never hold the screen.
     */
    var homeWarming by mutableStateOf(false)
        private set

    fun loadHome(force: Boolean = false) {
        if (isDemoMode) {
            homeRows = local.mediahub.tv.core.TvDemoCatalog.buildDemoRows()
            homeLoaded = true
            homeLoading = false
            homeWarming = false
            homeError = null
            return
        }
        if (homeLoaded && !force) return
        if (force) {
            // A reload rebuilds every shelf from its first slice, so the paging
            // bookkeeping for the old shelves no longer applies.
            rowEndedIds = emptySet()
            loadingRowIds = emptySet()
        }
        viewModelScope.launch {
            homeLoading = true
            homeError = null
            try {
                val payload = hub.discoveryRows(limit = 40)
                homeRows = payload.rows.filter { it.items.isNotEmpty() }
                homeLoaded = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                homeError = e.message ?: "Could not load Home"
            } finally {
                homeLoading = false
            }
            // The loading screen now waits on the warm-up, which is what puts
            // the first hover's artwork in place. It is raised here rather than
            // inside the warm-up so the gate is already shut on the frame the
            // shelves first exist — otherwise they would paint for a frame or
            // two and then be covered by the loading screen.
            homeWarming = true
            val warming = launch { warmUpFirstScreen() }
            // The curated discovery cache is a staging feature, so on production
            // the payload above carries only the personal rows. Rather than a
            // near-empty Home, fill the page with category shelves built from
            // the catalogue endpoint, which every environment serves. They are
            // fetched alongside the warm-up, so the lower rows are already there
            // when the screen lifts.
            loadCategoryRows()
            warming.join()
        }
    }

    /**
     * Fetches the details and stills for the first screen's worth of titles
     * before Home is shown.
     *
     * Nothing here is needed to draw the page — the titles and their posters are
     * already in the payload. It is purely so the art is in place when the first
     * card is hovered. Runs on the loading screen, which is why it can afford to
     * wait; the timeout keeps a stalled network from doing the same.
     */
    private suspend fun warmUpFirstScreen() {
        try {
            val wanted = homeRows
                .take(WarmShelves)
                .flatMap { it.items.take(WarmPerShelf) }
                .distinctBy { it.tmdbId to it.mediaType }
            withTimeoutOrNull(WarmTimeoutMs) {
                coroutineScope {
                    wanted.forEach { item -> launch { ensureHoverDetails(item) } }
                    // The billboard is drawn at the full 1920 px, so it is the
                    // one surface whose still has to be decoded at that size.
                    // One per warmed shelf is enough: it is the tile the focus
                    // starts on.
                    homeRows.take(WarmShelves).forEach { row ->
                        row.items.firstOrNull()?.let { item ->
                            launch { warmBillboard(item) }
                        }
                    }
                    // Warm every already-known row's lead logo during initial load
                    // so vertical moves start with logos already in LogoBitmapCache.
                    homeRows.forEach { row ->
                        row.items.firstOrNull()?.let { item ->
                            val direct = logoUrlFor(item.logoPath)
                            if (direct != null) {
                                prefetchLogo(direct)
                            } else {
                                val tid = item.tmdbId.takeIf { it > 0 } ?: item.id
                                launch { titleLogoUrl(item.mediaType, tid) }
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // A cold cache is a slower first hover, not a failure.
        } finally {
            homeWarming = false
        }
    }

    private var categoryJob: Job? = null

    private fun loadCategoryRows() {
        categoryJob?.cancel()
        categoryJob = viewModelScope.launch {
            for (chunk in CATEGORY_ROWS.chunked(4)) {
                val fetched = chunk.map { spec ->
                    async {
                        runCatching {
                            spec to hub.catalog(
                                type = spec.mediaType,
                                sortBy = spec.sortBy,
                                minVotes = spec.minVotes,
                                genre = spec.genre,
                                decade = "",
                                page = 1,
                                limit = 40
                            ).results.filter { it.posterPath != null }
                        }.getOrNull()
                    }
                }.awaitAll()

                val existing = homeRows.map { it.id }.toSet()
                val additions = fetched
                    .filterNotNull()
                    .filter { (_, items) -> items.size >= 8 }
                    .map { (spec, items) ->
                        RowDto(
                            id = spec.id,
                            title = spec.label,
                            type = "category",
                            items = items
                        )
                    }
                    .filter { it.id !in existing }
                if (additions.isNotEmpty()) {
                    homeRows = homeRows + additions
                    // Warm each new shelf's lead logos immediately as chunks arrive
                    // without waiting for composition.
                    additions.forEach { row ->
                        row.items.take(2).forEach { item ->
                            val direct = logoUrlFor(item.logoPath)
                            if (direct != null) {
                                prefetchLogo(direct)
                            } else {
                                val tid = item.tmdbId.takeIf { it > 0 } ?: item.id
                                launch { titleLogoUrl(item.mediaType, tid) }
                            }
                        }
                    }
                }
                delay(100)
            }
        }
    }

    fun refreshHome() {
        loadHome(force = true)
    }

    /**
     * Bumped when the viewer asks for a refresh from the exit menu. Screens
     * watch it and reload whatever they are showing, so the viewer stays on the
     * page they were on; Home rebuilds its rows.
     */
    var refreshTick by mutableIntStateOf(0)
        private set

    /**
     * The cover-label document, straight from the hub's label editor. Loaded
     * on start and refreshed by the exit menu's Refresh, so a change in the
     * editor shows up the next time the TV draws a page.
     */
    var labelConfig by mutableStateOf(local.mediahub.tv.core.LabelConfigDto())
        private set

    fun loadLabelConfig() {
        viewModelScope.launch {
            runCatching { hub.labelConfig() }
                .onSuccess { labelConfig = it.config }
        }
    }

    /**
     * The label editor lives in a browser, so the TV has no way to be pushed a
     * change. A quiet ten-second poll is the smallest thing that makes Save feel
     * live: the document is a single small row, and a changed version simply
     * replaces the state the covers already read.
     */
    private var labelPollJob: Job? = null

    private fun startLabelPolling() {
        if (labelPollJob?.isActive == true) return
        labelPollJob = viewModelScope.launch {
            var tick = 0
            while (true) {
                delay(10_000)
                tick++
                if (phase != SessionPhase.Ready) continue
                runCatching { hub.labelConfig() }.onSuccess { response ->
                    if (response.config != labelConfig) labelConfig = response.config
                }
                // Fallback 15-20s control-config poll if SSE is disconnected.
                if (!controlConnected && cachedDeviceId.isNotEmpty() && tick % 2 == 0) {
                    runCatching { loadTvControlConfig(cachedDeviceId) }
                }
            }
        }
    }

    private suspend fun initTvControl() {
        val deviceId = runCatching { container.settings.ensureDeviceId() }.getOrDefault("")
        if (deviceId.isBlank()) return
        cachedDeviceId = deviceId
        runCatching { loadTvControlConfig(deviceId) }
        controlClient.updateTelemetry(sendImmediately = false) { snap ->
            snap.copy(
                currentTab = tab,
                currentScreen = stack.lastOrNull()?.key ?: tab,
                activeProfileId = activeProfile?.id ?: 0,
                activeProfileName = activeProfile?.name.orEmpty()
            )
        }
        controlClient.start(deviceId)
        checkForUpdates(manual = false)
    }

    private suspend fun loadTvControlConfig(deviceId: String) {
        val resp = hub.tvControlConfig(deviceId)
        designConfig = resp.effectiveDesign
        if (resp.friendlyName.isNotBlank()) deviceFriendlyName = resp.friendlyName
    }

    fun reportCurrentScreen(tabName: String, screenName: String) {
        controlClient.updateTelemetry(sendImmediately = true) { snap ->
            snap.copy(
                currentTab = tabName,
                currentScreen = screenName,
                activeProfileId = activeProfile?.id ?: 0,
                activeProfileName = activeProfile?.name.orEmpty()
            )
        }
    }

    fun reportPlaybackState(
        playbackState: String,
        title: String = "",
        tmdbId: Int = 0,
        mediaType: String = "",
        positionSec: Double = 0.0,
        durationSec: Double = 0.0,
        isPlaying: Boolean = false,
        sendImmediately: Boolean = false,
        playerEngine: String = "",
        videoResolution: String = "",
        videoCodec: String = "",
        audioCodec: String = ""
    ) {
        controlClient.updateTelemetry(sendImmediately = sendImmediately) { snap ->
            snap.copy(
                playbackState = playbackState,
                title = title,
                tmdbId = tmdbId,
                mediaType = mediaType,
                positionSec = positionSec,
                durationSec = durationSec,
                isPlaying = isPlaying,
                activeProfileId = activeProfile?.id ?: 0,
                activeProfileName = activeProfile?.name.orEmpty(),
                playerEngine = playerEngine,
                videoResolution = videoResolution,
                videoCodec = videoCodec,
                audioCodec = audioCodec
            )
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun imageCacheSizeBytes(): Long =
        runCatching { getApplication<Application>().imageLoader.diskCache?.size ?: 0L }.getOrDefault(0L)

    fun refreshImageCacheSize() {
        viewModelScope.launch {
            imageCacheBytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                imageCacheSizeBytes()
            }
        }
    }

    fun clearImageCache() = clearImageCacheNow()

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearImageCacheNow() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val loader = app.imageLoader
            loader.memoryCache?.clear()
            val remaining = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { loader.diskCache?.clear() }
                imageCacheSizeBytes()
            }
            LogoBitmapCache.clear()
            local.mediahub.tv.ui.components.clearArtworkPrefetchCache()
            imageCacheBytes = remaining
            toasts.success("Image cache cleared")
        }
    }

    fun requestAppRestart() {
        toasts.info("Restarting MediaHub…")
        onRestartRequested?.invoke()
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (!local.mediahub.tv.core.TvPlatformUpdater.isSelfUpdateSupported) return
        if (updateChecking || updateDownloading) return
        viewModelScope.launch {
            updateChecking = true
            try {
                val found = local.mediahub.tv.core.TvPlatformUpdater.checkForUpdate(api)
                availableUpdate = found
                if (found != null) {
                    toasts.info("Update ready: v${found.versionName} (Build ${found.buildCode})")
                } else if (manual) {
                    toasts.success("MediaHub TV is up to date (Build ${local.mediahub.tv.BuildConfig.VERSION_CODE})")
                }
            } catch (e: Exception) {
                if (manual) toasts.error(e.message ?: "Update check failed")
            } finally {
                updateChecking = false
            }
        }
    }

    fun installAvailableUpdate() {
        if (!local.mediahub.tv.core.TvPlatformUpdater.isSelfUpdateSupported) return
        val info = availableUpdate
        if (info == null) {
            checkForUpdates(manual = true)
            return
        }
        if (updateDownloading) return
        viewModelScope.launch {
            updateDownloading = true
            updateProgress = 0
            try {
                toasts.info("Downloading MediaHub v${info.versionName} (Build ${info.buildCode})…")
                val app = getApplication<Application>()
                val apkFile = local.mediahub.tv.core.TvPlatformUpdater.downloadAndVerify(
                    api = api,
                    context = app,
                    info = info,
                    onProgress = { pct -> updateProgress = pct }
                )
                val launched = local.mediahub.tv.core.TvPlatformUpdater.launchInstaller(app, apkFile)
                if (!launched) {
                    toasts.info("Allow installs from MediaHub, then press Update again")
                }
            } catch (e: Exception) {
                toasts.error(e.message ?: "Update failed")
            } finally {
                updateDownloading = false
            }
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    private fun handleRemoteCommand(obj: JsonObject) {
        val cmd = obj["command"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val payload = (obj["payload"] as? JsonObject) ?: obj
        fun str(key: String): String? =
            payload[key]?.jsonPrimitive?.contentOrNull ?: obj[key]?.jsonPrimitive?.contentOrNull
        fun intVal(key: String): Int? =
            payload[key]?.jsonPrimitive?.intOrNull ?: obj[key]?.jsonPrimitive?.intOrNull
        fun boolVal(key: String): Boolean? =
            payload[key]?.jsonPrimitive?.booleanOrNull ?: obj[key]?.jsonPrimitive?.booleanOrNull

        when (cmd) {
            "dpad" -> {
                val key = (str("key") ?: str("direction")).orEmpty().trim().lowercase()
                if (key == "home") {
                    showWelcome = false
                    showProfileGate = false
                    closeSettingsTick++
                    popToRoot()
                    selectTab("home")
                } else if (key.isNotEmpty()) {
                    onDpadKeyRequested?.invoke(key)
                }
            }

            "restart" -> {
                toasts.info("Restarting MediaHub…")
                onRestartRequested?.invoke()
            }

            "refresh" -> {
                refreshAll()
                if (cachedDeviceId.isNotEmpty()) {
                    viewModelScope.launch { runCatching { loadTvControlConfig(cachedDeviceId) } }
                }
                toasts.success("Refreshed from Control Panel")
            }

            "clearImageCache" -> {
                viewModelScope.launch {
                    val app = getApplication<Application>()
                    val loader = app.imageLoader
                    loader.memoryCache?.clear()
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { loader.diskCache?.clear() }
                    }
                    LogoBitmapCache.clear()
                    local.mediahub.tv.ui.components.clearArtworkPrefetchCache()
                    toasts.success("Image cache cleared")
                }
            }

            "navigate" -> {
                val target = (str("tab") ?: str("screen") ?: str("target") ?: str("route") ?: "home")
                    .lowercase()
                    .trim()
                val detailTab = str("detailTab")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                showWelcome = false
                showProfileGate = false
                if (target != "settings") {
                    closeSettingsTick++
                }
                when (target) {
                    "settings" -> openSettingsTick++
                    "profiles", "profile", "profilegate" -> openProfileGate()
                    "mylist" -> selectTab("list")
                    "home", "search", "browse", "list", "downloads", "party" -> selectTab(target)
                    "sampledetail", "sample_detail", "sample-detail" -> {
                        viewModelScope.launch {
                            val explicitId = intVal("tmdbId") ?: 0
                            val explicitType = if (str("mediaType") == "tv") "tv" else "movie"
                            val route = if (explicitId > 0) {
                                Route.Detail(
                                    mediaType = explicitType,
                                    tmdbId = explicitId,
                                    title = str("title").orEmpty(),
                                    posterPath = str("posterPath"),
                                    backdropPath = str("backdropPath"),
                                    season = (intVal("season") ?: 1).coerceAtLeast(1),
                                    episode = (intVal("episode") ?: 1).coerceAtLeast(1)
                                )
                            } else {
                                val item = pickSampleMediaItem(preferTv = detailTab == "episodes")
                                if (item != null) {
                                    val tid = item.tmdbId.takeIf { it > 0 } ?: item.id
                                    Route.Detail(
                                        mediaType = item.mediaType,
                                        tmdbId = tid,
                                        title = item.resolvedTitle,
                                        posterPath = item.posterPath,
                                        backdropPath = item.backdropPath,
                                        logoPath = item.logoPath,
                                        season = item.seasonNumber.takeIf { it > 0 } ?: 1,
                                        episode = item.episodeNumber.takeIf { it > 0 } ?: 1
                                    )
                                } else {
                                    null
                                }
                            }
                            if (route != null) {
                                pendingDetailTab = detailTab
                                popToRoot()
                                push(route)
                            } else {
                                toasts.info("No sample title available yet")
                            }
                        }
                    }

                    "sampleseasonepisodes", "sample_season_episodes", "sample-season-episodes" -> {
                        viewModelScope.launch {
                            val item = pickSampleMediaItem(preferTv = true)
                            if (item != null) {
                                val tid = item.tmdbId.takeIf { it > 0 } ?: item.id
                                val season = item.seasonNumber.takeIf { it > 0 } ?: 1
                                popToRoot()
                                push(
                                    Route.SeasonEpisodes(
                                        tmdbId = tid,
                                        title = item.resolvedTitle,
                                        season = season,
                                        posterPath = item.posterPath
                                    )
                                )
                            } else {
                                toasts.info("No sample series available yet")
                            }
                        }
                    }

                    "samplefullcredits", "sample_full_credits", "sample-full-credits" -> {
                        viewModelScope.launch {
                            val item = pickSampleMediaItem(preferTv = false)
                            if (item != null) {
                                val tid = item.tmdbId.takeIf { it > 0 } ?: item.id
                                popToRoot()
                                push(
                                    Route.FullCredits(
                                        mediaType = item.mediaType,
                                        tmdbId = tid,
                                        title = item.resolvedTitle,
                                        posterPath = item.posterPath
                                    )
                                )
                            } else {
                                toasts.info("No sample title available yet")
                            }
                        }
                    }

                    "sampleperson", "sample_person", "sample-person" -> {
                        viewModelScope.launch {
                            val person = runCatching { hub.peoplePopular(1).results.firstOrNull() }.getOrNull()
                            if (person != null && person.id > 0) {
                                popToRoot()
                                push(Route.Person(personId = person.id, name = person.name))
                            } else {
                                toasts.info("No popular person available yet")
                            }
                        }
                    }

                    "samplestudio", "sample_studio", "sample-studio" -> {
                        viewModelScope.launch {
                            val studio = runCatching { hub.studiosPopular(1).results.firstOrNull() }.getOrNull()
                            if (studio != null && studio.id > 0) {
                                popToRoot()
                                push(
                                    Route.Studio(
                                        studioId = studio.id,
                                        name = studio.name,
                                        kind = studio.kind.ifBlank { "company" }
                                    )
                                )
                            } else {
                                toasts.info("No popular studio available yet")
                            }
                        }
                    }

                    "samplesources", "sample_sources", "sample-sources" -> {
                        viewModelScope.launch {
                            val item = pickSampleMediaItem(preferTv = false)
                            if (item != null) {
                                val tid = item.tmdbId.takeIf { it > 0 } ?: item.id
                                popToRoot()
                                push(
                                    Route.Sources(
                                        mediaType = item.mediaType,
                                        tmdbId = tid,
                                        title = item.resolvedTitle,
                                        season = item.seasonNumber.takeIf { it > 0 } ?: 1,
                                        episode = item.episodeNumber.takeIf { it > 0 } ?: 1,
                                        posterPath = item.posterPath,
                                        backdropPath = item.backdropPath
                                    )
                                )
                            } else {
                                toasts.info("No sample title available yet")
                            }
                        }
                    }

                    else -> selectTab("home")
                }
            }

            "switchProfile" -> {
                val pid = intVal("profileId") ?: intVal("id") ?: 0
                if (pid > 0) switchProfile(pid)
            }

            "toast" -> {
                val message = str("message") ?: str("text") ?: ""
                val level = (str("level") ?: str("kind") ?: "info").lowercase()
                if (message.isNotBlank()) {
                    when (level) {
                        "error", "danger" -> toasts.error(message)
                        "success" -> toasts.success(message)
                        else -> toasts.info(message)
                    }
                }
            }

            "setIntro" -> {
                boolVal("enabled")?.let { setIntroEnabled(it) }
                val id = str("introId") ?: str("id")
                if (!id.isNullOrBlank()) chooseIntro(id)
                if (boolVal("preview") == true) {
                    showWelcome = false
                    previewIntro()
                }
            }

            "syncLabels" -> {
                loadLabelConfig()
            }

            "togglePerfHud" -> {
                val explicit = boolVal("enabled")
                showPerfHud = explicit ?: !showPerfHud
                toasts.info(if (showPerfHud) "Performance HUD enabled" else "Performance HUD hidden")
            }

            "search" -> {
                val query = (str("query") ?: str("q")).orEmpty().trim()
                if (query.isNotEmpty()) {
                    showWelcome = false
                    pendingSearchQuery = query
                    selectTab("search")
                }
            }

            "openDetails" -> {
                val tmdbId = intVal("tmdbId") ?: 0
                if (tmdbId > 0) {
                    val mediaType = if (str("mediaType") == "tv") "tv" else "movie"
                    val title = str("title").orEmpty()
                    val season = (intVal("season") ?: 1).coerceAtLeast(1)
                    val episode = (intVal("episode") ?: 1).coerceAtLeast(1)
                    showWelcome = false
                    showProfileGate = false
                    closeSettingsTick++
                    pendingDetailTab = null
                    push(
                        Route.Detail(
                            mediaType = mediaType,
                            tmdbId = tmdbId,
                            title = title,
                            posterPath = str("posterPath"),
                            backdropPath = str("backdropPath"),
                            season = season,
                            episode = episode
                        )
                    )
                }
            }

            "play" -> {
                val tmdbId = intVal("tmdbId") ?: 0
                val currentPlayer = stack.lastOrNull() as? Route.Player
                if (tmdbId > 0 && (currentPlayer == null || currentPlayer.tmdbId != tmdbId)) {
                    val mediaType = if (str("mediaType") == "tv") "tv" else "movie"
                    val season = (intVal("season") ?: 1).coerceAtLeast(1)
                    val episode = (intVal("episode") ?: 1).coerceAtLeast(1)
                    showWelcome = false
                    quickPlay(mediaType, tmdbId, season, episode)
                } else {
                    remotePlaybackAction = System.nanoTime() to obj
                }
            }

            "pause", "resume", "toggle", "seek", "stop", "subtitleOffset", "subtitleTrack", "audioTrack" -> {
                remotePlaybackAction = System.nanoTime() to obj
            }

            "ping" -> {
                toasts.info("Ping received from Control Panel")
                controlClient.sendHeartbeatNow()
            }

            "checkUpdate" -> {
                checkForUpdates(manual = true)
            }

            "installUpdate" -> {
                installAvailableUpdate()
            }
        }
    }

    private suspend fun pickSampleMediaItem(preferTv: Boolean): MediaItemDto? {
        val pool = buildList {
            homeRows.forEach { addAll(it.items) }
            trendingItems?.let { addAll(it) }
        }.filter { it.tmdbId > 0 || it.id > 0 }

        val localMatch = if (preferTv) {
            pool.firstOrNull { it.mediaType == "tv" && (it.backdropPath != null || it.posterPath != null) }
                ?: pool.firstOrNull { it.mediaType == "tv" }
        } else {
            pool.firstOrNull { it.backdropPath != null && it.posterPath != null }
                ?: pool.firstOrNull { it.posterPath != null || it.backdropPath != null }
                ?: pool.firstOrNull()
        }
        if (localMatch != null) return localMatch

        val trending = runCatching { trendingOrForYou() }.getOrDefault(emptyList())
        val trendingMatch = if (preferTv) {
            trending.firstOrNull { it.mediaType == "tv" }
        } else {
            trending.firstOrNull { it.backdropPath != null && it.posterPath != null }
                ?: trending.firstOrNull()
        }
        if (trendingMatch != null) return trendingMatch

        val type = if (preferTv) "tv" else "movie"
        val minVotes = if (preferTv) "200" else "500"
        return runCatching {
            hub.catalog(
                type = type,
                sortBy = "popularity.desc",
                minVotes = minVotes,
                genre = "",
                decade = "",
                page = 1,
                limit = 5
            ).results.firstOrNull { it.posterPath != null || it.backdropPath != null }
        }.getOrNull()
    }

    /** Opens the player directly on a downloaded file without searching indexers. */
    fun openDirectPlayer(item: MediaItemDto, season: Int = 0, episode: Int = 0) {
        val tmdbId = item.tmdbId.takeIf { it > 0 } ?: item.id
        val meta = item.downloadMeta
        val resolvedSeason = if (season > 0) season else (item.seasonNumber.takeIf { it > 0 } ?: 1)
        val resolvedEpisode = if (episode > 0) episode else (item.episodeNumber.takeIf { it > 0 } ?: 1)
        val infoHash = meta?.infoHash?.ifBlank { item.lastInfoHash.orEmpty() }
            ?: item.lastInfoHash.orEmpty()
        if (infoHash.isBlank()) {
            quickPlay(item.mediaType, tmdbId, resolvedSeason, resolvedEpisode)
            return
        }
        push(
            Route.Player(
                mediaType = item.mediaType,
                tmdbId = tmdbId,
                title = item.resolvedTitle,
                season = resolvedSeason,
                episode = resolvedEpisode,
                infoHash = infoHash,
                isLocal = true,
                posterPath = item.posterPath,
                backdropPath = item.backdropPath,
                resumeSec = item.currentTimeSec
            )
        )
    }

    suspend fun deleteDownload(
        infoHash: String,
        unpinPermanent: Boolean = false
    ): DeleteDownloadResponseDto = hub.deleteDownload(infoHash, unpinPermanent)

    suspend fun toggleDownloadPermanent(item: MediaItemDto, permanent: Boolean) {
        val infoHash = item.downloadMeta?.infoHash?.ifBlank { item.lastInfoHash.orEmpty() }
            ?: item.lastInfoHash.orEmpty()
        if (infoHash.isBlank()) return
        val tmdbId = item.tmdbId.takeIf { it > 0 } ?: item.id
        hub.setPermanent(
            infoHash = infoHash,
            tmdbId = tmdbId,
            mediaType = item.mediaType,
            title = item.resolvedTitle,
            permanent = permanent
        )
    }

    suspend fun loadDownloadEpisodeSpecs(
        infoHash: String,
        season: Int,
        episode: Int
    ): DownloadSpecsResponseDto = hub.downloadSpecs(infoHash, season, episode)

    override fun onCleared() {
        controlClient.stop()
        super.onCleared()
    }

    /**
     * Bumped when Home should land on its top row again (a profile switch,
     * whatever the previous profile's remembered row was).
     */
    var homeTopTick by mutableIntStateOf(0)
        private set

    fun refreshAll() {
        refreshTick++
        loadLabelConfig()
        resetHome()
        loadHome(force = true)
    }

    /* --------------------------------------------------- long shelves (paging) */

    /**
     * Rows that hold only the first slice of a longer list.
     *
     * Today that is the watchlist: the discovery payload caps it at 40 of
     * however many hundreds it holds, and it is the row the viewer is most
     * likely to own in full. A hand-made row added later inherits the same
     * behaviour by naming its row type here — the mechanism is not specific to
     * the watchlist.
     *
     * Category shelves are deliberately not paged: their query is the list that
     * belongs in the row, and there is no intent for a genre rail to run on
     * forever.
     */
    private var rowEndedIds by mutableStateOf<Set<String>>(emptySet())

    /** Rows with a fetch in flight, so a burst of scrolling cannot stack them. */
    var loadingRowIds by mutableStateOf<Set<String>>(emptySet())
        private set

    fun isRowLoading(rowId: String): Boolean = rowId in loadingRowIds

    /** True while [row] has titles behind it that are not on the shelf yet. */
    fun rowHasMore(row: RowDto): Boolean {
        if (row.id in rowEndedIds || row.id in loadingRowIds) return false
        return when (row.type) {
            // The payload carries a total; anything under it is still to come.
            // Some rows ship a total smaller than a page, so fall back to the
            // "a full page means there may be another" rule.
            "local-watchlist" ->
                row.count > row.items.size || (row.count <= 0 && row.items.size >= ROW_PAGE)
            else -> false
        }
    }

    /**
     * Pulls the next slice into [row]. Safe to call repeatedly: a row with a
     * fetch in flight, or one that has run out, is ignored.
     */
    fun loadMoreRow(row: RowDto) {
        if (!rowHasMore(row)) return
        loadingRowIds = loadingRowIds + row.id
        viewModelScope.launch {
            try {
                when (row.type) {
                    "local-watchlist" -> {
                        // The watchlist endpoint returns the whole list in one
                        // call, so this is a single fetch rather than a page
                        // loop: the shelf simply becomes complete.
                        val all = hub.watchlist()
                            .sortedByDescending { it.addedAt }
                            .map { it.toMediaItem() }
                        replaceRowItems(row.id, all)
                        rowEndedIds = rowEndedIds + row.id
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Leave the shelf as it is; a later scroll tries again.
            } finally {
                loadingRowIds = loadingRowIds - row.id
            }
        }
    }

    private fun replaceRowItems(rowId: String, items: List<local.mediahub.tv.core.MediaItemDto>) {
        homeRows = homeRows.map { if (it.id == rowId) it.copy(items = items) else it }
    }

    fun resetHome() {
        categoryJob?.cancel()
        homeWarming = false
        rowEndedIds = emptySet()
        loadingRowIds = emptySet()
        homeRows = emptyList()
        homeLoaded = false
    }
}

/** A Home shelf that only the catalogue endpoint can supply. */
private data class CategorySpec(
    val id: String,
    val label: String,
    val mediaType: String,
    val sortBy: String,
    val minVotes: String,
    val genre: String = ""
)

/**
 * The extra category shelves shown under the personal rows. Kept deliberately
 * close to the web client's curated rails so the two surfaces read the same,
 * but expressed as catalogue queries because those work in production too.
 */
private val CATEGORY_ROWS = listOf(
    CategorySpec("cat-trending", "Trending Now", "movie", "popularity.desc", "1000"),
    CategorySpec("cat-popular-tv", "Popular Series", "tv", "popularity.desc", "200"),
    CategorySpec("cat-top-rated", "Top Rated", "movie", "vote_average.desc", "3000"),
    CategorySpec("cat-action", "Action & Adventure", "movie", "popularity.desc", "500", "28"),
    CategorySpec("cat-comedy", "Comedy", "movie", "popularity.desc", "500", "35"),
    CategorySpec("cat-drama", "Drama", "movie", "vote_count.desc", "1000", "18"),
    CategorySpec("cat-scifi", "Sci-Fi", "movie", "popularity.desc", "300", "878"),
    CategorySpec("cat-thriller", "Thrillers", "movie", "popularity.desc", "500", "53"),
    CategorySpec("cat-horror", "Horror", "movie", "popularity.desc", "300", "27"),
    CategorySpec("cat-crime", "Crime", "movie", "vote_count.desc", "500", "80"),
    CategorySpec("cat-animation", "Animation", "movie", "popularity.desc", "300", "16"),
    CategorySpec("cat-documentary", "Documentaries", "movie", "vote_count.desc", "200", "99")
)

/** A full shelf slice, used to tell "there may be more" from "that was all". */
private const val ROW_PAGE = 40
