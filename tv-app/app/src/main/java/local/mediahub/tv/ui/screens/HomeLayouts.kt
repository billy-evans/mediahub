package local.mediahub.tv.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Scale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.RowDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.GridKeyAction
import local.mediahub.tv.ui.components.GridMoveResult
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.LogoBitmapCache
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.TvLazyColumnController
import local.mediahub.tv.ui.components.TvLazyGridController
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.TvMaturityTag
import local.mediahub.tv.ui.components.animatedBorder
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.gridMetrics
import local.mediahub.tv.ui.components.logoDrawSize
import local.mediahub.tv.ui.components.prefetchArtwork
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.resolveStrictGridMove
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.continueWatchingSubtitle
import local.mediahub.tv.ui.formatRuntimeMinutes
import local.mediahub.tv.ui.homeGenreNames
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

@Composable
internal fun AdaptiveHomeLayout(
    layoutId: String,
    rows: List<RowDto>,
    vm: AppViewModel,
    downloadedIds: Set<String>,
    focusTick: Int,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit
) {
    val rowMemory = rememberRowFocusMemory()
    val metrics = currentDesignMetrics("homeLayout")
    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
        when (layoutId) {
            "compact-shelves-first" -> CompactShelvesFirstHomeLayout(
                rows = rows,
                vm = vm,
                downloadedIds = downloadedIds,
                focusTick = focusTick,
                metrics = metrics,
                onOpenItem = onOpenItem,
                onItemMenu = onItemMenu,
                onNavigateUp = onNavigateUp
            )
            "split-hero-rails" -> SplitHeroRailsHomeLayout(
                rows = rows,
                vm = vm,
                downloadedIds = downloadedIds,
                focusTick = focusTick,
                metrics = metrics,
                onOpenItem = onOpenItem,
                onItemMenu = onItemMenu,
                onNavigateUp = onNavigateUp
            )
            "magazine-spotlight" -> MagazineSpotlightHomeLayout(
                rows = rows,
                vm = vm,
                downloadedIds = downloadedIds,
                focusTick = focusTick,
                metrics = metrics,
                onOpenItem = onOpenItem,
                onItemMenu = onItemMenu,
                onNavigateUp = onNavigateUp
            )
            "poster-grid-home" -> PosterGridHomeLayout(
                rows = rows,
                vm = vm,
                downloadedIds = downloadedIds,
                focusTick = focusTick,
                metrics = metrics,
                onOpenItem = onOpenItem,
                onItemMenu = onItemMenu,
                onNavigateUp = onNavigateUp
            )
            "home-editorial-stack" -> EditorialStackHomeLayout(
                rows = rows,
                vm = vm,
                downloadedIds = downloadedIds,
                focusTick = focusTick,
                metrics = metrics,
                onOpenItem = onOpenItem,
                onItemMenu = onItemMenu,
                onNavigateUp = onNavigateUp
            )
        }
    }
}

/* ----------------------------------------------------------- 1. Compact Shelves First */

