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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import coil.size.Scale
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.StudioPageDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.DetailPreviewPanel
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.StudioLogoTarget
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

@Composable
internal fun StudioAdaptiveBody(
    layoutId: String,
    page: StudioPageDto?,
    fallbackName: String,
    titles: List<MediaItemDto>,
    imageUrlFor: (String?, String) -> String?,
    backFocus: FocusRequester,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onClose: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val metrics = LocalTvDesignConfig.current.metricsFor("studioLayout")
    when (layoutId) {
        "studio-banner-preview" -> StudioBannerPreviewLayout(
            page = page,
            fallbackName = fallbackName,
            titles = titles,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            backFocus = backFocus,
            onClose = onClose,
            onOpenTitle = onOpenTitle
        )
        "studio-rails" -> StudioRailsLayout(
            titles = titles,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            onBindDownFromBack = onBindDownFromBack,
            onFocusBack = { runCatching { backFocus.requestFocus() } },
            onOpenTitle = onOpenTitle
        )
        "studio-landscape-grid" -> StudioLandscapeGridLayout(
            titles = titles,
            metrics = metrics,
            imageUrlFor = imageUrlFor,
            onBindDownFromBack = onBindDownFromBack,
            onFocusBack = { runCatching { backFocus.requestFocus() } },
            onOpenTitle = onOpenTitle
        )
    }
}

/* ----------------------------------------------------------- 1. Brand Banner + Preview Panel */

@Composable
private fun StudioBannerPreviewLayout(
    page: StudioPageDto?,
    fallbackName: String,
    titles: List<MediaItemDto>,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    backFocus: FocusRequester,
    onClose: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    var focusedItem by remember(titles) { mutableStateOf(titles.firstOrNull()) }
    val cols = if (metrics.safeGridColumns > 0) metrics.safeGridColumns.coerceIn(2, 6) else 4
    val lastRow = (titles.lastIndex).coerceAtLeast(0) / cols

    RequestFocusOnAppear(gridController.requesterFor(0), key = "studio-banner-${titles.size}")

    val padH = metrics.safeScreenPaddingH.dp
    val previewRatio = metrics.safePreviewPanelRatio
    val availableCount = remember(titles) { titles.count { it.available } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 28.dp)
    ) {
        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .blockDpadEdges(left = true, right = true, up = true, down = titles.isEmpty())
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && titles.isNotEmpty()) {
                                gridController.focusRemembered(scope, fallbackLayoutIndex = 0)
                                true
                            } else false
                        }
                ) {
                    BackButton(onClick = onClose, focusRequester = backFocus)
                }

                val logo = imageUrlFor(page?.logoPath, "w300")
                if (logo != null) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clipToShape(RoundedCornerShape(10.dp))
                            .background(StudioLogoPlate)
                            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(10.dp))
                    ) {
                        AsyncImage(
                            model = rememberArtworkRequest(logo, StudioLogoTarget, StudioLogoTarget, Scale.FIT),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(5.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = page?.name?.ifBlank { fallbackName } ?: fallbackName,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioBadge(if (page?.kind == "network") "Network" else "Studio", accent = true)
                        StudioBadge("${titles.size} titles")
                        if (availableCount > 0) {
                            StudioBadge("$availableCount in library", success = true)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = padH, end = padH, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                state = gridState,
                modifier = Modifier
                    .weight(1f - previewRatio)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(top = TvDimens.GridTopPadding, bottom = 52.dp),
                horizontalArrangement = Arrangement.spacedBy(metrics.safeCardGap.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                gridItemsIndexed(titles, key = { idx, it -> "sbp-${it.mediaType}-${it.tmdbId}-${it.id}:$idx" }) { index, item ->
                    val row = index / cols
                    val col = index % cols
                    Box(
                        modifier = Modifier
                            .graphicsLayer { alpha = if (item.available) 1f else 0.45f }
                            .blockDpadEdges(
                                left = col == 0,
                                right = col == cols - 1 || index == titles.lastIndex,
                                down = row >= lastRow
                            )
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (val move = resolveStrictGridMove(index, titles.size, cols, ev.key)) {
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
                                            runCatching { backFocus.requestFocus() }
                                            true
                                        }
                                        GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                                    }
                                    null -> false
                                }
                            }
                            .onFocusChanged { st ->
                                if (st.hasFocus) {
                                    focusedItem = item
                                    gridController.noteFocused(
                                        layoutIndex = index,
                                        isTopRow = row == 0,
                                        isBottomRow = row >= lastRow,
                                        scope = scope
                                    )
                                }
                            }
                    ) {
                        PosterCard(
                            item = item,
                            imageUrl = imageUrlFor(item.posterPath, "w500"),
                            focusRequester = gridController.requesterFor(index),
                            onClick = { onOpenTitle(item) }
                        )
                    }
                }
            }

            DetailPreviewPanel(
                item = focusedItem,
                backdropUrl = focusedItem?.let { imageUrlFor(it.backdropPath ?: it.posterPath, "w1280") },
                modifier = Modifier
                    .weight(previewRatio)
                    .fillMaxHeight()
            )
        }
    }
}

