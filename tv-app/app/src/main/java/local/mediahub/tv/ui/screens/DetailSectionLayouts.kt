package local.mediahub.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Scale
import local.mediahub.tv.core.CreditPersonDto
import local.mediahub.tv.core.EpisodeDto
import local.mediahub.tv.core.MediaDetailsDto
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.OmdbDto
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.SeasonDto
import local.mediahub.tv.core.StudioDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MediaLabel
import local.mediahub.tv.ui.components.MediaLabelColors
import local.mediahub.tv.ui.components.PersonTargetHeight
import local.mediahub.tv.ui.components.PersonTargetWidth
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.ProvideScreenMetrics
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.TvLazyGridController
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.animatedBorder
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.components.voteCountLabel
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Mutable focus-entry handle registered by whichever adaptive section layout is active,
 * allowing any Title Page shell to enter the section safely regardless of whether the
 * section uses a LazyRow, LazyColumn, or LazyVerticalGrid.
 */
internal class SectionFocusHandle {
    var onEnter: (() -> Boolean)? = null
    fun requestEnter(): Boolean = onEnter?.invoke() ?: false
}

/* ============================================================================
 *  1. ADAPTIVE EPISODES SECTION (6 layouts)
 * ============================================================================ */

@Composable
internal fun AdaptiveEpisodesSection(
    seasons: List<SeasonDto>,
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
    onToggleWatched: ((EpisodeDto, Boolean) -> Unit)? = null,
    onNavigateUp: () -> Unit = { runCatching { tabsFocus.requestFocus() } },
    onNavigateDown: (() -> Unit)? = null,
    focusHandle: SectionFocusHandle? = null,
    modifier: Modifier = Modifier
) {
    val cfg = LocalTvDesignConfig.current
    val layoutId = cfg.detailEpisodesLayout
    ProvideScreenMetrics("detailEpisodesLayout") {
        val metrics = cfg.metricsFor("detailEpisodesLayout")
        Box(modifier = modifier.fillMaxSize()) {
            when (layoutId) {
                "episodes-split-list" -> EpisodesSplitListLayout(
                    seasons = seasons,
                    selectedSeason = selectedSeason,
                    seasonEpisodes = seasonEpisodes,
                    loadingEpisodes = loadingEpisodes,
                    episodeProgress = episodeProgress,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onSelectSeason = onSelectSeason,
                    onOpenAllEpisodes = onOpenAllEpisodes,
                    onFocusEpisode = onFocusEpisode,
                    onFocusSeason = onFocusSeason,
                    onEpisodeClick = onEpisodeClick,
                    onEpisodeLongClick = onEpisodeLongClick,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "episodes-wide-grid" -> EpisodesWideGridLayout(
                    seasons = seasons,
                    selectedSeason = selectedSeason,
                    seasonEpisodes = seasonEpisodes,
                    loadingEpisodes = loadingEpisodes,
                    episodeProgress = episodeProgress,
                    seasonsController = seasonsController,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onSelectSeason = onSelectSeason,
                    onOpenAllEpisodes = onOpenAllEpisodes,
                    onFocusEpisode = onFocusEpisode,
                    onFocusSeason = onFocusSeason,
                    onEpisodeClick = onEpisodeClick,
                    onEpisodeLongClick = onEpisodeLongClick,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "episodes-spotlight-strip" -> EpisodesSpotlightStripLayout(
                    seasons = seasons,
                    selectedSeason = selectedSeason,
                    seasonEpisodes = seasonEpisodes,
                    loadingEpisodes = loadingEpisodes,
                    episodeProgress = episodeProgress,
                    focusedEpisode = focusedEpisode,
                    seasonsController = seasonsController,
                    episodesController = episodesController,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onSelectSeason = onSelectSeason,
                    onOpenAllEpisodes = onOpenAllEpisodes,
                    onFocusEpisode = onFocusEpisode,
                    onFocusSeason = onFocusSeason,
                    onEpisodeClick = onEpisodeClick,
                    onEpisodeLongClick = onEpisodeLongClick,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "episodes-accordion-expand" -> EpisodesAccordionExpandLayout(
                    seasons = seasons,
                    selectedSeason = selectedSeason,
                    seasonEpisodes = seasonEpisodes,
                    loadingEpisodes = loadingEpisodes,
                    episodeProgress = episodeProgress,
                    seasonsController = seasonsController,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onSelectSeason = onSelectSeason,
                    onOpenAllEpisodes = onOpenAllEpisodes,
                    onFocusEpisode = onFocusEpisode,
                    onFocusSeason = onFocusSeason,
                    onEpisodeClick = onEpisodeClick,
                    onEpisodeLongClick = onEpisodeLongClick,
                    onToggleWatched = onToggleWatched,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "episodes-poster-deck" -> EpisodesPosterDeckLayout(
                    seasons = seasons,
                    selectedSeason = selectedSeason,
                    seasonEpisodes = seasonEpisodes,
                    loadingEpisodes = loadingEpisodes,
                    episodeProgress = episodeProgress,
                    seasonsController = seasonsController,
                    episodesController = episodesController,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onSelectSeason = onSelectSeason,
                    onOpenAllEpisodes = onOpenAllEpisodes,
                    onFocusEpisode = onFocusEpisode,
                    onFocusSeason = onFocusSeason,
                    onEpisodeClick = onEpisodeClick,
                    onEpisodeLongClick = onEpisodeLongClick,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                else -> {
                    val scope = rememberCoroutineScope()
                    SideEffect {
                        focusHandle?.onEnter = {
                            seasonsController.focusRemembered(scope, seasons.size + 1)
                        }
                    }
                    EpisodesSection(
                        seasons = seasons,
                        selectedSeason = selectedSeason,
                        seasonEpisodes = seasonEpisodes,
                        loadingEpisodes = loadingEpisodes,
                        episodeProgress = episodeProgress,
                        focusedEpisode = focusedEpisode,
                        seasonsController = seasonsController,
                        episodesController = episodesController,
                        tabsFocus = tabsFocus,
                        artDensity = artDensity,
                        imageUrlFor = imageUrlFor,
                        onSelectSeason = onSelectSeason,
                        onOpenAllEpisodes = onOpenAllEpisodes,
                        onFocusEpisode = onFocusEpisode,
                        onFocusSeason = onFocusSeason,
                        onEpisodeClick = onEpisodeClick,
                        onEpisodeLongClick = onEpisodeLongClick,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown
                    )
                }
            }
        }
    }
}

/* --- Episode progress helper --- */

private data class EpisodeProgressMeta(
    val fraction: Float,
    val watched: Boolean,
    val leftMinutes: Int
)

private fun computeEpisodeProgressMeta(
    saved: ProgressDto?
): EpisodeProgressMeta {
    val total = saved?.totalDurationSec ?: 0.0
    val cur = saved?.currentTimeSec ?: 0.0
    val frac = if (total > 0) (cur / total).toFloat().coerceIn(0f, 1f) else 0f
    val watched = total > 0 && frac >= 0.95f
    val left = if (!watched && total > cur && cur > 5.0) {
        ((total - cur) / 60.0).toInt().coerceAtLeast(1)
    } else 0
    return EpisodeProgressMeta(
        fraction = if (watched) 0f else frac,
        watched = watched,
        leftMinutes = left
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EpisodeSeasonChipsHeader(
    seasons: List<SeasonDto>,
    selectedSeason: Int,
    episodeCount: Int,
    loadingEpisodes: Boolean,
    seasonsController: TvLazyRowController,
    padH: Dp,
    textScale: Float,
    onSelectSeason: (Int) -> Unit,
    onOpenAllEpisodes: () -> Unit,
    onFocusSeason: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: () -> Unit
) {
    val totalChips = seasons.size + 1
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
                            onNavigateDown()
                            true
                        }
                        else -> false
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(seasons, key = { _, s -> "sec-season-${s.seasonNumber}" }) { idx, season ->
                TvChip(
                    text = season.name.ifBlank { "Season ${season.seasonNumber}" },
                    selected = season.seasonNumber == selectedSeason,
                    focusRequester = seasonsController.requesterFor(idx),
                    modifier = Modifier.tvLazyRowItem(
                        controller = seasonsController,
                        index = idx,
                        totalCount = totalChips,
                        onFocused = onFocusSeason
                    ),
                    onClick = { onSelectSeason(season.seasonNumber) }
                )
            }
            item(key = "sec-all-episodes") {
                TvChip(
                    text = "All episodes ›",
                    focusRequester = seasonsController.requesterFor(seasons.size),
                    modifier = Modifier.tvLazyRowItem(
                        controller = seasonsController,
                        index = seasons.size,
                        totalCount = totalChips,
                        onFocused = onFocusSeason
                    ),
                    onClick = onOpenAllEpisodes
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        SingleLineFactPill(
            text = if (loadingEpisodes) "Loading…" else "$episodeCount episodes",
            textScale = textScale
        )
    }
}

/* --- Episodes Layout 2: episodes-split-list --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EpisodesSplitListLayout(
    seasons: List<SeasonDto>,
    selectedSeason: Int,
    seasonEpisodes: List<EpisodeDto>,
    loadingEpisodes: Boolean,
    episodeProgress: Map<Pair<Int, Int>, ProgressDto>,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onSelectSeason: (Int) -> Unit,
    onOpenAllEpisodes: () -> Unit,
    onFocusEpisode: (EpisodeDto) -> Unit,
    onFocusSeason: () -> Unit,
    onEpisodeClick: (EpisodeDto) -> Unit,
    onEpisodeLongClick: (EpisodeDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val seasonListState = rememberLazyListState()
    val seasonColController = rememberTvLazyColumnController(seasonListState)
    val epListState = rememberLazyListState()
    val epColController = rememberTvLazyColumnController(epListState)

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val railWidth = (182.dp * metrics.safeChipScale.coerceIn(0.8f, 1.35f))

    SideEffect {
        focusHandle?.onEnter = {
            if (seasonEpisodes.isNotEmpty()) {
                epColController.focusRemembered(scope, fallbackIndex = 0)
            } else {
                seasonColController.focusRemembered(scope, fallbackIndex = 0)
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(gap.coerceAtLeast(10.dp))
    ) {
        // Left vertical Season picker rail
        val totalSeasonsRows = seasons.size + 1
        CinemaPanel(
            cornerRadius = corner,
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight()
        ) {
            LazyColumn(
                state = seasonListState,
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(seasons, key = { _, s -> "split-s-${s.seasonNumber}" }) { idx, season ->
                    val active = season.seasonNumber == selectedSeason
                    var focused by remember { mutableStateOf(false) }
                    val isLast = idx == totalSeasonsRows - 1
                    SeasonRailItem(
                        label = season.name.ifBlank { "Season ${season.seasonNumber}" },
                        subLabel = if (season.episodeCount > 0) "${season.episodeCount} ep" else null,
                        selected = active,
                        focused = focused,
                        corner = (corner - 2.dp).coerceAtLeast(4.dp),
                        textScale = textScale,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(seasonColController.requesterFor(idx))
                            .blockDpadEdges(
                                left = true,
                                right = seasonEpisodes.isEmpty(),
                                down = isLast && onNavigateDown == null
                            )
                            .focusProperties {
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    idx == 0 && event.key == Key.DirectionUp -> {
                                        onNavigateUp()
                                        true
                                    }
                                    isLast && event.key == Key.DirectionDown -> {
                                        onNavigateDown?.invoke()
                                        true
                                    }
                                    event.key == Key.DirectionRight && seasonEpisodes.isNotEmpty() -> {
                                        epColController.focusRemembered(scope, fallbackIndex = 0)
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .tvClickable(
                                onFocusChanged = { now ->
                                    focused = now
                                    if (now) {
                                        onFocusSeason()
                                        seasonColController.noteFocused(
                                            layoutIndex = idx,
                                            isTopItem = idx == 0,
                                            isBottomItem = isLast,
                                            scope = scope
                                        )
                                    }
                                },
                                onClick = { onSelectSeason(season.seasonNumber) }
                            )
                    )
                }
                item(key = "split-s-all") {
                    val idx = seasons.size
                    var focused by remember { mutableStateOf(false) }
                    SeasonRailItem(
                        label = "All episodes ›",
                        subLabel = null,
                        selected = false,
                        focused = focused,
                        corner = (corner - 2.dp).coerceAtLeast(4.dp),
                        textScale = textScale,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(seasonColController.requesterFor(idx))
                            .blockDpadEdges(
                                left = true,
                                right = seasonEpisodes.isEmpty(),
                                down = onNavigateDown == null
                            )
                            .focusProperties {
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    idx == 0 && event.key == Key.DirectionUp -> {
                                        onNavigateUp()
                                        true
                                    }
                                    event.key == Key.DirectionDown -> {
                                        onNavigateDown?.invoke()
                                        true
                                    }
                                    event.key == Key.DirectionRight && seasonEpisodes.isNotEmpty() -> {
                                        epColController.focusRemembered(scope, fallbackIndex = 0)
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .tvClickable(
                                onFocusChanged = { now ->
                                    focused = now
                                    if (now) {
                                        onFocusSeason()
                                        seasonColController.noteFocused(
                                            layoutIndex = idx,
                                            isTopItem = idx == 0,
                                            isBottomItem = true,
                                            scope = scope
                                        )
                                    }
                                },
                                onClick = onOpenAllEpisodes
                            )
                    )
                }
            }
        }

        // Right rich episode rows
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            if (seasonEpisodes.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    Text(
                        text = if (loadingEpisodes) "Loading episodes…" else "No episodes recorded for this season.",
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    state = epListState,
                    contentPadding = PaddingValues(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy((gap * 0.75f).coerceAtLeast(6.dp)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        seasonEpisodes,
                        key = { idx, ep -> "split-ep-$selectedSeason-${ep.id}-$idx" }
                    ) { idx, ep ->
                        val meta = computeEpisodeProgressMeta(episodeProgress[selectedSeason to ep.episodeNumber])
                        val isLast = idx == seasonEpisodes.lastIndex
                        var focused by remember { mutableStateOf(false) }
                        val stillWidth = (158.dp * metrics.safeCardScale).coerceIn(110.dp, 240.dp)
                        val ringColor = animateColorAsState(
                            targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                            animationSpec = tween(Motion.FastMs),
                            label = "splitEpRing"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(epColController.requesterFor(idx))
                                .blockDpadEdges(right = true, down = isLast && onNavigateDown == null)
                                .focusProperties {
                                    up = FocusRequester.Cancel
                                    down = FocusRequester.Cancel
                                }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when {
                                        event.key == Key.DirectionLeft -> {
                                            seasonColController.focusRemembered(scope, fallbackIndex = 0)
                                            true
                                        }
                                        idx == 0 && event.key == Key.DirectionUp -> {
                                            onNavigateUp()
                                            true
                                        }
                                        isLast && event.key == Key.DirectionDown -> {
                                            onNavigateDown?.invoke()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .clip(RoundedCornerShape(corner))
                                .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                                .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
                                .tvClickable(
                                    onFocusChanged = { now ->
                                        focused = now
                                        if (now) {
                                            onFocusEpisode(ep)
                                            epColController.noteFocused(
                                                layoutIndex = idx,
                                                isTopItem = idx == 0,
                                                isBottomItem = isLast,
                                                scope = scope
                                            )
                                        }
                                    },
                                    onLongClick = { onEpisodeLongClick(ep) },
                                    onClick = { onEpisodeClick(ep) }
                                )
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EpisodeStillBox(
                                imageUrl = imageUrlFor(ep.stillPath, ArtworkSize.still(stillWidth, artDensity)),
                                contentDescription = ep.name,
                                width = stillWidth,
                                corner = (corner - 2.dp).coerceAtLeast(4.dp),
                                watched = meta.watched,
                                progressFraction = meta.fraction
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    EpisodeBadgePill("S$selectedSeason · E${ep.episodeNumber}", accent = focused)
                                    if (ep.runtime > 0) {
                                        SingleLineFactPill("${ep.runtime}m", textScale = textScale)
                                    }
                                    if (ep.voteAverage > 0) {
                                        SingleLineRatingPill("★ ${String.format("%.1f", ep.voteAverage)}", textScale = textScale)
                                    }
                                    if (meta.leftMinutes > 0) {
                                        SingleLineFactPill("${meta.leftMinutes}m left", textScale = textScale, highlight = true)
                                    }
                                }
                                Text(
                                    text = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                                    color = if (focused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = (14f * textScale).sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (ep.overview.isNotBlank()) {
                                    Text(
                                        text = ep.overview,
                                        color = MediaHubColors.TextMuted,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = (11.5f * textScale).sp,
                                            lineHeight = (15f * textScale).sp
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
private fun SeasonRailItem(
    label: String,
    subLabel: String?,
    selected: Boolean,
    focused: Boolean,
    corner: Dp,
    textScale: Float,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(
                when {
                    focused -> MediaHubColors.FocusFill
                    selected -> MediaHubColors.Accent.copy(alpha = 0.2f)
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                when {
                    focused -> MediaHubColors.FocusFill
                    selected -> MediaHubColors.Accent.copy(alpha = 0.6f)
                    else -> MediaHubColors.Border
                },
                RoundedCornerShape(corner)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = when {
                focused -> MediaHubColors.Background
                selected -> MediaHubColors.TextPrimary
                else -> MediaHubColors.TextMuted
            },
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = (11.5f * textScale).sp
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (subLabel != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = subLabel,
                color = if (focused) MediaHubColors.Background.copy(alpha = 0.78f) else MediaHubColors.TextDim,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = (10f * textScale).sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/* --- Episodes Layout 3: episodes-wide-grid --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EpisodesWideGridLayout(
    seasons: List<SeasonDto>,
    selectedSeason: Int,
    seasonEpisodes: List<EpisodeDto>,
    loadingEpisodes: Boolean,
    episodeProgress: Map<Pair<Int, Int>, ProgressDto>,
    seasonsController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onSelectSeason: (Int) -> Unit,
    onOpenAllEpisodes: () -> Unit,
    onFocusEpisode: (EpisodeDto) -> Unit,
    onFocusSeason: () -> Unit,
    onEpisodeClick: (EpisodeDto) -> Unit,
    onEpisodeLongClick: (EpisodeDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val cols = metrics.safeGridColumns.takeIf { it > 0 } ?: 2

    SideEffect {
        focusHandle?.onEnter = {
            if (seasonEpisodes.isNotEmpty()) {
                gridController.focusRemembered(scope, fallbackLayoutIndex = 0)
            } else {
                seasonsController.focusRemembered(scope, seasons.size + 1)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 8.dp)
    ) {
        EpisodeSeasonChipsHeader(
            seasons = seasons,
            selectedSeason = selectedSeason,
            episodeCount = seasonEpisodes.size,
            loadingEpisodes = loadingEpisodes,
            seasonsController = seasonsController,
            padH = padH,
            textScale = textScale,
            onSelectSeason = onSelectSeason,
            onOpenAllEpisodes = onOpenAllEpisodes,
            onFocusSeason = onFocusSeason,
            onNavigateUp = onNavigateUp,
            onNavigateDown = {
                if (seasonEpisodes.isNotEmpty()) {
                    gridController.focusRemembered(scope, fallbackLayoutIndex = 0)
                } else {
                    onNavigateDown?.invoke()
                }
            }
        )

        Spacer(Modifier.height(10.dp))

        if (seasonEpisodes.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = padH),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (loadingEpisodes) "Loading episodes…" else "No episodes recorded for this season.",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                state = gridState,
                contentPadding = PaddingValues(start = padH, end = padH, top = 4.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItemsIndexed(
                    seasonEpisodes,
                    key = { idx, ep -> "wgrid-$selectedSeason-${ep.id}-$idx" }
                ) { idx, ep ->
                    val meta = computeEpisodeProgressMeta(episodeProgress[selectedSeason to ep.episodeNumber])
                    var focused by remember { mutableStateOf(false) }
                    val ringColor = animateColorAsState(
                        targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                        animationSpec = tween(Motion.FastMs),
                        label = "wideGridRing"
                    )
                    val thumbWidth = (146.dp * metrics.safeCardScale).coerceIn(104.dp, 210.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .strictDetailGridItem(
                                index = idx,
                                totalCount = seasonEpisodes.size,
                                columns = cols,
                                gridController = gridController,
                                onNavigateUp = { seasonsController.focusRemembered(scope, seasons.size + 1) },
                                onNavigateDown = onNavigateDown,
                                onFocused = { onFocusEpisode(ep) }
                            )
                            .clip(RoundedCornerShape(corner))
                            .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                            .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
                            .tvClickable(
                                focusRequester = gridController.requesterFor(idx),
                                onFocusChanged = { focused = it },
                                onLongClick = { onEpisodeLongClick(ep) },
                                onClick = { onEpisodeClick(ep) }
                            )
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EpisodeStillBox(
                            imageUrl = imageUrlFor(ep.stillPath, ArtworkSize.still(thumbWidth, artDensity)),
                            contentDescription = ep.name,
                            width = thumbWidth,
                            corner = (corner - 2.dp).coerceAtLeast(4.dp),
                            watched = meta.watched,
                            progressFraction = meta.fraction
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                EpisodeBadgePill("E${ep.episodeNumber}", accent = focused)
                                if (ep.runtime > 0) SingleLineFactPill("${ep.runtime}m", textScale)
                                if (ep.voteAverage > 0) {
                                    SingleLineRatingPill("★ ${String.format("%.1f", ep.voteAverage)}", textScale)
                                }
                            }
                            Text(
                                text = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                                color = if (focused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (13f * textScale).sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = ep.overview.ifBlank { "Press OK to play · Hold OK for options" },
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = (11f * textScale).sp,
                                    lineHeight = (14f * textScale).sp
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/* --- Episodes Layout 4: episodes-spotlight-strip --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EpisodesSpotlightStripLayout(
    seasons: List<SeasonDto>,
    selectedSeason: Int,
    seasonEpisodes: List<EpisodeDto>,
    loadingEpisodes: Boolean,
    episodeProgress: Map<Pair<Int, Int>, ProgressDto>,
    focusedEpisode: EpisodeDto?,
    seasonsController: TvLazyRowController,
    episodesController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onSelectSeason: (Int) -> Unit,
    onOpenAllEpisodes: () -> Unit,
    onFocusEpisode: (EpisodeDto) -> Unit,
    onFocusSeason: () -> Unit,
    onEpisodeClick: (EpisodeDto) -> Unit,
    onEpisodeLongClick: (EpisodeDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale

    SideEffect {
        focusHandle?.onEnter = {
            if (seasonEpisodes.isNotEmpty()) {
                episodesController.focusRemembered(scope, seasonEpisodes.size)
            } else {
                seasonsController.focusRemembered(scope, seasons.size + 1)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        EpisodeSeasonChipsHeader(
            seasons = seasons,
            selectedSeason = selectedSeason,
            episodeCount = seasonEpisodes.size,
            loadingEpisodes = loadingEpisodes,
            seasonsController = seasonsController,
            padH = padH,
            textScale = textScale,
            onSelectSeason = onSelectSeason,
            onOpenAllEpisodes = onOpenAllEpisodes,
            onFocusSeason = onFocusSeason,
            onNavigateUp = onNavigateUp,
            onNavigateDown = {
                if (seasonEpisodes.isNotEmpty()) {
                    episodesController.focusRemembered(scope, seasonEpisodes.size)
                } else {
                    onNavigateDown?.invoke()
                }
            }
        )

        if (seasonEpisodes.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = padH),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (loadingEpisodes) "Loading episodes…" else "No episodes recorded for this season.",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            // Top Large 16:9 Spotlight Hero
            val preview = focusedEpisode ?: seasonEpisodes.first()
            val previewMeta = computeEpisodeProgressMeta(episodeProgress[selectedSeason to preview.episodeNumber])
            CinemaPanel(
                cornerRadius = corner,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = padH)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val heroStillWidth = 248.dp
                    EpisodeStillBox(
                        imageUrl = imageUrlFor(preview.stillPath, ArtworkSize.backdrop(heroStillWidth, artDensity)),
                        contentDescription = preview.name,
                        width = heroStillWidth,
                        corner = (corner - 2.dp).coerceAtLeast(4.dp),
                        watched = previewMeta.watched,
                        progressFraction = previewMeta.fraction
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EpisodeBadgePill("S$selectedSeason · E${preview.episodeNumber}", accent = true)
                            if (preview.runtime > 0) SingleLineFactPill("${preview.runtime} min", textScale)
                            if (preview.airDate.isNotBlank()) SingleLineFactPill(preview.airDate, textScale)
                            if (preview.voteAverage > 0) {
                                SingleLineRatingPill("★ ${String.format("%.1f", preview.voteAverage)}", textScale)
                            }
                            when {
                                previewMeta.watched -> SingleLineFactPill("Watched", textScale, success = true)
                                previewMeta.leftMinutes > 0 -> SingleLineFactPill("${previewMeta.leftMinutes}m left", textScale, highlight = true)
                            }
                        }
                        Text(
                            text = preview.name.ifBlank { "Episode ${preview.episodeNumber}" },
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = (18f * textScale).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = preview.overview.ifBlank { "No synopsis available for this episode." },
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = (12.5f * textScale).sp,
                                lineHeight = (17f * textScale).sp
                            ),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Compact bottom horizontal episode filmstrip
            val filmWidth = (168.dp * metrics.safeCardScale).coerceIn(120.dp, 260.dp)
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
                                seasonsController.focusRemembered(scope, seasons.size + 1)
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
                    key = { idx, ep -> "strip-ep-$selectedSeason-${ep.id}-$idx" }
                ) { idx, ep ->
                    val meta = computeEpisodeProgressMeta(episodeProgress[selectedSeason to ep.episodeNumber])
                    EpisodeRailCard(
                        episode = ep,
                        imageUrl = imageUrlFor(ep.stillPath, ArtworkSize.still(filmWidth, artDensity)),
                        progressFraction = meta.fraction,
                        watched = meta.watched,
                        width = filmWidth,
                        focusRequester = episodesController.requesterFor(idx),
                        modifier = Modifier.tvLazyRowItem(
                            controller = episodesController,
                            index = idx,
                            totalCount = seasonEpisodes.size,
                            blockDown = onNavigateDown == null,
                            onFocused = { onFocusEpisode(ep) }
                        ),
                        onLongClick = { onEpisodeLongClick(ep) },
                        onClick = { onEpisodeClick(ep) }
                    )
                }
            }
        }
    }
}

/* --- Episodes Layout 5: episodes-accordion-expand --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EpisodesAccordionExpandLayout(
    seasons: List<SeasonDto>,
    selectedSeason: Int,
    seasonEpisodes: List<EpisodeDto>,
    loadingEpisodes: Boolean,
    episodeProgress: Map<Pair<Int, Int>, ProgressDto>,
    seasonsController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onSelectSeason: (Int) -> Unit,
    onOpenAllEpisodes: () -> Unit,
    onFocusEpisode: (EpisodeDto) -> Unit,
    onFocusSeason: () -> Unit,
    onEpisodeClick: (EpisodeDto) -> Unit,
    onEpisodeLongClick: (EpisodeDto) -> Unit,
    onToggleWatched: ((EpisodeDto, Boolean) -> Unit)?,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(listState)
    var expandedEpId by remember(selectedSeason) { mutableStateOf<Int?>(null) }
    val playBtnFocus = remember { FocusRequester() }
    val markBtnFocus = remember { FocusRequester() }

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale

    val expandedIdx = remember(expandedEpId, seasonEpisodes) {
        seasonEpisodes.indexOfFirst { it.id == expandedEpId }
    }
    BackHandler(enabled = expandedIdx >= 0) {
        val target = expandedIdx.coerceAtLeast(0)
        expandedEpId = null
        colController.focusRemembered(scope, fallbackIndex = target, overrideIndex = target)
    }

    SideEffect {
        focusHandle?.onEnter = {
            if (seasonEpisodes.isNotEmpty()) {
                colController.focusRemembered(scope, fallbackIndex = 0)
            } else {
                seasonsController.focusRemembered(scope, seasons.size + 1)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 8.dp)
    ) {
        EpisodeSeasonChipsHeader(
            seasons = seasons,
            selectedSeason = selectedSeason,
            episodeCount = seasonEpisodes.size,
            loadingEpisodes = loadingEpisodes,
            seasonsController = seasonsController,
            padH = padH,
            textScale = textScale,
            onSelectSeason = {
                expandedEpId = null
                onSelectSeason(it)
            },
            onOpenAllEpisodes = onOpenAllEpisodes,
            onFocusSeason = onFocusSeason,
            onNavigateUp = onNavigateUp,
            onNavigateDown = {
                if (seasonEpisodes.isNotEmpty()) {
                    colController.focusRemembered(scope, fallbackIndex = 0)
                } else {
                    onNavigateDown?.invoke()
                }
            }
        )

        Spacer(Modifier.height(10.dp))

        if (seasonEpisodes.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = padH),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (loadingEpisodes) "Loading episodes…" else "No episodes recorded for this season.",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = padH, end = padH, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy((gap * 0.6f).coerceAtLeast(6.dp)),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    seasonEpisodes,
                    key = { idx, ep -> "acc-ep-$selectedSeason-${ep.id}-$idx" }
                ) { idx, ep ->
                    val expanded = expandedEpId == ep.id
                    val meta = computeEpisodeProgressMeta(episodeProgress[selectedSeason to ep.episodeNumber])
                    val isLast = idx == seasonEpisodes.lastIndex
                    var rowFocused by remember { mutableStateOf(false) }
                    val ringColor = animateColorAsState(
                        targetValue = when {
                            rowFocused -> MediaHubColors.FocusRing
                            expanded -> MediaHubColors.Accent
                            else -> MediaHubColors.Border
                        },
                        animationSpec = tween(Motion.FastMs),
                        label = "accEpRing"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(corner))
                            .background(if (expanded) MediaHubColors.Elevated else MediaHubColors.Surface)
                            .animatedBorder(if (rowFocused || expanded) 2.dp else 1.dp, ringColor, corner)
                    ) {
                        // Compact header row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(colController.requesterFor(idx))
                                .blockDpadEdges(left = true, right = true, down = isLast && !expanded && onNavigateDown == null)
                                .focusProperties {
                                    up = FocusRequester.Cancel
                                    down = FocusRequester.Cancel
                                }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when {
                                        idx == 0 && event.key == Key.DirectionUp -> {
                                            seasonsController.focusRemembered(scope, seasons.size + 1)
                                            true
                                        }
                                        event.key == Key.DirectionDown -> {
                                            if (expanded) {
                                                runCatching { playBtnFocus.requestFocus() }
                                                true
                                            } else if (isLast) {
                                                onNavigateDown?.invoke()
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                        else -> false
                                    }
                                }
                                .tvClickable(
                                    onFocusChanged = { now ->
                                        rowFocused = now
                                        if (now) {
                                            onFocusEpisode(ep)
                                            colController.noteFocused(
                                                layoutIndex = idx,
                                                isTopItem = idx == 0,
                                                isBottomItem = isLast,
                                                scope = scope
                                            )
                                        }
                                    },
                                    onLongClick = { onEpisodeLongClick(ep) },
                                    onClick = {
                                        expandedEpId = if (expanded) null else ep.id
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            EpisodeBadgePill("E${ep.episodeNumber}", accent = rowFocused || expanded)
                            Text(
                                text = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                                color = if (rowFocused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = (13.5f * textScale).sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (ep.airDate.isNotBlank()) SingleLineFactPill(ep.airDate, textScale)
                            if (ep.runtime > 0) SingleLineFactPill("${ep.runtime}m", textScale)
                            if (meta.watched) {
                                SingleLineFactPill("Watched", textScale, success = true)
                            } else if (meta.leftMinutes > 0) {
                                SingleLineFactPill("${meta.leftMinutes}m left", textScale, highlight = true)
                            }
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MediaHubColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Expanded in-place panel
                        AnimatedVisibility(
                            visible = expanded,
                            enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                            exit = fadeOut(tween(120)) + shrinkVertically(tween(160))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val stillW = 216.dp
                                EpisodeStillBox(
                                    imageUrl = imageUrlFor(ep.stillPath, ArtworkSize.backdrop(stillW, artDensity)),
                                    contentDescription = ep.name,
                                    width = stillW,
                                    corner = (corner - 2.dp).coerceAtLeast(4.dp),
                                    watched = meta.watched,
                                    progressFraction = meta.fraction
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = ep.overview.ifBlank { "No synopsis available for this episode." },
                                        color = MediaHubColors.TextMuted,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = (12f * textScale).sp,
                                            lineHeight = (16.5f * textScale).sp
                                        ),
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        TvButton(
                                            text = if (meta.leftMinutes > 0) "Resume" else "Play Episode",
                                            icon = Icons.Rounded.PlayArrow,
                                            style = TvButtonStyle.Primary,
                                            focusRequester = playBtnFocus,
                                            modifier = Modifier
                                                .blockDpadEdges(left = true, right = onToggleWatched == null, down = isLast && onNavigateDown == null)
                                                .onPreviewKeyEvent { event ->
                                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                    when (event.key) {
                                                        Key.DirectionUp -> {
                                                            colController.focusRemembered(scope, fallbackIndex = idx, overrideIndex = idx)
                                                            true
                                                        }
                                                        Key.DirectionRight -> {
                                                            if (onToggleWatched != null) {
                                                                runCatching { markBtnFocus.requestFocus() }
                                                            }
                                                            true
                                                        }
                                                        Key.DirectionDown -> {
                                                            if (!isLast) {
                                                                colController.focusRemembered(scope, fallbackIndex = idx + 1, overrideIndex = idx + 1)
                                                            } else {
                                                                onNavigateDown?.invoke()
                                                            }
                                                            true
                                                        }
                                                        else -> false
                                                    }
                                                },
                                            onClick = { onEpisodeClick(ep) }
                                        )
                                        if (onToggleWatched != null) {
                                            TvButton(
                                                text = if (meta.watched) "Mark Unwatched" else "Mark Watched",
                                                icon = if (meta.watched) Icons.Rounded.VisibilityOff else Icons.Rounded.Check,
                                                style = TvButtonStyle.Secondary,
                                                focusRequester = markBtnFocus,
                                                modifier = Modifier
                                                    .blockDpadEdges(right = true, down = isLast && onNavigateDown == null)
                                                    .onPreviewKeyEvent { event ->
                                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                        when (event.key) {
                                                            Key.DirectionUp -> {
                                                                colController.focusRemembered(scope, fallbackIndex = idx, overrideIndex = idx)
                                                                true
                                                            }
                                                            Key.DirectionLeft -> {
                                                                runCatching { playBtnFocus.requestFocus() }
                                                                true
                                                            }
                                                            Key.DirectionDown -> {
                                                                if (!isLast) {
                                                                    colController.focusRemembered(scope, fallbackIndex = idx + 1, overrideIndex = idx + 1)
                                                                } else {
                                                                    onNavigateDown?.invoke()
                                                                }
                                                                true
                                                            }
                                                            else -> false
                                                        }
                                                    },
                                                onClick = { onToggleWatched(ep, !meta.watched) }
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
    }
}

/* --- Episodes Layout 6: episodes-poster-deck --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EpisodesPosterDeckLayout(
    seasons: List<SeasonDto>,
    selectedSeason: Int,
    seasonEpisodes: List<EpisodeDto>,
    loadingEpisodes: Boolean,
    episodeProgress: Map<Pair<Int, Int>, ProgressDto>,
    seasonsController: TvLazyRowController,
    episodesController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onSelectSeason: (Int) -> Unit,
    onOpenAllEpisodes: () -> Unit,
    onFocusEpisode: (EpisodeDto) -> Unit,
    onFocusSeason: () -> Unit,
    onEpisodeClick: (EpisodeDto) -> Unit,
    onEpisodeLongClick: (EpisodeDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val cardWidth = (206.dp * metrics.safeCardScale).coerceIn(148.dp, 310.dp)

    SideEffect {
        focusHandle?.onEnter = {
            if (seasonEpisodes.isNotEmpty()) {
                episodesController.focusRemembered(scope, seasonEpisodes.size)
            } else {
                seasonsController.focusRemembered(scope, seasons.size + 1)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 10.dp)
    ) {
        EpisodeSeasonChipsHeader(
            seasons = seasons,
            selectedSeason = selectedSeason,
            episodeCount = seasonEpisodes.size,
            loadingEpisodes = loadingEpisodes,
            seasonsController = seasonsController,
            padH = padH,
            textScale = textScale,
            onSelectSeason = onSelectSeason,
            onOpenAllEpisodes = onOpenAllEpisodes,
            onFocusSeason = onFocusSeason,
            onNavigateUp = onNavigateUp,
            onNavigateDown = {
                if (seasonEpisodes.isNotEmpty()) {
                    episodesController.focusRemembered(scope, seasonEpisodes.size)
                } else {
                    onNavigateDown?.invoke()
                }
            }
        )

        Spacer(Modifier.height(12.dp))

        if (seasonEpisodes.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = padH),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (loadingEpisodes) "Loading episodes…" else "No episodes recorded for this season.",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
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
                                seasonsController.focusRemembered(scope, seasons.size + 1)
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
                    key = { idx, ep -> "deck-ep-$selectedSeason-${ep.id}-$idx" }
                ) { idx, ep ->
                    val meta = computeEpisodeProgressMeta(episodeProgress[selectedSeason to ep.episodeNumber])
                    var focused by remember { mutableStateOf(false) }
                    val lift by animateFloatAsState(
                        targetValue = if (focused) 1.035f else 1f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
                        label = "deckLift"
                    )
                    val ringColor = animateColorAsState(
                        targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                        animationSpec = tween(Motion.FastMs),
                        label = "deckRing"
                    )
                    Column(
                        modifier = Modifier
                            .width(cardWidth)
                            .height(254.dp)
                            .graphicsLayer {
                                scaleX = lift
                                scaleY = lift
                            }
                            .tvLazyRowItem(
                                controller = episodesController,
                                index = idx,
                                totalCount = seasonEpisodes.size,
                                blockDown = onNavigateDown == null,
                                onFocused = { onFocusEpisode(ep) }
                            )
                            .clip(RoundedCornerShape(corner))
                            .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                            .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
                            .tvClickable(
                                focusRequester = episodesController.requesterFor(idx),
                                onFocusChanged = { focused = it },
                                onLongClick = { onEpisodeLongClick(ep) },
                                onClick = { onEpisodeClick(ep) }
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(MediaHubColors.Elevated)
                        ) {
                            val imgUrl = imageUrlFor(ep.stillPath, ArtworkSize.still(cardWidth, artDensity))
                            if (imgUrl != null) {
                                AsyncImage(
                                    model = rememberArtworkRequest(imgUrl, StillTargetWidth, StillTargetHeight),
                                    contentDescription = ep.name,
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
                                            1f to MediaHubColors.Background.copy(alpha = 0.75f)
                                        )
                                    )
                            )
                            // Bold episode watermark
                            Text(
                                text = ep.episodeNumber.toString().padStart(2, '0'),
                                color = MediaHubColors.TextPrimary.copy(alpha = 0.24f),
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.Black,
                                    fontSize = 32.sp
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 8.dp, bottom = 2.dp)
                            )
                            if (meta.watched) {
                                MediaLabel(
                                    text = "WATCHED",
                                    color = MediaLabelColors.Watched,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    EpisodeBadgePill("EP ${ep.episodeNumber}", accent = focused)
                                    if (ep.runtime > 0) SingleLineFactPill("${ep.runtime}m", textScale)
                                    if (ep.voteAverage > 0) {
                                        SingleLineRatingPill("★ ${String.format("%.1f", ep.voteAverage)}", textScale)
                                    }
                                }
                                Text(
                                    text = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                                    color = if (focused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = (13f * textScale).sp
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (ep.overview.isNotBlank()) {
                                    Text(
                                        text = ep.overview,
                                        color = MediaHubColors.TextMuted,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = (10.5f * textScale).sp,
                                            lineHeight = (13.5f * textScale).sp
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Full bottom watch progress bar
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(TvDimens.RadiusPill))
                                        .background(MediaHubColors.ElevatedHigh)
                                ) {
                                    val barFill = when {
                                        meta.watched -> 1f
                                        meta.fraction > 0f -> meta.fraction
                                        else -> 0f
                                    }
                                    if (barFill > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(barFill)
                                                .background(
                                                    if (meta.watched) MediaHubColors.Success
                                                    else MediaHubColors.Accent
                                                )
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
}

@Composable
private fun EpisodeStillBox(
    imageUrl: String?,
    contentDescription: String,
    width: Dp,
    corner: Dp,
    watched: Boolean,
    progressFraction: Float
) {
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(corner))
            .background(MediaHubColors.Elevated)
            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(corner))
    ) {
        if (imageUrl != null) {
            AsyncImage(
                model = rememberArtworkRequest(imageUrl, StillTargetWidth, StillTargetHeight),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (watched) {
            MediaLabel(
                text = "WATCHED",
                color = MediaLabelColors.Watched,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
            )
        }
        if (progressFraction > 0f) {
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
                        .fillMaxWidth(progressFraction)
                        .background(MediaHubColors.Accent)
                )
            }
        }
    }
}

/* ============================================================================
 *  2. ADAPTIVE SUGGESTED SECTION (6 layouts)
 * ============================================================================ */

@Composable
internal fun AdaptiveSuggestedSection(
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
    onNavigateDown: (() -> Unit)? = null,
    focusHandle: SectionFocusHandle? = null,
    modifier: Modifier = Modifier
) {
    val cfg = LocalTvDesignConfig.current
    val layoutId = cfg.detailSuggestedLayout
    ProvideScreenMetrics("detailSuggestedLayout") {
        val metrics = cfg.metricsFor("detailSuggestedLayout")
        Box(modifier = modifier.fillMaxSize()) {
            when (layoutId) {
                "suggested-poster-rail" -> SuggestedPosterRailLayout(
                    similar = similar,
                    focusedItem = focusedItem,
                    suggestedController = suggestedController,
                    artDensity = artDensity,
                    metrics = metrics,
                    resolveItem = resolveItem,
                    imageUrlFor = imageUrlFor,
                    onFocusItem = onFocusItem,
                    onOpenItem = onOpenItem,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "suggested-split-grid" -> SuggestedSplitGridLayout(
                    similar = similar,
                    focusedItem = focusedItem,
                    artDensity = artDensity,
                    metrics = metrics,
                    resolveItem = resolveItem,
                    imageUrlFor = imageUrlFor,
                    onFocusItem = onFocusItem,
                    onOpenItem = onOpenItem,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "suggested-cinematic-cards" -> SuggestedCinematicCardsLayout(
                    similar = similar,
                    suggestedController = suggestedController,
                    artDensity = artDensity,
                    metrics = metrics,
                    resolveItem = resolveItem,
                    imageUrlFor = imageUrlFor,
                    onFocusItem = onFocusItem,
                    onOpenItem = onOpenItem,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "suggested-poster-wall" -> SuggestedPosterWallLayout(
                    similar = similar,
                    focusedItem = focusedItem,
                    artDensity = artDensity,
                    metrics = metrics,
                    resolveItem = resolveItem,
                    imageUrlFor = imageUrlFor,
                    onFocusItem = onFocusItem,
                    onOpenItem = onOpenItem,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "suggested-spotlight-strip" -> SuggestedSpotlightStripLayout(
                    similar = similar,
                    focusedItem = focusedItem,
                    suggestedController = suggestedController,
                    artDensity = artDensity,
                    metrics = metrics,
                    resolveItem = resolveItem,
                    imageUrlFor = imageUrlFor,
                    onFocusItem = onFocusItem,
                    onOpenItem = onOpenItem,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                else -> {
                    val scope = rememberCoroutineScope()
                    SideEffect {
                        focusHandle?.onEnter = {
                            suggestedController.focusRemembered(scope, similar.size)
                        }
                    }
                    SuggestedSection(
                        similar = similar,
                        focusedItem = focusedItem,
                        suggestedController = suggestedController,
                        tabsFocus = tabsFocus,
                        artDensity = artDensity,
                        resolveItem = resolveItem,
                        imageUrlFor = imageUrlFor,
                        onFocusItem = onFocusItem,
                        onOpenItem = onOpenItem,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown
                    )
                }
            }
        }
    }
}

/* --- Suggested Layout 2: suggested-poster-rail --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SuggestedPosterRailLayout(
    similar: List<MediaItemDto>,
    focusedItem: MediaItemDto?,
    suggestedController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    resolveItem: (MediaItemDto) -> MediaItemDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusItem: (MediaItemDto) -> Unit,
    onOpenItem: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val cardWidth = (112.dp * metrics.safeCardScale).coerceIn(82.dp, 180.dp)

    SideEffect {
        focusHandle?.onEnter = { suggestedController.focusRemembered(scope, similar.size) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 10.dp)
    ) {
        Text(
            text = "More like this",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = (18f * textScale).sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = padH)
        )
        Spacer(Modifier.height(8.dp))

        LazyRow(
            state = suggestedController.listState,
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
        ) {
            itemsIndexed(
                similar,
                key = { idx, item -> "prail-sim-${item.mediaType}-${item.id}-$idx" }
            ) { idx, item ->
                val resolved = resolveItem(item)
                PosterCard(
                    item = resolved,
                    imageUrl = imageUrlFor(
                        resolved.posterPath ?: item.posterPath,
                        ArtworkSize.poster(cardWidth, artDensity)
                    ),
                    width = cardWidth,
                    page = CoverPage.Title,
                    focusRequester = suggestedController.requesterFor(idx),
                    modifier = Modifier.tvLazyRowItem(
                        controller = suggestedController,
                        index = idx,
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
            Spacer(Modifier.height(10.dp))
            SuggestedMetadataStrip(
                item = preview,
                padH = padH,
                corner = corner,
                textScale = textScale
            )
        }
    }
}

/* --- Suggested Layout 3: suggested-split-grid --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SuggestedSplitGridLayout(
    similar: List<MediaItemDto>,
    focusedItem: MediaItemDto?,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    resolveItem: (MediaItemDto) -> MediaItemDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusItem: (MediaItemDto) -> Unit,
    onOpenItem: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val previewRatio = metrics.safePreviewPanelRatio
    val cols = metrics.safeGridColumns.takeIf { it > 0 } ?: 3

    SideEffect {
        focusHandle?.onEnter = { gridController.focusRemembered(scope, fallbackLayoutIndex = 0) }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(gap.coerceAtLeast(12.dp))
    ) {
        // Left compact 2-row poster grid
        val posterWidth = (96.dp * metrics.safeCardScale).coerceIn(72.dp, 148.dp)
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            contentPadding = PaddingValues(top = 6.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .weight((1f - previewRatio).coerceAtLeast(0.22f))
                .fillMaxHeight()
        ) {
            gridItemsIndexed(
                similar,
                key = { idx, item -> "sgrid-sim-${item.mediaType}-${item.id}-$idx" }
            ) { idx, item ->
                val resolved = resolveItem(item)
                Box(
                    modifier = Modifier.strictDetailGridItem(
                        index = idx,
                        totalCount = similar.size,
                        columns = cols,
                        gridController = gridController,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown,
                        onFocused = { onFocusItem(item) }
                    )
                ) {
                    PosterCard(
                        item = resolved,
                        imageUrl = imageUrlFor(
                            resolved.posterPath ?: item.posterPath,
                            ArtworkSize.poster(posterWidth, artDensity)
                        ),
                        width = posterWidth,
                        page = CoverPage.Title,
                        focusRequester = gridController.requesterFor(idx),
                        onClick = { onOpenItem(item) }
                    )
                }
            }
        }

        // Right spacious backdrop, ratings, genres & multi-line overview panel
        val preview = (focusedItem ?: similar.firstOrNull())?.let(resolveItem)
        CinemaPanel(
            cornerRadius = corner,
            modifier = Modifier
                .weight(previewRatio)
                .fillMaxHeight()
        ) {
            if (preview != null) {
                Column(modifier = Modifier.fillMaxSize()) {
                    val backdrop = preview.backdropPath ?: preview.posterPath
                    val backdropUrl = imageUrlFor(backdrop, ArtworkSize.backdrop(340.dp, artDensity))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.46f)
                            .background(MediaHubColors.Elevated)
                    ) {
                        if (backdropUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(backdropUrl, StillTargetWidth, StillTargetHeight),
                                contentDescription = preview.resolvedTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.3f to Color.Transparent,
                                        1f to MediaHubColors.Surface
                                    )
                                )
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = preview.resolvedTitle,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = (16f * textScale).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val yr = (preview.releaseDate.ifBlank { preview.firstAirDate }).take(4)
                            if (yr.isNotBlank()) SingleLineFactPill(yr, textScale)
                            SingleLineFactPill(
                                if (preview.mediaType == "tv") "Series" else "Film",
                                textScale
                            )
                            if (preview.voteAverage > 0) {
                                SingleLineRatingPill("★ ${String.format("%.1f", preview.voteAverage)}", textScale)
                            }
                        }
                        if (preview.genres.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                preview.genres.take(3).forEach { g ->
                                    SingleLineFactPill(g.name, textScale)
                                }
                            }
                        }
                        Text(
                            text = preview.overview.ifBlank { "Press OK to open full title details and streaming sources." },
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = (11.5f * textScale).sp,
                                lineHeight = (15.5f * textScale).sp
                            ),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/* --- Suggested Layout 4: suggested-cinematic-cards --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SuggestedCinematicCardsLayout(
    similar: List<MediaItemDto>,
    suggestedController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    resolveItem: (MediaItemDto) -> MediaItemDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusItem: (MediaItemDto) -> Unit,
    onOpenItem: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val cardWidth = (304.dp * metrics.safeCardScale).coerceIn(220.dp, 420.dp)

    SideEffect {
        focusHandle?.onEnter = { suggestedController.focusRemembered(scope, similar.size) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, bottom = 10.dp)
    ) {
        Text(
            text = "More like this",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = (18f * textScale).sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = padH)
        )
        Spacer(Modifier.height(10.dp))

        LazyRow(
            state = suggestedController.listState,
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
        ) {
            itemsIndexed(
                similar,
                key = { idx, item -> "cine-sim-${item.mediaType}-${item.id}-$idx" }
            ) { idx, item ->
                val resolved = resolveItem(item)
                val backdrop = resolved.backdropPath ?: item.backdropPath ?: item.posterPath
                var focused by remember { mutableStateOf(false) }
                val lift by animateFloatAsState(
                    targetValue = if (focused) 1.035f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
                    label = "cineCardLift"
                )
                val ringColor = animateColorAsState(
                    targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                    animationSpec = tween(Motion.FastMs),
                    label = "cineCardRing"
                )
                Column(
                    modifier = Modifier
                        .width(cardWidth)
                        .graphicsLayer {
                            scaleX = lift
                            scaleY = lift
                        }
                        .tvLazyRowItem(
                            controller = suggestedController,
                            index = idx,
                            totalCount = similar.size,
                            blockDown = onNavigateDown == null,
                            onFocused = { onFocusItem(item) }
                        )
                        .clip(RoundedCornerShape(corner))
                        .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                        .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
                        .tvClickable(
                            focusRequester = suggestedController.requesterFor(idx),
                            onFocusChanged = { focused = it },
                            onClick = { onOpenItem(item) }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(MediaHubColors.Elevated)
                    ) {
                        val imgUrl = imageUrlFor(backdrop, ArtworkSize.backdrop(cardWidth, artDensity))
                        if (imgUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(imgUrl, StillTargetWidth, StillTargetHeight),
                                contentDescription = resolved.resolvedTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.35f to Color.Transparent,
                                        1f to MediaHubColors.Background.copy(alpha = 0.85f)
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val yr = (resolved.releaseDate.ifBlank { resolved.firstAirDate }).take(4)
                            if (yr.isNotBlank()) SingleLineFactPill(yr, textScale)
                            if (resolved.voteAverage > 0) {
                                SingleLineRatingPill("★ ${String.format("%.1f", resolved.voteAverage)}", textScale)
                            }
                            resolved.genres.firstOrNull()?.let { g ->
                                SingleLineFactPill(g.name, textScale)
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = resolved.resolvedTitle,
                            color = if (focused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = (14f * textScale).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = resolved.overview.ifBlank { "Press OK to explore title details." },
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = (11f * textScale).sp,
                                lineHeight = (14.5f * textScale).sp
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/* --- Suggested Layout 5: suggested-poster-wall --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SuggestedPosterWallLayout(
    similar: List<MediaItemDto>,
    focusedItem: MediaItemDto?,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    resolveItem: (MediaItemDto) -> MediaItemDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusItem: (MediaItemDto) -> Unit,
    onOpenItem: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val textScale = metrics.safeTextScale
    val cols = metrics.safeGridColumns.takeIf { it > 0 } ?: 6
    val cardWidth = (108.dp * metrics.safeCardScale).coerceIn(76.dp, 160.dp)

    SideEffect {
        focusHandle?.onEnter = { gridController.focusRemembered(scope, fallbackLayoutIndex = 0) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        val preview = (focusedItem ?: similar.firstOrNull())?.let(resolveItem)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "More like this",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = (18f * textScale).sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (preview != null) {
                SingleLineFactPill(preview.resolvedTitle, textScale, highlight = true)
                val yr = (preview.releaseDate.ifBlank { preview.firstAirDate }).take(4)
                if (yr.isNotBlank()) SingleLineFactPill(yr, textScale)
                if (preview.voteAverage > 0) {
                    SingleLineRatingPill("★ ${String.format("%.1f", preview.voteAverage)}", textScale)
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            contentPadding = PaddingValues(start = padH, end = padH, top = 6.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxSize()
        ) {
            gridItemsIndexed(
                similar,
                key = { idx, item -> "wall-sim-${item.mediaType}-${item.id}-$idx" }
            ) { idx, item ->
                val resolved = resolveItem(item)
                Box(
                    modifier = Modifier.strictDetailGridItem(
                        index = idx,
                        totalCount = similar.size,
                        columns = cols,
                        gridController = gridController,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown,
                        onFocused = { onFocusItem(item) }
                    )
                ) {
                    PosterCard(
                        item = resolved,
                        imageUrl = imageUrlFor(
                            resolved.posterPath ?: item.posterPath,
                            ArtworkSize.poster(cardWidth, artDensity)
                        ),
                        width = cardWidth,
                        page = CoverPage.Title,
                        focusRequester = gridController.requesterFor(idx),
                        onClick = { onOpenItem(item) }
                    )
                }
            }
        }
    }
}

/* --- Suggested Layout 6: suggested-spotlight-strip --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SuggestedSpotlightStripLayout(
    similar: List<MediaItemDto>,
    focusedItem: MediaItemDto?,
    suggestedController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    resolveItem: (MediaItemDto) -> MediaItemDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusItem: (MediaItemDto) -> Unit,
    onOpenItem: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val filmWidth = (182.dp * metrics.safeCardScale).coerceIn(130.dp, 260.dp)

    SideEffect {
        focusHandle?.onEnter = { suggestedController.focusRemembered(scope, similar.size) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val preview = (focusedItem ?: similar.firstOrNull())?.let(resolveItem)
        if (preview != null) {
            CinemaPanel(
                cornerRadius = corner,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = padH)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val backdropW = 248.dp
                    val backdrop = preview.backdropPath ?: preview.posterPath
                    val imgUrl = imageUrlFor(backdrop, ArtworkSize.backdrop(backdropW, artDensity))
                    Box(
                        modifier = Modifier
                            .width(backdropW)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
                            .background(MediaHubColors.Elevated)
                            .border(1.dp, MediaHubColors.Border, RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
                    ) {
                        if (imgUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(imgUrl, StillTargetWidth, StillTargetHeight),
                                contentDescription = preview.resolvedTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val yr = (preview.releaseDate.ifBlank { preview.firstAirDate }).take(4)
                            if (yr.isNotBlank()) SingleLineFactPill(yr, textScale)
                            if (preview.voteAverage > 0) {
                                SingleLineRatingPill("★ ${String.format("%.1f", preview.voteAverage)}", textScale)
                            }
                            preview.genres.take(3).forEach { g ->
                                SingleLineFactPill(g.name, textScale)
                            }
                        }
                        Text(
                            text = preview.resolvedTitle,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = (18f * textScale).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = preview.overview.ifBlank { "Open title page for full synopsis, cast & streaming sources." },
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = (12.5f * textScale).sp,
                                lineHeight = (17f * textScale).sp
                            ),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        LazyRow(
            state = suggestedController.listState,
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
        ) {
            itemsIndexed(
                similar,
                key = { idx, item -> "sstrip-sim-${item.mediaType}-${item.id}-$idx" }
            ) { idx, item ->
                val resolved = resolveItem(item)
                val backdrop = resolved.backdropPath ?: item.backdropPath ?: item.posterPath
                SuggestedCard(
                    item = resolved,
                    imageUrl = imageUrlFor(backdrop, ArtworkSize.backdrop(filmWidth, artDensity)),
                    width = filmWidth,
                    focusRequester = suggestedController.requesterFor(idx),
                    modifier = Modifier.tvLazyRowItem(
                        controller = suggestedController,
                        index = idx,
                        totalCount = similar.size,
                        blockDown = onNavigateDown == null,
                        onFocused = { onFocusItem(item) }
                    ),
                    onClick = { onOpenItem(item) }
                )
            }
        }
    }
}

@Composable
private fun SuggestedMetadataStrip(
    item: MediaItemDto,
    padH: Dp,
    corner: Dp,
    textScale: Float
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = padH)
            .cinemaPanel(cornerRadius = corner, shadow = 14f)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(TvDimens.RadiusPill))
                .background(MediaHubColors.Accent)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.resolvedTitle,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = (14f * textScale).sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                val yr = (item.releaseDate.ifBlank { item.firstAirDate }).take(4)
                if (yr.isNotBlank()) SingleLineFactPill(yr, textScale)
                if (item.voteAverage > 0) {
                    SingleLineRatingPill("★ ${String.format("%.1f", item.voteAverage)}", textScale)
                }
                item.genres.take(2).forEach { g ->
                    SingleLineFactPill(g.name, textScale)
                }
            }
            Text(
                text = item.overview.ifBlank { "Open title page for full synopsis, cast & streaming sources." },
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = (11.5f * textScale).sp,
                    lineHeight = (15f * textScale).sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/* ============================================================================
 *  3. ADAPTIVE CAST & CREW SECTION (6 layouts)
 * ============================================================================ */

@Composable
internal fun AdaptiveCastAndCrewSection(
    people: List<Pair<CreditPersonDto, String>>,
    castCount: Int,
    totalCredits: Int,
    directors: List<CreditPersonDto> = emptyList(),
    crew: List<CreditPersonDto> = emptyList(),
    castController: TvLazyRowController,
    tabsFocus: FocusRequester,
    artDensity: Float,
    imageUrlFor: (String?, String) -> String?,
    onFocusPerson: () -> Unit,
    onPersonClick: (Int, String) -> Unit,
    onSeeAll: () -> Unit,
    onNavigateUp: () -> Unit = { runCatching { tabsFocus.requestFocus() } },
    onNavigateDown: (() -> Unit)? = null,
    focusHandle: SectionFocusHandle? = null,
    modifier: Modifier = Modifier
) {
    val cfg = LocalTvDesignConfig.current
    val layoutId = cfg.detailCastLayout
    ProvideScreenMetrics("detailCastLayout") {
        val metrics = cfg.metricsFor("detailCastLayout")
        Box(modifier = modifier.fillMaxSize()) {
            when (layoutId) {
                "cast-split-crew" -> CastSplitCrewLayout(
                    people = people,
                    castCount = castCount,
                    totalCredits = totalCredits,
                    directors = directors,
                    crew = crew,
                    castController = castController,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusPerson = onFocusPerson,
                    onPersonClick = onPersonClick,
                    onSeeAll = onSeeAll,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "cast-avatar-spotlight" -> CastAvatarSpotlightLayout(
                    people = people,
                    totalCredits = totalCredits,
                    castController = castController,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusPerson = onFocusPerson,
                    onPersonClick = onPersonClick,
                    onSeeAll = onSeeAll,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "cast-two-row-grid" -> CastTwoRowGridLayout(
                    people = people,
                    totalCredits = totalCredits,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusPerson = onFocusPerson,
                    onPersonClick = onPersonClick,
                    onSeeAll = onSeeAll,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "cast-directory-list" -> CastDirectoryListLayout(
                    people = people,
                    totalCredits = totalCredits,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusPerson = onFocusPerson,
                    onPersonClick = onPersonClick,
                    onSeeAll = onSeeAll,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "cast-editorial-cards" -> CastEditorialCardsLayout(
                    people = people,
                    totalCredits = totalCredits,
                    castController = castController,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusPerson = onFocusPerson,
                    onPersonClick = onPersonClick,
                    onSeeAll = onSeeAll,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                else -> {
                    val scope = rememberCoroutineScope()
                    SideEffect {
                        focusHandle?.onEnter = {
                            castController.focusRemembered(scope, people.size + 1)
                        }
                    }
                    CastAndCrewSection(
                        people = people,
                        castCount = castCount,
                        totalCredits = totalCredits,
                        castController = castController,
                        tabsFocus = tabsFocus,
                        artDensity = artDensity,
                        imageUrlFor = imageUrlFor,
                        onFocusPerson = onFocusPerson,
                        onPersonClick = onPersonClick,
                        onSeeAll = onSeeAll,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown
                    )
                }
            }
        }
    }
}

/* --- Cast Layout 2: cast-split-crew --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CastSplitCrewLayout(
    people: List<Pair<CreditPersonDto, String>>,
    castCount: Int,
    totalCredits: Int,
    directors: List<CreditPersonDto>,
    crew: List<CreditPersonDto>,
    castController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusPerson: () -> Unit,
    onPersonClick: (Int, String) -> Unit,
    onSeeAll: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val previewRatio = metrics.safePreviewPanelRatio
    val cardWidth = (116.dp * metrics.safeCardScale).coerceIn(84.dp, 170.dp)

    val castList = remember(people, castCount) {
        if (castCount > 0) people.take(castCount) else people
    }
    val keyCrewList = remember(directors, crew, people, castCount) {
        val ordered = buildList<Pair<CreditPersonDto, String>> {
            directors.forEach { add(it to it.job.ifBlank { "Director" }) }
            val priorityDepts = listOf("Writing", "Directing", "Production", "Camera", "Sound")
            val filteredCrew = crew.filter { c ->
                c.personId != 0 && none { it.first.personId == c.personId && it.second == c.job }
            }
            priorityDepts.forEach { dept ->
                filteredCrew.filter { it.department.equals(dept, ignoreCase = true) || it.job.contains(dept, ignoreCase = true) }
                    .take(2)
                    .forEach { c ->
                        if (none { it.first.personId == c.personId && it.second == c.job }) {
                            add(c to c.job.ifBlank { c.department.ifBlank { "Crew" } })
                        }
                    }
            }
            if (isEmpty() && people.size > castCount) {
                people.drop(castCount).forEach { add(it) }
            }
        }
        ordered.take(5)
    }

    val crewListState = rememberLazyListState()
    val crewColController = rememberTvLazyColumnController(crewListState)
    val totalCrewRows = keyCrewList.size + 1

    SideEffect {
        focusHandle?.onEnter = {
            if (castList.isNotEmpty()) {
                castController.focusRemembered(scope, castList.size)
            } else {
                crewColController.focusRemembered(scope, fallbackIndex = 0)
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(gap.coerceAtLeast(14.dp))
    ) {
        // Left prominent Cast portrait rail
        Column(
            modifier = Modifier
                .weight((1f - previewRatio).coerceAtLeast(0.35f))
                .fillMaxHeight()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Cast",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = (18f * textScale).sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (castList.isNotEmpty()) SingleLineFactPill("${castList.size} billed", textScale)
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(
                state = castController.listState,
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
            ) {
                itemsIndexed(
                    castList,
                    key = { idx, (p, role) -> "sc-cast-${p.personId}-$role-$idx" }
                ) { idx, (person, role) ->
                    val isLastCast = idx == castList.lastIndex
                    PersonCard(
                        name = person.name,
                        role = role,
                        imageUrl = imageUrlFor(person.profilePath, ArtworkSize.portrait(cardWidth, artDensity)),
                        width = cardWidth,
                        focusRequester = castController.requesterFor(idx),
                        modifier = Modifier
                            .tvLazyRowItem(
                                controller = castController,
                                index = idx,
                                totalCount = castList.size,
                                blockDown = onNavigateDown == null,
                                onFocused = onFocusPerson
                            )
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight && isLastCast) {
                                    crewColController.focusRemembered(scope, fallbackIndex = 0)
                                    true
                                } else false
                            },
                        onClick = { onPersonClick(person.personId, person.name) }
                    )
                }
            }
        }

        // Right structured Key Crew dossier panel
        CinemaPanel(
            cornerRadius = corner,
            modifier = Modifier
                .weight(previewRatio)
                .fillMaxHeight()
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                Text(
                    text = "KEY CREW & CREDITS",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        fontSize = (10f * textScale).sp
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    state = crewListState,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        keyCrewList,
                        key = { idx, (p, job) -> "sc-crew-${p.personId}-$job-$idx" }
                    ) { idx, (person, job) ->
                        var focused by remember { mutableStateOf(false) }
                        val isLast = idx == totalCrewRows - 1
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(crewColController.requesterFor(idx))
                                .blockDpadEdges(right = true, down = isLast && onNavigateDown == null)
                                .focusProperties {
                                    up = FocusRequester.Cancel
                                    down = FocusRequester.Cancel
                                }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when {
                                        event.key == Key.DirectionLeft && castList.isNotEmpty() -> {
                                            castController.focusRemembered(scope, castList.size)
                                            true
                                        }
                                        idx == 0 && event.key == Key.DirectionUp -> {
                                            onNavigateUp()
                                            true
                                        }
                                        isLast && event.key == Key.DirectionDown -> {
                                            onNavigateDown?.invoke()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .clip(RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
                                .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Elevated)
                                .tvClickable(
                                    onFocusChanged = { now ->
                                        focused = now
                                        if (now) {
                                            onFocusPerson()
                                            crewColController.noteFocused(idx, idx == 0, isLast, scope)
                                        }
                                    },
                                    onClick = { onPersonClick(person.personId, person.name) }
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = person.name,
                                    color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = (12.5f * textScale).sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = job,
                                    color = if (focused) MediaHubColors.Background.copy(alpha = 0.78f) else MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = (10.5f * textScale).sp),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            SingleLineFactPill(
                                text = "View",
                                textScale = textScale,
                                inverted = focused
                            )
                        }
                    }

                    item(key = "sc-see-all") {
                        val idx = keyCrewList.size
                        var focused by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(crewColController.requesterFor(idx))
                                .blockDpadEdges(right = true, down = onNavigateDown == null)
                                .focusProperties {
                                    up = FocusRequester.Cancel
                                    down = FocusRequester.Cancel
                                }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when {
                                        event.key == Key.DirectionLeft && castList.isNotEmpty() -> {
                                            castController.focusRemembered(scope, castList.size)
                                            true
                                        }
                                        idx == 0 && event.key == Key.DirectionUp -> {
                                            onNavigateUp()
                                            true
                                        }
                                        event.key == Key.DirectionDown -> {
                                            onNavigateDown?.invoke()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .clip(RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
                                .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Accent.copy(alpha = 0.18f))
                                .border(
                                    1.dp,
                                    if (focused) MediaHubColors.FocusFill else MediaHubColors.Accent.copy(alpha = 0.55f),
                                    RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp))
                                )
                                .tvClickable(
                                    onFocusChanged = { now ->
                                        focused = now
                                        if (now) {
                                            onFocusPerson()
                                            crewColController.noteFocused(idx, idx == 0, true, scope)
                                        }
                                    },
                                    onClick = onSeeAll
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "See all full credits",
                                color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (totalCredits > 0) "$totalCredits ›" else "›",
                                color = if (focused) MediaHubColors.Background else MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/* --- Cast Layout 3: cast-avatar-spotlight --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CastAvatarSpotlightLayout(
    people: List<Pair<CreditPersonDto, String>>,
    totalCredits: Int,
    castController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusPerson: () -> Unit,
    onPersonClick: (Int, String) -> Unit,
    onSeeAll: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val avatarSize = (86.dp * metrics.safeCardScale).coerceIn(62.dp, 130.dp)
    var focusedPerson by remember(people) { mutableStateOf(people.firstOrNull()) }
    var focusedSeeAll by remember { mutableStateOf(false) }
    val totalItems = people.size + 1

    SideEffect {
        focusHandle?.onEnter = { castController.focusRemembered(scope, totalItems) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Cast & Crew",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = (18f * textScale).sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = padH)
        )

        LazyRow(
            state = castController.listState,
            contentPadding = PaddingValues(horizontal = padH),
            horizontalArrangement = Arrangement.spacedBy(gap.coerceAtLeast(10.dp)),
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
        ) {
            itemsIndexed(
                people,
                key = { idx, (p, role) -> "av-cast-${p.personId}-$role-$idx" }
            ) { idx, pair ->
                val (person, _) = pair
                var focused by remember { mutableStateOf(false) }
                val lift by animateFloatAsState(
                    targetValue = if (focused) 1.08f else 1f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 620f),
                    label = "avatarLift"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(avatarSize + 12.dp)
                        .graphicsLayer {
                            scaleX = lift
                            scaleY = lift
                        }
                        .tvLazyRowItem(
                            controller = castController,
                            index = idx,
                            totalCount = totalItems,
                            blockDown = onNavigateDown == null,
                            onFocused = {
                                focusedSeeAll = false
                                focusedPerson = pair
                                onFocusPerson()
                            }
                        )
                        .tvClickable(
                            focusRequester = castController.requesterFor(idx),
                            onFocusChanged = { focused = it },
                            onClick = { onPersonClick(person.personId, person.name) }
                        )
                ) {
                    PersonCircularAvatar(
                        name = person.name,
                        imageUrl = imageUrlFor(person.profilePath, ArtworkSize.portrait(avatarSize, artDensity)),
                        size = avatarSize,
                        focused = focused
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = person.name,
                        color = if (focused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                            fontSize = (11f * textScale).sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            item(key = "av-see-all") {
                var focused by remember { mutableStateOf(false) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(avatarSize + 12.dp)
                        .tvLazyRowItem(
                            controller = castController,
                            index = people.size,
                            totalCount = totalItems,
                            blockDown = onNavigateDown == null,
                            onFocused = {
                                focusedSeeAll = true
                                onFocusPerson()
                            }
                        )
                        .tvClickable(
                            focusRequester = castController.requesterFor(people.size),
                            onFocusChanged = { focused = it },
                            onClick = onSeeAll
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .size(avatarSize)
                            .clipToShape(CircleShape)
                            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Elevated)
                            .border(
                                if (focused) 2.dp else 1.dp,
                                if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "›",
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.headlineLarge
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "See all",
                        color = if (focused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Enlarged live focused-person spotlight panel below
        CinemaPanel(
            cornerRadius = corner,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = padH)
        ) {
            val active = focusedPerson ?: people.firstOrNull()
            if (focusedSeeAll || active == null) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Full Cast & Crew Directory",
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (totalCredits > 0) "$totalCredits credited cast and crew members" else "Browse all cast & crew",
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SingleLineFactPill("Press OK for full credits", textScale, highlight = true)
                }
            } else {
                val (person, role) = active
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PersonCircularAvatar(
                        name = person.name,
                        imageUrl = imageUrlFor(person.profilePath, ArtworkSize.portrait(90.dp, artDensity)),
                        size = 78.dp,
                        focused = true
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = person.name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = (18f * textScale).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (role.isNotBlank()) EpisodeBadgePill(role, accent = true)
                            if (person.episodeCount > 0) {
                                val epText = if (person.episodeCount == 1) "1 episode" else "${person.episodeCount} episodes"
                                SingleLineFactPill(epText, textScale)
                            }
                            if (person.department.isNotBlank()) {
                                SingleLineFactPill(person.department, textScale)
                            }
                        }
                    }
                    SingleLineFactPill("Press OK for filmography", textScale, highlight = true)
                }
            }
        }
    }
}

/* --- Cast Layout 4: cast-two-row-grid --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CastTwoRowGridLayout(
    people: List<Pair<CreditPersonDto, String>>,
    totalCredits: Int,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusPerson: () -> Unit,
    onPersonClick: (Int, String) -> Unit,
    onSeeAll: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val textScale = metrics.safeTextScale
    val cols = metrics.safeGridColumns.takeIf { it > 0 } ?: 6
    val cardWidth = (104.dp * metrics.safeCardScale).coerceIn(74.dp, 152.dp)
    val visibleEntries = remember(people) { people.take(11) }
    val totalItems = visibleEntries.size + 1

    SideEffect {
        focusHandle?.onEnter = { gridController.focusRemembered(scope, fallbackLayoutIndex = 0) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = padH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Cast & Crew",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = (18f * textScale).sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (totalCredits > 0) SingleLineFactPill("$totalCredits total", textScale)
        }
        Spacer(Modifier.height(8.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            contentPadding = PaddingValues(start = padH, end = padH, top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxSize()
        ) {
            gridItemsIndexed(
                visibleEntries,
                key = { idx, (p, role) -> "2grid-cast-${p.personId}-$role-$idx" }
            ) { idx, (person, role) ->
                PersonCard(
                    name = person.name,
                    role = role,
                    imageUrl = imageUrlFor(person.profilePath, ArtworkSize.portrait(cardWidth, artDensity)),
                    width = cardWidth,
                    focusRequester = gridController.requesterFor(idx),
                    modifier = Modifier.strictDetailGridItem(
                        index = idx,
                        totalCount = totalItems,
                        columns = cols,
                        gridController = gridController,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown,
                        onFocused = onFocusPerson
                    ),
                    onClick = { onPersonClick(person.personId, person.name) }
                )
            }

            item(key = "2grid-see-all") {
                val idx = visibleEntries.size
                SeeAllCreditsCard(
                    total = totalCredits,
                    width = cardWidth,
                    focusRequester = gridController.requesterFor(idx),
                    modifier = Modifier.strictDetailGridItem(
                        index = idx,
                        totalCount = totalItems,
                        columns = cols,
                        gridController = gridController,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown,
                        onFocused = onFocusPerson
                    ),
                    onClick = onSeeAll
                )
            }
        }
    }
}

/* --- Cast Layout 5: cast-directory-list --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CastDirectoryListLayout(
    people: List<Pair<CreditPersonDto, String>>,
    totalCredits: Int,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusPerson: () -> Unit,
    onPersonClick: (Int, String) -> Unit,
    onSeeAll: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val cols = metrics.safeGridColumns.takeIf { it > 0 } ?: 2
    val totalItems = people.size + 1

    SideEffect {
        focusHandle?.onEnter = { gridController.focusRemembered(scope, fallbackLayoutIndex = 0) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = padH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Cast & Crew Directory",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = (18f * textScale).sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            SingleLineFactPill("Select to browse filmography", textScale)
        }
        Spacer(Modifier.height(8.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            contentPadding = PaddingValues(start = padH, end = padH, top = 4.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy((gap * 0.7f).coerceAtLeast(6.dp)),
            modifier = Modifier.fillMaxSize()
        ) {
            gridItemsIndexed(
                people,
                key = { idx, (p, role) -> "dir-cast-${p.personId}-$role-$idx" }
            ) { idx, (person, role) ->
                var focused by remember { mutableStateOf(false) }
                val ringColor = animateColorAsState(
                    targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                    animationSpec = tween(Motion.FastMs),
                    label = "dirCastRing"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .strictDetailGridItem(
                            index = idx,
                            totalCount = totalItems,
                            columns = cols,
                            gridController = gridController,
                            onNavigateUp = onNavigateUp,
                            onNavigateDown = onNavigateDown,
                            onFocused = onFocusPerson
                        )
                        .clip(RoundedCornerShape(corner))
                        .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                        .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
                        .tvClickable(
                            focusRequester = gridController.requesterFor(idx),
                            onFocusChanged = { focused = it },
                            onClick = { onPersonClick(person.personId, person.name) }
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PersonCircularAvatar(
                        name = person.name,
                        imageUrl = imageUrlFor(person.profilePath, ArtworkSize.portrait(52.dp, artDensity)),
                        size = 48.dp,
                        focused = focused
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = person.name,
                            color = if (focused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = (13.5f * textScale).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (role.isNotBlank()) {
                            Text(
                                text = role,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = (11f * textScale).sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (person.episodeCount > 0) {
                        SingleLineFactPill("${person.episodeCount} ep", textScale)
                    } else if (person.department.isNotBlank()) {
                        SingleLineFactPill(person.department, textScale)
                    }
                }
            }

            item(key = "dir-see-all") {
                val idx = people.size
                var focused by remember { mutableStateOf(false) }
                val ringColor = animateColorAsState(
                    targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Accent.copy(alpha = 0.55f),
                    animationSpec = tween(Motion.FastMs),
                    label = "dirAllRing"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                        .strictDetailGridItem(
                            index = idx,
                            totalCount = totalItems,
                            columns = cols,
                            gridController = gridController,
                            onNavigateUp = onNavigateUp,
                            onNavigateDown = onNavigateDown,
                            onFocused = onFocusPerson
                        )
                        .clip(RoundedCornerShape(corner))
                        .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Accent.copy(alpha = 0.14f))
                        .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
                        .tvClickable(
                            focusRequester = gridController.requesterFor(idx),
                            onFocusChanged = { focused = it },
                            onClick = onSeeAll
                        )
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "See all full credits ›",
                        color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (totalCredits > 0) {
                        SingleLineFactPill("$totalCredits people", textScale, inverted = focused)
                    }
                }
            }
        }
    }
}

/* --- Cast Layout 6: cast-editorial-cards --- */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CastEditorialCardsLayout(
    people: List<Pair<CreditPersonDto, String>>,
    totalCredits: Int,
    castController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusPerson: () -> Unit,
    onPersonClick: (Int, String) -> Unit,
    onSeeAll: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val cardWidth = (154.dp * metrics.safeCardScale).coerceIn(112.dp, 224.dp)
    val totalItems = people.size + 1

    SideEffect {
        focusHandle?.onEnter = { castController.focusRemembered(scope, totalItems) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp, bottom = 10.dp)
    ) {
        Text(
            text = "Cast & Crew",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = (18f * textScale).sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = padH)
        )
        Spacer(Modifier.height(10.dp))

        LazyRow(
            state = castController.listState,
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
        ) {
            itemsIndexed(
                people,
                key = { idx, (p, role) -> "ed-cast-${p.personId}-$role-$idx" }
            ) { idx, (person, role) ->
                var focused by remember { mutableStateOf(false) }
                val lift by animateFloatAsState(
                    targetValue = if (focused) 1.04f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
                    label = "edCastLift"
                )
                val ringColor = animateColorAsState(
                    targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                    animationSpec = tween(Motion.FastMs),
                    label = "edCastRing"
                )
                Box(
                    modifier = Modifier
                        .width(cardWidth)
                        .aspectRatio(TvDimens.PosterAspect)
                        .graphicsLayer {
                            scaleX = lift
                            scaleY = lift
                        }
                        .tvLazyRowItem(
                            controller = castController,
                            index = idx,
                            totalCount = totalItems,
                            blockDown = onNavigateDown == null,
                            onFocused = onFocusPerson
                        )
                        .clip(RoundedCornerShape(corner))
                        .background(MediaHubColors.Elevated)
                        .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
                        .tvClickable(
                            focusRequester = castController.requesterFor(idx),
                            onFocusChanged = { focused = it },
                            onClick = { onPersonClick(person.personId, person.name) }
                        )
                ) {
                    val imgUrl = imageUrlFor(person.profilePath, ArtworkSize.portrait(cardWidth, artDensity))
                    if (imgUrl != null) {
                        AsyncImage(
                            model = rememberArtworkRequest(imgUrl, PersonTargetWidth, PersonTargetHeight),
                            contentDescription = person.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = person.name.take(1).uppercase(),
                                color = MediaHubColors.TextDim,
                                style = MaterialTheme.typography.headlineLarge
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.42f to Color.Transparent,
                                    1f to MediaHubColors.Background.copy(alpha = 0.94f)
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = person.name,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = (13.5f * textScale).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (role.isNotBlank()) {
                            SingleLineFactPill(role, textScale, highlight = focused)
                        }
                    }
                }
            }

            item(key = "ed-see-all") {
                var focused by remember { mutableStateOf(false) }
                val ringColor = animateColorAsState(
                    targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                    animationSpec = tween(Motion.FastMs),
                    label = "edSeeAllRing"
                )
                Box(
                    modifier = Modifier
                        .width(cardWidth)
                        .aspectRatio(TvDimens.PosterAspect)
                        .tvLazyRowItem(
                            controller = castController,
                            index = people.size,
                            totalCount = totalItems,
                            blockDown = onNavigateDown == null,
                            onFocused = onFocusPerson
                        )
                        .clip(RoundedCornerShape(corner))
                        .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
                        .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
                        .tvClickable(
                            focusRequester = castController.requesterFor(people.size),
                            onFocusChanged = { focused = it },
                            onClick = onSeeAll
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "›",
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.displayMedium
                        )
                        Text(
                            text = "See all credits",
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (totalCredits > 0) {
                            SingleLineFactPill("$totalCredits people", textScale, inverted = focused)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonCircularAvatar(
    name: String,
    imageUrl: String?,
    size: Dp,
    focused: Boolean
) {
    Box(
        modifier = Modifier
            .size(size)
            .clipToShape(CircleShape)
            .background(MediaHubColors.Elevated)
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (imageUrl != null) {
            AsyncImage(
                model = rememberArtworkRequest(imageUrl, PersonTargetWidth, PersonTargetHeight),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.take(1).uppercase(),
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

/* ============================================================================
 *  4. ADAPTIVE DETAILS SECTION (5 layouts)
 * ============================================================================ */

@Composable
internal fun AdaptiveDetailsSection(
    title: String,
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    directors: List<CreditPersonDto>,
    studios: List<StudioDto>,
    studiosController: TvLazyRowController,
    tabsFocus: FocusRequester,
    artDensity: Float = 1f,
    imageUrlFor: (String?, String) -> String?,
    onFocusStudio: () -> Unit,
    onOpenStudio: (StudioDto) -> Unit,
    onNavigateUp: () -> Unit = { runCatching { tabsFocus.requestFocus() } },
    onNavigateDown: (() -> Unit)? = null,
    focusHandle: SectionFocusHandle? = null,
    modifier: Modifier = Modifier
) {
    val cfg = LocalTvDesignConfig.current
    val layoutId = cfg.detailInfoLayout
    ProvideScreenMetrics("detailInfoLayout") {
        val metrics = cfg.metricsFor("detailInfoLayout")
        Box(modifier = modifier.fillMaxSize()) {
            when (layoutId) {
                "info-bento-grid" -> DetailsBentoGridLayout(
                    title = title,
                    details = details,
                    omdb = omdb,
                    directors = directors,
                    studios = studios,
                    studiosController = studiosController,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusStudio = onFocusStudio,
                    onOpenStudio = onOpenStudio,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "info-editorial-dossier" -> DetailsEditorialDossierLayout(
                    title = title,
                    details = details,
                    omdb = omdb,
                    directors = directors,
                    studios = studios,
                    studiosController = studiosController,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusStudio = onFocusStudio,
                    onOpenStudio = onOpenStudio,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "info-three-col-spec" -> DetailsThreeColSpecLayout(
                    title = title,
                    details = details,
                    omdb = omdb,
                    directors = directors,
                    studios = studios,
                    studiosController = studiosController,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusStudio = onFocusStudio,
                    onOpenStudio = onOpenStudio,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                "info-poster-facts" -> DetailsPosterFactsLayout(
                    title = title,
                    details = details,
                    omdb = omdb,
                    directors = directors,
                    studios = studios,
                    studiosController = studiosController,
                    artDensity = artDensity,
                    metrics = metrics,
                    imageUrlFor = imageUrlFor,
                    onFocusStudio = onFocusStudio,
                    onOpenStudio = onOpenStudio,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown,
                    focusHandle = focusHandle
                )

                else -> {
                    val scope = rememberCoroutineScope()
                    SideEffect {
                        focusHandle?.onEnter = {
                            if (studios.isNotEmpty()) {
                                studiosController.focusRemembered(scope, studios.size)
                            } else false
                        }
                    }
                    DetailsSection(
                        title = title,
                        details = details,
                        omdb = omdb,
                        directors = directors,
                        studios = studios,
                        studiosController = studiosController,
                        tabsFocus = tabsFocus,
                        imageUrlFor = imageUrlFor,
                        onFocusStudio = onFocusStudio,
                        onOpenStudio = onOpenStudio,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown
                    )
                }
            }
        }
    }
}

private data class DetailsExtractedFacts(
    val genres: String?,
    val releaseDate: String?,
    val duration: String?,
    val runSummary: String?,
    val status: String?,
    val ageRating: String?,
    val tmdbScore: String?,
    val imdbRating: String?,
    val metacritic: String?,
    val creatorsLabel: String,
    val creatorsValue: String?,
    val awards: String?,
    val allRows: List<Pair<String, String>>
)

private fun extractDetailsFacts(
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    directors: List<CreditPersonDto>
): DetailsExtractedFacts {
    val genres = details?.genres?.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name }
    val release = details?.releaseDate?.ifBlank { null } ?: details?.firstAirDate?.ifBlank { null }
    val duration = details?.effectiveRuntime?.takeIf { it > 0 }?.let { formatRuntimeMinutes(it) }
    val seasonCount = details?.numberOfSeasons ?: 0
    val run = if (seasonCount > 0) {
        val epCount = details?.numberOfEpisodes ?: 0
        if (epCount > 0) "$seasonCount seasons · $epCount episodes" else "$seasonCount seasons"
    } else null
    val status = details?.status?.takeIf { it.isNotBlank() }
    val age = details?.contentRating?.takeIf { it.isNotBlank() }
        ?: omdb?.rated?.takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
    val tmdb = if (details != null && details.voteAverage > 0) {
        val votes = voteCountLabel(details.voteCount)
        "★ ${String.format("%.1f", details.voteAverage)}" + (votes?.let { " ($it)" } ?: "")
    } else null
    val imdb = omdb?.imdbRating?.takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
    val meta = omdb?.metascore?.takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
    val creatorsLabel = if (seasonCount > 0) "Creators" else "Director"
    val creators = directors.map { it.name }.filter { it.isNotBlank() }.take(3).joinToString(", ")
        .ifBlank { omdb?.director?.takeIf { !it.equals("N/A", ignoreCase = true) }.orEmpty() }
        .takeIf { it.isNotBlank() }
    val awards = omdb?.awards?.takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }

    val rows = buildList {
        if (genres != null) add("Genres" to genres)
        if (release != null) add("Release date" to release)
        if (duration != null) add("Duration" to duration)
        if (run != null) add("Run" to run)
        if (status != null) add("Status" to status)
        if (age != null) add("Age rating" to age)
        if (tmdb != null) add("TMDB" to tmdb)
        if (imdb != null) add("IMDb" to imdb)
        if (meta != null) add("Metacritic" to meta)
        if (creators != null) add(creatorsLabel to creators)
        if (awards != null) add("Awards" to awards)
    }
    return DetailsExtractedFacts(
        genres = genres,
        releaseDate = release,
        duration = duration,
        runSummary = run,
        status = status,
        ageRating = age,
        tmdbScore = tmdb,
        imdbRating = imdb,
        metacritic = meta,
        creatorsLabel = creatorsLabel,
        creatorsValue = creators,
        awards = awards,
        allRows = rows
    )
}

private fun formatRuntimeMinutes(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${minutes}m"
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun StudiosHorizontalRail(
    studios: List<StudioDto>,
    studiosController: TvLazyRowController,
    gap: Dp,
    imageUrlFor: (String?, String) -> String?,
    onFocusStudio: () -> Unit,
    onOpenStudio: (StudioDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?
) {
    LazyRow(
        state = studiosController.listState,
        horizontalArrangement = Arrangement.spacedBy(gap.coerceAtLeast(8.dp)),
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
    ) {
        itemsIndexed(
            studios,
            key = { idx, st -> "det-st-${st.kind}-${st.id}-$idx" }
        ) { idx, studio ->
            CompactStudioCard(
                studio = studio,
                imageUrl = imageUrlFor(studio.logoPath, "w300"),
                focusRequester = studiosController.requesterFor(idx),
                modifier = Modifier.tvLazyRowItem(
                    controller = studiosController,
                    index = idx,
                    totalCount = studios.size,
                    blockDown = onNavigateDown == null,
                    onFocused = onFocusStudio
                ),
                onClick = { onOpenStudio(studio) }
            )
        }
    }
}

/* --- Details Layout 2: info-bento-grid --- */

@Composable
private fun DetailsBentoGridLayout(
    title: String,
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    directors: List<CreditPersonDto>,
    studios: List<StudioDto>,
    studiosController: TvLazyRowController,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusStudio: () -> Unit,
    onOpenStudio: (StudioDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp.coerceAtLeast(10.dp)
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val facts = remember(details, omdb, directors) { extractDetailsFacts(details, omdb, directors) }

    SideEffect {
        focusHandle?.onEnter = {
            if (studios.isNotEmpty()) studiosController.focusRemembered(scope, studios.size) else false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        // Top row: Synopsis & Tagline card | Ratings Scoreboard card
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            CinemaPanel(cornerRadius = corner, modifier = Modifier.weight(1.15f).fillMaxHeight()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    SectionOverline("SYNOPSIS & TAGLINE", textScale)
                    Text(
                        text = title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Black,
                            fontSize = (18f * textScale).sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (details?.tagline?.isNotBlank() == true) {
                        Text(
                            text = "“${details.tagline}”",
                            color = MediaHubColors.Accent,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontStyle = FontStyle.Italic,
                                fontSize = (12f * textScale).sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = details?.overview.orEmpty().ifBlank { "No synopsis available." },
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = (12f * textScale).sp,
                            lineHeight = (16f * textScale).sp
                        ),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            CinemaPanel(cornerRadius = corner, modifier = Modifier.weight(0.85f).fillMaxHeight()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionOverline("RATINGS SCOREBOARD", textScale)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        facts.tmdbScore?.let { ScoreTile("TMDB", it, MediaHubColors.Success, corner, textScale, Modifier.weight(1f)) }
                        facts.imdbRating?.let { ScoreTile("IMDb", it, MediaHubColors.Warning, corner, textScale, Modifier.weight(1f)) }
                        facts.metacritic?.let { ScoreTile("METACRITIC", it, MediaHubColors.LocalBlue, corner, textScale, Modifier.weight(1f)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        facts.ageRating?.let { SingleLineFactPill("Rated $it", textScale, highlight = true) }
                        facts.status?.let { SingleLineFactPill(it, textScale) }
                    }
                    facts.awards?.let {
                        Text(
                            text = it,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = (11f * textScale).sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Bottom row: Production & Release Facts | Studios & Networks row
        Row(
            modifier = Modifier.fillMaxWidth().weight(0.85f),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            CinemaPanel(cornerRadius = corner, modifier = Modifier.weight(0.95f).fillMaxHeight()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionOverline("PRODUCTION & RELEASE", textScale)
                    val prodRows = listOfNotNull(
                        facts.releaseDate?.let { "Release" to it },
                        facts.duration?.let { "Duration" to it },
                        facts.runSummary?.let { "Run" to it },
                        facts.genres?.let { "Genres" to it },
                        facts.creatorsValue?.let { facts.creatorsLabel to it }
                    )
                    prodRows.take(4).forEach { (k, v) ->
                        CompactFactRow(label = k, value = v, textScale = textScale)
                    }
                }
            }

            CinemaPanel(cornerRadius = corner, modifier = Modifier.weight(1.05f).fillMaxHeight()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionOverline("STUDIOS & NETWORKS", textScale)
                    if (studios.isEmpty()) {
                        Text(
                            text = "No studios or networks listed.",
                            color = MediaHubColors.TextDim,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        StudiosHorizontalRail(
                            studios = studios,
                            studiosController = studiosController,
                            gap = gap * 0.7f,
                            imageUrlFor = imageUrlFor,
                            onFocusStudio = onFocusStudio,
                            onOpenStudio = onOpenStudio,
                            onNavigateUp = onNavigateUp,
                            onNavigateDown = onNavigateDown
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreTile(
    label: String,
    value: String,
    accent: Color,
    corner: Dp,
    textScale: Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = (9.5f * textScale).sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Black,
                fontSize = (13f * textScale).sp
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/* --- Details Layout 3: info-editorial-dossier --- */

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun DetailsEditorialDossierLayout(
    title: String,
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    directors: List<CreditPersonDto>,
    studios: List<StudioDto>,
    studiosController: TvLazyRowController,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusStudio: () -> Unit,
    onOpenStudio: (StudioDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val facts = remember(details, omdb, directors) { extractDetailsFacts(details, omdb, directors) }

    SideEffect {
        focusHandle?.onEnter = {
            if (studios.isNotEmpty()) studiosController.focusRemembered(scope, studios.size) else false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Prominent italic tagline pull-quote + title
        if (details?.tagline?.isNotBlank() == true) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(TvDimens.RadiusPill))
                        .background(MediaHubColors.Accent)
                )
                Text(
                    text = "“${details.tagline}”",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontStyle = FontStyle.Italic,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (18f * textScale).sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Text(
                text = title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Black,
                    fontSize = (20f * textScale).sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Full readable synopsis
        val overview = details?.overview.orEmpty()
        if (overview.isNotBlank()) {
            Text(
                text = overview,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = (13.5f * textScale).sp,
                    lineHeight = (19f * textScale).sp
                ),
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Horizontal single-line stat pills strip
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            facts.releaseDate?.let { SingleLineFactPill("Release · $it", textScale) }
            facts.duration?.let { SingleLineFactPill("Duration · $it", textScale) }
            facts.runSummary?.let { SingleLineFactPill(it, textScale) }
            facts.status?.let { SingleLineFactPill(it, textScale) }
            facts.ageRating?.let { SingleLineFactPill("Rated $it", textScale, highlight = true) }
            facts.tmdbScore?.let { SingleLineRatingPill("TMDB $it", textScale) }
            facts.imdbRating?.let { SingleLineFactPill("IMDb $it", textScale, highlight = true) }
            facts.metacritic?.let { SingleLineFactPill("Metascore $it", textScale) }
            facts.creatorsValue?.let { SingleLineFactPill("${facts.creatorsLabel} · $it", textScale) }
        }

        if (studios.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            SectionOverline("PRODUCTION STUDIOS & NETWORKS", textScale)
            LazyRow(
                state = studiosController.listState,
                horizontalArrangement = Arrangement.spacedBy(gap.coerceAtLeast(10.dp)),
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
            ) {
                itemsIndexed(
                    studios,
                    key = { idx, st -> "ed-st-${st.kind}-${st.id}-$idx" }
                ) { idx, studio ->
                    ProminentStudioCard(
                        studio = studio,
                        imageUrl = imageUrlFor(studio.logoPath, "w300"),
                        corner = corner,
                        textScale = textScale,
                        focusRequester = studiosController.requesterFor(idx),
                        modifier = Modifier.tvLazyRowItem(
                            controller = studiosController,
                            index = idx,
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
}

@Composable
private fun ProminentStudioCard(
    studio: StudioDto,
    imageUrl: String?,
    corner: Dp,
    textScale: Float,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val ringColor = animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
        animationSpec = tween(Motion.FastMs),
        label = "promStudioRing"
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
            .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, corner)
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
                .background(StudioLogoPlate),
            contentAlignment = Alignment.Center
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(imageUrl, 160, 160, Scale.FIT),
                    contentDescription = studio.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(5.dp)
                )
            } else {
                Text(
                    text = studio.name.take(2).uppercase(),
                    color = MediaHubColors.Background,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Black)
                )
            }
        }
        Column(modifier = Modifier.widthIn(max = 156.dp)) {
            Text(
                text = studio.name,
                color = if (focused) MediaHubColors.FocusFill else MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = (12.5f * textScale).sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (studio.kind == "network") "Network" else "Studio",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = (10f * textScale).sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/* --- Details Layout 4: info-three-col-spec --- */

@Composable
private fun DetailsThreeColSpecLayout(
    title: String,
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    directors: List<CreditPersonDto>,
    studios: List<StudioDto>,
    studiosController: TvLazyRowController,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusStudio: () -> Unit,
    onOpenStudio: (StudioDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp.coerceAtLeast(12.dp)
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val facts = remember(details, omdb, directors) { extractDetailsFacts(details, omdb, directors) }

    SideEffect {
        focusHandle?.onEnter = {
            if (studios.isNotEmpty()) studiosController.focusRemembered(scope, studios.size) else false
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        // Col 1: Overview & Tagline
        CinemaPanel(cornerRadius = corner, modifier = Modifier.weight(1.05f).fillMaxHeight()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionOverline("OVERVIEW", textScale)
                Text(
                    text = title,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Black,
                        fontSize = (16f * textScale).sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (details?.tagline?.isNotBlank() == true) {
                    Text(
                        text = details.tagline,
                        color = MediaHubColors.Accent,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontStyle = FontStyle.Italic,
                            fontSize = (11.5f * textScale).sp
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = details?.overview.orEmpty().ifBlank { "No synopsis available." },
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = (12f * textScale).sp,
                        lineHeight = (16.5f * textScale).sp
                    ),
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Col 2: Release, Run, Genres & Ratings
        CinemaPanel(cornerRadius = corner, modifier = Modifier.weight(0.95f).fillMaxHeight()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                SectionOverline("SPECIFICATIONS & RATINGS", textScale)
                listOfNotNull(
                    facts.releaseDate?.let { "Release" to it },
                    facts.duration?.let { "Duration" to it },
                    facts.runSummary?.let { "Run" to it },
                    facts.status?.let { "Status" to it },
                    facts.genres?.let { "Genres" to it },
                    facts.ageRating?.let { "Rating" to it },
                    facts.tmdbScore?.let { "TMDB" to it },
                    facts.imdbRating?.let { "IMDb" to it },
                    facts.metacritic?.let { "Metascore" to it }
                ).forEach { (k, v) ->
                    CompactFactRow(label = k, value = v, textScale = textScale)
                }
            }
        }

        // Col 3: Creators, Awards & Studios
        CinemaPanel(cornerRadius = corner, modifier = Modifier.weight(1.0f).fillMaxHeight()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionOverline("CREDITS & STUDIOS", textScale)
                facts.creatorsValue?.let {
                    CompactFactRow(label = facts.creatorsLabel, value = it, textScale = textScale)
                }
                facts.awards?.let {
                    CompactFactRow(label = "Awards", value = it, textScale = textScale, valueMaxLines = 3)
                }
                if (studios.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    SectionOverline("STUDIOS & NETWORKS", textScale)
                    StudiosHorizontalRail(
                        studios = studios,
                        studiosController = studiosController,
                        gap = 8.dp,
                        imageUrlFor = imageUrlFor,
                        onFocusStudio = onFocusStudio,
                        onOpenStudio = onOpenStudio,
                        onNavigateUp = onNavigateUp,
                        onNavigateDown = onNavigateDown
                    )
                }
            }
        }
    }
}

/* --- Details Layout 5: info-poster-facts --- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsPosterFactsLayout(
    title: String,
    details: MediaDetailsDto?,
    omdb: OmdbDto?,
    directors: List<CreditPersonDto>,
    studios: List<StudioDto>,
    studiosController: TvLazyRowController,
    artDensity: Float,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onFocusStudio: () -> Unit,
    onOpenStudio: (StudioDto) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    focusHandle: SectionFocusHandle?
) {
    val scope = rememberCoroutineScope()
    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val corner = metrics.safeCardCornerRadius.dp
    val textScale = metrics.safeTextScale
    val facts = remember(details, omdb, directors) { extractDetailsFacts(details, omdb, directors) }

    SideEffect {
        focusHandle?.onEnter = {
            if (studios.isNotEmpty()) studiosController.focusRemembered(scope, studios.size) else false
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.Top
    ) {
        val posterWidth = (164.dp * metrics.safeCardScale).coerceIn(118.dp, 220.dp)
        val posterUrl = imageUrlFor(details?.posterPath, ArtworkSize.poster(posterWidth, artDensity))
        Box(
            modifier = Modifier
                .width(posterWidth)
                .aspectRatio(TvDimens.PosterAspect)
                .clip(RoundedCornerShape(corner))
                .background(MediaHubColors.Elevated)
                .border(1.dp, MediaHubColors.BorderStrong, RoundedCornerShape(corner))
        ) {
            if (posterUrl != null) {
                AsyncImage(
                    model = rememberArtworkRequest(posterUrl, PosterTargetWidth, PosterTargetHeight),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Ratings pill bar
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                facts.ageRating?.let { SingleLineFactPill(it, textScale, highlight = true) }
                facts.tmdbScore?.let { SingleLineRatingPill("TMDB $it", textScale) }
                facts.imdbRating?.let { SingleLineFactPill("IMDb $it", textScale, highlight = true) }
                facts.metacritic?.let { SingleLineFactPill("Metascore $it", textScale) }
                facts.releaseDate?.let { SingleLineFactPill(it, textScale) }
                facts.duration?.let { SingleLineFactPill(it, textScale) }
                facts.runSummary?.let { SingleLineFactPill(it, textScale) }
            }

            facts.awards?.let { awardsText ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
                        .background(MediaHubColors.Warning.copy(alpha = 0.14f))
                        .border(1.dp, MediaHubColors.Warning.copy(alpha = 0.45f), RoundedCornerShape((corner - 2.dp).coerceAtLeast(4.dp)))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SingleLineFactPill("AWARDS", textScale, highlight = true)
                    Text(
                        text = awardsText,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = (11.5f * textScale).sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val overview = details?.overview.orEmpty()
            if (overview.isNotBlank()) {
                Text(
                    text = overview,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = (12.5f * textScale).sp,
                        lineHeight = (17f * textScale).sp
                    ),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Key facts 2-column grid
            val keyPairs = listOfNotNull(
                facts.genres?.let { "Genres" to it },
                facts.status?.let { "Status" to it },
                facts.creatorsValue?.let { facts.creatorsLabel to it }
            )
            if (keyPairs.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    keyPairs.forEach { (k, v) ->
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = k.uppercase(),
                                color = MediaHubColors.TextDim,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (9.5f * textScale).sp
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = v,
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = (11.5f * textScale).sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (studios.isNotEmpty()) {
                StudiosHorizontalRail(
                    studios = studios,
                    studiosController = studiosController,
                    gap = gap * 0.7f,
                    imageUrlFor = imageUrlFor,
                    onFocusStudio = onFocusStudio,
                    onOpenStudio = onOpenStudio,
                    onNavigateUp = onNavigateUp,
                    onNavigateDown = onNavigateDown
                )
            }
        }
    }
}

/* ============================================================================
 *  SHARED SINGLE-LINE BADGES & FACT ROWS
 * ============================================================================ */

@Composable
private fun SectionOverline(text: String, textScale: Float) {
    Text(
        text = text,
        color = MediaHubColors.TextDim,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            fontSize = (10f * textScale).sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun CompactFactRow(
    label: String,
    value: String,
    textScale: Float,
    valueMaxLines: Int = 2
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = (11.5f * textScale).sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(86.dp)
        )
        Text(
            text = value,
            color = MediaHubColors.TextPrimary.copy(alpha = 0.92f),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = (11.5f * textScale).sp),
            maxLines = valueMaxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun EpisodeBadgePill(
    text: String,
    accent: Boolean
) {
    val shape = RoundedCornerShape(TvDimens.RadiusPill)
    Text(
        text = text,
        color = if (accent) MediaHubColors.TextPrimary else MediaHubColors.TextMuted,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(shape)
            .background(if (accent) MediaHubColors.Accent.copy(alpha = 0.24f) else MediaHubColors.Elevated)
            .border(
                1.dp,
                if (accent) MediaHubColors.Accent.copy(alpha = 0.65f) else MediaHubColors.Border,
                shape
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun SingleLineFactPill(
    text: String,
    textScale: Float,
    highlight: Boolean = false,
    success: Boolean = false,
    inverted: Boolean = false
) {
    val shape = RoundedCornerShape(TvDimens.RadiusPill)
    val bg = when {
        inverted -> MediaHubColors.Background.copy(alpha = 0.14f)
        success -> MediaHubColors.Success.copy(alpha = 0.2f)
        highlight -> MediaHubColors.Warning.copy(alpha = 0.18f)
        else -> MediaHubColors.Elevated
    }
    val border = when {
        inverted -> MediaHubColors.Background.copy(alpha = 0.35f)
        success -> MediaHubColors.Success.copy(alpha = 0.55f)
        highlight -> MediaHubColors.Warning.copy(alpha = 0.5f)
        else -> MediaHubColors.Border
    }
    val fg = when {
        inverted -> MediaHubColors.Background
        success -> MediaHubColors.Success
        highlight -> MediaHubColors.Warning
        else -> MediaHubColors.TextMuted
    }
    Text(
        text = text,
        color = fg,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = (10f * textScale).sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.strictDetailGridItem(
    index: Int,
    totalCount: Int,
    columns: Int,
    gridController: TvLazyGridController,
    onNavigateUp: () -> Unit,
    onNavigateDown: (() -> Unit)?,
    onFocused: () -> Unit
): Modifier {
    val scope = rememberCoroutineScope()
    val row = index / columns
    val col = index % columns
    val lastRow = (totalCount - 1).coerceAtLeast(0) / columns
    return this
        .blockDpadEdges(
            left = col == 0,
            right = col == columns - 1 || index == totalCount - 1,
            down = row >= lastRow && onNavigateDown == null
        )
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (val move = resolveStrictGridMove(index, totalCount, columns, event.key)) {
                is GridMoveResult.MoveTo -> {
                    gridController.focusTarget(
                        scope = scope,
                        targetLayoutIndex = move.index,
                        isTopRow = move.index < columns,
                        isBottomRow = move.index / columns >= lastRow
                    )
                    true
                }
                is GridMoveResult.Action -> when (move.action) {
                    GridKeyAction.EdgeUp -> {
                        onNavigateUp()
                        true
                    }
                    GridKeyAction.Stay -> {
                        if (event.key == Key.DirectionDown && row >= lastRow && onNavigateDown != null) {
                            onNavigateDown.invoke()
                        }
                        true
                    }
                    GridKeyAction.EdgeLeft -> true
                }
                null -> false
            }
        }
        .onFocusChanged { st ->
            if (st.hasFocus) {
                onFocused()
                gridController.noteFocused(
                    layoutIndex = index,
                    isTopRow = row == 0,
                    isBottomRow = row >= lastRow,
                    scope = scope
                )
            }
        }
}

@Composable
private fun SingleLineRatingPill(
    text: String,
    textScale: Float
) {
    val shape = RoundedCornerShape(TvDimens.RadiusPill)
    Text(
        text = text,
        color = MediaHubColors.Success,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            fontSize = (10f * textScale).sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(shape)
            .background(MediaHubColors.Success.copy(alpha = 0.16f))
            .border(1.dp, MediaHubColors.Success.copy(alpha = 0.45f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