@Composable
private fun CompactShelvesFirstHomeLayout(
    rows: List<RowDto>,
    vm: AppViewModel,
    downloadedIds: Set<String>,
    focusTick: Int,
    metrics: TvDesignMetricsDto,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit
) {
    var focusedItem by remember(rows) { mutableStateOf(rows.firstOrNull()?.items?.firstOrNull()) }
    val artDensity = LocalDensity.current.density
    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val rowControllers = remember(rows.size) {
        List(rows.size) { TvLazyRowController(LazyListState()) }
    }
    var activeRow by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val screenPadH = metrics.safeScreenPaddingH.dp
    val headerHeight = (210f * metrics.safeHeaderHeightScale).dp.coerceIn(136.dp, 300.dp)

    LaunchedEffect(rows.isNotEmpty(), vm.homeWarming) {
        if (rows.isNotEmpty() && !vm.homeWarming && rowControllers.isNotEmpty()) {
            delay(60)
            rowControllers[0].focusRemembered(scope, rows[0].items.size)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && rows.isNotEmpty()) {
            val target = activeRow.coerceIn(0, rows.lastIndex)
            rowControllers[target].focusRemembered(scope, rows[target].items.size)
        }
    }

    val shown = focusedItem?.let { vm.hoverDetailsFor(it) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
    ) {
        // Slim top banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(headerHeight)
        ) {
            if (shown != null) {
                Backdrop(
                    vm.api.imageUrl(
                        shown.backdropPath ?: shown.posterPath,
                        ArtworkSize.billboard(artDensity)
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to MediaHubColors.Background.copy(alpha = 0.94f),
                            0.55f to MediaHubColors.Background.copy(alpha = 0.65f),
                            1f to MediaHubColors.Background.copy(alpha = 0.28f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to MediaHubColors.Background.copy(alpha = 0.85f),
                            0.35f to Color.Transparent,
                            1f to MediaHubColors.Background
                        )
                    )
            )

            if (shown != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.68f)
                        .padding(
                            start = screenPadH,
                            end = screenPadH,
                            top = TvDimens.TopBarHeight + 4.dp,
                            bottom = 12.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HeroLogoOrTitle(item = shown, vm = vm, logoHeight = 36.dp, fontSize = 26.sp)
                    CompactFactsLine(item = shown)
                    val taglineOrOverview = shown.tagline.ifBlank { shown.overview }
                    if (taglineOrOverview.isNotBlank()) {
                        Text(
                            text = taglineOrOverview,
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 70%+ vertical viewport dedicated to shelves
        HomeVerticalShelvesList(
            rows = rows,
            vm = vm,
            downloadedIds = downloadedIds,
            colState = colState,
            colController = colController,
            rowControllers = rowControllers,
            metrics = metrics,
            onRowFocused = { r, item ->
                activeRow = r
                focusedItem = item
            },
            onOpenItem = onOpenItem,
            onItemMenu = onItemMenu,
            onNavigateUp = onNavigateUp,
            modifier = Modifier.weight(1f)
        )
    }
}

/* ----------------------------------------------------------- 2. Split Hero + Rails */

@Composable
private fun SplitHeroRailsHomeLayout(
    rows: List<RowDto>,
    vm: AppViewModel,
    downloadedIds: Set<String>,
    focusTick: Int,
    metrics: TvDesignMetricsDto,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit
) {
    var focusedItem by remember(rows) { mutableStateOf(rows.firstOrNull()?.items?.firstOrNull()) }
    val artDensity = LocalDensity.current.density
    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val rowControllers = remember(rows.size) {
        List(rows.size) { TvLazyRowController(LazyListState()) }
    }
    var activeRow by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val screenPadH = metrics.safeScreenPaddingH.dp
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(6.dp)
    val heroWeight = (0.46f * metrics.safeHeaderHeightScale).coerceIn(0.28f, 0.62f)
    val shelvesWeight = (1f - heroWeight).coerceAtLeast(0.35f)

    LaunchedEffect(rows.isNotEmpty(), vm.homeWarming) {
        if (rows.isNotEmpty() && !vm.homeWarming && rowControllers.isNotEmpty()) {
            delay(60)
            rowControllers[0].focusRemembered(scope, rows[0].items.size)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && rows.isNotEmpty()) {
            val target = activeRow.coerceIn(0, rows.lastIndex)
            rowControllers[target].focusRemembered(scope, rows[target].items.size)
        }
    }

    val shown = focusedItem?.let { vm.hoverDetailsFor(it) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .padding(top = TvDimens.TopBarHeight)
    ) {
        // Top split: structured title dossier left + crisp rounded 16:9 still right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(heroWeight)
                .padding(horizontal = screenPadH, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CinemaPanel(
                cornerRadius = cornerRadius,
                modifier = Modifier
                    .weight(0.44f)
                    .fillMaxHeight()
            ) {
                if (shown != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HeroLogoOrTitle(item = shown, vm = vm, logoHeight = 38.dp, fontSize = 24.sp)
                            CompactFactsLine(item = shown)
                        }
                        if (shown.overview.isNotBlank()) {
                            Text(
                                text = shown.overview,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 16.sp),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            val stillShape = RoundedCornerShape(cornerRadius)
            Box(
                modifier = Modifier
                    .weight(0.56f)
                    .fillMaxHeight()
                    .clip(stillShape)
                    .background(MediaHubColors.Surface)
                    .border(1.dp, MediaHubColors.Border, stillShape)
            ) {
                if (shown != null) {
                    Backdrop(
                        vm.api.imageUrl(
                            shown.backdropPath ?: shown.posterPath,
                            ArtworkSize.billboard(artDensity)
                        )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.6f to Color.Transparent,
                                    1f to MediaHubColors.Background.copy(alpha = 0.68f)
                                )
                            )
                    )
                }
            }
        }

        // Bottom horizontal shelves
        HomeVerticalShelvesList(
            rows = rows,
            vm = vm,
            downloadedIds = downloadedIds,
            colState = colState,
            colController = colController,
            rowControllers = rowControllers,
            metrics = metrics,
            onRowFocused = { r, item ->
                activeRow = r
                focusedItem = item
            },
            onOpenItem = onOpenItem,
            onItemMenu = onItemMenu,
            onNavigateUp = onNavigateUp,
            modifier = Modifier.weight(shelvesWeight)
        )
    }
}

/* ----------------------------------------------------------- 3. Magazine Spotlight */

@Composable
private fun MagazineSpotlightHomeLayout(
    rows: List<RowDto>,
    vm: AppViewModel,
    downloadedIds: Set<String>,
    focusTick: Int,
    metrics: TvDesignMetricsDto,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit
) {
    var focusedItem by remember(rows) { mutableStateOf(rows.firstOrNull()?.items?.firstOrNull()) }
    var focusedRowTitle by remember(rows) { mutableStateOf(rows.firstOrNull()?.title.orEmpty()) }
    val artDensity = LocalDensity.current.density
    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val rowControllers = remember(rows.size) {
        List(rows.size) { TvLazyRowController(LazyListState()) }
    }
    var activeRow by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val screenPadH = metrics.safeScreenPaddingH.dp
    val cardGap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)
    val sectionGap = metrics.safeSectionSpacing.dp.coerceAtLeast(8.dp)
    val spotlightWidth = (268f * metrics.safeCardScale).dp.coerceIn(190.dp, 360.dp)
    val posterWidth = (108f * metrics.safeCardScale).dp.coerceIn(76.dp, 168.dp)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp)

    LaunchedEffect(rows.isNotEmpty(), vm.homeWarming) {
        if (rows.isNotEmpty() && !vm.homeWarming && rowControllers.isNotEmpty()) {
            delay(60)
            rowControllers[0].focusRemembered(scope, rows[0].items.size)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && rows.isNotEmpty()) {
            val target = activeRow.coerceIn(0, rows.lastIndex)
            rowControllers[target].focusRemembered(scope, rows[target].items.size)
        }
    }

    val shown = focusedItem?.let { vm.hoverDetailsFor(it) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .padding(top = TvDimens.TopBarHeight)
    ) {
        // Editorial top masthead strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = screenPadH, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((34f * metrics.safeHeaderHeightScale).dp.coerceIn(24.dp, 54.dp))
                    .clip(RoundedCornerShape(100.dp))
                    .background(MediaHubColors.Accent)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = (focusedRowTitle.ifBlank { "FEATURED EDITION" }).uppercase(),
                    color = MediaHubColors.Accent,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.2.sp
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (shown != null) {
                    Text(
                        text = shown.resolvedTitle,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (shown != null) {
                CompactFactsLine(item = shown)
            }
        }

        // Row 0 is a wide 16:9 spotlight showcase row; rows 1+ are crisp poster shelves
        LazyColumn(
            state = colState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(sectionGap)
        ) {
            itemsIndexed(rows, key = { idx, r -> "mag-${r.id}:$idx" }) { rowIndex, row ->
                val rowCtrl = rowControllers[rowIndex]
                val isSpotlight = rowIndex == 0
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = screenPadH),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = row.title,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (row.count > 0) CountPill(text = "${row.count}")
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
                                            onNavigateUp()
                                        } else {
                                            val prev = rowIndex - 1
                                            activeRow = prev
                                            colController.centerItem(prev, prev == 0, false, scope)
                                            rowControllers[prev].focusRemembered(scope, rows[prev].items.size)
                                        }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (rowIndex < rows.lastIndex) {
                                            val next = rowIndex + 1
                                            activeRow = next
                                            colController.centerItem(next, false, next == rows.lastIndex, scope)
                                            rowControllers[next].focusRemembered(scope, rows[next].items.size)
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            }
                    ) {
                        itemsIndexed(
                            row.items,
                            key = { itemIdx, item -> "mag-$rowIndex-${item.mediaType}-${item.id}-$itemIdx" }
                        ) { itemIdx, item ->
                            val detailed = vm.hoverDetailsFor(item)
                            val mod = Modifier.tvLazyRowItem(
                                controller = rowCtrl,
                                index = itemIdx,
                                totalCount = row.items.size,
                                blockDown = rowIndex == rows.lastIndex,
                                onFocused = {
                                    activeRow = rowIndex
                                    focusedItem = item
                                    focusedRowTitle = row.title
                                    vm.prefetchHoverDetails(item)
                                    colController.centerItem(
                                        layoutIndex = rowIndex,
                                        isTopItem = rowIndex == 0,
                                        isBottomItem = rowIndex == rows.lastIndex,
                                        scope = scope
                                    )
                                    if (itemIdx >= row.items.size - 5 && vm.rowHasMore(row)) {
                                        vm.loadMoreRow(row)
                                    }
                                }
                            )
                            if (isSpotlight) {
                                SpotlightLandscapeCard(
                                    item = detailed,
                                    imageUrl = vm.api.imageUrl(
                                        detailed.backdropPath ?: item.backdropPath ?: item.posterPath,
                                        ArtworkSize.backdrop(spotlightWidth, artDensity)
                                    ),
                                    width = spotlightWidth,
                                    cornerRadius = cornerRadius,
                                    focusRequester = rowCtrl.requesterFor(itemIdx),
                                    modifier = mod,
                                    onClick = { onOpenItem(item, row.id) },
                                    onLongClick = { onItemMenu(item) }
                                )
                            } else {
                                PosterCard(
                                    item = detailed,
                                    imageUrl = vm.api.imageUrl(
                                        item.posterPath,
                                        ArtworkSize.poster(posterWidth, artDensity)
                                    ),
                                    width = posterWidth,
                                    subtitleOverride = if (row.type == "local-progress") {
                                        continueWatchingSubtitle(detailed)
                                    } else null,
                                    showProgress = row.type == "local-progress",
                                    downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                                    page = CoverPage.Home,
                                    focusRequester = rowCtrl.requesterFor(itemIdx),
                                    modifier = mod,
                                    onClick = { onOpenItem(item, row.id) },
                                    onLongClick = { onItemMenu(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 4. Poster Grid Home */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PosterGridHomeLayout(
    rows: List<RowDto>,
    vm: AppViewModel,
    downloadedIds: Set<String>,
    focusTick: Int,
    metrics: TvDesignMetricsDto,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit
) {
    var selectedRowIdx by remember(rows.size) { mutableIntStateOf(0) }
    val safeRowIdx = selectedRowIdx.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val activeRow = rows.getOrNull(safeRowIdx)
    val items = activeRow?.items.orEmpty()

    val chipsState = rememberLazyListState()
    val chipsController = rememberTvLazyRowController(chipsState)
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density
    var inGrid by remember { mutableStateOf(true) }
    val screenPadH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)

    LaunchedEffect(rows.isNotEmpty(), vm.homeWarming) {
        if (rows.isNotEmpty() && !vm.homeWarming) {
            delay(60)
            if (items.isNotEmpty()) gridController.focusRemembered(scope)
            else chipsController.focusRemembered(scope, rows.size)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && rows.isNotEmpty()) {
            if (inGrid && items.isNotEmpty()) {
                gridController.focusRemembered(scope)
            } else {
                chipsController.focusRemembered(scope, rows.size)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .padding(top = TvDimens.TopBarHeight)
    ) {
        // Horizontal shelf/category selector chip bar across the top
        LazyRow(
            state = chipsState,
            contentPadding = PaddingValues(horizontal = screenPadH, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            if (items.isNotEmpty()) {
                                inGrid = true
                                gridController.focusRemembered(scope)
                            }
                            true
                        }
                        else -> false
                    }
                }
        ) {
            itemsIndexed(rows, key = { idx, r -> "pgh-chip-${r.id}:$idx" }) { idx, row ->
                TvChip(
                    text = row.title,
                    selected = idx == safeRowIdx,
                    focusRequester = chipsController.requesterFor(idx),
                    modifier = Modifier.tvLazyRowItem(
                        controller = chipsController,
                        index = idx,
                        totalCount = rows.size,
                        onFocused = { inGrid = false }
                    ),
                    onClick = {
                        selectedRowIdx = idx
                        scope.launch { runCatching { gridState.scrollToItem(0, 0) } }
                    }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val gm = gridMetrics(
                availableWidth = maxWidth,
                availableHeight = maxHeight,
                horizontalPadding = screenPadH * 2,
                minColumns = metrics.safeGridColumns.takeIf { it > 0 } ?: 5
            )
            val cols = gm.columns
            val cardWidth = (gm.cardWidth * metrics.safeCardScale).coerceIn(72.dp, 200.dp)
            val lastRow = ((items.size - 1).coerceAtLeast(0)) / cols

            if (items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No titles in ${activeRow?.title ?: "this shelf"}",
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            } else {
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
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItemsIndexed(
                        items,
                        key = { index, item -> "pgh-${activeRow?.id}-${item.mediaType}-${item.id}-$index" }
                    ) { index, item ->
                        val row = index / cols
                        val col = index % cols
                        val detailed = vm.hoverDetailsFor(item)
                        PosterCard(
                            item = detailed,
                            imageUrl = vm.api.imageUrl(
                                item.posterPath,
                                ArtworkSize.poster(cardWidth, artDensity)
                            ),
                            width = cardWidth,
                            showProgress = activeRow?.type == "local-progress",
                            downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                            page = CoverPage.Home,
                            focusRequester = gridController.requesterFor(index),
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
                                                inGrid = false
                                                chipsController.focusRemembered(scope, rows.size)
                                                true
                                            }
                                            GridKeyAction.EdgeLeft, GridKeyAction.Stay -> true
                                        }
                                        is GridMoveResult.MoveTo -> {
                                            val targetRow = move.index / cols
                                            gridController.focusTarget(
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
                                .then(
                                    Modifier.onFocusChangedIfFocused {
                                        inGrid = true
                                        gridController.noteFocused(
                                            layoutIndex = index,
                                            isTopRow = row == 0,
                                            isBottomRow = row >= lastRow,
                                            scope = scope
                                        )
                                        vm.prefetchHoverDetails(item)
                                        if (activeRow != null && index >= items.size - 10 && vm.rowHasMore(activeRow)) {
                                            vm.loadMoreRow(activeRow)
                                        }
                                    }
                                ),
                            onClick = { onOpenItem(item, activeRow?.id ?: "home") },
                            onLongClick = { onItemMenu(item) }
                        )
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 5. Editorial Stack (Asymmetric Hero + Dual-Density Shelves) */

@Composable
private fun EditorialStackHomeLayout(
    rows: List<RowDto>,
    vm: AppViewModel,
    downloadedIds: Set<String>,
    focusTick: Int,
    metrics: TvDesignMetricsDto,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit
) {
    var focusedItem by remember(rows) { mutableStateOf(rows.firstOrNull()?.items?.firstOrNull()) }
    var focusedRowTitle by remember(rows) { mutableStateOf(rows.firstOrNull()?.title.orEmpty()) }
    val artDensity = LocalDensity.current.density
    val colState = rememberLazyListState()
    val colController = rememberTvLazyColumnController(colState)
    val rowControllers = remember(rows.size) {
        List(rows.size) { TvLazyRowController(LazyListState()) }
    }
    var activeRow by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    val screenPadH = metrics.safeScreenPaddingH.dp
    val cardGap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)
    val sectionGap = metrics.safeSectionSpacing.dp.coerceAtLeast(8.dp)
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(6.dp)
    val heroHeight = (192f * metrics.safeHeaderHeightScale).dp.coerceIn(130.dp, 270.dp)
    val wideCardWidth = (268f * metrics.safeCardScale).dp.coerceIn(190.dp, 360.dp)
    val posterCardWidth = (106f * metrics.safeCardScale).dp.coerceIn(76.dp, 168.dp)

    LaunchedEffect(rows.isNotEmpty(), vm.homeWarming) {
        if (rows.isNotEmpty() && !vm.homeWarming && rowControllers.isNotEmpty()) {
            delay(60)
            rowControllers[0].focusRemembered(scope, rows[0].items.size)
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && rows.isNotEmpty()) {
            val target = activeRow.coerceIn(0, rows.lastIndex)
            rowControllers[target].focusRemembered(scope, rows[target].items.size)
        }
    }

    val shown = focusedItem?.let { vm.hoverDetailsFor(it) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .padding(top = TvDimens.TopBarHeight)
    ) {
        // Asymmetric editorial hero card with prominent wordmark, metadata pills, synopsis & side-cropped still
        CinemaPanel(
            cornerRadius = cornerRadius,
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .padding(horizontal = screenPadH, vertical = 6.dp)
        ) {
            if (shown != null) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxHeight()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = (focusedRowTitle.ifBlank { "FEATURED" }).uppercase(),
                                color = MediaHubColors.Accent,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.1.sp
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            HeroLogoOrTitle(item = shown, vm = vm, logoHeight = 40.dp, fontSize = 26.sp)
                            CompactFactsLine(item = shown)
                        }

                        if (shown.overview.isNotBlank()) {
                            Text(
                                text = shown.overview,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 16.sp),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight()
                            .background(MediaHubColors.Elevated)
                    ) {
                        Backdrop(
                            vm.api.imageUrl(
                                shown.backdropPath ?: shown.posterPath,
                                ArtworkSize.billboard(artDensity)
                            )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0f to MediaHubColors.Surface,
                                        0.38f to Color.Transparent,
                                        1f to Color.Transparent
                                    )
                                )
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // Dual-density shelves: Row 0 wide landscape cards, rows 1+ crisp poster cards
        LazyColumn(
            state = colState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(sectionGap)
        ) {
            itemsIndexed(rows, key = { idx, r -> "edstack-${r.id}:$idx" }) { rowIndex, row ->
                val rowCtrl = rowControllers[rowIndex]
                val isWideRow = rowIndex == 0
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = screenPadH),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = row.title,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (row.count > 0) CountPill(text = "${row.count}")
                    }
                    Spacer(Modifier.height(6.dp))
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
                                            onNavigateUp()
                                        } else {
                                            val prev = rowIndex - 1
                                            activeRow = prev
                                            colController.centerItem(prev, prev == 0, false, scope)
                                            rowControllers[prev].focusRemembered(scope, rows[prev].items.size)
                                        }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (rowIndex < rows.lastIndex) {
                                            val next = rowIndex + 1
                                            activeRow = next
                                            colController.centerItem(next, false, next == rows.lastIndex, scope)
                                            rowControllers[next].focusRemembered(scope, rows[next].items.size)
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            }
                    ) {
                        itemsIndexed(
                            row.items,
                            key = { itemIdx, item -> "eds-$rowIndex-${item.mediaType}-${item.id}-$itemIdx" }
                        ) { itemIdx, item ->
                            val detailed = vm.hoverDetailsFor(item)
                            val mod = Modifier.tvLazyRowItem(
                                controller = rowCtrl,
                                index = itemIdx,
                                totalCount = row.items.size,
                                blockDown = rowIndex == rows.lastIndex,
                                onFocused = {
                                    activeRow = rowIndex
                                    focusedItem = item
                                    focusedRowTitle = row.title
                                    vm.prefetchHoverDetails(item)
                                    colController.centerItem(
                                        layoutIndex = rowIndex,
                                        isTopItem = rowIndex == 0,
                                        isBottomItem = rowIndex == rows.lastIndex,
                                        scope = scope
                                    )
                                    if (itemIdx >= row.items.size - 5 && vm.rowHasMore(row)) {
                                        vm.loadMoreRow(row)
                                    }
                                }
                            )
                            if (isWideRow) {
                                SpotlightLandscapeCard(
                                    item = detailed,
                                    imageUrl = vm.api.imageUrl(
                                        detailed.backdropPath ?: item.backdropPath ?: item.posterPath,
                                        ArtworkSize.backdrop(wideCardWidth, artDensity)
                                    ),
                                    width = wideCardWidth,
                                    cornerRadius = cornerRadius,
                                    focusRequester = rowCtrl.requesterFor(itemIdx),
                                    modifier = mod,
                                    onClick = { onOpenItem(item, row.id) },
                                    onLongClick = { onItemMenu(item) }
                                )
                            } else {
                                PosterCard(
                                    item = detailed,
                                    imageUrl = vm.api.imageUrl(
                                        item.posterPath,
                                        ArtworkSize.poster(posterCardWidth, artDensity)
                                    ),
                                    width = posterCardWidth,
                                    subtitleOverride = if (row.type == "local-progress") {
                                        continueWatchingSubtitle(detailed)
                                    } else null,
                                    showProgress = row.type == "local-progress",
                                    downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                                    page = CoverPage.Home,
                                    focusRequester = rowCtrl.requesterFor(itemIdx),
                                    modifier = mod,
                                    onClick = { onOpenItem(item, row.id) },
                                    onLongClick = { onItemMenu(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- Shared Home Helpers */

@Composable
private fun HomeVerticalShelvesList(
    rows: List<RowDto>,
    vm: AppViewModel,
    downloadedIds: Set<String>,
    colState: LazyListState,
    colController: TvLazyColumnController,
    rowControllers: List<TvLazyRowController>,
    metrics: TvDesignMetricsDto,
    onRowFocused: (Int, MediaItemDto) -> Unit,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density
    val screenPadH = metrics.safeScreenPaddingH.dp
    val cardGap = metrics.safeCardGap.dp.coerceAtLeast(6.dp)
    val sectionGap = metrics.safeSectionSpacing.dp.coerceAtLeast(6.dp)
    val posterWidth = (104f * metrics.safeCardScale).dp.coerceIn(72.dp, 168.dp)

    LazyColumn(
        state = colState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(sectionGap)
    ) {
        itemsIndexed(rows, key = { idx, r -> "home-row-${r.id}:$idx" }) { rowIndex, row ->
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
                        text = row.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (row.count > 0) CountPill(text = "${row.count}")
                }
                Spacer(Modifier.height(6.dp))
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
                                        onNavigateUp()
                                    } else {
                                        val prev = rowIndex - 1
                                        colController.centerItem(prev, prev == 0, false, scope)
                                        rowControllers[prev].focusRemembered(scope, rows[prev].items.size)
                                    }
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (rowIndex < rows.lastIndex) {
                                        val next = rowIndex + 1
                                        colController.centerItem(next, false, next == rows.lastIndex, scope)
                                        rowControllers[next].focusRemembered(scope, rows[next].items.size)
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                ) {
                    itemsIndexed(
                        row.items,
                        key = { itemIdx, item -> "hr-$rowIndex-${item.mediaType}-${item.id}-$itemIdx" }
                    ) { itemIdx, item ->
                        val detailed = vm.hoverDetailsFor(item)
                        PosterCard(
                            item = detailed,
                            imageUrl = vm.api.imageUrl(
                                item.posterPath,
                                ArtworkSize.poster(posterWidth, artDensity)
                            ),
                            width = posterWidth,
                            subtitleOverride = if (row.type == "local-progress") {
                                continueWatchingSubtitle(detailed)
                            } else null,
                            showProgress = row.type == "local-progress",
                            downloaded = "${item.mediaType}:${item.tmdbId.takeIf { it > 0 } ?: item.id}" in downloadedIds,
                            page = CoverPage.Home,
                            focusRequester = rowCtrl.requesterFor(itemIdx),
                            modifier = Modifier.tvLazyRowItem(
                                controller = rowCtrl,
                                index = itemIdx,
                                totalCount = row.items.size,
                                blockDown = rowIndex == rows.lastIndex,
                                onFocused = {
                                    onRowFocused(rowIndex, item)
                                    vm.prefetchHoverDetails(item)
                                    colController.centerItem(
                                        layoutIndex = rowIndex,
                                        isTopItem = rowIndex == 0,
                                        isBottomItem = rowIndex == rows.lastIndex,
                                        scope = scope
                                    )
                                    if (itemIdx >= row.items.size - 5 && vm.rowHasMore(row)) {
                                        vm.loadMoreRow(row)
                                    }
                                }
                            ),
                            onClick = { onOpenItem(item, row.id) },
                            onLongClick = { onItemMenu(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroLogoOrTitle(
    item: MediaItemDto,
    vm: AppViewModel,
    logoHeight: Dp,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    val density = LocalDensity.current
    val (logoW, logoH) = remember(density) { logoDrawSize(density.density) }
    val titleId = item.tmdbId.takeIf { it > 0 } ?: item.id
    var logoUrl by remember(item.mediaType, titleId, item.logoPath) {
        mutableStateOf(vm.cachedTitleLogoUrl(item.mediaType, titleId, item.logoPath))
    }
    LaunchedEffect(item.mediaType, titleId, item.logoPath) {
        if (logoUrl == null) {
            logoUrl = vm.titleLogoUrl(item.mediaType, titleId)
        }
    }

    val logo = logoUrl
    val cached = LogoBitmapCache.get(logo)
    when {
        logo != null && cached != null -> Image(
            bitmap = cached,
            contentDescription = item.resolvedTitle,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = Modifier.heightIn(max = logoHeight).widthIn(max = 380.dp)
        )
        logo != null -> AsyncImage(
            model = rememberArtworkRequest(logo, logoW, logoH, Scale.FIT),
            contentDescription = item.resolvedTitle,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = Modifier.heightIn(max = logoHeight).widthIn(max = 380.dp),
            onSuccess = { LogoBitmapCache.putDrawable(logo, it.result.drawable) },
            onError = { if (logoUrl == logo) logoUrl = null }
        )
        else -> Text(
            text = item.resolvedTitle,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = fontSize,
                fontWeight = FontWeight.Black
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CompactFactsLine(item: MediaItemDto) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (item.voteAverage > 0) {
            Text(
                text = "★ ${String.format("%.1f", item.voteAverage)}",
                color = MediaHubColors.Success,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        val facts = buildList {
            if (item.year.isNotEmpty()) add(item.year)
            if (item.mediaType == "tv") {
                item.numberOfSeasons.takeIf { it > 0 }?.let {
                    add("$it season${if (it > 1) "s" else ""}")
                }
            } else {
                item.runtime.takeIf { it > 0 }?.let { add(formatRuntimeMinutes(it)) }
            }
            addAll(item.homeGenreNames())
        }
        if (facts.isNotEmpty()) {
            Text(
                text = facts.joinToString("  ·  "),
                color = MediaHubColors.TextPrimary.copy(alpha = 0.86f),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (item.contentRating.isNotBlank()) TvMaturityTag(item.contentRating)
    }
}

@Composable
private fun SpotlightLandscapeCard(
    item: MediaItemDto,
    imageUrl: String?,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    width: Dp = 268.dp,
    cornerRadius: Dp = TvDimens.Radius,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "spotlightScale"
    )
    val ringColor = animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusRing else MediaHubColors.Border,
        animationSpec = tween(Motion.FastMs),
        label = "spotlightRing"
    )
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .width(width)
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
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onLongClick = onLongClick,
                onClick = onClick
            )
    ) {
        if (imageUrl != null) {
            AsyncImage(
                model = rememberArtworkRequest(imageUrl, StillTargetWidth, StillTargetHeight),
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
                        0.3f to Color.Transparent,
                        1f to MediaHubColors.Background.copy(alpha = 0.92f)
                    )
                )
        )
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
            val meta = buildList {
                if (item.year.isNotBlank()) add(item.year)
                if (item.voteAverage > 0) add("★ ${String.format("%.1f", item.voteAverage)}")
            }.joinToString("  ·  ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun Modifier.onFocusChangedIfFocused(onFocused: () -> Unit): Modifier =
    this.onFocusChanged { if (it.isFocused) onFocused() }
