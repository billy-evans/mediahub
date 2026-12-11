package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MediaLabel
import local.mediahub.tv.ui.components.MediaLabelColors
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvActionMenu
import local.mediahub.tv.ui.components.prefetchArtwork
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.core.EpisodeDto
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.ProgressUpdate
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

@Composable
fun SeasonEpisodesScreen(
    vm: AppViewModel,
    route: Route.SeasonEpisodes,
    onClose: () -> Unit,
    onEpisode: (Int, Int) -> Unit
) {
    var episodes by remember { mutableStateOf<List<EpisodeDto>>(emptyList()) }
    var episodeProgress by remember { mutableStateOf<Map<Int, ProgressDto>>(emptyMap()) }
    var menuEp by remember { mutableStateOf<EpisodeDto?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }
    val backFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val rowMemory = rememberRowFocusMemory()
    val scope = rememberCoroutineScope()
    val layoutId = LocalTvDesignConfig.current.seasonEpisodesLayout
    var downFromBackAction by remember(layoutId) {
        mutableStateOf<() -> Unit>({ listController.focusRemembered(scope, fallbackIndex = 0) })
    }

    suspend fun refreshProgress() {
        episodeProgress = runCatching {
            vm.hub.progress()
                .filter { it.mediaType == "tv" && it.tmdbId == route.tmdbId && it.seasonNumber == route.season }
                .associateBy { it.episodeNumber }
        }.getOrDefault(episodeProgress)
    }

    LaunchedEffect(route.season, retryTick) {
        loading = true
        error = null
        try {
            episodes = vm.hub.seasonEpisodes(route.tmdbId, route.season).episodes
            refreshProgress()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load this season"
        } finally {
            loading = false
        }
    }

    // The first cards are drawn the moment the list appears; warm their stills
    // at the exact size the card decodes at, so the episode list never opens on
    // empty thumbnails.
    val artContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(episodes) {
        episodes.take(6).forEach { episode ->
            artContext.prefetchArtwork(
                vm.api.imageUrl(episode.stillPath, "w780"),
                StillTargetWidth,
                StillTargetHeight
            )
        }
    }

    fun toggleWatched(episode: EpisodeDto, watched: Boolean) {
        val saved = episodeProgress[episode.episodeNumber]
        scope.launch {
            runCatching {
                if (watched) {
                    vm.hub.deleteProgress(route.tmdbId, "tv", route.season, episode.episodeNumber)
                } else {
                    val total = when {
                        saved != null && saved.totalDurationSec > 0 -> saved.totalDurationSec
                        episode.runtime > 0 -> episode.runtime * 60.0
                        else -> 60.0
                    }
                    vm.hub.saveProgress(
                        ProgressUpdate(
                            tmdbId = route.tmdbId,
                            mediaType = "tv",
                            seasonNumber = route.season,
                            episodeNumber = episode.episodeNumber,
                            title = route.title,
                            posterPath = route.posterPath,
                            currentTimeSec = total,
                            totalDurationSec = total,
                            lastInfoHash = saved?.lastInfoHash
                        )
                    )
                }
            }.onSuccess {
                vm.toasts.show(if (watched) "Marked as unwatched" else "Marked as watched")
                refreshProgress()
            }.onFailure {
                vm.toasts.error(it.message ?: "Could not update progress")
            }
        }
    }

    if (episodes.isEmpty()) {
        RequestFocusOnAppear(backFocus, "season-back")
    } else if (layoutId == "season-list-classic" || layoutId.isBlank()) {
        RequestFocusOnAppear(listController.requesterFor(0), episodes.size)
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
    ScreenAtmosphere {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 36.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .blockDpadEdges(left = true, right = true, up = true, down = episodes.isEmpty())
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && episodes.isNotEmpty()) {
                            downFromBackAction()
                            true
                        } else {
                            false
                        }
                    }
            ) {
                BackButton(onClick = onClose, focusRequester = backFocus)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = route.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineLarge
                    )
                    if (!loading && episodes.isNotEmpty()) {
                        CountPill(text = "${episodes.size} episodes")
                    }
                }
                Text(
                    text = "Season ${route.season}",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        when {
            loading -> LoadingState("Loading episodes…")
            error != null -> ErrorState(error.orEmpty(), onRetry = { retryTick++ })
            episodes.isEmpty() -> EmptyState("No episodes", "TMDB has no episode data for this season.")
            layoutId != "season-list-classic" && layoutId.isNotBlank() -> SeasonAdaptiveBody(
                layoutId = layoutId,
                episodes = episodes,
                progressMap = episodeProgress,
                imageUrlFor = { path -> vm.api.imageUrl(path, "w780") },
                backFocus = backFocus,
                classicListController = listController,
                onBindDownFromBack = { downFromBackAction = it },
                callbacks = SeasonEpisodesCallbacks(
                    onPlayEpisode = { ep -> onEpisode(route.season, ep.episodeNumber) },
                    onToggleWatched = { ep, wasWatched -> toggleWatched(ep, wasWatched) },
                    onLongClick = { ep -> menuEp = ep },
                    onFocusBack = { runCatching { backFocus.requestFocus() } }
                )
            )
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = TvDimens.ScreenPaddingH,
                    end = TvDimens.ScreenPaddingH,
                    top = 8.dp,
                    bottom = 48.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(episodes, key = { index, it -> "episode-${it.id}:$index" }) { index, episode ->
                    val saved = episodeProgress[episode.episodeNumber]
                    val total = saved?.totalDurationSec ?: 0.0
                    val fraction = if (total > 0) ((saved?.currentTimeSec ?: 0.0) / total).toFloat().coerceIn(0f, 1f) else 0f
                    val watched = total > 0 && fraction >= 0.95f
                    EpisodeRow(
                        episode = episode,
                        imageUrl = vm.api.imageUrl(episode.stillPath, "w780"),
                        progressFraction = if (watched) 0f else fraction,
                        watched = watched,
                        modifier = Modifier
                            .blockDpadEdges(left = true, right = true, down = index == episodes.lastIndex)
                            .onPreviewKeyEvent { event ->
                                if (index == 0 && event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                    runCatching { backFocus.requestFocus() }
                                    true
                                } else {
                                    false
                                }
                            }
                            .onFocusChanged { st ->
                                if (st.hasFocus) {
                                    listController.noteFocused(
                                        layoutIndex = index,
                                        isTopItem = index == 0,
                                        isBottomItem = index == episodes.lastIndex,
                                        scope = scope
                                    )
                                }
                            },
                        onClick = { onEpisode(route.season, episode.episodeNumber) },
                        onLongClick = { menuEp = episode },
                        focusRequester = listController.requesterFor(index)
                    )
                }
            }
        }
    }
    }
    }

    menuEp?.let { episode ->
        val saved = episodeProgress[episode.episodeNumber]
        val watched = saved != null && saved.totalDurationSec > 0 &&
            saved.currentTimeSec >= saved.totalDurationSec * 0.95
        TvActionMenu(
            title = "E${episode.episodeNumber} · ${episode.name}",
            actions = listOf(
                "Play" to { onEpisode(route.season, episode.episodeNumber) },
                (if (watched) "Mark as unwatched" else "Mark as watched") to {
                    toggleWatched(episode, watched)
                }
            ),
            onDismiss = { menuEp = null }
        )
    }
}

