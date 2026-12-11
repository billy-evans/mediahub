package local.mediahub.tv.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.CatalogGrid
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.TvMaturityTag
import local.mediahub.tv.ui.components.animatedBorder
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.gridMetrics
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.formatRuntimeMinutes
import local.mediahub.tv.ui.homeGenreNames
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

@Composable
internal fun AdaptiveCatalogContent(
    layoutId: String,
    items: List<MediaItemDto>,
    imageUrlFor: (MediaItemDto) -> String?,
    backdropUrlFor: (MediaItemDto) -> String?,
    onClick: (MediaItemDto) -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: ((MediaItemDto) -> Unit)? = null,
    onFocusItem: (MediaItemDto) -> Unit = {},
    resolveItem: ((MediaItemDto) -> MediaItemDto)? = null,
    downloadedIds: Set<String> = emptySet(),
    loading: Boolean = false,
    page: CoverPage = CoverPage.Browse,
    autoFocusFirst: Boolean = false,
    focusTick: Int = 0,
    onNearEnd: (() -> Unit)? = null,
    onNavigateUp: (() -> Unit)? = null,
    resetKey: Any? = null
) {
    val screenKey = if (page == CoverPage.MyList) "myListLayout" else "browseLayout"
    val metrics = currentDesignMetrics(screenKey)

    if (loading && items.isEmpty()) {
        CatalogGrid(
            items = emptyList(),
            imageUrlFor = imageUrlFor,
            backdropUrlFor = backdropUrlFor,
            onClick = {},
            modifier = modifier,
            loading = true,
            page = page,
            previewPanelRatio = metrics.safePreviewPanelRatio,
            onNavigateUp = onNavigateUp
        )
        return
    }

    when (layoutId) {
        "landscape-grid" -> LandscapeCatalogGrid(
            items = items,
            backdropUrlFor = backdropUrlFor,
            onClick = onClick,
            onLongClick = onLongClick,
            onFocusItem = onFocusItem,
            downloadedIds = downloadedIds,
            autoFocusFirst = autoFocusFirst,
            focusTick = focusTick,
            onNearEnd = onNearEnd,
            onNavigateUp = onNavigateUp,
            resetKey = resetKey,
            metrics = metrics,
            modifier = modifier
        )
        "split-sidebar-grid" -> SplitSidebarCatalogGrid(
            items = items,
            imageUrlFor = imageUrlFor,
            backdropUrlFor = backdropUrlFor,
            onClick = onClick,
            onLongClick = onLongClick,
            onFocusItem = onFocusItem,
            resolveItem = resolveItem,
            downloadedIds = downloadedIds,
            page = page,
            autoFocusFirst = autoFocusFirst,
            focusTick = focusTick,
            onNearEnd = onNearEnd,
            onNavigateUp = onNavigateUp,
            resetKey = resetKey,
            metrics = metrics,
            modifier = modifier
        )
        "compact-list" -> CompactListCatalogLayout(
            items = items,
            imageUrlFor = imageUrlFor,
            onClick = onClick,
            onLongClick = onLongClick,
            onFocusItem = onFocusItem,
            resolveItem = resolveItem,
            downloadedIds = downloadedIds,
            autoFocusFirst = autoFocusFirst,
            focusTick = focusTick,
            onNearEnd = onNearEnd,
            onNavigateUp = onNavigateUp,
            resetKey = resetKey,
            metrics = metrics,
            modifier = modifier
        )
        "editorial-rows" -> EditorialRowsCatalogLayout(
            items = items,
            imageUrlFor = imageUrlFor,
            onClick = onClick,
            onLongClick = onLongClick,
            onFocusItem = onFocusItem,
            downloadedIds = downloadedIds,
            page = page,
            autoFocusFirst = autoFocusFirst,
            focusTick = focusTick,
            onNearEnd = onNearEnd,
            onNavigateUp = onNavigateUp,
            metrics = metrics,
            modifier = modifier
        )
        else -> CatalogGrid(
            items = items,
            imageUrlFor = imageUrlFor,
            backdropUrlFor = backdropUrlFor,
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            onFocusItem = onFocusItem,
            resolveItem = resolveItem,
            downloadedIds = downloadedIds,
            loading = loading,
            page = page,
            autoFocusFirst = autoFocusFirst,
            focusTick = focusTick,
            onNearEnd = onNearEnd,
            onNavigateUp = onNavigateUp,
            resetKey = resetKey,
            minColumns = metrics.safeGridColumns.takeIf { it > 0 } ?: 5,
            previewPanelRatio = metrics.safePreviewPanelRatio
        )
    }
}

