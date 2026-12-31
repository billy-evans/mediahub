package local.mediahub.tv.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.ProvideScreenMetrics
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvLazyRowItem
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.core.CreditPersonDto
import local.mediahub.tv.core.EnrichedMediaResponse
import local.mediahub.tv.core.EpisodeDto
import local.mediahub.tv.core.MediaDetailsDto
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.OmdbDto
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.ProgressResolveDto
import local.mediahub.tv.core.ProgressUpdate
import local.mediahub.tv.core.StudioDto
import local.mediahub.tv.core.TitleCreditsDto
import local.mediahub.tv.core.WatchlistDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.PlayableStream
import local.mediahub.tv.ui.PlaybackResolver
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.BackdropTargetHeight
import local.mediahub.tv.ui.components.BackdropTargetWidth
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.HeroTargetHeight
import local.mediahub.tv.ui.components.HeroTargetWidth
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.LogoBitmapCache
import local.mediahub.tv.ui.components.MediaLabel
import local.mediahub.tv.ui.components.MediaLabelColors
import local.mediahub.tv.ui.components.PersonTargetHeight
import local.mediahub.tv.ui.components.PersonTargetWidth
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvActionMenu
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.TvDialogShell
import local.mediahub.tv.ui.components.TvMaturityTag
import local.mediahub.tv.ui.components.animatedBorder
import local.mediahub.tv.ui.components.artworkRequest
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.detailLogoDrawSize
import local.mediahub.tv.ui.components.prefetchArtwork
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.voteCountLabel
import local.mediahub.tv.ui.extractLocalFormatBadges
import local.mediahub.tv.ui.formatDetailPlayLabel
import local.mediahub.tv.ui.isReady
import local.mediahub.tv.ui.resolveDetailPlayTarget
import local.mediahub.tv.ui.sortCollectionChronologically
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DetailScreen(
    vm: AppViewModel,
    route: Route.Detail,
    onClose: () -> Unit,
    onOpenSources: (Int, Int) -> Unit,
    onPlay: (Route.Player) -> Unit,
    onPersonClick: (Int, String) -> Unit
) {
    var enriched by remember(route.key) { mutableStateOf<EnrichedMediaResponse?>(null) }
    var fullCredits by remember(route.key) { mutableStateOf<TitleCreditsDto?>(null) }
    var creditsLoaded by remember(route.key) { mutableStateOf(false) }
    var progress by remember(route.key) { mutableStateOf<ProgressResolveDto?>(null) }
    var episodeProgress by remember(route.key) {
        mutableStateOf<Map<Pair<Int, Int>, ProgressDto>>(emptyMap())
    }
    var localOnServer by remember(route.key) { mutableStateOf(false) }
    var localBadges by remember(route.key) { mutableStateOf<List<String>>(emptyList()) }

    var episodeMenuEp by remember { mutableStateOf<EpisodeDto?>(null) }
    var episodeSheetEp by remember { mutableStateOf<EpisodeDto?>(null) }
    var watchUndo by remember { mutableStateOf<WatchUndo?>(null) }

    var inWatchlist by remember(route.key) { mutableStateOf(false) }
    var loading by remember(route.key) { mutableStateOf(true) }
    var error by remember(route.key) { mutableStateOf<String?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var busyWatchlist by remember { mutableStateOf(false) }
    var trailerPreparing by remember { mutableStateOf(false) }

    var inSectionMode by remember(route.key) { mutableStateOf(false) }
    var focusedEpisode by remember(route.key) { mutableStateOf<EpisodeDto?>(null) }
    var focusedSimilar by remember(route.key) { mutableStateOf<MediaItemDto?>(null) }

    val playFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val tabsFocus = remember { FocusRequester() }

    // Dedicated lazy-row controllers keyed per title route: each owns its LazyListState,
    // guarantees exact 40dp start/end alignment, and restores the exact focused item when
    // re-entering a scrolled row without ever crashing on an off-screen index-0 requester.
    val seasonsListState = remember(route.key) { LazyListState() }
    val episodesListState = remember(route.key) { LazyListState() }
    val suggestedListState = remember(route.key) { LazyListState() }
    val castListState = remember(route.key) { LazyListState() }
    val collectionListState = remember(route.key) { LazyListState() }
    val studiosListState = remember(route.key) { LazyListState() }

    val seasonsController = rememberTvLazyRowController(seasonsListState)
    val episodesController = rememberTvLazyRowController(episodesListState)
    val suggestedController = rememberTvLazyRowController(suggestedListState)
    val castController = rememberTvLazyRowController(castListState)
    val collectionController = rememberTvLazyRowController(collectionListState)
    val studiosController = rememberTvLazyRowController(studiosListState)

    val scope = rememberCoroutineScope()
    val resolver = remember { PlaybackResolver(vm.hub) }
    val artContext = LocalContext.current
    val artDensity = LocalDensity.current.density

    var selectedSeason by remember(route.key) {
        mutableIntStateOf(route.season.coerceAtLeast(1))
    }
    var seasonEpisodes by remember(route.key) {
        mutableStateOf<List<EpisodeDto>>(emptyList())
    }
    var loadingEpisodes by remember(route.key) { mutableStateOf(false) }
    var seasonChangeTick by remember(route.key) { mutableIntStateOf(0) }
    var manualSeasonPick by remember(route.key) { mutableStateOf(false) }

    LaunchedEffect(route.mediaType, route.tmdbId, selectedSeason) {
        if (route.mediaType != "tv") return@LaunchedEffect
        loadingEpisodes = true
        seasonEpisodes = runCatching {
            vm.hub.seasonEpisodes(route.tmdbId, selectedSeason).episodes
        }.getOrDefault(emptyList())
        loadingEpisodes = false
        focusedEpisode = seasonEpisodes.firstOrNull()
    }

    suspend fun load() {
        loading = true
        error = null
        try {
            enriched = vm.hub.enriched(route.mediaType, route.tmdbId)
            val resolvedProg = runCatching {
                vm.hub.resolveProgress(route.mediaType, route.tmdbId, route.season, route.episode)
            }.getOrNull()
            progress = resolvedProg
            inWatchlist = runCatching {
                vm.hub.watchlist().any { it.tmdbId == route.tmdbId && it.mediaType == route.mediaType }
            }.getOrDefault(false)
            episodeProgress = runCatching {
                vm.hub.progress()
                    .filter { it.mediaType == route.mediaType && it.tmdbId == route.tmdbId }
                    .associateBy { it.seasonNumber to it.episodeNumber }
            }.getOrDefault(emptyMap())

            // Check whether this title already lives ready on the server + read quality tags
            val downloadsMatch = runCatching {
                vm.hub.downloads().items.any {
                    it.mediaType == route.mediaType &&
                        (it.tmdbId == route.tmdbId || it.id == route.tmdbId)
                }
            }.getOrDefault(false)
            val qbitMatch = runCatching {
                val hash = resolvedProg?.preferredHash?.lowercase()
                if (hash.isNullOrBlank()) null
                else vm.hub.qbitStatus().firstOrNull {
                    it.hash.equals(hash, ignoreCase = true) && it.isReady()
                }
            }.getOrNull()
            localOnServer = downloadsMatch || resolvedProg?.isLocalReady == true || qbitMatch != null
            localBadges = qbitMatch?.let { extractLocalFormatBadges(it.name) }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load this title"
        } finally {
            loading = false
        }
    }

    fun refreshProgressState() {
        scope.launch {
            episodeProgress = runCatching {
                vm.hub.progress()
                    .filter { it.mediaType == route.mediaType && it.tmdbId == route.tmdbId }
                    .associateBy { it.seasonNumber to it.episodeNumber }
            }.getOrDefault(episodeProgress)
            progress = runCatching {
                vm.hub.resolveProgress(route.mediaType, route.tmdbId, route.season, route.episode)
            }.getOrNull() ?: progress
        }
    }

    val details = enriched?.details
    val isSeries = route.mediaType == "tv"
    val seasons = remember(details?.seasons) {
        details?.seasons.orEmpty()
            .filter { it.seasonNumber > 0 }
            .sortedBy { it.seasonNumber }
    }

    val playTarget = remember(
        route.mediaType,
        route.season,
        route.episode,
        seasons,
        progress,
        episodeProgress
    ) {
        resolveDetailPlayTarget(
            mediaType = route.mediaType,
            routeSeason = route.season,
            routeEpisode = route.episode,
            seasons = seasons,
            resolvedProgress = progress,
            episodeProgress = episodeProgress
        )
    }

    // Keep the Episodes rail aligned with whichever season Play/Resume targets
    // until the user explicitly picks another season chip.
    LaunchedEffect(playTarget.season, seasons.size) {
        if (isSeries && !manualSeasonPick && playTarget.season > 0 && selectedSeason != playTarget.season) {
            if (seasons.isEmpty() || seasons.any { it.seasonNumber == playTarget.season }) {
                selectedSeason = playTarget.season
            }
        }
    }

    // Prefetch artwork at the exact draw dimensions so Coil cache keys match 1:1
    LaunchedEffect(enriched?.similar) {
        enriched?.similar.orEmpty()
            .filter { it.posterPath != null }
            .take(10)
            .forEach { item ->
                val backdrop = vm.hoverDetailsFor(item).backdropPath
                    ?: item.backdropPath ?: item.posterPath
                artContext.prefetchArtwork(
                    vm.api.imageUrl(backdrop, ArtworkSize.backdrop(SuggestedCardWidth, artDensity)),
                    StillTargetWidth,
                    StillTargetHeight
                )
            }
    }
    LaunchedEffect(seasonEpisodes) {
        seasonEpisodes.take(8).forEach { episode ->
            artContext.prefetchArtwork(
                vm.api.imageUrl(episode.stillPath, ArtworkSize.still(EpisodeCardWidth, artDensity)),
                StillTargetWidth,
                StillTargetHeight
            )
        }
    }
    LaunchedEffect(fullCredits) {
        fullCredits?.cast.orEmpty().take(10).forEach { person ->
            artContext.prefetchArtwork(
                vm.api.imageUrl(person.profilePath, ArtworkSize.portrait(PersonCardWidth, artDensity)),
                PersonTargetWidth,
                PersonTargetHeight
            )
        }
    }

    fun markWatched(episode: EpisodeDto) {
        val season = selectedSeason
        val previous = episodeProgress[season to episode.episodeNumber]
        val total = when {
            previous != null && previous.totalDurationSec > 0 -> previous.totalDurationSec
            episode.runtime > 0 -> episode.runtime * 60.0
            else -> 60.0
        }
        scope.launch {
            runCatching {
                vm.hub.saveProgress(
                    ProgressUpdate(
                        tmdbId = route.tmdbId,
                        mediaType = route.mediaType,
                        seasonNumber = season,
                        episodeNumber = episode.episodeNumber,
                        title = details?.resolvedTitle?.takeIf { it.isNotBlank() } ?: route.title,
                        posterPath = details?.posterPath ?: route.posterPath,
                        backdropPath = details?.backdropPath ?: route.backdropPath,
                        currentTimeSec = total,
                        totalDurationSec = total,
                        lastInfoHash = previous?.lastInfoHash
                    )
                )
            }.onSuccess {
                watchUndo = WatchUndo(season, episode.episodeNumber, previous, wasWatched = true)
                vm.toasts.show("Marked as watched")
                refreshProgressState()
            }.onFailure {
                vm.toasts.error(it.message ?: "Could not mark as watched")
            }
        }
    }

    fun markUnwatched(episode: EpisodeDto) {
        val season = selectedSeason
        val previous = episodeProgress[season to episode.episodeNumber]
        scope.launch {
            runCatching {
                vm.hub.deleteProgress(route.tmdbId, route.mediaType, season, episode.episodeNumber)
            }.onSuccess {
                watchUndo = WatchUndo(season, episode.episodeNumber, previous, wasWatched = false)
                vm.toasts.show("Marked as unwatched")
                refreshProgressState()
            }.onFailure {
                vm.toasts.error(it.message ?: "Could not mark as unwatched")
            }
        }
    }

    fun restoreWatching(undo: WatchUndo) {
        scope.launch {
            runCatching {
                val previous = undo.previous
                if (previous != null) {
                    vm.hub.saveProgress(
                        ProgressUpdate(
                            tmdbId = route.tmdbId,
                            mediaType = route.mediaType,
                            seasonNumber = undo.season,
                            episodeNumber = undo.episode,
                            title = previous.title.ifBlank { route.title },
                            posterPath = previous.posterPath ?: route.posterPath,
                            backdropPath = previous.backdropPath ?: route.backdropPath,
                            currentTimeSec = previous.currentTimeSec,
                            totalDurationSec = previous.totalDurationSec,
                            lastInfoHash = previous.lastInfoHash
                        )
                    )
                } else {
                    vm.hub.deleteProgress(route.tmdbId, route.mediaType, undo.season, undo.episode)
                }
            }.onSuccess {
                watchUndo = null
                vm.toasts.show("Undone")
                refreshProgressState()
            }.onFailure {
                vm.toasts.error(it.message ?: "Could not undo")
            }
        }
    }

    val rowMemory = rememberRowFocusMemory()

    LaunchedEffect(selectedSeason, seasons.size) {
        val index = seasons.indexOfFirst { it.seasonNumber == selectedSeason }
        if (index >= 0) seasonsController.reset(index)
    }

    LaunchedEffect(seasonChangeTick, seasonEpisodes, loadingEpisodes) {
        if (seasonChangeTick == 0 || loadingEpisodes || seasonEpisodes.isEmpty()) {
            return@LaunchedEffect
        }
        episodesController.reset(0)
        delay(80)
        episodesController.focusRemembered(scope, seasonEpisodes.size, overrideIndex = 0)
    }

    LaunchedEffect(route.tmdbId, route.mediaType, route.season, route.episode) {
        load()
    }

    LaunchedEffect(vm.refreshTick) {
        if (vm.refreshTick > 0) load()
    }

    LaunchedEffect(route.tmdbId, route.mediaType) {
        creditsLoaded = false
        try {
            fullCredits = runCatching {
                vm.hub.credits(route.mediaType, route.tmdbId)
            }.getOrNull()
        } finally {
            creditsLoaded = true
        }
    }

    if (!loading && error == null) {
        RequestFocusOnAppear(playFocus, key = "detail-play-${route.key}")
    } else {
        RequestFocusOnAppear(backFocus, key = "detail-back-${route.key}-$loading-$error")
    }

    val title = details?.resolvedTitle?.takeIf { it.isNotBlank() } ?: route.title

    fun startPlayback(fromStart: Boolean = false) {
        if (resolving) return
        val targetSeason = if (isSeries) playTarget.season else 0
        val targetEpisode = if (isSeries) playTarget.episode else 0
        val targetResumeSec = if (fromStart || !playTarget.canResume) 0.0 else playTarget.resumeSec

        val preferred = progress?.preferredHash
        val sameTarget = !isSeries ||
            (progress?.seasonNumber == targetSeason && progress?.episodeNumber == targetEpisode)
        if (preferred != null && progress?.isLocalReady == true && sameTarget) {
            onPlay(
                Route.Player(
                    mediaType = route.mediaType,
                    tmdbId = route.tmdbId,
                    title = title,
                    season = targetSeason,
                    episode = targetEpisode,
                    infoHash = preferred,
                    isLocal = true,
                    posterPath = details?.posterPath ?: route.posterPath,
                    backdropPath = details?.backdropPath ?: route.backdropPath,
                    resumeSec = targetResumeSec
                )
            )
            return
        }
        resolving = true
        scope.launch {
            try {
                val playable: PlayableStream? = resolver.resolve(
                    route.mediaType,
                    route.tmdbId,
                    targetSeason,
                    targetEpisode,
                    title = title
                )
                if (playable == null) {
                    vm.toasts.show("No sources yet — pick one in Sources")
                    onOpenSources(targetSeason, targetEpisode)
                } else {
                    val local = playable.isLocal ||
                        vm.prepareStream(playable.stream, route.tmdbId, route.mediaType, title)
                    onPlay(
                        Route.Player(
                            mediaType = route.mediaType,
                            tmdbId = route.tmdbId,
                            title = title,
                            season = targetSeason,
                            episode = targetEpisode,
                            infoHash = playable.stream.infoHash,
                            isLocal = local,
                            posterPath = details?.posterPath ?: route.posterPath,
                            backdropPath = details?.backdropPath ?: route.backdropPath,
                            resumeSec = targetResumeSec
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.toasts.error(e.message ?: "Could not start playback")
            } finally {
                resolving = false
            }
        }
    }

    val backdropPath = details?.backdropPath ?: route.backdropPath ?: details?.posterPath ?: route.posterPath
    val backdropPreviewUrl = vm.api.imageUrl(backdropPath, ArtworkSize.billboard(artDensity))
    val backdropHeroUrl = vm.api.imageUrl(backdropPath, ArtworkSize.hero(artDensity))
    val previewRequest = remember(backdropPreviewUrl) {
        artworkRequest(artContext, backdropPreviewUrl, BackdropTargetWidth, BackdropTargetHeight)
    }
    val heroRequest = remember(backdropHeroUrl) {
        artworkRequest(artContext, backdropHeroUrl, HeroTargetWidth, HeroTargetHeight)
    }

    // Immediate logo lookup from cache + enriched confirmation without resetting
    var titleLogoUrl by remember(route.key) {
        mutableStateOf(vm.cachedTitleLogoUrl(route.mediaType, route.tmdbId, route.logoPath))
    }
    LaunchedEffect(route.mediaType, route.tmdbId, details?.logoPath) {
        val known = details?.logoPath ?: route.logoPath
        val resolved = vm.logoUrlFor(known) ?: vm.titleLogoUrl(route.mediaType, route.tmdbId)
        if (resolved != null) {
            titleLogoUrl = resolved
            vm.prefetchLogo(resolved)
        }
    }

    val reveal = remember(route.key) { Animatable(0f) }
    LaunchedEffect(route.key) {
        reveal.animateTo(1f, tween(Motion.BillboardMs, easing = Motion.EaseOut))
    }
    val revealed = reveal.value

    val stage by animateFloatAsState(
        targetValue = if (inSectionMode) 1f else 0f,
        animationSpec = tween(240, easing = Motion.EaseOut),
        label = "detailStage"
    )
    val sectionDimAlpha by animateFloatAsState(
        targetValue = if (inSectionMode) 0.78f else 0f,
        animationSpec = tween(240, easing = Motion.EaseOut),
        label = "detailDim"
    )

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val heroFullHeight = (screenHeight - 134.dp).coerceAtLeast(350.dp)
    val compactHeaderHeight = 62.dp
    val dockTop = lerp(heroFullHeight, compactHeaderHeight, stage)

    // Screen-sized half-res scrim baked once into an ImageBitmap (zero per-frame gradient shaders)
    val scrimW = (960f * artDensity / 2f).toInt().coerceAtLeast(480)
    val scrimH = (540f * artDensity / 2f).toInt().coerceAtLeast(270)
    val detailScrim = remember(scrimW, scrimH) { buildDetailScrimBitmap(scrimW, scrimH) }

    CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
        Box(modifier = Modifier.fillMaxSize().background(MediaHubColors.Background)) {
            // Full-bleed backdrop: warm billboard preview underneath + crisp hero layer
            if (previewRequest != null) {
                AsyncImage(
                    model = previewRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (heroRequest != null) {
                AsyncImage(
                    model = heroRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = 0.45f + 0.55f * revealed
                            val zoom = 1.035f - 0.035f * revealed
                            scaleX = zoom
                            scaleY = zoom
                        }
                )
            }

            Image(
                bitmap = detailScrim,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize()
            )

            if (sectionDimAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = sectionDimAlpha }
                        .background(MediaHubColors.Background)
                )
            }

            // Prepare section model data unconditionally so activeSection doesn't reset mid-load
            val directors = fullCredits?.directors.orEmpty()
            val mainCast = remember(fullCredits) {
                fullCredits?.cast.orEmpty()
                    .filter { !it.character.contains("Additional Voices", ignoreCase = true) }
                    .take(MAIN_CAST_COUNT)
            }
            val people = remember(mainCast, directors) {
                buildList {
                    mainCast.forEach { add(it to it.character) }
                    directors.forEach { add(it to it.job.ifBlank { "Director" }) }
                }
            }
            val castCount = mainCast.size
            val studios = enriched?.studios.orEmpty()
            val similar = remember(enriched?.similar) {
                enriched?.similar.orEmpty().filter { it.posterPath != null }
            }
            val collection = enriched?.collection
            val collectionParts = remember(collection?.parts) {
                sortCollectionChronologically(collection?.parts.orEmpty())
            }
            val hasCollection = collectionParts.size > 1
            val omdb = enriched?.omdb

            val sectionKeys = remember(isSeries, seasons.size, similar.size, people.size, hasCollection) {
                buildList {
                    if (isSeries && seasons.isNotEmpty()) add("Episodes")
                    if (similar.isNotEmpty()) add("Suggested")
                    if (people.isNotEmpty()) add("Cast & Crew")
                    add("Details")
                    if (hasCollection) add("Collection")
                }
            }
            var selectedTab by remember(route.key) { mutableStateOf<String?>(null) }
            val activeSection = selectedTab?.takeIf { it in sectionKeys }
                ?: sectionKeys.firstOrNull()
                ?: "Details"

            val detailLayout = LocalTvDesignConfig.current.detailLayout
            val isKnownCustomDetail = detailLayout in setOf(
                "split-dossier",
                "compact-actions-first",
                "tabbed-deck",
                "floating-glass-card"
            )

            val toggleWatchlistAction: () -> Unit = {
                busyWatchlist = true
                scope.launch {
                    try {
                        if (inWatchlist) {
                            vm.hub.removeWatchlist(route.tmdbId, route.mediaType)
                            inWatchlist = false
                            vm.toasts.show("Removed from My List")
                        } else {
                            vm.hub.addWatchlist(
                                WatchlistDto(
                                    tmdbId = route.tmdbId,
                                    mediaType = route.mediaType,
                                    title = title,
                                    posterPath = details?.posterPath ?: route.posterPath,
                                    releaseDate = details?.releaseDate
                                        ?: details?.firstAirDate.orEmpty()
                                ),
                                releaseYear = details?.year.orEmpty()
                            )
                            inWatchlist = true
                            vm.toasts.show("Added to My List")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        vm.toasts.error(e.message ?: "Could not update My List")
                    } finally {
                        busyWatchlist = false
                    }
                }
            }

            val trailerAction: () -> Unit = {
                trailerPreparing = true
                scope.launch {
                    val ready = vm.prepareTrailer(route.mediaType, route.tmdbId)
                    trailerPreparing = false
                    if (ready) {
                        onPlay(
                            Route.Player(
                                mediaType = route.mediaType,
                                tmdbId = route.tmdbId,
                                title = title,
                                season = 0,
                                episode = 0,
                                infoHash = "trailer",
                                posterPath = details?.posterPath ?: route.posterPath,
                                backdropPath = details?.backdropPath ?: route.backdropPath,
                                trailerUrl = vm.api.absolute(
                                    "/api/trailer/${route.mediaType}/${route.tmdbId}"
                                )
                            )
                        )
                    } else {
                        vm.toasts.error("Could not fetch the trailer")
                    }
                }
            }

            when {
                loading -> Box(modifier = Modifier.fillMaxSize()) {
                    LoadingState("Loading ${route.title}…")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = TvDimens.ScreenPaddingH, vertical = 24.dp)
                    ) {
                        BackButton(onClick = onClose, focusRequester = backFocus)
                    }
                }

                error != null -> Box(modifier = Modifier.fillMaxSize()) {
                    ErrorState(error.orEmpty()) { scope.launch { load() } }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = TvDimens.ScreenPaddingH, vertical = 24.dp)
                    ) {
                        BackButton(onClick = onClose, focusRequester = backFocus)
                    }
                }

                isKnownCustomDetail -> AdaptiveDetailLayout(
                    layoutId = detailLayout,
                    model = DetailLayoutModel(
                        vm = vm,
                        route = route,
                        title = title,
                        details = details,
                        omdb = omdb,
                        isSeries = isSeries,
                        seasons = seasons,
                        seasonEpisodes = seasonEpisodes,
                        selectedSeason = selectedSeason,
                        loadingEpisodes = loadingEpisodes,
                        episodeProgress = episodeProgress,
                        focusedEpisode = focusedEpisode,
                        focusedSimilar = focusedSimilar,
                        playTarget = playTarget,
                        resolving = resolving,
                        inWatchlist = inWatchlist,
                        busyWatchlist = busyWatchlist,
                        trailerKey = enriched?.youtubeTrailerKey.orEmpty(),
                        trailerPreparing = trailerPreparing,
                        localOnServer = localOnServer,
                        localBadges = localBadges,
                        titleLogoUrl = titleLogoUrl,
                        directors = directors,
                        crew = fullCredits?.crew.orEmpty(),
                        creditsLoaded = creditsLoaded,
                        people = people,
                        castCount = castCount,
                        totalCredits = fullCredits?.counts?.total ?: 0,
                        studios = studios,
                        similar = similar,
                        collectionName = collection?.name.orEmpty(),
                        collectionParts = collectionParts,
                        playFocus = playFocus,
                        backFocus = backFocus,
                        tabsFocus = tabsFocus,
                        seasonsController = seasonsController,
                        episodesController = episodesController,
                        suggestedController = suggestedController,
                        castController = castController,
                        collectionController = collectionController,
                        studiosController = studiosController
                    ),
                    callbacks = DetailLayoutCallbacks(
                        onClose = onClose,
                        onClearLogo = { titleLogoUrl = null },
                        onPlay = { startPlayback(fromStart = false) },
                        onStartOver = { startPlayback(fromStart = true) },
                        onToggleWatchlist = toggleWatchlistAction,
                        onAddToQueue = {
                            vm.queueTitle(
                                mediaType = route.mediaType,
                                tmdbId = route.tmdbId,
                                title = title,
                                season = if (route.mediaType == "tv") playTarget.season else null,
                                episode = if (route.mediaType == "tv") playTarget.episode else null
                            )
                        },
                        onSources = { onOpenSources(playTarget.season, playTarget.episode) },
                        onTrailer = trailerAction,
                        onSelectSeason = { seasonNum ->
                            if (seasonNum != selectedSeason) {
                                manualSeasonPick = true
                                selectedSeason = seasonNum
                                seasonChangeTick++
                            }
                        },
                        onOpenAllEpisodes = {
                            vm.push(
                                Route.SeasonEpisodes(
                                    tmdbId = route.tmdbId,
                                    title = title,
                                    season = selectedSeason,
                                    posterPath = details?.posterPath ?: route.posterPath
                                )
                            )
                        },
                        onFocusEpisode = { ep -> focusedEpisode = ep },
                        onEpisodeClick = { ep ->
                            vm.quickPlay(route.mediaType, route.tmdbId, selectedSeason, ep.episodeNumber)
                        },
                        onEpisodeLongClick = { ep -> episodeMenuEp = ep },
                        onToggleEpisodeWatched = { ep, watch ->
                            if (watch) markWatched(ep) else markUnwatched(ep)
                        },
                        onFocusSimilar = { item ->
                            focusedSimilar = item
                            vm.prefetchHoverDetails(item)
                        },
                        onOpenItem = { item ->
                            vm.push(
                                Route.Detail(
                                    mediaType = item.mediaType,
                                    tmdbId = item.id,
                                    title = item.resolvedTitle,
                                    posterPath = item.posterPath,
                                    backdropPath = item.backdropPath,
                                    logoPath = item.logoPath
                                )
                            )
                        },
                        onPersonClick = onPersonClick,
                        onSeeAllCredits = {
                            vm.push(
                                Route.FullCredits(
                                    mediaType = route.mediaType,
                                    tmdbId = route.tmdbId,
                                    title = title,
                                    posterPath = details?.posterPath ?: route.posterPath
                                )
                            )
                        },
                        onOpenStudio = { studio ->
                            vm.push(
                                Route.Studio(
                                    studioId = studio.id,
                                    name = studio.name,
                                    kind = studio.kind
                                )
                            )
                        }
                    )
                )

                else -> ProvideScreenMetrics("detailLayout") {
                    val detailMetrics = currentDesignMetrics("detailLayout")
                    val detailPadH = detailMetrics.safeScreenPaddingH.dp
                    val episodesFocusHandle = remember(route.key) { SectionFocusHandle() }
                    val suggestedFocusHandle = remember(route.key) { SectionFocusHandle() }
                    val castFocusHandle = remember(route.key) { SectionFocusHandle() }
                    val detailsFocusHandle = remember(route.key) { SectionFocusHandle() }

                    val pendingTab = vm.pendingDetailTab
                    LaunchedEffect(pendingTab, route.key, sectionKeys, creditsLoaded) {
                        val raw = pendingTab ?: return@LaunchedEffect
                        val mapped = mapPendingDetailTab(raw, sectionKeys)
                        if (mapped != null) {
                            selectedTab = mapped
                            inSectionMode = true
                            vm.consumePendingDetailTab()
                            delay(140)
                            runCatching { tabsFocus.requestFocus() }
                        } else if (creditsLoaded) {
                            vm.consumePendingDetailTab()
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = revealed
                                translationY = (1f - revealed) * 14.dp.toPx()
                            }
                    ) {
                        // ---- Stage 0: Full Disney+ Hero (slides smoothly upward on browse; kept composed so focus stays attached) ----
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(heroFullHeight)
                                .graphicsLayer {
                                    translationY = -stage * (heroFullHeight - compactHeaderHeight).toPx()
                                    alpha = (1f - stage * 1.45f).coerceIn(0f, 1f)
                                }
                                .padding(horizontal = detailPadH)
                        ) {
                            Spacer(Modifier.height(20.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .onFocusChanged { if (it.hasFocus) inSectionMode = false }
                                        .blockDpadEdges(left = true, right = true, up = true)
                                        .onPreviewKeyEvent { event ->
                                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                                runCatching { playFocus.requestFocus() }
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                ) {
                                    BackButton(onClick = onClose, focusRequester = backFocus)
                                }
                                if (localOnServer) {
                                    OnServerPill(badges = localBadges)
                                }
                                Spacer(Modifier.weight(1f))
                            }

                            Spacer(Modifier.weight(1f))

                            // Title Wordmark (synchronous from LogoBitmapCache when warm) or display heading
                            val logo = titleLogoUrl
                            val cachedLogo = LogoBitmapCache.get(logo)
                            when {
                                logo != null && cachedLogo != null -> {
                                    Image(
                                        bitmap = cachedLogo,
                                        contentDescription = title,
                                        contentScale = ContentScale.Fit,
                                        alignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .heightIn(max = 82.dp)
                                            .widthIn(max = 520.dp)
                                    )
                                }
                                logo != null -> {
                                    val (logoW, logoH) = detailLogoDrawSize(artDensity)
                                    AsyncImage(
                                        model = remember(logo, logoW, logoH) {
                                            artworkRequest(artContext, logo, logoW, logoH, Scale.FIT)
                                        },
                                        contentDescription = title,
                                        contentScale = ContentScale.Fit,
                                        alignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .heightIn(max = 82.dp)
                                            .widthIn(max = 520.dp),
                                        onSuccess = { LogoBitmapCache.putDrawable(logo, it.result.drawable) },
                                        onError = { titleLogoUrl = null }
                                    )
                                }
                                else -> {
                                    Text(
                                        text = title,
                                        color = MediaHubColors.TextPrimary,
                                        style = MaterialTheme.typography.displayLarge,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 620.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            DisneyMetaBar(details = details, omdb = omdb, route = route)

                            Spacer(Modifier.height(10.dp))
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 590.dp)
                                    .clipToBounds()
                            ) {
                                if (details?.tagline?.isNotBlank() == true) {
                                    Text(
                                        text = details.tagline,
                                        color = MediaHubColors.TextPrimary.copy(alpha = 0.78f),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontStyle = FontStyle.Italic
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                                val overview = details?.overview.orEmpty()
                                if (overview.isNotBlank()) {
                                    Text(
                                        text = overview,
                                        color = MediaHubColors.TextMuted,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            lineHeight = 17.sp
                                        ),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            DetailActionRow(
                                mediaType = route.mediaType,
                                playTarget = playTarget,
                                resolving = resolving,
                                inWatchlist = inWatchlist,
                                busyWatchlist = busyWatchlist,
                                trailerKey = enriched?.youtubeTrailerKey.orEmpty(),
                                trailerPreparing = trailerPreparing,
                                localOnServer = localOnServer,
                                playFocus = playFocus,
                                backFocus = backFocus,
                                tabsFocus = tabsFocus,
                                onHeroFocus = { inSectionMode = false },
                                onPlay = { startPlayback(fromStart = false) },
                                onStartOver = { startPlayback(fromStart = true) },
                                onToggleWatchlist = {
                                    busyWatchlist = true
                                    scope.launch {
                                        try {
                                            if (inWatchlist) {
                                                vm.hub.removeWatchlist(route.tmdbId, route.mediaType)
                                                inWatchlist = false
                                                vm.toasts.show("Removed from My List")
                                            } else {
                                                vm.hub.addWatchlist(
                                                    WatchlistDto(
                                                        tmdbId = route.tmdbId,
                                                        mediaType = route.mediaType,
                                                        title = title,
                                                        posterPath = details?.posterPath ?: route.posterPath,
                                                        releaseDate = details?.releaseDate
                                                            ?: details?.firstAirDate.orEmpty()
                                                    ),
                                                    releaseYear = details?.year.orEmpty()
                                                )
                                                inWatchlist = true
                                                vm.toasts.show("Added to My List")
                                            }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            vm.toasts.error(e.message ?: "Could not update My List")
                                        } finally {
                                            busyWatchlist = false
                                        }
                                    }
                                },
                                onAddToQueue = {
                                    vm.queueTitle(
                                        mediaType = route.mediaType,
                                        tmdbId = route.tmdbId,
                                        title = title,
                                        season = if (route.mediaType == "tv") playTarget.season else null,
                                        episode = if (route.mediaType == "tv") playTarget.episode else null
                                    )
                                },
                                onSources = { onOpenSources(playTarget.season, playTarget.episode) },
                                onTrailer = {
                                    trailerPreparing = true
                                    scope.launch {
                                        val ready = vm.prepareTrailer(route.mediaType, route.tmdbId)
                                        trailerPreparing = false
                                        if (ready) {
                                            onPlay(
                                                Route.Player(
                                                    mediaType = route.mediaType,
                                                    tmdbId = route.tmdbId,
                                                    title = title,
                                                    season = 0,
                                                    episode = 0,
                                                    infoHash = "trailer",
                                                    posterPath = details?.posterPath ?: route.posterPath,
                                                    backdropPath = details?.backdropPath ?: route.backdropPath,
                                                    trailerUrl = vm.api.absolute(
                                                        "/api/trailer/${route.mediaType}/${route.tmdbId}"
                                                    )
                                                )
                                            )
                                        } else {
                                            vm.toasts.error("Could not fetch the trailer")
                                        }
                                    }
                                }
                            )
                            Spacer(Modifier.height(14.dp))
                    }

                    // ---- Stage 1: Compact Sticky Context Header (visible when exploring tabs/rails) ----
                    if (stage > 0.05f) {
                        val headerAlpha = ((stage - 0.2f) / 0.8f).coerceIn(0f, 1f)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(compactHeaderHeight)
                                .graphicsLayer { alpha = headerAlpha }
                                .padding(horizontal = detailPadH),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    color = MediaHubColors.TextPrimary,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Black,
                                        fontSize = 20.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildCompactContextFacts(details, omdb, route),
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (localOnServer) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(TvDimens.RadiusPill))
                                        .background(MediaHubColors.LocalBlue.copy(alpha = 0.2f))
                                        .border(
                                            1.dp,
                                            MediaHubColors.LocalBlue.copy(alpha = 0.55f),
                                            RoundedCornerShape(TvDimens.RadiusPill)
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "ON SERVER",
                                        color = Color(0xFF93C5FD),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.8.sp
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(
                                text = formatDetailPlayLabel(playTarget, route.mediaType, resolving = false),
                                color = MediaHubColors.TextPrimary.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    // ---- Lower Dock: Tab Bar + Crossfading Section Canvas ----
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = dockTop)
                    ) {
                        val enterActiveSection: () -> Boolean = {
                            when (activeSection) {
                                "Episodes" -> episodesFocusHandle.requestEnter()
                                "Suggested" -> suggestedFocusHandle.requestEnter()
                                "Cast & Crew" -> castFocusHandle.requestEnter()
                                "Collection" -> collectionController.focusRemembered(scope, collectionParts.size)
                                else -> detailsFocusHandle.requestEnter()
                            }
                        }
                        DetailTabs(
                            selected = activeSection,
                            tabs = sectionKeys,
                            activeTabFocus = tabsFocus,
                            onReturnToHero = {
                                inSectionMode = false
                                runCatching { playFocus.requestFocus() }
                            },
                            onEnterSection = { enterActiveSection() },
                            onFocusedTab = { tab ->
                                inSectionMode = true
                                selectedTab = tab
                            },
                            onActivateTab = { tab ->
                                selectedTab = tab
                                inSectionMode = true
                                when (tab) {
                                    "Episodes" -> episodesFocusHandle.requestEnter()
                                    "Suggested" -> suggestedFocusHandle.requestEnter()
                                    "Cast & Crew" -> castFocusHandle.requestEnter()
                                    "Collection" -> collectionController.focusRemembered(scope, collectionParts.size)
                                    else -> detailsFocusHandle.requestEnter()
                                }
                            }
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            Crossfade(
                                targetState = activeSection,
                                animationSpec = tween(180, easing = Motion.EaseStandard),
                                label = "detailSection"
                            ) { section ->
                                when (section) {
                                    "Episodes" -> AdaptiveEpisodesSection(
                                        seasons = seasons,
                                        selectedSeason = selectedSeason,
                                        seasonEpisodes = seasonEpisodes,
                                        loadingEpisodes = loadingEpisodes,
                                        episodeProgress = episodeProgress,
                                        focusedEpisode = focusedEpisode ?: seasonEpisodes.firstOrNull(),
                                        seasonsController = seasonsController,
                                        episodesController = episodesController,
                                        tabsFocus = tabsFocus,
                                        artDensity = artDensity,
                                        imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
                                        onSelectSeason = { seasonNum ->
                                            if (seasonNum != selectedSeason) {
                                                manualSeasonPick = true
                                                selectedSeason = seasonNum
                                                seasonChangeTick++
                                            }
                                        },
                                        onOpenAllEpisodes = {
                                            vm.push(
                                                Route.SeasonEpisodes(
                                                    tmdbId = route.tmdbId,
                                                    title = title,
                                                    season = selectedSeason,
                                                    posterPath = details?.posterPath ?: route.posterPath
                                                )
                                            )
                                        },
                                        onFocusEpisode = { ep ->
                                            inSectionMode = true
                                            focusedEpisode = ep
                                        },
                                        onFocusSeason = { inSectionMode = true },
                                        onEpisodeClick = { ep ->
                                            vm.quickPlay(
                                                route.mediaType,
                                                route.tmdbId,
                                                selectedSeason,
                                                ep.episodeNumber
                                            )
                                        },
                                        onEpisodeLongClick = { ep -> episodeMenuEp = ep },
                                        onToggleWatched = { ep, watch ->
                                            if (watch) markWatched(ep) else markUnwatched(ep)
                                        },
                                        onNavigateUp = { runCatching { tabsFocus.requestFocus() } },
                                        focusHandle = episodesFocusHandle
                                    )

                                    "Suggested" -> AdaptiveSuggestedSection(
                                        similar = similar,
                                        focusedItem = focusedSimilar ?: similar.firstOrNull(),
                                        suggestedController = suggestedController,
                                        tabsFocus = tabsFocus,
                                        artDensity = artDensity,
                                        resolveItem = vm::hoverDetailsFor,
                                        imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
                                        onFocusItem = { item ->
                                            inSectionMode = true
                                            focusedSimilar = item
                                            vm.prefetchHoverDetails(item)
                                        },
                                        onOpenItem = { item ->
                                            vm.push(
                                                Route.Detail(
                                                    mediaType = item.mediaType,
                                                    tmdbId = item.id,
                                                    title = item.resolvedTitle,
                                                    posterPath = item.posterPath,
                                                    backdropPath = item.backdropPath,
                                                    logoPath = item.logoPath
                                                )
                                            )
                                        },
                                        onNavigateUp = { runCatching { tabsFocus.requestFocus() } },
                                        focusHandle = suggestedFocusHandle
                                    )

                                    "Cast & Crew" -> AdaptiveCastAndCrewSection(
                                        people = people,
                                        castCount = castCount,
                                        totalCredits = fullCredits?.counts?.total ?: 0,
                                        directors = directors,
                                        crew = fullCredits?.crew.orEmpty(),
                                        castController = castController,
                                        tabsFocus = tabsFocus,
                                        artDensity = artDensity,
                                        imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
                                        onFocusPerson = { inSectionMode = true },
                                        onPersonClick = onPersonClick,
                                        onSeeAll = {
                                            vm.push(
                                                Route.FullCredits(
                                                    mediaType = route.mediaType,
                                                    tmdbId = route.tmdbId,
                                                    title = title,
                                                    posterPath = details?.posterPath ?: route.posterPath
                                                )
                                            )
                                        },
                                        onNavigateUp = { runCatching { tabsFocus.requestFocus() } },
                                        focusHandle = castFocusHandle
                                    )

                                    "Collection" -> CollectionSection(
                                        collectionName = collection?.name.orEmpty(),
                                        parts = collectionParts,
                                        currentTmdbId = route.tmdbId,
                                        collectionController = collectionController,
                                        tabsFocus = tabsFocus,
                                        imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
                                        onFocusItem = { inSectionMode = true },
                                        onOpenItem = { item ->
                                            vm.push(
                                                Route.Detail(
                                                    mediaType = item.mediaType,
                                                    tmdbId = item.id,
                                                    title = item.resolvedTitle,
                                                    posterPath = item.posterPath,
                                                    backdropPath = item.backdropPath,
                                                    logoPath = item.logoPath
                                                )
                                            )
                                        }
                                    )

                                    else -> AdaptiveDetailsSection(
                                        title = title,
                                        details = details,
                                        omdb = omdb,
                                        directors = directors,
                                        studios = studios,
                                        studiosController = studiosController,
                                        tabsFocus = tabsFocus,
                                        artDensity = artDensity,
                                        imageUrlFor = { path, size -> vm.api.imageUrl(path, size) },
                                        onFocusStudio = { inSectionMode = true },
                                        onOpenStudio = { studio ->
                                            vm.push(
                                                Route.Studio(
                                                    studioId = studio.id,
                                                    name = studio.name,
                                                    kind = studio.kind
                                                )
                                            )
                                        },
                                        onNavigateUp = { runCatching { tabsFocus.requestFocus() } },
                                        focusHandle = detailsFocusHandle
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    episodeMenuEp?.let { episode ->
        val season = selectedSeason
        val saved = episodeProgress[season to episode.episodeNumber]
        val watched = saved != null && saved.totalDurationSec > 0 &&
            saved.currentTimeSec >= saved.totalDurationSec * 0.95
        TvActionMenu(
            title = "E${episode.episodeNumber} · ${episode.name}",
            actions = buildList {
                add("Play" to {
                    vm.quickPlay(
                        route.mediaType,
                        route.tmdbId,
                        season,
                        episode.episodeNumber
                    )
                })
                add("Episode details" to { episodeSheetEp = episode })
                if (watched) {
                    add("Mark as unwatched" to { markUnwatched(episode) })
                } else {
                    add("Mark as watched" to { markWatched(episode) })
                }
            },
            onDismiss = { episodeMenuEp = null }
        )
    }

    watchUndo?.let { undo ->
        TvActionMenu(
            title = if (undo.wasWatched) "Marked as watched" else "Marked as unwatched",
            actions = listOf(
                "Undo" to { restoreWatching(undo) },
                "Done" to { watchUndo = null }
            ),
            initialFocusIndex = 0,
            onDismiss = { watchUndo = null }
        )
    }

    episodeSheetEp?.let { episode ->
        val closeFocus = remember { FocusRequester() }
        RequestFocusOnAppear(closeFocus, key = episode.id)
        TvDialogShell(onDismiss = { episodeSheetEp = null }) {
            Column(
                modifier = Modifier
                    .widthIn(min = 520.dp, max = 700.dp)
                    .clip(RoundedCornerShape(TvDimens.RadiusLarge))
                    .background(MediaHubColors.Surface)
                    .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusLarge))
                    .padding(horizontal = 24.dp, vertical = 20.dp)
            ) {
                Text(
                    text = "S$selectedSeason E${episode.episodeNumber} · ${episode.name}",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                val facts = buildList {
                    if (episode.airDate.isNotBlank()) add(episode.airDate)
                    if (episode.runtime > 0) add("${episode.runtime} min")
                    if (episode.voteAverage > 0) add("★ " + String.format("%.1f", episode.voteAverage))
                }.joinToString("  ·  ")
                if (facts.isNotBlank()) {
                    Text(
                        text = facts,
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(14.dp))
                val body = episode.overview.ifBlank { "No synopsis for this episode." }
                Text(
                    text = body,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (episode.guestStars.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "GUEST CAST",
                        color = MediaHubColors.TextDim,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    episode.guestStars.sortedBy { it.order }.take(6)
                        .chunked(3)
                        .forEach { rowGuests ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                rowGuests.forEach { guest ->
                                    GuestCard(
                                        name = guest.name,
                                        character = guest.character,
                                        photoUrl = vm.api.imageUrl(
                                            guest.profilePath,
                                            ArtworkSize.portrait(48.dp, artDensity)
                                        )
                                    )
                                }
                            }
                        }
                }
                Spacer(Modifier.height(18.dp))
                TvButton(
                    text = "Close",
                    style = TvButtonStyle.Ghost,
                    focusRequester = closeFocus,
                    modifier = Modifier.blockDpadEdges(left = true, right = true, up = true, down = true),
                    onClick = { episodeSheetEp = null }
                )
            }
        }
    }
}

/* ----------------------------------------------------------- hero components */

@Composable
internal fun OnServerPill(badges: List<String>) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "ON SERVER",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RoundedCornerShape(TvDimens.RadiusPill))
                .background(MediaHubColors.LocalBlue.copy(alpha = 0.28f))
                .border(
                    1.dp,
                    MediaHubColors.LocalBlue.copy(alpha = 0.65f),
                    RoundedCornerShape(TvDimens.RadiusPill)
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
        badges.forEach { tag ->
            Text(
                text = tag,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(MediaHubColors.BorderStrong)
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
internal fun DisneyMetaBar(
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    route: Route.Detail
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val rating = details?.contentRating.orEmpty()
        if (rating.isNotBlank()) {
            TvMaturityTag(rating)
        }

        val facts = buildList {
            if (details?.year?.isNotEmpty() == true) add(details.year)
            if (route.mediaType == "tv") {
                details?.numberOfSeasons?.takeIf { it > 0 }?.let {
                    add("$it Season${if (it > 1) "s" else ""}")
                }
            } else {
                details?.effectiveRuntime?.takeIf { it > 0 }?.let {
                    add(formatRuntime(it))
                }
            }
            if (details?.genres?.isNotEmpty() == true) {
                add(details.genres.take(3).joinToString(" · ") { it.name })
            }
        }
        if (facts.isNotEmpty()) {
            Text(
                text = facts.joinToString("   •   "),
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }

        val tmdbScore = details?.voteAverage ?: 0.0
        if (tmdbScore > 0.0) {
            val votes = voteCountLabel(details?.voteCount ?: 0)
            Text(
                text = "★ ${String.format("%.1f", tmdbScore)}" + (votes?.let { " · $it" } ?: ""),
                color = MediaHubColors.Success,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }

        val imdb = omdb?.imdbRating?.takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
        if (imdb != null) {
            Text(
                text = "IMDb $imdb",
                color = MediaHubColors.Warning,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(MediaHubColors.Warning.copy(alpha = 0.18f))
                    .border(1.dp, MediaHubColors.Warning.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DetailActionRow(
    mediaType: String,
    playTarget: local.mediahub.tv.ui.DetailPlayTarget,
    resolving: Boolean,
    inWatchlist: Boolean,
    busyWatchlist: Boolean,
    trailerKey: String,
    trailerPreparing: Boolean,
    localOnServer: Boolean,
    playFocus: FocusRequester,
    backFocus: FocusRequester,
    tabsFocus: FocusRequester,
    onHeroFocus: () -> Unit,
    onPlay: () -> Unit,
    onStartOver: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onAddToQueue: () -> Unit = {},
    onSources: () -> Unit,
    onTrailer: () -> Unit,
    onDownFromActions: (() -> Unit)? = null
) {
    val label = formatDetailPlayLabel(playTarget, mediaType, resolving)
    val showSources = !local.mediahub.tv.BuildConfig.IS_PLAY_STORE
    val totalActions = (if (showSources) 4 else 3) + (if (playTarget.canResume) 1 else 0) + (if (trailerKey.isNotBlank()) 1 else 0)
    fun actionNav(index: Int): Modifier = Modifier
        .onFocusChanged { if (it.hasFocus) onHeroFocus() }
        .strictRowEdges(index = index, count = totalActions)
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionUp -> {
                    runCatching { backFocus.requestFocus() }
                    true
                }
                Key.DirectionDown -> {
                    if (onDownFromActions != null) {
                        onDownFromActions()
                    } else {
                        runCatching { tabsFocus.requestFocus() }
                    }
                    true
                }
                else -> false
            }
        }

    Row(
        modifier = Modifier.rememberRowContainer("detail-actions"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val actionIndex = 0
        Box(modifier = Modifier.width(IntrinsicSize.Max)) {
            TvButton(
                text = label,
                icon = Icons.Rounded.PlayArrow,
                style = TvButtonStyle.Primary,
                enabled = !resolving,
                focusRequester = playFocus,
                modifier = actionNav(actionIndex).rememberRowItem("detail-actions", actionIndex),
                onClick = onPlay
            )
            if (playTarget.canResume && playTarget.progressFraction > 0.01f && playTarget.progressFraction < 0.95f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x4D000000))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(playTarget.progressFraction)
                            .background(Color.White)
                    )
                }
            }
        }

        var nextIdx = 1
        if (playTarget.canResume) {
            val idx = nextIdx++
            TvButton(
                text = "Start over",
                icon = Icons.Rounded.Replay,
                style = TvButtonStyle.Secondary,
                enabled = !resolving,
                modifier = actionNav(idx).rememberRowItem("detail-actions", idx),
                onClick = onStartOver
            )
        }

        val watchlistIdx = nextIdx++
        TvButton(
            text = if (inWatchlist) "In My List" else "Add to My List",
            icon = if (inWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
            style = if (inWatchlist) TvButtonStyle.Blue else TvButtonStyle.Secondary,
            enabled = !busyWatchlist,
            modifier = actionNav(watchlistIdx).rememberRowItem("detail-actions", watchlistIdx),
            onClick = onToggleWatchlist
        )

        val queueIdx = nextIdx++
        TvButton(
            text = "+ Queue",
            icon = Icons.Rounded.QueuePlayNext,
            style = TvButtonStyle.Secondary,
            modifier = actionNav(queueIdx).rememberRowItem("detail-actions", queueIdx),
            onClick = onAddToQueue
        )

        if (showSources) {
            val sourcesIdx = nextIdx++
            TvButton(
                text = if (localOnServer) "Sources · Ready" else "Sources",
                icon = Icons.Rounded.Storage,
                style = TvButtonStyle.Secondary,
                modifier = actionNav(sourcesIdx).rememberRowItem("detail-actions", sourcesIdx),
                onClick = onSources
            )
        }

        if (trailerKey.isNotBlank()) {
            val trailerIdx = nextIdx
            TvButton(
                text = if (trailerPreparing) "Preparing…" else "Trailer",
                icon = Icons.Rounded.SmartDisplay,
                style = TvButtonStyle.Secondary,
                enabled = !trailerPreparing,
                modifier = actionNav(trailerIdx).rememberRowItem("detail-actions", trailerIdx),
                onClick = onTrailer
            )
        }
    }
}

/* ----------------------------------------------------------- Disney+ Tab Bar */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DetailTabs(
    selected: String,
    tabs: List<String>,
    activeTabFocus: FocusRequester,
    onReturnToHero: () -> Unit,
    onEnterSection: () -> Unit,
    onFocusedTab: (String) -> Unit,
    onActivateTab: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TabsBarHeight)
                .padding(horizontal = TvDimens.ScreenPaddingH),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                var focused by remember { mutableStateOf(false) }
                val active = tab == selected
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .strictRowEdges(index = index, count = tabs.size)
                        .focusProperties {
                            // Vertical transitions are handled explicitly in onPreviewKeyEvent
                            // via crash-safe TvLazyRowController.focusRemembered, NEVER via
                            // a raw index-0 FocusRequester that can be detached off-screen.
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    onReturnToHero()
                                    true
                                }
                                Key.DirectionDown -> {
                                    onEnterSection()
                                    true
                                }
                                else -> false
                            }
                        }
                        .tvClickable(
                            focusRequester = if (active) activeTabFocus else null,
                            onFocusChanged = { isNow ->
                                focused = isNow
                                if (isNow) onFocusedTab(tab)
                            },
                            onClick = { onActivateTab(tab) }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(TvDimens.RadiusPill))
                            .background(if (focused) MediaHubColors.FocusFill else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = tab,
                            color = when {
                                focused -> MediaHubColors.Background
                                active -> MediaHubColors.TextPrimary
                                else -> MediaHubColors.TextMuted
                            },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = if (focused) FontWeight.Bold else if (active) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = if (focused) 16.sp else 15.sp
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    val barWidth by animateDpAsState(
                        targetValue = if (active) 32.dp else 0.dp,
                        animationSpec = tween(Motion.FastMs),
                        label = "tabUnderline"
                    )
                    Box(
                        modifier = Modifier
                            .height(2.5.dp)
                            .width(barWidth)
                            .background(if (active) MediaHubColors.Accent else Color.Transparent)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0x1EFFFFFF))
        )
    }
}

/* ----------------------------------------------------------- section: Episodes */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun EpisodesSection(
    seasons: List<local.mediahub.tv.core.SeasonDto>,
    selectedSeason: Int,
    seasonEpisodes: List<EpisodeDto>,
    loadingEpisodes: Boolean,
    episodeProgress: Map<Pair<Int, Int>, ProgressDto>,
    focusedEpisode: EpisodeDto?,
    seasonsController: TvLazyRowController,
    episodesController: TvLazyRowController,
    tabsFocus: FocusRequester,
    artDensity: Float,
    imageUrlFor: (String?, String) -> String?,
    onSelectSeason: (Int) -> Unit,
    onOpenAllEpisodes: () -> Unit,
    onFocusEpisode: (EpisodeDto) -> Unit,
    onFocusSeason: () -> Unit,
    onEpisodeClick: (EpisodeDto) -> Unit,
    onEpisodeLongClick: (EpisodeDto) -> Unit,
    onNavigateUp: () -> Unit = { runCatching { tabsFocus.requestFocus() } },
    onNavigateDown: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val metrics = currentDesignMetrics("detailEpisodesLayout")
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val totalSeasonChips = seasons.size + 1
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 10.dp)
    ) {
        // Scrollable Season selector + "All episodes ›" action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                state = seasonsController.listState,
                modifier = Modifier
                    .weight(1f)
                    .focusProperties {
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionUp -> {
                                onNavigateUp()
                                true
                            }
                            Key.DirectionDown -> {
                                if (seasonEpisodes.isNotEmpty()) {
                                    episodesController.focusRemembered(scope, seasonEpisodes.size)
                                } else {
                                    onNavigateDown?.invoke()
                                }
                                true
                            }
                            else -> false
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(seasons, key = { _, s -> "season-${s.seasonNumber}" }) { index, season ->
                    val isSelected = season.seasonNumber == selectedSeason
                    TvChip(
                        text = season.name.ifBlank { "Season ${season.seasonNumber}" },
                        selected = isSelected,
                        focusRequester = seasonsController.requesterFor(index),
                        modifier = Modifier
                            .tvLazyRowItem(
                                controller = seasonsController,
                                index = index,
                                totalCount = totalSeasonChips,
                                onFocused = onFocusSeason
                            ),
                        onClick = { onSelectSeason(season.seasonNumber) }
                    )
                }
                item(key = "all-episodes-chip") {
                    TvChip(
                        text = "All episodes ›",
                        focusRequester = seasonsController.requesterFor(seasons.size),
                        modifier = Modifier
                            .tvLazyRowItem(
                                controller = seasonsController,
                                index = seasons.size,
                                totalCount = totalSeasonChips,
                                onFocused = onFocusSeason
                            ),
                        onClick = onOpenAllEpisodes
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(
                text = if (loadingEpisodes) "Loading…" else "${seasonEpisodes.size} episodes",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(10.dp))

        if (seasonEpisodes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = padH),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (loadingEpisodes) "Loading episodes…" else "No episodes recorded for this season.",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            val epWidth = (EpisodeCardWidth * metrics.safeCardScale).coerceIn(160.dp, 340.dp)
            LazyRow(
                state = episodesController.listState,
                contentPadding = PaddingValues(horizontal = padH),
                horizontalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties {
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionUp -> {
                                seasonsController.focusRemembered(scope, totalSeasonChips)
                                true
                            }
                            Key.DirectionDown -> {
                                onNavigateDown?.invoke()
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                itemsIndexed(
                    seasonEpisodes,
                    key = { index, ep -> "ep-$selectedSeason-${ep.id}-$index" }
                ) { index, ep ->
                    val saved = episodeProgress[selectedSeason to ep.episodeNumber]
                    val total = saved?.totalDurationSec ?: 0.0
                    val fraction = if (total > 0) {
                        ((saved?.currentTimeSec ?: 0.0) / total).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    val watched = total > 0 && fraction >= 0.95f
                    EpisodeRailCard(
                        episode = ep,
                        imageUrl = imageUrlFor(
                            ep.stillPath,
                            ArtworkSize.still(epWidth, artDensity)
                        ),
                        progressFraction = if (watched) 0f else fraction,
                        watched = watched,
                        width = epWidth,
                        focusRequester = episodesController.requesterFor(index),
                        modifier = Modifier
                            .tvLazyRowItem(
                                controller = episodesController,
                                index = index,
                                totalCount = seasonEpisodes.size,
                                blockDown = onNavigateDown == null,
                                onFocused = { onFocusEpisode(ep) }
                            ),
                        onLongClick = { onEpisodeLongClick(ep) },
                        onClick = { onEpisodeClick(ep) }
                    )
                }
            }

            // Live Focused Episode Synopsis Panel (Disney+ style: updates as D-pad moves along rail)
            Spacer(Modifier.height(10.dp))
            val preview = focusedEpisode ?: seasonEpisodes.firstOrNull()
            if (preview != null) {
                val saved = episodeProgress[selectedSeason to preview.episodeNumber]
                val total = saved?.totalDurationSec ?: 0.0
                val leftMin = if (total > (saved?.currentTimeSec ?: 0.0) &&
                    ResumePolicyCheck(saved)
                ) {
                    ((total - (saved?.currentTimeSec ?: 0.0)) / 60.0).toInt().coerceAtLeast(1)
                } else 0

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = padH)
                        .cinemaPanel(cornerRadius = metrics.safeCardCornerRadius.dp, shadow = 14f)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(42.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(MediaHubColors.Accent)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "E${preview.episodeNumber} · ${preview.name}",
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            val meta = buildList {
                                if (preview.runtime > 0) add("${preview.runtime}m")
                                if (preview.airDate.isNotBlank()) add(preview.airDate)
                                if (preview.voteAverage > 0) add("★ ${String.format("%.1f", preview.voteAverage)}")
                                if (leftMin > 0) add("${leftMin}m left")
                            }
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta.joinToString("  ·  "),
                                    color = MediaHubColors.TextDim,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "Hold OK for details & watched",
                                color = MediaHubColors.TextDim,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (preview.overview.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = preview.overview,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun ResumePolicyCheck(saved: ProgressDto?): Boolean {
    if (saved == null || saved.totalDurationSec <= 0) return false
    val frac = saved.currentTimeSec / saved.totalDurationSec
    return saved.currentTimeSec > 5.0 && frac < 0.95
}

/* ----------------------------------------------------------- section: Suggested */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SuggestedSection(
    similar: List<MediaItemDto>,
    focusedItem: MediaItemDto?,
    suggestedController: TvLazyRowController,
    tabsFocus: FocusRequester,
    artDensity: Float,
    resolveItem: (MediaItemDto) -> MediaItemDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusItem: (MediaItemDto) -> Unit,
    onOpenItem: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit = { runCatching { tabsFocus.requestFocus() } },
    onNavigateDown: (() -> Unit)? = null
) {
    val metrics = currentDesignMetrics("detailSuggestedLayout")
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val cardWidth = (SuggestedCardWidth * metrics.safeCardScale).coerceIn(170.dp, 360.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, bottom = 10.dp)
    ) {
        Text(
            text = "More like this",
            modifier = Modifier.padding(horizontal = padH),
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(10.dp))

        LazyRow(
            state = suggestedController.listState,
            contentPadding = PaddingValues(horizontal = padH),
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .fillMaxWidth()
                .sectionVerticalNav(onNavigateUp = onNavigateUp, onNavigateDown = onNavigateDown)
        ) {
            itemsIndexed(
                similar,
                key = { index, item -> "sim-${item.mediaType}-${item.id}-$index" }
            ) { index, item ->
                val resolved = resolveItem(item)
                val backdrop = resolved.backdropPath ?: item.backdropPath ?: item.posterPath
                SuggestedCard(
                    item = resolved,
                    imageUrl = imageUrlFor(
                        backdrop,
                        ArtworkSize.backdrop(cardWidth, artDensity)
                    ),
                    width = cardWidth,
                    focusRequester = suggestedController.requesterFor(index),
                    modifier = Modifier
                        .tvLazyRowItem(
                            controller = suggestedController,
                            index = index,
                            totalCount = similar.size,
                            blockDown = onNavigateDown == null,
                            onFocused = { onFocusItem(item) }
                        ),
                    onClick = { onOpenItem(item) }
                )
            }
        }

        val preview = (focusedItem ?: similar.firstOrNull())?.let(resolveItem)
        if (preview != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = padH)
                    .cinemaPanel(cornerRadius = metrics.safeCardCornerRadius.dp, shadow = 14f)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(MediaHubColors.Accent)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = preview.resolvedTitle,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val facts = buildList {
                            val yr = preview.releaseDate.ifBlank { preview.firstAirDate }.take(4)
                            if (yr.isNotBlank()) add(yr)
                            if (preview.voteAverage > 0) add("★ ${String.format("%.1f", preview.voteAverage)}")
                            if (preview.genres.isNotEmpty()) {
                                add(preview.genres.take(3).joinToString(" · ") { it.name })
                            }
                        }
                        if (facts.isNotEmpty()) {
                            Text(
                                text = facts.joinToString("  ·  "),
                                color = MediaHubColors.TextDim,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val overviewText = preview.overview.ifBlank {
                        "Open title page for full synopsis, cast & streaming sources."
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = overviewText,
                        color = if (preview.overview.isNotBlank()) MediaHubColors.TextMuted else MediaHubColors.TextDim,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- section: Cast & Crew */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CastAndCrewSection(
    people: List<Pair<CreditPersonDto, String>>,
    castCount: Int,
    totalCredits: Int,
    castController: TvLazyRowController,
    tabsFocus: FocusRequester,
    artDensity: Float,
    imageUrlFor: (String?, String) -> String?,
    onFocusPerson: () -> Unit,
    onPersonClick: (Int, String) -> Unit,
    onSeeAll: () -> Unit,
    onNavigateUp: () -> Unit = { runCatching { tabsFocus.requestFocus() } },
    onNavigateDown: (() -> Unit)? = null
) {
    val metrics = currentDesignMetrics("detailCastLayout")
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val cardWidth = (PersonCardWidth * metrics.safeCardScale).coerceIn(84.dp, 180.dp)
    val totalItems = people.size + 1
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Cast & Crew",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Select anyone to browse their full filmography",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))

        LazyRow(
            state = castController.listState,
            contentPadding = PaddingValues(horizontal = padH),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .sectionVerticalNav(onNavigateUp = onNavigateUp, onNavigateDown = onNavigateDown)
        ) {
            itemsIndexed(
                people,
                key = { index, (p, role) -> "credit-${p.personId}-$role-$index" }
            ) { index, (person, role) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (index == castCount && castCount in 1 until people.size) {
                        Box(
                            modifier = Modifier
                                .padding(end = gap)
                                .width(1.dp)
                                .height(cardWidth * 1.45f)
                                .background(MediaHubColors.BorderStrong)
                        )
                    }
                    PersonCard(
                        name = person.name,
                        role = role,
                        imageUrl = imageUrlFor(
                            person.profilePath,
                            ArtworkSize.portrait(cardWidth, artDensity)
                        ),
                        width = cardWidth,
                        focusRequester = castController.requesterFor(index),
                        modifier = Modifier
                            .tvLazyRowItem(
                                controller = castController,
                                index = index,
                                totalCount = totalItems,
                                blockDown = onNavigateDown == null,
                                onFocused = onFocusPerson
                            ),
                        onClick = { onPersonClick(person.personId, person.name) }
                    )
                }
            }
            item(key = "see-all-credits") {
                SeeAllCreditsCard(
                    total = totalCredits,
                    width = cardWidth,
                    focusRequester = castController.requesterFor(people.size),
                    modifier = Modifier
                        .tvLazyRowItem(
                            controller = castController,
                            index = people.size,
                            totalCount = totalItems,
                            blockDown = onNavigateDown == null,
                            onFocused = onFocusPerson
                        ),
                    onClick = onSeeAll
                )
            }
        }
    }
}

/* ----------------------------------------------------------- section: Collection */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CollectionSection(
    collectionName: String,
    parts: List<MediaItemDto>,
    currentTmdbId: Int,
    collectionController: TvLazyRowController,
    tabsFocus: FocusRequester,
    imageUrlFor: (String?, String) -> String?,
    onFocusItem: () -> Unit,
    onOpenItem: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit = { runCatching { tabsFocus.requestFocus() } },
    onNavigateDown: (() -> Unit)? = null
) {
    val metrics = currentDesignMetrics("detailLayout")
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val cardWidth = (CollectionCardWidth * metrics.safeCardScale).coerceIn(90.dp, 190.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = collectionName,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "${parts.size} titles · Chronological order",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))

        LazyRow(
            state = collectionController.listState,
            contentPadding = PaddingValues(horizontal = padH),
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .fillMaxWidth()
                .sectionVerticalNav(onNavigateUp = onNavigateUp, onNavigateDown = onNavigateDown)
        ) {
            itemsIndexed(
                parts,
                key = { index, item -> "col-${item.mediaType}-${item.id}-$index" }
            ) { index, item ->
                val isCurrent = item.id == currentTmdbId
                Box {
                    PosterCard(
                        item = item,
                        imageUrl = imageUrlFor(item.posterPath, "w500"),
                        width = cardWidth,
                        page = CoverPage.Title,
                        focusRequester = collectionController.requesterFor(index),
                        modifier = Modifier
                            .tvLazyRowItem(
                                controller = collectionController,
                                index = index,
                                totalCount = parts.size,
                                blockDown = onNavigateDown == null,
                                onFocused = onFocusItem
                            ),
                        onClick = { onOpenItem(item) }
                    )
                    if (isCurrent) {
                        Text(
                            text = "CURRENT",
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.6.sp
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MediaHubColors.Accent)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- section: Details */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DetailsSection(
    title: String,
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    directors: List<CreditPersonDto>,
    studios: List<StudioDto>,
    studiosController: TvLazyRowController,
    tabsFocus: FocusRequester,
    imageUrlFor: (String?, String) -> String?,
    onFocusStudio: () -> Unit,
    onOpenStudio: (StudioDto) -> Unit,
    onNavigateUp: () -> Unit = { runCatching { tabsFocus.requestFocus() } },
    onNavigateDown: (() -> Unit)? = null
) {
    val metrics = currentDesignMetrics("detailInfoLayout")
    val padH = metrics.safeScreenPaddingH.dp
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(44.dp)
    ) {
        // Left column: Title, full synopsis & all Studios/Networks
        Column(modifier = Modifier.weight(1.08f)) {
            Text(
                text = title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (details?.tagline?.isNotBlank() == true) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = details.tagline,
                    color = MediaHubColors.Accent.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelLarge.copy(fontStyle = FontStyle.Italic),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val overview = details?.overview.orEmpty()
            if (overview.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = overview,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 18.sp),
                    maxLines = 7,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (studios.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "STUDIOS & NETWORKS",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    state = studiosController.listState,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .sectionVerticalNav(onNavigateUp = onNavigateUp, onNavigateDown = onNavigateDown)
                ) {
                    itemsIndexed(
                        studios,
                        key = { index, st -> "studio-${st.kind}-${st.id}-$index" }
                    ) { index, studio ->
                        CompactStudioCard(
                            studio = studio,
                            imageUrl = imageUrlFor(studio.logoPath, "w300"),
                            focusRequester = studiosController.requesterFor(index),
                            modifier = Modifier
                                .tvLazyRowItem(
                                    controller = studiosController,
                                    index = index,
                                    totalCount = studios.size,
                                    blockDown = onNavigateDown == null,
                                    onFocused = onFocusStudio
                                ),
                            onClick = { onOpenStudio(studio) }
                        )
                    }
                }
            }
        }

        // Right column: Clean metadata grid
        val facts = buildList {
            val d = details
            if (d?.genres?.isNotEmpty() == true) {
                add("Genres" to d.genres.joinToString(", ") { it.name })
            }
            val released = d?.releaseDate?.ifBlank { null } ?: d?.firstAirDate.orEmpty()
            if (released.isNotBlank()) add("Release date" to released)
            if ((d?.effectiveRuntime ?: 0) > 0) add("Duration" to formatRuntime(d!!.effectiveRuntime))
            val seasonCount = d?.numberOfSeasons ?: 0
            if (seasonCount > 0) {
                val epCount = d?.numberOfEpisodes ?: 0
                val summary = if (epCount > 0) "$seasonCount seasons · $epCount episodes" else "$seasonCount seasons"
                add("Run" to summary)
            }
            if (!d?.status.isNullOrBlank()) add("Status" to d!!.status)
            val ratingText = d?.contentRating?.takeIf { it.isNotBlank() } ?: omdb?.rated.orEmpty()
            if (ratingText.isNotBlank() && !ratingText.equals("N/A", ignoreCase = true)) {
                add("Age rating" to ratingText)
            }
            if (d != null && d.voteAverage > 0) {
                val votes = voteCountLabel(d.voteCount)
                add("TMDB" to "★ ${String.format("%.1f", d.voteAverage)}" + (votes?.let { " ($it)" } ?: ""))
            }
            if (omdb?.imdbRating?.isNotBlank() == true && !omdb.imdbRating.equals("N/A", ignoreCase = true)) {
                add("IMDb" to omdb.imdbRating)
            }
            if (omdb?.metascore?.isNotBlank() == true && !omdb.metascore.equals("N/A", ignoreCase = true)) {
                add("Metacritic" to omdb.metascore)
            }
            val dirNames = directors.map { it.name }.filter { it.isNotBlank() }.take(3).joinToString(", ")
                .ifBlank { omdb?.director?.takeIf { !it.equals("N/A", ignoreCase = true) }.orEmpty() }
            if (dirNames.isNotBlank()) {
                add((if (d?.numberOfSeasons ?: 0 > 0) "Creators" else "Director") to dirNames)
            }
            if (omdb?.awards?.isNotBlank() == true && !omdb.awards.equals("N/A", ignoreCase = true)) {
                add("Awards" to omdb.awards)
            }
        }

        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier.weight(0.92f)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = "INFORMATION",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                )
                Spacer(Modifier.height(2.dp))
                facts.take(10).forEach { (label, value) ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = label,
                            modifier = Modifier.width(108.dp),
                            color = MediaHubColors.TextDim,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = value,
                            color = MediaHubColors.TextPrimary.copy(alpha = 0.92f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- cards */

@Composable
private fun GuestCard(name: String, character: String, photoUrl: String?) {
    Row(
        modifier = Modifier.width(150.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clipToShape(CircleShape)
                .background(MediaHubColors.Elevated),
            contentAlignment = Alignment.Center
        ) {
            if (photoUrl != null) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = name.take(1).uppercase(),
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
        Column(modifier = Modifier.padding(start = 8.dp)) {
            Text(
                text = name,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (character.isNotBlank()) {
                Text(
                    text = character,
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun EpisodeRailCard(
    episode: EpisodeDto,
    imageUrl: String?,
    progressFraction: Float,
    watched: Boolean,
    modifier: Modifier = Modifier,
    width: Dp = EpisodeCardWidth,
    focusRequester: FocusRequester? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "episodeRailLift"
    )
    val ringColor = animateColorAsState(
        targetValue = if (focused) Color.White else MediaHubColors.Border,
        animationSpec = tween(Motion.FastMs),
        label = "episodeRailRing"
    )
    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                scaleX = lift
                scaleY = lift
            }
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onLongClick = onLongClick,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer {
                    shadowElevation = if (focused) 14f else 0f
                    ambientShadowColor = Color.White
                    spotShadowColor = Color.White
                    this.shape = RoundedCornerShape(TvDimens.Radius)
                }
                .clipToShape(RoundedCornerShape(TvDimens.Radius))
                .background(MediaHubColors.Elevated)
                .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, TvDimens.Radius)
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(imageUrl, StillTargetWidth, StillTargetHeight),
                    contentDescription = episode.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (watched) {
                MediaLabel(
                    text = "WATCHED",
                    color = MediaLabelColors.Watched,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
            }
            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(0x66FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFraction)
                            .background(MediaHubColors.Accent)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${episode.episodeNumber}   ${episode.name}",
            color = if (focused) Color.White else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = buildString {
                if (episode.airDate.isNotBlank()) append(episode.airDate)
                if (episode.runtime > 0) {
                    if (isNotEmpty()) append("  ·  ")
                    append("${episode.runtime}m")
                }
            },
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun CompactStudioCard(
    studio: StudioDto,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .graphicsLayer {
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = RoundedCornerShape(10.dp)
            }
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                RoundedCornerShape(10.dp)
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val shape = RoundedCornerShape(6.dp)
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(shape)
                .background(StudioLogoPlate),
            contentAlignment = Alignment.Center
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(imageUrl, 160, 160, Scale.FIT),
                    contentDescription = studio.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(4.dp)
                )
            } else {
                Text(
                    text = studio.name.take(2).uppercase(),
                    color = Color(0xFF1E293B),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        Text(
            text = studio.name,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 130.dp)
        )
    }
}

@Composable
internal fun SeeAllCreditsCard(
    total: Int,
    modifier: Modifier = Modifier,
    width: Dp = PersonCardWidth,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .width(width)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) MediaHubColors.ElevatedHigh else Color.Transparent)
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(6.dp)
    ) {
        val faceShape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer {
                    shadowElevation = if (focused) 14f else 0f
                    ambientShadowColor = Color.White
                    spotShadowColor = Color.White
                    this.shape = faceShape
                }
                .clipToShape(faceShape)
                .background(MediaHubColors.Elevated)
                .then(
                    if (focused) Modifier.border(2.dp, MediaHubColors.FocusRing, faceShape)
                    else Modifier.border(1.dp, MediaHubColors.Border, faceShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "›",
                color = if (focused) Color.White else MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineLarge
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = "See all",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1
        )
        Text(
            text = if (total > 0) "$total people" else "full credits",
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp),
            maxLines = 1
        )
    }
}

@Composable
internal fun PersonCard(
    name: String,
    role: String,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    width: Dp = PersonCardWidth,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .width(width)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) MediaHubColors.ElevatedHigh else Color.Transparent)
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(6.dp)
    ) {
        val faceShape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer {
                    shadowElevation = if (focused) 14f else 0f
                    ambientShadowColor = Color.White
                    spotShadowColor = Color.White
                    this.shape = faceShape
                }
                .clipToShape(faceShape)
                .background(MediaHubColors.Elevated)
                .then(
                    if (focused) Modifier.border(2.dp, MediaHubColors.FocusRing, faceShape)
                    else Modifier.border(1.dp, MediaHubColors.Border, faceShape)
                )
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(imageUrl, PersonTargetWidth, PersonTargetHeight),
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = name.take(1),
                        color = MediaHubColors.TextDim,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = name,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = role,
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun SuggestedCard(
    item: MediaItemDto,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    width: Dp = SuggestedCardWidth,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(
        targetValue = if (focused) 1.035f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "suggestedLift"
    )
    val ringColor = animateColorAsState(
        targetValue = if (focused) Color.White else MediaHubColors.Border,
        animationSpec = tween(Motion.FastMs),
        label = "suggestedRing"
    )
    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                scaleX = lift
                scaleY = lift
            }
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer {
                    shadowElevation = if (focused) 14f else 0f
                    ambientShadowColor = Color.White
                    spotShadowColor = Color.White
                    this.shape = RoundedCornerShape(TvDimens.Radius)
                }
                .clipToShape(RoundedCornerShape(TvDimens.Radius))
                .background(MediaHubColors.Elevated)
                .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, TvDimens.Radius)
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(imageUrl, StillTargetWidth, StillTargetHeight),
                    contentDescription = item.resolvedTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = item.resolvedTitle,
            color = if (focused) Color.White else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = buildString {
                val year = (item.releaseDate.ifBlank { item.firstAirDate }).take(4)
                if (year.isNotBlank()) append(year)
                val score = item.voteAverage
                if (score > 0) {
                    if (isNotEmpty()) append("  ·  ")
                    append("★ ${String.format("%.1f", score)}")
                }
            },
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/* ----------------------------------------------------------- helpers */

private val TabsBarHeight = 44.dp
internal val EpisodeCardWidth = 232.dp
internal val SuggestedCardWidth = 244.dp
internal val PersonCardWidth = 120.dp
internal val CollectionCardWidth = 132.dp
private const val MAIN_CAST_COUNT = 20

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.sectionVerticalNav(
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?
): Modifier = this
    .focusProperties {
        up = FocusRequester.Cancel
        down = FocusRequester.Cancel
    }
    .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionUp -> {
                onNavigateUp()
                true
            }
            Key.DirectionDown -> {
                onNavigateDown?.invoke()
                true
            }
            else -> false
        }
    }

private data class WatchUndo(
    val season: Int,
    val episode: Int,
    val previous: ProgressDto?,
    val wasWatched: Boolean
)

private fun formatRuntime(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${minutes}m"
}

private fun buildCompactContextFacts(
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    route: Route.Detail
): String {
    val parts = mutableListOf<String>()
    if (details?.year?.isNotBlank() == true) parts += details.year
    if (route.mediaType == "tv") {
        details?.numberOfSeasons?.takeIf { it > 0 }?.let {
            parts += "$it Season${if (it > 1) "s" else ""}"
        }
    } else {
        details?.effectiveRuntime?.takeIf { it > 0 }?.let { parts += formatRuntime(it) }
    }
    if ((details?.voteAverage ?: 0.0) > 0.0) {
        parts += "★ ${String.format("%.1f", details!!.voteAverage)}"
    }
    omdb?.imdbRating?.takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }?.let {
        parts += "IMDb $it"
    }
    details?.contentRating?.takeIf { it.isNotBlank() }?.let { parts += it }
    return parts.joinToString("  ·  ")
}

private fun buildDetailScrimBitmap(width: Int, height: Int): ImageBitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint()
    paint.shader = LinearGradient(
        0f, 0f, width.toFloat(), 0f,
        intArrayOf(
            0xEB07080C.toInt(),
            0xB807080C.toInt(),
            0x2907080C.toInt(),
            0x3D07080C.toInt()
        ),
        floatArrayOf(0f, 0.36f, 0.72f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    paint.shader = LinearGradient(
        0f, height * 0.44f, 0f, height * 0.88f,
        android.graphics.Color.TRANSPARENT,
        0xFA07080C.toInt(),
        Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    return bitmap.asImageBitmap()
}

fun formatTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}
