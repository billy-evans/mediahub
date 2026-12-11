package local.mediahub.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import local.mediahub.tv.core.EpisodeDto
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MediaLabel
import local.mediahub.tv.ui.components.MediaLabelColors
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvLazyColumnController
import local.mediahub.tv.ui.components.TvLazyGridController
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

internal data class SeasonEpisodeState(
    val episode: EpisodeDto,
    val stillUrl: String?,
    val progressFraction: Float,
    val watched: Boolean
)

internal data class SeasonEpisodesCallbacks(
    val onPlayEpisode: (EpisodeDto) -> Unit,
    val onToggleWatched: (EpisodeDto, Boolean) -> Unit,
    val onLongClick: (EpisodeDto) -> Unit,
    val onFocusBack: () -> Unit
)

internal fun EpisodeDto.progressFor(progressMap: Map<Int, ProgressDto>): Pair<Float, Boolean> {
    val saved = progressMap[episodeNumber]
    val total = saved?.totalDurationSec ?: 0.0
    val fraction = if (total > 0) ((saved?.currentTimeSec ?: 0.0) / total).toFloat().coerceIn(0f, 1f) else 0f
    val watched = total > 0 && fraction >= 0.95f
    return (if (watched) 0f else fraction) to watched
}

internal fun EpisodeDto.metaSummary(): String = buildString {
    if (airDate.isNotBlank()) append(airDate)
    if (runtime > 0) {
        if (isNotEmpty()) append(" · ")
        append("${runtime}m")
    }
    if (voteAverage > 0) {
        if (isNotEmpty()) append(" · ")
        append("★ ")
        append(String.format("%.1f", voteAverage))
    }
}

@Composable
internal fun SeasonAdaptiveBody(
    layoutId: String,
    episodes: List<EpisodeDto>,
    progressMap: Map<Int, ProgressDto>,
    imageUrlFor: (String?) -> String?,
    backFocus: FocusRequester,
    classicListController: TvLazyColumnController,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    callbacks: SeasonEpisodesCallbacks
) {
    val metrics = LocalTvDesignConfig.current.metricsFor("seasonEpisodesLayout")
    val states = remember(episodes, progressMap) {
        episodes.map { ep ->
            val (frac, watched) = ep.progressFor(progressMap)
            SeasonEpisodeState(
                episode = ep,
                stillUrl = imageUrlFor(ep.stillPath),
                progressFraction = frac,
                watched = watched
            )
        }
    }

    when (layoutId) {
        "season-split-inspector" -> SeasonSplitInspectorLayout(
            states = states,
            metrics = metrics,
            backFocus = backFocus,
            onBindDownFromBack = onBindDownFromBack,
            callbacks = callbacks
        )
        "season-wide-grid" -> SeasonWideGridLayout(
            states = states,
            metrics = metrics,
            backFocus = backFocus,
            onBindDownFromBack = onBindDownFromBack,
            callbacks = callbacks
        )
        "season-spotlight-strip" -> SeasonSpotlightStripLayout(
            states = states,
            metrics = metrics,
            backFocus = backFocus,
            onBindDownFromBack = onBindDownFromBack,
            callbacks = callbacks
        )
        "season-accordion-list" -> SeasonAccordionListLayout(
            states = states,
            metrics = metrics,
            backFocus = backFocus,
            onBindDownFromBack = onBindDownFromBack,
            callbacks = callbacks
        )
        else -> {
            val scope = rememberCoroutineScope()
            onBindDownFromBack { classicListController.focusRemembered(scope, fallbackIndex = 0) }
        }
    }
}

/* ----------------------------------------------------------- 1. Split Inspector */