@Composable
private fun EpisodeRow(
    episode: EpisodeDto,
    imageUrl: String?,
    progressFraction: Float,
    watched: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clipToShape(shape)
            .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
            .border(
                if (focused) 1.5.dp else 1.dp,
                if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(176.dp)
                .aspectRatio(TvDimens.StillAspect)
                .clipToShape(RoundedCornerShape(8.dp))
                .background(MediaHubColors.Elevated)
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(imageUrl, StillTargetWidth, StillTargetHeight),
                    contentDescription = null,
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
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${episode.episodeNumber}",
                    color = if (focused) Color.White else MediaHubColors.Accent,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = episode.name,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (episode.overview.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = episode.overview,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = buildString {
                    if (episode.airDate.isNotBlank()) append(episode.airDate)
                    if (episode.runtime > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${episode.runtime}m")
                    }
                    if (episode.voteAverage > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("★ ")
                        append(String.format("%.1f", episode.voteAverage))
                    }
                },
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
fun BackButton(onClick: () -> Unit, focusRequester: FocusRequester? = null) {
    var focused by remember { mutableStateOf(false) }
    val scale = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused) 1.05f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 700f),
        label = "backScale"
    )
    val shape = RoundedCornerShape(TvDimens.RadiusPill)
    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else Color(0x1FFFFFFF))
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusFill else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            tint = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
            modifier = Modifier.width(16.dp)
        )
        Text(
            text = "Back",
            color = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