/* ----------------------------------------------------------- 1. Landscape Grid (3-column 16:9) */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun LandscapeCatalogGrid(
    items: List<MediaItemDto>,
    backdropUrlFor: (MediaItemDto) -> String?,
    onClick: (MediaItemDto) -> Unit,
    onLongClick: ((MediaItemDto) -> Unit)?,
    onFocusItem: (MediaItemDto) -> Unit,
    downloadedIds: Set<String>,
    autoFocusFirst: Boolean,
    focusTick: Int,
    onNearEnd: (() -> Unit)?,
    onNavigateUp: (() -> Unit)?,
    resetKey: Any?,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()
    val controller = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    val cols = metrics.safeGridColumns.takeIf { it > 0 } ?: 3
    val lastRow = ((items.size - 1).coerceAtLeast(0)) / cols
    val gap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)
    val screenPadH = metrics.safeScreenPaddingH.dp
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp)

    LaunchedEffect(resetKey) {
        if (items.isNotEmpty()) {
            runCatching { gridState.scrollToItem(0, 0) }
        }
    }
    LaunchedEffect(items.isNotEmpty()) {
        if (autoFocusFirst && items.isNotEmpty()) {
            delay(32)
            controller.focusRemembered(scope)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) {
            controller.focusRemembered(scope)
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        state = gridState,
        contentPadding = PaddingValues(
            start = screenPadH,
            end = screenPadH,
            top = 12.dp,
            bottom = 48.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
        modifier = modifier.fillMaxSize()
    ) {
        gridItemsIndexed(
            items,
            key = { idx, item -> "land-${item.mediaType}-${item.id}-$idx" }
        ) { index, item ->
            val row = index / cols
            val col = index % cols
            val isDownloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds
            var focused by remember { mutableStateOf(false) }
            val scale by animateFloatAsState(
                targetValue = if (focused) 1.035f else 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
                label = "landCardScale"
            )
            val ringColor = animateColorAsState(
                targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
                animationSpec = tween(Motion.FastMs),
                label = "landCardRing"
            )
            val shape = RoundedCornerShape(cornerRadius)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        shadowElevation = if (focused) 16f else 0f
                        ambientShadowColor = Color.White
                        spotShadowColor = Color.White
                        this.shape = shape
                    }
                    .clipToShape(shape)
                    .background(MediaHubColors.Elevated)
                    .animatedBorder(if (focused) 2.dp else 1.dp, ringColor, cornerRadius)
                    .blockDpadEdges(
                        left = col == 0,
                        right = col == cols - 1 || index >= items.lastIndex,
                        down = row >= lastRow
                    )
                    .focusProperties { up = FocusRequester.Cancel }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (val move = resolveStrictGridMove(index, items.size, cols, event.key)) {
                            is GridMoveResult.Action -> when (move.action) {
                                GridKeyAction.EdgeUp -> {
                                    onNavigateUp?.invoke()
                                    true
                                }
                                GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                            }
                            is GridMoveResult.MoveTo -> {
                                val targetRow = move.index / cols
                                controller.focusTarget(
                                    scope = scope,
                                    targetLayoutIndex = move.index,
                                    isTopRow = targetRow == 0,
                                    isBottomRow = targetRow >= lastRow
                                )
                                true
                            }
                            null -> false
                        }
                    }
                    .tvClickable(
                        focusRequester = controller.requesterFor(index),
                        onFocusChanged = { isNow ->
                            focused = isNow
                            if (isNow) {
                                controller.noteFocused(
                                    layoutIndex = index,
                                    isTopRow = row == 0,
                                    isBottomRow = row >= lastRow,
                                    scope = scope
                                )
                                onFocusItem(item)
                                if (onNearEnd != null && index >= items.size - 9) onNearEnd()
                            }
                        },
                        onLongClick = onLongClick?.let { { it(item) } },
                        onClick = { onClick(item) }
                    )
            ) {
                val artUrl = backdropUrlFor(item)
                if (artUrl != null) {
                    AsyncImage(
                        model = rememberArtworkRequest(artUrl, StillTargetWidth, StillTargetHeight),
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
                                0.35f to Color.Transparent,
                                1f to MediaHubColors.Background.copy(alpha = 0.94f)
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isDownloaded) {
                        CatalogBadge(
                            text = "OFFLINE",
                            bg = MediaHubColors.LocalBlue.copy(alpha = 0.85f),
                            fg = Color.White
                        )
                    }
                    CatalogBadge(
                        text = if (item.mediaType == "tv") "SERIES" else "FILM",
                        bg = MediaHubColors.Elevated.copy(alpha = 0.86f),
                        fg = MediaHubColors.TextPrimary
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = item.resolvedTitle,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.year.isNotBlank()) {
                            Text(
                                text = item.year,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.voteAverage > 0.0) {
                            Text(
                                text = "★ ${String.format("%.1f", item.voteAverage)}",
                                color = MediaHubColors.Success,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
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

/* ----------------------------------------------------------- 2. Split Sidebar Grid (30% left inspector + 70% right grid) */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SplitSidebarCatalogGrid(
    items: List<MediaItemDto>,
    imageUrlFor: (MediaItemDto) -> String?,
    backdropUrlFor: (MediaItemDto) -> String?,
    onClick: (MediaItemDto) -> Unit,
    onLongClick: ((MediaItemDto) -> Unit)?,
    onFocusItem: (MediaItemDto) -> Unit,
    resolveItem: ((MediaItemDto) -> MediaItemDto)?,
    downloadedIds: Set<String>,
    page: CoverPage,
    autoFocusFirst: Boolean,
    focusTick: Int,
    onNearEnd: (() -> Unit)?,
    onNavigateUp: (() -> Unit)?,
    resetKey: Any?,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val gridState = rememberLazyGridState()
    val controller = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    var focusedItem by remember(resetKey, items.firstOrNull()?.id) {
        mutableStateOf(items.firstOrNull())
    }
    val screenPadH = metrics.safeScreenPaddingH.dp
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(6.dp)
    val sidebarWeight = metrics.safePreviewPanelRatio.coerceIn(0.22f, 0.52f)
    val gridWeight = (1f - sidebarWeight).coerceAtLeast(0.35f)
    val gap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)

    LaunchedEffect(resetKey) {
        if (items.isNotEmpty()) {
            focusedItem = items.first()
            onFocusItem(items.first())
            runCatching { gridState.scrollToItem(0, 0) }
        }
    }
    LaunchedEffect(items.isNotEmpty()) {
        if (autoFocusFirst && items.isNotEmpty()) {
            delay(32)
            controller.focusRemembered(scope)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) {
            controller.focusRemembered(scope)
        }
    }

    val shown = (focusedItem ?: items.firstOrNull())?.let { raw -> resolveItem?.invoke(raw) ?: raw }

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = screenPadH,
                end = screenPadH,
                top = 8.dp,
                bottom = 18.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Left persistent preview/inspector sidebar (non-focusable)
        CinemaPanel(
            cornerRadius = cornerRadius,
            modifier = Modifier
                .weight(sidebarWeight)
                .fillMaxHeight()
        ) {
            if (shown != null) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(MediaHubColors.Elevated)
                    ) {
                        val backdropUrl = backdropUrlFor(shown)
                        if (backdropUrl != null) {
                            AsyncImage(
                                model = rememberArtworkRequest(backdropUrl, StillTargetWidth, StillTargetHeight),
                                contentDescription = shown.resolvedTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.4f to Color.Transparent,
                                        1f to MediaHubColors.Surface
                                    )
                                )
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = shown.resolvedTitle,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (shown.year.isNotBlank()) {
                                Text(
                                    shown.year,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (shown.voteAverage > 0.0) {
                                Text(
                                    "★ ${String.format("%.1f", shown.voteAverage)}",
                                    color = MediaHubColors.Success,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (shown.contentRating.isNotBlank()) TvMaturityTag(shown.contentRating)
                        }
                        val meta = buildList {
                            add(if (shown.mediaType == "tv") "Series" else "Film")
                            if (shown.runtime > 0) add(formatRuntimeMinutes(shown.runtime))
                            addAll(shown.homeGenreNames())
                        }.joinToString("  ·  ")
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
                        if (shown.overview.isNotBlank()) {
                            Text(
                                text = shown.overview,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 16.sp),
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Right crisp poster grid (strict left/right edges)
        BoxWithConstraints(
            modifier = Modifier
                .weight(gridWeight)
                .fillMaxHeight()
        ) {
            val gm = gridMetrics(
                availableWidth = maxWidth,
                availableHeight = maxHeight,
                horizontalPadding = 8.dp,
                minColumns = metrics.safeGridColumns.takeIf { it > 0 } ?: 4
            )
            val cols = gm.columns
            val cardWidth = (gm.cardWidth * metrics.safeCardScale).coerceIn(72.dp, 200.dp)
            val lastRow = ((items.size - 1).coerceAtLeast(0)) / cols

            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                state = gridState,
                contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItemsIndexed(
                    items,
                    key = { idx, item -> "sbs-${item.mediaType}-${item.id}-$idx" }
                ) { index, item ->
                    val row = index / cols
                    val col = index % cols
                    PosterCard(
                        item = item,
                        imageUrl = imageUrlFor(item),
                        width = cardWidth,
                        downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                        page = page,
                        focusRequester = controller.requesterFor(index),
                        modifier = Modifier
                            .blockDpadEdges(
                                left = col == 0,
                                right = col == cols - 1 || index >= items.lastIndex,
                                down = row >= lastRow
                            )
                            .focusProperties { up = FocusRequester.Cancel }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (val move = resolveStrictGridMove(index, items.size, cols, event.key)) {
                                    is GridMoveResult.Action -> when (move.action) {
                                        GridKeyAction.EdgeUp -> {
                                            onNavigateUp?.invoke()
                                            true
                                        }
                                        GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                                    }
                                    is GridMoveResult.MoveTo -> {
                                        val targetRow = move.index / cols
                                        controller.focusTarget(
                                            scope = scope,
                                            targetLayoutIndex = move.index,
                                            isTopRow = targetRow == 0,
                                            isBottomRow = targetRow >= lastRow
                                        )
                                        true
                                    }
                                    null -> false
                                }
                            }
                            .onFocusChanged { focus ->
                                if (focus.isFocused) {
                                    focusedItem = item
                                    controller.noteFocused(
                                        layoutIndex = index,
                                        isTopRow = row == 0,
                                        isBottomRow = row >= lastRow,
                                        scope = scope
                                    )
                                    onFocusItem(item)
                                    if (onNearEnd != null && index >= items.size - 10) onNearEnd()
                                }
                            },
                        onClick = { onClick(item) },
                        onLongClick = onLongClick?.let { { it(item) } }
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 3. Compact List */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CompactListCatalogLayout(
    items: List<MediaItemDto>,
    imageUrlFor: (MediaItemDto) -> String?,
    onClick: (MediaItemDto) -> Unit,
    onLongClick: ((MediaItemDto) -> Unit)?,
    onFocusItem: (MediaItemDto) -> Unit,
    resolveItem: ((MediaItemDto) -> MediaItemDto)?,
    downloadedIds: Set<String>,
    autoFocusFirst: Boolean,
    focusTick: Int,
    onNearEnd: (() -> Unit)?,
    onNavigateUp: (() -> Unit)?,
    resetKey: Any?,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val controller = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val screenPadH = metrics.safeScreenPaddingH.dp
    val rowGap = (metrics.safeCardGap * 0.65f).dp.coerceAtLeast(4.dp)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp)

    LaunchedEffect(resetKey) {
        if (items.isNotEmpty()) {
            runCatching { listState.scrollToItem(0, 0) }
        }
    }
    LaunchedEffect(items.isNotEmpty()) {
        if (autoFocusFirst && items.isNotEmpty()) {
            delay(32)
            controller.focusRemembered(scope)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) {
            controller.focusRemembered(scope)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = screenPadH,
            end = screenPadH,
            top = 8.dp,
            bottom = 48.dp
        ),
        verticalArrangement = Arrangement.spacedBy(rowGap)
    ) {
        itemsIndexed(
            items,
            key = { idx, item -> "clist-${item.mediaType}-${item.id}-$idx" }
        ) { index, raw ->
            val item = resolveItem?.invoke(raw) ?: raw
            val isDownloaded = "${raw.mediaType}:${raw.tmdbId.takeIf { it > 0 } ?: raw.id}" in downloadedIds
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(cornerRadius)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
                    .border(
                        1.dp,
                        if (focused) MediaHubColors.FocusFill else MediaHubColors.Border,
                        shape
                    )
                    .blockDpadEdges(left = true, right = true, down = index == items.lastIndex)
                    .focusProperties { up = FocusRequester.Cancel }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp && index == 0) {
                            onNavigateUp?.invoke()
                            true
                        } else false
                    }
                    .tvClickable(
                        focusRequester = controller.requesterFor(index),
                        onFocusChanged = { isNow ->
                            focused = isNow
                            if (isNow) {
                                controller.noteFocused(
                                    layoutIndex = index,
                                    isTopItem = index == 0,
                                    isBottomItem = index == items.lastIndex,
                                    scope = scope
                                )
                                onFocusItem(raw)
                                if (onNearEnd != null && index >= items.size - 10) onNearEnd()
                            }
                        },
                        onLongClick = onLongClick?.let { { it(raw) } },
                        onClick = { onClick(raw) }
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val posterUrl = imageUrlFor(raw)
                Box(
                    modifier = Modifier
                        .width(52.dp)
                        .aspectRatio(TvDimens.PosterAspect)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MediaHubColors.Elevated)
                ) {
                    if (posterUrl != null) {
                        AsyncImage(
                            model = rememberArtworkRequest(posterUrl, PosterTargetWidth, PosterTargetHeight),
                            contentDescription = item.resolvedTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.resolvedTitle,
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.year.isNotBlank()) {
                            Text(
                                text = item.year,
                                color = if (focused) MediaHubColors.Background.copy(alpha = 0.72f) else MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.voteAverage > 0.0) {
                            Text(
                                text = "★ ${String.format("%.1f", item.voteAverage)}",
                                color = if (focused) MediaHubColors.Background else MediaHubColors.Success,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (item.overview.isNotBlank()) {
                        Text(
                            text = item.overview,
                            color = if (focused) MediaHubColors.Background.copy(alpha = 0.80f) else MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 14.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isDownloaded) {
                        CatalogBadge(
                            text = "OFFLINE",
                            bg = if (focused) MediaHubColors.Background else MediaHubColors.LocalBlue.copy(alpha = 0.24f),
                            fg = if (focused) MediaHubColors.TextPrimary else MediaHubColors.LocalBlue
                        )
                    }
                    CatalogBadge(
                        text = if (item.mediaType == "tv") "SERIES" else "FILM",
                        bg = if (focused) MediaHubColors.Background.copy(alpha = 0.14f) else MediaHubColors.Elevated,
                        fg = if (focused) MediaHubColors.Background else MediaHubColors.TextMuted
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 4. Editorial Rows */

private data class EditorialCatalogRail(
    val id: String,
    val title: String,
    val items: List<MediaItemDto>
)

@Composable
private fun EditorialRowsCatalogLayout(
    items: List<MediaItemDto>,
    imageUrlFor: (MediaItemDto) -> String?,
    onClick: (MediaItemDto) -> Unit,
    onLongClick: ((MediaItemDto) -> Unit)?,
    onFocusItem: (MediaItemDto) -> Unit,
    downloadedIds: Set<String>,
    page: CoverPage,
    autoFocusFirst: Boolean,
    focusTick: Int,
    onNearEnd: (() -> Unit)?,
    onNavigateUp: (() -> Unit)?,
    metrics: TvDesignMetricsDto,
    modifier: Modifier = Modifier
) {
    val screenPadH = metrics.safeScreenPaddingH.dp
    val sectionGap = metrics.safeSectionSpacing.dp.coerceAtLeast(6.dp)
    val cardGap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)
    val cardWidth = (112f * metrics.safeCardScale).dp.coerceIn(76.dp, 180.dp)

    val rails = remember(items, page) {
        val out = mutableListOf<EditorialCatalogRail>()
        val topRated = items.filter { it.voteAverage >= 7.5 }.take(20)
        if (topRated.isNotEmpty()) out += EditorialCatalogRail("top-rated", "Critically Acclaimed", topRated)

        val films = items.filter { it.mediaType == "movie" }
        val series = items.filter { it.mediaType == "tv" }
        if (films.isNotEmpty()) out += EditorialCatalogRail("films", "Films", films)
        if (series.isNotEmpty()) out += EditorialCatalogRail("series", "TV Series", series)

        val recent = items.filter { (it.year.toIntOrNull() ?: 0) >= 2020 }
        if (recent.isNotEmpty()) out += EditorialCatalogRail("recent", "2020s & New Releases", recent)

        if (out.isEmpty() && items.isNotEmpty()) {
            out += EditorialCatalogRail("all", "Titles", items)
        }
        out
    }

    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val rowControllers = remember(rails.size) {
        List(rails.size) { TvLazyRowController(LazyListState()) }
    }
    var activeRow by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(rails.isNotEmpty()) {
        if (autoFocusFirst && rails.isNotEmpty() && rowControllers.isNotEmpty()) {
            delay(32)
            rowControllers[0].focusRemembered(scope, rails[0].items.size)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && rails.isNotEmpty()) {
            val target = activeRow.coerceIn(0, rails.lastIndex)
            rowControllers[target].focusRemembered(scope, rails[target].items.size)
        }
    }

    LazyColumn(
        state = colState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(sectionGap)
    ) {
        itemsIndexed(rails, key = { idx, r -> "ed-${r.id}:$idx" }) { rowIndex, rail ->
            val rowCtrl = rowControllers[rowIndex]
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = screenPadH),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = rail.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    CountPill(text = "${rail.items.size}")
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    state = rowCtrl.listState,
                    contentPadding = PaddingValues(horizontal = screenPadH),
                    horizontalArrangement = Arrangement.spacedBy(cardGap),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    if (rowIndex == 0) {
                                        onNavigateUp?.invoke()
                                    } else {
                                        val prev = rowIndex - 1
                                        activeRow = prev
                                        colController.centerItem(prev, prev == 0, false, scope)
                                        rowControllers[prev].focusRemembered(scope, rails[prev].items.size)
                                    }
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (rowIndex < rails.lastIndex) {
                                        val next = rowIndex + 1
                                        activeRow = next
                                        colController.centerItem(next, false, next == rails.lastIndex, scope)
                                        rowControllers[next].focusRemembered(scope, rails[next].items.size)
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                ) {
                    itemsIndexed(
                        rail.items,
                        key = { itemIdx, item -> "ed-${rail.id}-${item.mediaType}-${item.id}-$itemIdx" }
                    ) { itemIdx, item ->
                        PosterCard(
                            item = item,
                            imageUrl = imageUrlFor(item),
                            width = cardWidth,
                            downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                            page = page,
                            focusRequester = rowCtrl.requesterFor(itemIdx),
                            modifier = Modifier.tvLazyRowItem(
                                controller = rowCtrl,
                                index = itemIdx,
                                totalCount = rail.items.size,
                                blockDown = rowIndex == rails.lastIndex,
                                onFocused = {
                                    activeRow = rowIndex
                                    onFocusItem(item)
                                    colController.centerItem(
                                        layoutIndex = rowIndex,
                                        isTopItem = rowIndex == 0,
                                        isBottomItem = rowIndex == rails.lastIndex,
                                        scope = scope
                                    )
                                    if (onNearEnd != null && itemIdx >= rail.items.size - 6) onNearEnd()
                                }
                            ),
                            onClick = { onClick(item) },
                            onLongClick = onLongClick?.let { { it(item) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogBadge(
    text: String,
    bg: Color,
    fg: Color
) {
    Text(
        text = text,
        color = fg,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 0.5.sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