@Composable
private fun SeasonSplitInspectorLayout(
    states: List<SeasonEpisodeState>,
    metrics: TvDesignMetricsDto,
    backFocus: FocusRequester,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    callbacks: SeasonEpisodesCallbacks
) {
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    var selectedIdx by remember(states.size) { mutableIntStateOf(0) }
    val playFocus = remember { FocusRequester() }
    val watchedFocus = remember { FocusRequester() }

    LaunchedEffect(states.size) {
        onBindDownFromBack { listController.focusRemembered(scope, fallbackIndex = 0) }
    }
    RequestFocusOnAppear(listController.requesterFor(0), key = "season-split-${states.size}")

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val radius = metrics.safeCardCornerRadius.dp
    val panelRatio = metrics.safePreviewPanelRatio
    val selected = states.getOrNull(selectedIdx) ?: states.firstOrNull()

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = padH, end = padH, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(metrics.safeSectionSpacing.dp)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f - panelRatio)
                .fillMaxHeight(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy((gap.value * 0.55f).coerceAtLeast(6f).dp)
        ) {
            itemsIndexed(states, key = { idx, item -> "split-ep-${item.episode.id}:$idx" }) { index, item ->
                val isSelected = index == selectedIdx
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(radius)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blockDpadEdges(left = true, down = index == states.lastIndex)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> if (index == 0) {
                                    callbacks.onFocusBack()
                                    true
                                } else false
                                Key.DirectionRight -> {
                                    runCatching { playFocus.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        }
                        .clipToShape(shape)
                        .background(
                            when {
                                focused -> MediaHubColors.ElevatedHigh
                                isSelected -> MediaHubColors.Elevated
                                else -> MediaHubColors.Surface
                            }
                        )
                        .border(
                            width = if (focused) 1.5.dp else 1.dp,
                            color = when {
                                focused -> MediaHubColors.FocusRing
                                isSelected -> MediaHubColors.Accent.copy(alpha = 0.65f)
                                else -> MediaHubColors.Border
                            },
                            shape = shape
                        )
                        .tvClickable(
                            focusRequester = listController.requesterFor(index),
                            onFocusChanged = { now ->
                                focused = now
                                if (now) {
                                    selectedIdx = index
                                    listController.noteFocused(
                                        layoutIndex = index,
                                        isTopItem = index == 0,
                                        isBottomItem = index == states.lastIndex,
                                        scope = scope
                                    )
                                }
                            },
                            onLongClick = { callbacks.onLongClick(item.episode) },
                            onClick = { callbacks.onPlayEpisode(item.episode) }
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "E${item.episode.episodeNumber}",
                        color = if (focused || isSelected) MediaHubColors.Accent else MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Black,
                            fontSize = (14f * metrics.safeTextScale).sp
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(42.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.episode.name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = (14f * metrics.safeTextScale).sp,
                                fontWeight = if (focused || isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = item.episode.metaSummary()
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                color = MediaHubColors.TextDim,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (item.watched) {
                        MediaLabel(text = "WATCHED", color = MediaLabelColors.Watched, scale = 0.85f)
                    } else if (item.progressFraction > 0f) {
                        MediaLabel(
                            text = "${(item.progressFraction * 100).toInt()}%",
                            color = MediaHubColors.Accent,
                            scale = 0.85f
                        )
                    }
                }
            }
        }

        if (selected != null) {
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier
                    .weight(panelRatio)
                    .fillMaxHeight()
                    .padding(top = 6.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(TvDimens.StillAspect)
                            .background(MediaHubColors.Elevated)
                    ) {
                        if (selected.stillUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(selected.stillUrl, StillTargetWidth, StillTargetHeight),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.55f to Color.Transparent,
                                        1f to MediaHubColors.Surface
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SeasonBadge("EPISODE ${selected.episode.episodeNumber}", accent = true)
                            if (selected.watched) {
                                MediaLabel(text = "WATCHED", color = MediaLabelColors.Watched)
                            }
                        }
                        if (selected.progressFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .background(MediaHubColors.BorderStrong)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(selected.progressFraction)
                                        .background(MediaHubColors.Accent)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = selected.episode.name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = (18f * metrics.safeTextScale).sp
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selected.episode.airDate.isNotBlank()) {
                                SeasonBadge(selected.episode.airDate)
                            }
                            if (selected.episode.runtime > 0) {
                                SeasonBadge("${selected.episode.runtime} min")
                            }
                            if (selected.episode.voteAverage > 0) {
                                SeasonBadge("★ ${String.format("%.1f", selected.episode.voteAverage)}", success = true)
                            }
                        }
                        if (selected.episode.overview.isNotBlank()) {
                            Text(
                                text = selected.episode.overview,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = (13f * metrics.safeTextScale).sp,
                                    lineHeight = (18f * metrics.safeTextScale).sp
                                ),
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvButton(
                                text = if (selected.progressFraction > 0f) "Resume episode" else "Play episode",
                                icon = Icons.Rounded.PlayArrow,
                                style = TvButtonStyle.Primary,
                                focusRequester = playFocus,
                                modifier = Modifier
                                    .blockDpadEdges(up = true, down = true)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
                                            listController.focusRemembered(scope, fallbackIndex = selectedIdx)
                                            true
                                        } else false
                                    },
                                onClick = { callbacks.onPlayEpisode(selected.episode) }
                            )
                            TvButton(
                                text = if (selected.watched) "Mark unwatched" else "Mark watched",
                                icon = Icons.Rounded.Check,
                                style = TvButtonStyle.Secondary,
                                focusRequester = watchedFocus,
                                modifier = Modifier.blockDpadEdges(right = true, up = true, down = true),
                                onClick = { callbacks.onToggleWatched(selected.episode, selected.watched) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 2. Wide Grid */

@Composable
private fun SeasonWideGridLayout(
    states: List<SeasonEpisodeState>,
    metrics: TvDesignMetricsDto,
    backFocus: FocusRequester,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    callbacks: SeasonEpisodesCallbacks
) {
    val cols = if (metrics.safeGridColumns > 0) metrics.safeGridColumns.coerceIn(1, 4) else 2
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    val lastRow = (states.lastIndex).coerceAtLeast(0) / cols

    LaunchedEffect(states.size) {
        onBindDownFromBack { gridController.focusRemembered(scope, fallbackLayoutIndex = 0) }
    }
    RequestFocusOnAppear(gridController.requesterFor(0), key = "season-grid-${states.size}")

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val radius = metrics.safeCardCornerRadius.dp

    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = padH, end = padH, top = 8.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        gridItemsIndexed(states, key = { idx, item -> "grid-ep-${item.episode.id}:$idx" }) { index, item ->
            val row = index / cols
            val col = index % cols
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(radius)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .blockDpadEdges(
                        left = col == 0,
                        right = col == cols - 1 || index == states.lastIndex,
                        down = row >= lastRow
                    )
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (val move = resolveStrictGridMove(index, states.size, cols, event.key)) {
                            is GridMoveResult.MoveTo -> {
                                gridController.focusTarget(
                                    scope = scope,
                                    targetLayoutIndex = move.index,
                                    isTopRow = move.index < cols,
                                    isBottomRow = move.index / cols >= lastRow
                                )
                                true
                            }
                            is GridMoveResult.Action -> when (move.action) {
                                GridKeyAction.EdgeUp -> {
                                    callbacks.onFocusBack()
                                    true
                                }
                                GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                            }
                            null -> false
                        }
                    }
                    .clipToShape(shape)
                    .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                    .border(
                        width = if (focused) 2.dp else 1.dp,
                        color = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                        shape = shape
                    )
                    .tvClickable(
                        focusRequester = gridController.requesterFor(index),
                        onFocusChanged = { now ->
                            focused = now
                            if (now) {
                                gridController.noteFocused(
                                    layoutIndex = index,
                                    isTopRow = row == 0,
                                    isBottomRow = row >= lastRow,
                                    scope = scope
                                )
                            }
                        },
                        onLongClick = { callbacks.onLongClick(item.episode) },
                        onClick = { callbacks.onPlayEpisode(item.episode) }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(TvDimens.StillAspect)
                        .background(MediaHubColors.Elevated)
                ) {
                    if (item.stillUrl != null) {
                        AsyncImage(
                            model = rememberArtworkRequest(item.stillUrl, StillTargetWidth, StillTargetHeight),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.6f to Color.Transparent,
                                    1f to MediaHubColors.Background.copy(alpha = 0.85f)
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SeasonBadge("E${item.episode.episodeNumber}", accent = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (item.episode.runtime > 0) SeasonBadge("${item.episode.runtime}m")
                            if (item.watched) MediaLabel(text = "WATCHED", color = MediaLabelColors.Watched)
                        }
                    }
                    if (item.progressFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(MediaHubColors.BorderStrong)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(item.progressFraction)
                                    .background(MediaHubColors.Accent)
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.episode.name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = (14f * metrics.safeTextScale).sp
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (item.episode.voteAverage > 0) {
                            SeasonBadge("★ ${String.format("%.1f", item.episode.voteAverage)}", success = true)
                        }
                    }
                    if (item.episode.overview.isNotBlank()) {
                        Text(
                            text = item.episode.overview,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 3. Spotlight Strip */

@Composable
private fun SeasonSpotlightStripLayout(
    states: List<SeasonEpisodeState>,
    metrics: TvDesignMetricsDto,
    backFocus: FocusRequester,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    callbacks: SeasonEpisodesCallbacks
) {
    val rowState = rememberLazyListState()
    val rowController = rememberTvLazyRowController(rowState)
    val scope = rememberCoroutineScope()
    var focusedIdx by remember(states.size) { mutableIntStateOf(0) }
    val playFocus = remember { FocusRequester() }
    val watchedFocus = remember { FocusRequester() }

    LaunchedEffect(states.size) {
        onBindDownFromBack { rowController.focusRemembered(scope, states.size) }
    }
    RequestFocusOnAppear(rowController.requesterFor(0), key = "season-strip-${states.size}")

    val padH = metrics.safeScreenPaddingH.dp
    val radius = metrics.safeCardCornerRadius.dp
    val selected = states.getOrNull(focusedIdx) ?: states.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (selected != null) {
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = padH)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(TvDimens.StillAspect)
                            .background(MediaHubColors.Elevated)
                    ) {
                        if (selected.stillUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(selected.stillUrl, StillTargetWidth, StillTargetHeight),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0.6f to Color.Transparent,
                                        1f to MediaHubColors.Surface
                                    )
                                )
                        )
                        if (selected.progressFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .background(MediaHubColors.BorderStrong)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(selected.progressFraction)
                                        .background(MediaHubColors.Accent)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SeasonBadge("EPISODE ${selected.episode.episodeNumber}", accent = true)
                            if (selected.episode.runtime > 0) SeasonBadge("${selected.episode.runtime}m")
                            if (selected.episode.airDate.isNotBlank()) SeasonBadge(selected.episode.airDate)
                            if (selected.episode.voteAverage > 0) {
                                SeasonBadge("★ ${String.format("%.1f", selected.episode.voteAverage)}", success = true)
                            }
                            if (selected.watched) MediaLabel(text = "WATCHED", color = MediaLabelColors.Watched)
                        }
                        Text(
                            text = selected.episode.name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = (20f * metrics.safeTextScale).sp
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selected.episode.overview.isNotBlank()) {
                            Text(
                                text = selected.episode.overview,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvButton(
                                text = if (selected.progressFraction > 0f) "Resume" else "Play",
                                icon = Icons.Rounded.PlayArrow,
                                style = TvButtonStyle.Primary,
                                focusRequester = playFocus,
                                modifier = Modifier
                                    .strictRowEdges(0, 2)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (ev.key) {
                                            Key.DirectionUp -> { callbacks.onFocusBack(); true }
                                            Key.DirectionDown -> {
                                                rowController.focusRemembered(scope, states.size)
                                                true
                                            }
                                            else -> false
                                        }
                                    },
                                onClick = { callbacks.onPlayEpisode(selected.episode) }
                            )
                            TvButton(
                                text = if (selected.watched) "Mark unwatched" else "Mark watched",
                                icon = Icons.Rounded.Check,
                                style = TvButtonStyle.Secondary,
                                focusRequester = watchedFocus,
                                modifier = Modifier
                                    .strictRowEdges(1, 2)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (ev.key) {
                                            Key.DirectionUp -> { callbacks.onFocusBack(); true }
                                            Key.DirectionDown -> {
                                                rowController.focusRemembered(scope, states.size)
                                                true
                                            }
                                            else -> false
                                        }
                                    },
                                onClick = { callbacks.onToggleWatched(selected.episode, selected.watched) }
                            )
                        }
                    }
                }
            }
        }

        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = padH),
            horizontalArrangement = Arrangement.spacedBy(metrics.safeCardGap.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height((162f * metrics.safeCardScale).coerceIn(120f, 230f).dp)
        ) {
            itemsIndexed(states, key = { idx, item -> "strip-ep-${item.episode.id}:$idx" }) { index, item ->
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(radius)
                val cardW = (210f * metrics.safeCardScale).coerceIn(150f, 300f).dp

                Column(
                    modifier = Modifier
                        .width(cardW)
                        .fillMaxHeight()
                        .tvLazyRowItem(
                            controller = rowController,
                            index = index,
                            totalCount = states.size,
                            blockDown = true,
                            onFocused = { focusedIdx = index }
                        )
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                runCatching { playFocus.requestFocus() }
                                true
                            } else false
                        }
                        .clipToShape(shape)
                        .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                        .border(
                            width = if (focused) 2.dp else 1.dp,
                            color = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                            shape = shape
                        )
                        .tvClickable(
                            focusRequester = rowController.requesterFor(index),
                            onFocusChanged = { focused = it },
                            onLongClick = { callbacks.onLongClick(item.episode) },
                            onClick = { callbacks.onPlayEpisode(item.episode) }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(MediaHubColors.Elevated)
                    ) {
                        if (item.stillUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(item.stillUrl, StillTargetWidth, StillTargetHeight),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .padding(6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SeasonBadge("E${item.episode.episodeNumber}", accent = focused)
                            if (item.watched) MediaLabel(text = "WATCHED", color = MediaLabelColors.Watched, scale = 0.8f)
                        }
                    }
                    Text(
                        text = item.episode.name,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 4. Accordion List */

@Composable
private fun SeasonAccordionListLayout(
    states: List<SeasonEpisodeState>,
    metrics: TvDesignMetricsDto,
    backFocus: FocusRequester,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    callbacks: SeasonEpisodesCallbacks
) {
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    var expandedEpisodeNum by remember { mutableStateOf<Int?>(null) }

    BackHandler(enabled = expandedEpisodeNum != null) {
        val currentIdx = states.indexOfFirst { it.episode.episodeNumber == expandedEpisodeNum }
        expandedEpisodeNum = null
        if (currentIdx >= 0) {
            listController.focusRemembered(scope, fallbackIndex = currentIdx, overrideIndex = currentIdx)
        }
    }

    LaunchedEffect(states.size) {
        onBindDownFromBack { listController.focusRemembered(scope, fallbackIndex = 0) }
    }
    RequestFocusOnAppear(listController.requesterFor(0), key = "season-acc-${states.size}")

    val padH = metrics.safeScreenPaddingH.dp
    val gap = (metrics.safeCardGap * 0.6f).coerceAtLeast(6f).dp
    val radius = metrics.safeCardCornerRadius.dp

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = padH, end = padH, top = 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        itemsIndexed(states, key = { idx, item -> "acc-ep-${item.episode.id}:$idx" }) { index, item ->
            val expanded = expandedEpisodeNum == item.episode.episodeNumber
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(radius)
            val playBtnFocus = remember(item.episode.id) { FocusRequester() }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = tween(Motion.FastMs))
                    .clipToShape(shape)
                    .background(if (focused || expanded) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                    .border(
                        width = if (focused) 1.5.dp else 1.dp,
                        color = when {
                            focused -> MediaHubColors.FocusRing
                            expanded -> MediaHubColors.Accent.copy(alpha = 0.6f)
                            else -> MediaHubColors.Border
                        },
                        shape = shape
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blockDpadEdges(left = true, right = true, down = index == states.lastIndex && !expanded)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp && index == 0) {
                                callbacks.onFocusBack()
                                true
                            } else false
                        }
                        .tvClickable(
                            focusRequester = listController.requesterFor(index),
                            onFocusChanged = { now ->
                                focused = now
                                if (now) {
                                    listController.noteFocused(
                                        layoutIndex = index,
                                        isTopItem = index == 0,
                                        isBottomItem = index == states.lastIndex,
                                        scope = scope
                                    )
                                }
                            },
                            onLongClick = { callbacks.onLongClick(item.episode) },
                            onClick = {
                                expandedEpisodeNum = if (expanded) null else item.episode.episodeNumber
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SeasonBadge("E${item.episode.episodeNumber}", accent = focused || expanded)
                    Text(
                        text = item.episode.name,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = (15f * metrics.safeTextScale).sp
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (item.episode.runtime > 0) SeasonBadge("${item.episode.runtime}m")
                    if (item.episode.voteAverage > 0) {
                        SeasonBadge("★ ${String.format("%.1f", item.episode.voteAverage)}", success = true)
                    }
                    if (item.watched) MediaLabel(text = "WATCHED", color = MediaLabelColors.Watched)
                }

                AnimatedVisibility(visible = expanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(240.dp)
                                .aspectRatio(TvDimens.StillAspect)
                                .clipToShape(RoundedCornerShape(8.dp))
                                .background(MediaHubColors.Elevated)
                        ) {
                            if (item.stillUrl != null) {
                                AsyncImage(
                                    model = rememberArtworkRequest(item.stillUrl, StillTargetWidth, StillTargetHeight),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            if (item.progressFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .background(MediaHubColors.BorderStrong)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(item.progressFraction)
                                            .background(MediaHubColors.Accent)
                                    )
                                }
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val meta = item.episode.metaSummary()
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    color = MediaHubColors.TextDim,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (item.episode.overview.isNotBlank()) {
                                Text(
                                    text = item.episode.overview,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TvButton(
                                    text = if (item.progressFraction > 0f) "Resume" else "Play",
                                    icon = Icons.Rounded.PlayArrow,
                                    style = TvButtonStyle.Primary,
                                    focusRequester = playBtnFocus,
                                    modifier = Modifier
                                        .strictRowEdges(0, 2, blockDown = index == states.lastIndex)
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                                listController.focusRemembered(scope, fallbackIndex = index, overrideIndex = index)
                                                true
                                            } else false
                                        },
                                    onClick = { callbacks.onPlayEpisode(item.episode) }
                                )
                                TvButton(
                                    text = if (item.watched) "Mark unwatched" else "Mark watched",
                                    icon = Icons.Rounded.Check,
                                    style = TvButtonStyle.Secondary,
                                    modifier = Modifier
                                        .strictRowEdges(1, 2, blockDown = index == states.lastIndex)
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                                listController.focusRemembered(scope, fallbackIndex = index, overrideIndex = index)
                                                true
                                            } else false
                                        },
                                    onClick = { callbacks.onToggleWatched(item.episode, item.watched) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonBadge(
    text: String,
    accent: Boolean = false,
    success: Boolean = false
) {
    val bg = when {
        accent -> MediaHubColors.Accent.copy(alpha = 0.22f)
        success -> MediaHubColors.Success.copy(alpha = 0.16f)
        else -> MediaHubColors.Elevated
    }
    val border = when {
        accent -> MediaHubColors.Accent.copy(alpha = 0.6f)
        success -> MediaHubColors.Success.copy(alpha = 0.45f)
        else -> MediaHubColors.Border
    }
    val fg = when {
        accent -> MediaHubColors.TextPrimary
        success -> MediaHubColors.Success
        else -> MediaHubColors.TextMuted
    }
    Text(
        text = text,
        color = fg,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