/* ----------------------------------------------------------- 2. Curated Horizontal Shelves */

private data class StudioShelf(
    val id: String,
    val title: String,
    val items: List<MediaItemDto>
)

@Composable
private fun StudioRailsLayout(
    titles: List<MediaItemDto>,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onFocusBack: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val shelves = remember(titles) {
        val list = mutableListOf<StudioShelf>()
        val topRated = titles.filter { it.voteAverage > 0.0 }
            .sortedByDescending { it.voteAverage }
            .take(20)
        if (topRated.isNotEmpty()) list += StudioShelf("top-rated", "Top Rated", topRated)

        val films = titles.filter { it.mediaType != "tv" }
        if (films.isNotEmpty()) list += StudioShelf("films", "Films", films)

        val series = titles.filter { it.mediaType == "tv" }
        if (series.isNotEmpty()) list += StudioShelf("series", "TV Series", series)

        val recent = titles.filter { it.resolvedDate.isNotBlank() || it.year.isNotBlank() }
            .sortedByDescending { it.resolvedDate.ifBlank { it.year } }
            .take(20)
        if (recent.isNotEmpty()) list += StudioShelf("recent", "Recent Releases", recent)

        if (list.isEmpty() && titles.isNotEmpty()) {
            list += StudioShelf("all", "All Titles", titles)
        }
        list
    }

    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val rowStates = remember(shelves.size) { List(shelves.size) { LazyListState() } }
    val rowControllers = rowStates.map { rememberTvLazyRowController(it) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(shelves.size) {
        if (shelves.isNotEmpty()) {
            onBindDownFromBack { rowControllers[0].focusRemembered(scope, shelves[0].items.size) }
        }
    }
    if (shelves.isNotEmpty()) {
        RequestFocusOnAppear(rowControllers[0].requesterFor(0), key = "studio-rails-${shelves.size}")
    }

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val cardW = (114f * metrics.safeCardScale).coerceIn(84f, 170f).dp

    LazyColumn(
        state = colState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(metrics.safeSectionSpacing.dp)
    ) {
        shelves.forEachIndexed { sIdx, shelf ->
            val controller = rowControllers[sIdx]
            val listState = rowStates[sIdx]
            item(key = "studio-shelf-${shelf.id}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = padH),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = shelf.title,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        StudioBadge("${shelf.items.size}")
                    }
                    LazyRow(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = padH),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(
                            items = shelf.items,
                            key = { idx, item -> "srail-${shelf.id}-${item.mediaType}-${item.id}:$idx" }
                        ) { itemIdx, item ->
                            Box(
                                modifier = Modifier
                                    .graphicsLayer { alpha = if (item.available) 1f else 0.45f }
                                    .tvLazyRowItem(
                                        controller = controller,
                                        index = itemIdx,
                                        totalCount = shelf.items.size,
                                        blockDown = sIdx == shelves.lastIndex,
                                        onFocused = {
                                            colController.noteFocused(
                                                layoutIndex = sIdx,
                                                isTopItem = sIdx == 0,
                                                isBottomItem = sIdx == shelves.lastIndex,
                                                scope = scope
                                            )
                                        }
                                    )
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (ev.key) {
                                            Key.DirectionUp -> {
                                                if (sIdx == 0) {
                                                    onFocusBack()
                                                } else {
                                                    rowControllers[sIdx - 1].focusRemembered(scope, shelves[sIdx - 1].items.size)
                                                }
                                                true
                                            }
                                            Key.DirectionDown -> {
                                                if (sIdx < shelves.lastIndex) {
                                                    rowControllers[sIdx + 1].focusRemembered(scope, shelves[sIdx + 1].items.size)
                                                }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                            ) {
                                PosterCard(
                                    item = item,
                                    imageUrl = imageUrlFor(item.posterPath, "w500"),
                                    width = cardW,
                                    focusRequester = controller.requesterFor(itemIdx),
                                    onClick = { onOpenTitle(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 3. 3-Column 16:9 Showcase Grid */

@Composable
private fun StudioLandscapeGridLayout(
    titles: List<MediaItemDto>,
    metrics: TvDesignMetricsDto,
    imageUrlFor: (String?, String) -> String?,
    onBindDownFromBack: ((() -> Unit) -> Unit),
    onFocusBack: () -> Unit,
    onOpenTitle: (MediaItemDto) -> Unit
) {
    val cols = if (metrics.safeGridColumns > 0) metrics.safeGridColumns.coerceIn(2, 5) else 3
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    val lastRow = (titles.lastIndex).coerceAtLeast(0) / cols

    LaunchedEffect(titles.size) {
        onBindDownFromBack { gridController.focusRemembered(scope, fallbackLayoutIndex = 0) }
    }
    RequestFocusOnAppear(gridController.requesterFor(0), key = "studio-land-${titles.size}")

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val radius = metrics.safeCardCornerRadius.dp

    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = padH, end = padH, top = 12.dp, bottom = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        gridItemsIndexed(titles, key = { idx, it -> "sland-${it.mediaType}-${it.tmdbId}-${it.id}:$idx" }) { index, item ->
            val row = index / cols
            val col = index % cols
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(radius)
            val stillUrl = imageUrlFor(item.backdropPath ?: item.posterPath, "w780")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = if (item.available) 1f else 0.45f }
                    .blockDpadEdges(
                        left = col == 0,
                        right = col == cols - 1 || index == titles.lastIndex,
                        down = row >= lastRow
                    )
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (val move = resolveStrictGridMove(index, titles.size, cols, ev.key)) {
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
                                    onFocusBack()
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
                        if (focused) 2.dp else 1.dp,
                        if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                        shape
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
                        onClick = { onOpenTitle(item) }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(TvDimens.StillAspect)
                        .background(MediaHubColors.Elevated)
                ) {
                    if (stillUrl != null) {
                        AsyncImage(
                            model = rememberArtworkRequest(stillUrl, StillTargetWidth, StillTargetHeight),
                            contentDescription = item.resolvedTitle,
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
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioBadge(if (item.mediaType == "tv") "Series" else "Film", accent = true)
                            if (item.year.isNotBlank()) StudioBadge(item.year)
                        }
                        if (item.voteAverage > 0) {
                            StudioBadge("★ ${String.format("%.1f", item.voteAverage)}", success = true)
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = item.resolvedTitle,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.overview.isNotBlank()) {
                        Text(
                            text = item.overview,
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

@Composable
private fun StudioBadge(
    text: String,
    accent: Boolean = false,
    success: Boolean = false
) {
    Text(
        text = text,
        color = when {
            accent -> MediaHubColors.TextPrimary
            success -> MediaHubColors.Success
            else -> MediaHubColors.TextMuted
        },
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    accent -> MediaHubColors.Accent.copy(alpha = 0.22f)
                    success -> MediaHubColors.Success.copy(alpha = 0.16f)
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                when {
                    accent -> MediaHubColors.Accent.copy(alpha = 0.6f)
                    success -> MediaHubColors.Success.copy(alpha = 0.45f)
                    else -> MediaHubColors.Border
                },
                RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
