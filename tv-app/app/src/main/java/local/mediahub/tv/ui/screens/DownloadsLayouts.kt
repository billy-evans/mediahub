package local.mediahub.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.core.DownloadEpisodeFileDto
import local.mediahub.tv.core.DownloadTechSpecsDto
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.LocalFocusGate
import local.mediahub.tv.ui.components.PosterCard
import local.mediahub.tv.ui.components.PosterTargetHeight
import local.mediahub.tv.ui.components.PosterTargetWidth
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.StillTargetHeight
import local.mediahub.tv.ui.components.StillTargetWidth
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.TvLazyColumnController
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.clipToShape
import local.mediahub.tv.ui.components.rememberArtworkRequest
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyGridController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.rememberTvVerticalScrollController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.components.tvVerticalScrollItem
import local.mediahub.tv.ui.components.tvVerticalScrollViewport
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/* ----------------------------------------------------------- Shared State & Callbacks */

@Stable
internal class DownloadsActionCallbacks(
    val vm: AppViewModel,
    val imageUrlFor: (MediaItemDto) -> String?,
    val backdropUrlFor: (MediaItemDto) -> String?,
    val onPlayItem: (MediaItemDto, DownloadEpisodeFileDto?) -> Unit,
    val onOpenDetail: (MediaItemDto) -> Unit,
    val onTogglePermanent: (MediaItemDto) -> Unit,
    val onRequestDelete: (MediaItemDto) -> Unit,
    val onBlockedDeleteNotice: () -> Unit,
    val onItemMenu: (MediaItemDto) -> Unit,
    val isPinBusy: (MediaItemDto) -> Boolean,
    val onNavigateUp: () -> Unit
)

internal fun downloadItemKey(item: MediaItemDto): String {
    val hash = itemInfoHash(item)
    return if (hash.isNotBlank()) hash else "${item.mediaType}:${item.tmdbId}:${item.id}:${item.resolvedTitle}"
}

@Stable
internal class EpisodeSpecState(
    private val vm: AppViewModel,
    private val scope: CoroutineScope
) {
    private val selectedByItem = mutableStateMapOf<String, DownloadEpisodeFileDto>()
    private val probedSpecs = mutableStateMapOf<String, DownloadTechSpecsDto>()
    private val loadingByEp = mutableStateMapOf<String, Boolean>()

    private fun epCacheKey(infoHash: String, season: Int, episode: Int): String =
        "${infoHash.lowercase()}:$season:$episode"

    fun activeEpisodeFor(item: MediaItemDto): DownloadEpisodeFileDto? {
        val episodes = item.downloadMeta?.episodes.orEmpty()
        if (episodes.isEmpty()) return null
        val saved = selectedByItem[downloadItemKey(item)]
        return saved?.let { sel ->
            episodes.firstOrNull { it.season == sel.season && it.episode == sel.episode }
        } ?: episodes.firstOrNull()
    }

    fun activeSpecsFor(item: MediaItemDto): DownloadTechSpecsDto? {
        val ep = activeEpisodeFor(item)
        if (ep != null) {
            ep.specs?.let { return it }
            val hash = itemInfoHash(item)
            if (hash.isNotBlank()) {
                probedSpecs[epCacheKey(hash, ep.season, ep.episode)]?.let { return it }
            }
        }
        return item.downloadMeta?.specs
    }

    fun isProbing(item: MediaItemDto): Boolean {
        val ep = activeEpisodeFor(item) ?: return false
        val hash = itemInfoHash(item)
        if (hash.isBlank()) return false
        return loadingByEp[epCacheKey(hash, ep.season, ep.episode)] == true
    }

    fun selectEpisode(item: MediaItemDto, ep: DownloadEpisodeFileDto) {
        selectedByItem[downloadItemKey(item)] = ep
        if (ep.specs != null) return
        val hash = itemInfoHash(item)
        if (hash.isBlank()) return
        val cacheKey = epCacheKey(hash, ep.season, ep.episode)
        if (probedSpecs.containsKey(cacheKey) || loadingByEp[cacheKey] == true) return
        loadingByEp[cacheKey] = true
        scope.launch {
            try {
                val response = vm.loadDownloadEpisodeSpecs(hash, ep.season, ep.episode)
                probedSpecs[cacheKey] = response.specs
            } catch (_: Exception) {
                // Keep primary torrent specs as clean fallback if ffprobe is busy.
            } finally {
                loadingByEp.remove(cacheKey)
            }
        }
    }
}

@Composable
internal fun rememberEpisodeSpecState(vm: AppViewModel): EpisodeSpecState {
    val scope = rememberCoroutineScope()
    return remember(vm) { EpisodeSpecState(vm, scope) }
}

private enum class DownloadsGridEdge { Stay, EdgeLeft, EdgeUp }

private sealed class DownloadsGridMove {
    data class MoveTo(val index: Int) : DownloadsGridMove()
    data class Edge(val edge: DownloadsGridEdge) : DownloadsGridMove()
}

private fun resolveDownloadsGridMove(
    currentIndex: Int,
    itemCount: Int,
    columns: Int,
    key: Key
): DownloadsGridMove? {
    if (itemCount <= 0 || columns <= 0) return null
    val here = currentIndex.coerceIn(0, itemCount - 1)
    val lastIndex = itemCount - 1
    val row = here / columns
    val col = here % columns
    val lastRow = lastIndex / columns

    return when (key) {
        Key.DirectionLeft -> if (col == 0) {
            DownloadsGridMove.Edge(DownloadsGridEdge.EdgeLeft)
        } else {
            DownloadsGridMove.MoveTo(here - 1)
        }
        Key.DirectionRight -> if (col == columns - 1 || here >= lastIndex) {
            DownloadsGridMove.Edge(DownloadsGridEdge.Stay)
        } else {
            DownloadsGridMove.MoveTo(here + 1)
        }
        Key.DirectionUp -> if (row == 0) {
            DownloadsGridMove.Edge(DownloadsGridEdge.EdgeUp)
        } else {
            DownloadsGridMove.MoveTo(here - columns)
        }
        Key.DirectionDown -> if (row >= lastRow) {
            DownloadsGridMove.Edge(DownloadsGridEdge.Stay)
        } else {
            DownloadsGridMove.MoveTo((here + columns).coerceAtMost(lastIndex))
        }
        else -> null
    }
}

/* ----------------------------------------------------------- Shared Inspector Body */

@Composable
internal fun DownloadFullInspectorBody(
    item: MediaItemDto,
    episodeState: EpisodeSpecState,
    actions: DownloadsActionCallbacks,
    modifier: Modifier = Modifier,
    compactSpecs: Boolean = false,
    showOverview: Boolean = false,
    episodeHorizontalPadding: Dp = 0.dp,
    playFocusRequester: FocusRequester = remember { FocusRequester() },
    episodeRowController: TvLazyRowController = rememberTvLazyRowController(rememberLazyListState()),
    blockUp: Boolean = false,
    blockDown: Boolean = false,
    onNavigateUp: (() -> Unit)? = null,
    onNavigateDown: (() -> Unit)? = null,
    onNavigateLeftAtStart: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val meta = item.downloadMeta
    val episodes = meta?.episodes.orEmpty()
    val hasPack = episodes.size > 1
    val activeEp = episodeState.activeEpisodeFor(item)
    val activeSpecs = episodeState.activeSpecsFor(item)
    val probing = episodeState.isProbing(item)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compactSpecs) 8.dp else 11.dp)
    ) {
        if (showOverview && item.overview.isNotBlank()) {
            Text(
                text = item.overview,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (compactSpecs) 2 else 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        DownloadTechSpecSheet(
            item = item,
            activeEpisode = activeEp,
            activeSpecs = activeSpecs,
            loadingSpecs = probing,
            compact = compactSpecs
        )

        if (hasPack) {
            EpisodePackSection(
                episodes = episodes,
                selectedEpisode = activeEp,
                onSelectEpisode = { ep -> episodeState.selectEpisode(item, ep) },
                onPlayEpisode = { ep -> actions.onPlayItem(item, ep) },
                rowController = episodeRowController,
                horizontalContentPadding = episodeHorizontalPadding,
                blockUp = blockUp && onNavigateUp == null,
                blockDown = false,
                onNavigateUp = onNavigateUp,
                onNavigateDown = { runCatching { playFocusRequester.requestFocus() } },
                onNavigateLeftAtStart = onNavigateLeftAtStart
            )
        }

        DownloadActionRow(
            item = item,
            selectedEpisode = activeEp,
            playFocusRequester = playFocusRequester,
            pinBusy = actions.isPinBusy(item),
            blockUp = !hasPack && blockUp && onNavigateUp == null,
            blockDown = blockDown && onNavigateDown == null,
            onNavigateUp = {
                if (hasPack) {
                    episodeRowController.focusRemembered(scope, episodes.size)
                } else {
                    onNavigateUp?.invoke()
                }
            },
            onNavigateDown = onNavigateDown,
            onNavigateLeftAtStart = onNavigateLeftAtStart,
            onPlay = { actions.onPlayItem(item, activeEp) },
            onOpenDetail = { actions.onOpenDetail(item) },
            onTogglePermanent = { actions.onTogglePermanent(item) },
            onRequestDelete = { actions.onRequestDelete(item) },
            onBlockedDeleteNotice = actions.onBlockedDeleteNotice
        )
    }
}

/* ----------------------------------------------------------- Layout 1: accordion-expand */

@Composable
internal fun AccordionExpandDownloadsLayout(
    items: List<MediaItemDto>,
    focusTick: Int,
    actions: DownloadsActionCallbacks
) {
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val episodeState = rememberEpisodeSpecState(actions.vm)
    var expandedKey by remember { mutableStateOf<String?>(null) }

    val expandedPlayRequesters = remember { mutableMapOf<String, FocusRequester>() }
    fun playRequesterFor(key: String): FocusRequester =
        expandedPlayRequesters.getOrPut(key) { FocusRequester() }

    val expandedEpisodeControllers = remember { mutableMapOf<String, TvLazyRowController>() }

    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) {
            listController.focusRemembered(scope)
        }
    }
    RequestFocusOnAppear(listController.requesterFor(0), key = "acc-${items.isNotEmpty()}")

    val expandedIdx = expandedKey?.let { ek -> items.indexOfFirst { downloadItemKey(it) == ek } } ?: -1
    BackHandler(enabled = expandedIdx >= 0) {
        expandedKey = null
        listController.focusRemembered(scope, overrideIndex = expandedIdx.coerceAtLeast(0))
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvDimens.ScreenPaddingH,
            end = TvDimens.ScreenPaddingH,
            top = 6.dp,
            bottom = 52.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(items, key = { index, item -> "${downloadItemKey(item)}:$index" }) { index, item ->
            val key = downloadItemKey(item)
            val isExpanded = expandedKey == key
            val meta = item.downloadMeta
            val specs = meta?.specs
            val episodes = meta?.episodes.orEmpty()
            val hasPack = episodes.size > 1
            val epListState = rememberLazyListState()
            val epController = remember(key) { TvLazyRowController(epListState) }
            expandedEpisodeControllers[key] = epController
            val playReq = playRequesterFor(key)
            var rowFocused by remember { mutableStateOf(false) }

            val shape = RoundedCornerShape(TvDimens.RadiusLarge)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(MediaHubColors.Surface)
                    .border(
                        width = if (rowFocused || isExpanded) 1.5.dp else 1.dp,
                        color = when {
                            rowFocused -> MediaHubColors.FocusFill
                            isExpanded -> MediaHubColors.Accent.copy(alpha = 0.6f)
                            else -> MediaHubColors.Border
                        },
                        shape = shape
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (rowFocused) MediaHubColors.FocusFill else MediaHubColors.Surface)
                        .blockDpadEdges(
                            left = true,
                            right = true,
                            down = index == items.lastIndex && !isExpanded
                        )
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    if (index == 0) {
                                        actions.onNavigateUp()
                                        true
                                    } else {
                                        val prevItem = items[index - 1]
                                        val prevKey = downloadItemKey(prevItem)
                                        if (expandedKey == prevKey) {
                                            runCatching { playRequesterFor(prevKey).requestFocus() }
                                        } else {
                                            listController.focusRemembered(scope, overrideIndex = index - 1)
                                        }
                                        true
                                    }
                                }
                                Key.DirectionDown -> {
                                    if (isExpanded) {
                                        if (hasPack) {
                                            epController.focusRemembered(scope, episodes.size)
                                        } else {
                                            runCatching { playReq.requestFocus() }
                                        }
                                        true
                                    } else if (index < items.lastIndex) {
                                        listController.focusRemembered(scope, overrideIndex = index + 1)
                                        true
                                    } else {
                                        true
                                    }
                                }
                                else -> false
                            }
                        }
                        .tvClickable(
                            focusRequester = listController.requesterFor(index),
                            onFocusChanged = { focused ->
                                rowFocused = focused
                                if (focused) {
                                    listController.noteFocused(
                                        layoutIndex = index,
                                        isTopItem = index == 0,
                                        isBottomItem = index == items.lastIndex && !isExpanded,
                                        scope = scope
                                    )
                                }
                            },
                            onLongClick = { actions.onItemMenu(item) },
                            onClick = {
                                expandedKey = if (isExpanded) null else key
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ThumbPoster(
                        url = actions.imageUrlFor(item),
                        title = item.resolvedTitle,
                        width = 48.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = item.resolvedTitle,
                                color = if (rowFocused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (item.year.isNotBlank()) {
                                Text(
                                    text = item.year,
                                    color = if (rowFocused) MediaHubColors.ElevatedHigh else MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            if (meta?.isPermanent == true) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = "Pinned Permanent",
                                    tint = if (rowFocused) MediaHubColors.Background else MediaHubColors.LocalBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CompactRowBadges(item = item, specs = specs, rowFocused = rowFocused)
                        }
                    }
                    Text(
                        text = if (isExpanded) "Inspecting" else "OK to inspect",
                        color = if (rowFocused) MediaHubColors.ElevatedHigh else MediaHubColors.TextDim,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = if (rowFocused) MediaHubColors.Background else MediaHubColors.TextMuted
                    )
                }

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MediaHubColors.Surface)
                            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(0.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        DownloadFullInspectorBody(
                            item = item,
                            episodeState = episodeState,
                            actions = actions,
                            playFocusRequester = playReq,
                            episodeRowController = epController,
                            blockDown = index == items.lastIndex,
                            onNavigateUp = { listController.focusRemembered(scope, overrideIndex = index) },
                            onNavigateDown = if (index < items.lastIndex) {
                                { listController.focusRemembered(scope, overrideIndex = index + 1) }
                            } else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThumbPoster(
    url: String?,
    title: String,
    width: Dp
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(TvDimens.PosterAspect)
            .clipToShape(shape)
            .background(MediaHubColors.Elevated)
            .border(1.dp, MediaHubColors.Border, shape),
        contentAlignment = Alignment.Center
    ) {
        if (url != null) {
            AsyncImage(
                model = rememberArtworkRequest(url, PosterTargetWidth, PosterTargetHeight),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = title.take(1).uppercase(),
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
private fun CompactRowBadges(
    item: MediaItemDto,
    specs: DownloadTechSpecsDto?,
    rowFocused: Boolean
) {
    val meta = item.downloadMeta
    val bg = if (rowFocused) MediaHubColors.Background.copy(alpha = 0.14f) else MediaHubColors.ElevatedHigh
    val fg = if (rowFocused) MediaHubColors.Background else MediaHubColors.TextPrimary
    val border = if (rowFocused) MediaHubColors.Background.copy(alpha = 0.25f) else MediaHubColors.Border

    shortResolutionTag(specs).takeIf { it.isNotBlank() }?.let {
        SpecBadge(text = it, background = bg, textColor = fg, borderColor = border)
    }
    specs?.dynamicRange?.takeIf { it.isNotBlank() && !it.equals("SDR", ignoreCase = true) }?.let {
        SpecBadge(text = it, background = bg, textColor = if (rowFocused) fg else MediaHubColors.Warning, borderColor = border)
    }
    specs?.videoCodec?.takeIf { it.isNotBlank() }?.let {
        SpecBadge(text = it, background = bg, textColor = fg, borderColor = border)
    }
    itemDisplaySizeBytes(item).takeIf { it > 0L }?.let {
        SpecBadge(text = formatStorageBytes(it), background = bg, textColor = fg, borderColor = border)
    }
    meta?.driveLabel?.takeIf { it.isNotBlank() }?.let {
        SpecBadge(text = it, background = bg, textColor = if (rowFocused) fg else MediaHubColors.TextMuted, borderColor = border)
    }
    if ((meta?.episodeCount ?: 0) > 1) {
        SpecBadge(text = "${meta?.episodeCount} eps", background = bg, textColor = if (rowFocused) fg else MediaHubColors.LocalBlue, borderColor = border)
    }
    if (meta?.isRemuxedMp4 == true) {
        SpecBadge(text = "MP4 Ready", background = bg, textColor = if (rowFocused) fg else MediaHubColors.Success, borderColor = border)
    }
}

/* ----------------------------------------------------------- Layout 2: poster-inline-drawer */

@Composable
internal fun PosterInlineDrawerDownloadsLayout(
    items: List<MediaItemDto>,
    focusTick: Int,
    actions: DownloadsActionCallbacks
) {
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val episodeState = rememberEpisodeSpecState(actions.vm)
    val posterRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    fun posterReq(index: Int): FocusRequester = posterRequesters.getOrPut(index) { FocusRequester() }
    var lastFocusedItemIndex by remember { mutableIntStateOf(0) }
    var expandedKey by remember { mutableStateOf<String?>(null) }
    val expandedItemIndex = expandedKey?.let { ek -> items.indexOfFirst { downloadItemKey(it) == ek } } ?: -1
    val drawerPlayFocus = remember { FocusRequester() }
    val drawerEpListState = rememberLazyListState()
    val drawerEpController = rememberTvLazyRowController(drawerEpListState)

    fun focusPoster(targetIndex: Int, columns: Int) {
        if (items.isEmpty()) return
        val clamped = targetIndex.coerceIn(0, items.lastIndex)
        lastFocusedItemIndex = clamped
        val targetRow = clamped / columns
        val totalRows = (items.size + columns - 1) / columns
        val existing = posterRequesters[clamped]
        if (existing != null && runCatching { existing.requestFocus() }.isSuccess) {
            listController.noteFocused(targetRow, targetRow == 0, targetRow == totalRows - 1, scope)
            return
        }
        scope.launch {
            runCatching { listState.animateScrollToItem(targetRow, 0) }
            repeat(12) {
                if (runCatching { posterReq(clamped).requestFocus() }.isSuccess) {
                    listController.noteFocused(targetRow, targetRow == 0, targetRow == totalRows - 1, scope)
                    return@launch
                }
                delay(16)
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availWidth = (maxWidth - TvDimens.ScreenPaddingH * 2).coerceAtLeast(320.dp)
        val columns = ((availWidth + 14.dp) / 168.dp).toInt().coerceIn(4, 6)
        val gap = 14.dp
        val cardWidth = ((availWidth - gap * (columns - 1)) / columns).coerceIn(110.dp, 185.dp)
        val chunks = items.chunked(columns)
        val expandedRowIndex = if (expandedItemIndex in items.indices) expandedItemIndex / columns else -1

        LaunchedEffect(focusTick) {
            if (focusTick > 0 && items.isNotEmpty()) {
                focusPoster(lastFocusedItemIndex, columns)
            }
        }
        RequestFocusOnAppear(posterReq(0), key = "pid-${items.isNotEmpty()}")

        BackHandler(enabled = expandedItemIndex in items.indices) {
            val restoreIdx = expandedItemIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
            expandedKey = null
            focusPoster(restoreIdx, columns)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = TvDimens.ScreenPaddingH,
                end = TvDimens.ScreenPaddingH,
                top = 12.dp,
                bottom = 52.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(chunks, key = { rowIdx, _ -> "chunk-$rowIdx-${items.size}" }) { rowIdx, rowItems ->
                val isDrawerRow = expandedRowIndex == rowIdx
                val expandedItem = if (isDrawerRow) items.getOrNull(expandedItemIndex) else null

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        rowItems.forEachIndexed { colIdx, item ->
                            val itemIdx = rowIdx * columns + colIdx
                            val isSelectedForDrawer = expandedItemIndex == itemIdx
                            val subtitle = buildList {
                                shortResolutionTag(item.downloadMeta?.specs).takeIf { it.isNotBlank() }?.let { add(it) }
                                itemDisplaySizeBytes(item).takeIf { it > 0L }?.let { add(formatStorageBytes(it)) }
                            }.joinToString(" · ").ifBlank { null }

                            PosterCard(
                                item = item,
                                imageUrl = actions.imageUrlFor(item),
                                width = cardWidth,
                                subtitleOverride = subtitle,
                                page = CoverPage.Downloads,
                                focusRequester = posterReq(itemIdx),
                                modifier = Modifier
                                    .then(
                                        if (isSelectedForDrawer) {
                                            Modifier.border(
                                                2.dp,
                                                MediaHubColors.Accent,
                                                RoundedCornerShape(TvDimens.Radius)
                                            )
                                        } else Modifier
                                    )
                                    .blockDpadEdges(
                                        left = colIdx == 0,
                                        right = colIdx == rowItems.lastIndex,
                                        down = rowIdx == chunks.lastIndex && !isDrawerRow
                                    )
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            Key.DirectionUp -> {
                                                if (rowIdx == 0) {
                                                    actions.onNavigateUp()
                                                    true
                                                } else if (expandedRowIndex == rowIdx - 1) {
                                                    runCatching { drawerPlayFocus.requestFocus() }
                                                    true
                                                } else {
                                                    focusPoster((rowIdx - 1) * columns + colIdx, columns)
                                                    true
                                                }
                                            }
                                            Key.DirectionDown -> {
                                                if (isDrawerRow && expandedItem != null) {
                                                    val eps = expandedItem.downloadMeta?.episodes.orEmpty()
                                                    if (eps.size > 1) {
                                                        drawerEpController.focusRemembered(scope, eps.size)
                                                    } else {
                                                        runCatching { drawerPlayFocus.requestFocus() }
                                                    }
                                                    true
                                                } else if (rowIdx < chunks.lastIndex) {
                                                    val nextTarget = minOf((rowIdx + 1) * columns + colIdx, items.lastIndex)
                                                    focusPoster(nextTarget, columns)
                                                    true
                                                } else {
                                                    true
                                                }
                                            }
                                            else -> false
                                        }
                                    }
                                    .onFocusChanged { focus ->
                                        if (focus.isFocused) {
                                            lastFocusedItemIndex = itemIdx
                                            listController.noteFocused(
                                                layoutIndex = rowIdx,
                                                isTopItem = rowIdx == 0,
                                                isBottomItem = rowIdx == chunks.lastIndex && !isDrawerRow,
                                                scope = scope
                                            )
                                        }
                                    },
                                onClick = {
                                    val clickedKey = downloadItemKey(item)
                                    expandedKey = if (expandedKey == clickedKey) null else clickedKey
                                },
                                onLongClick = { actions.onItemMenu(item) }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = isDrawerRow && expandedItem != null,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        if (expandedItem != null) {
                            CinemaPanel(
                                cornerRadius = TvDimens.RadiusLarge,
                                highlighted = true,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = expandedItem.resolvedTitle +
                                                (expandedItem.year.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
                                            color = MediaHubColors.TextPrimary,
                                            style = MaterialTheme.typography.headlineMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Back to collapse",
                                            color = MediaHubColors.TextDim,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    DownloadFullInspectorBody(
                                        item = expandedItem,
                                        episodeState = episodeState,
                                        actions = actions,
                                        showOverview = true,
                                        playFocusRequester = drawerPlayFocus,
                                        episodeRowController = drawerEpController,
                                        blockDown = rowIdx == chunks.lastIndex,
                                        onNavigateUp = { focusPoster(expandedItemIndex, columns) },
                                        onNavigateDown = if (rowIdx < chunks.lastIndex) {
                                            {
                                                val col = expandedItemIndex % columns
                                                val nextTarget = minOf((rowIdx + 1) * columns + col, items.lastIndex)
                                                focusPoster(nextTarget, columns)
                                            }
                                        } else null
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

/* ----------------------------------------------------------- Layout 3: split-inspector */

@Composable
internal fun SplitInspectorDownloadsLayout(
    items: List<MediaItemDto>,
    focusTick: Int,
    actions: DownloadsActionCallbacks
) {
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val episodeState = rememberEpisodeSpecState(actions.vm)
    var activeKey by remember { mutableStateOf(items.firstOrNull()?.let(::downloadItemKey)) }
    val activeItem = items.firstOrNull { downloadItemKey(it) == activeKey } ?: items.firstOrNull()
    val rightPlayFocus = remember { FocusRequester() }
    val rightEpListState = rememberLazyListState()
    val rightEpController = rememberTvLazyRowController(rightEpListState)
    val rightScrollState = rememberScrollState()
    val rightScrollController = rememberTvVerticalScrollController(rightScrollState)
    var inRightPane by remember { mutableStateOf(false) }

    LaunchedEffect(items) {
        if (items.isNotEmpty() && items.none { downloadItemKey(it) == activeKey }) {
            activeKey = downloadItemKey(items.first())
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) {
            listController.focusRemembered(scope)
        }
    }
    RequestFocusOnAppear(listController.requesterFor(0), key = "split-${items.isNotEmpty()}")

    BackHandler(enabled = inRightPane) {
        inRightPane = false
        listController.focusRemembered(scope)
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = TvDimens.ScreenPaddingH, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Left 40% master list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(0.40f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            itemsIndexed(items, key = { index, item -> "${downloadItemKey(item)}:$index" }) { index, item ->
                val key = downloadItemKey(item)
                val isSelected = activeItem != null && downloadItemKey(activeItem) == key
                var focused by remember { mutableStateOf(false) }
                val meta = item.downloadMeta
                val shape = RoundedCornerShape(TvDimens.Radius)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(
                            when {
                                focused -> MediaHubColors.FocusFill
                                isSelected -> MediaHubColors.ElevatedHigh
                                else -> MediaHubColors.Surface
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                focused -> MediaHubColors.FocusFill
                                isSelected -> MediaHubColors.Accent.copy(alpha = 0.6f)
                                else -> MediaHubColors.Border
                            },
                            shape
                        )
                        .blockDpadEdges(left = true, down = index == items.lastIndex)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    if (index == 0) {
                                        actions.onNavigateUp()
                                        true
                                    } else {
                                        listController.focusRemembered(scope, overrideIndex = index - 1)
                                        true
                                    }
                                }
                                Key.DirectionDown -> {
                                    if (index < items.lastIndex) {
                                        listController.focusRemembered(scope, overrideIndex = index + 1)
                                    }
                                    true
                                }
                                Key.DirectionRight -> {
                                    val eps = meta?.episodes.orEmpty()
                                    inRightPane = true
                                    if (eps.size > 1) {
                                        rightEpController.focusRemembered(scope, eps.size)
                                    } else {
                                        runCatching { rightPlayFocus.requestFocus() }
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                        .tvClickable(
                            focusRequester = listController.requesterFor(index),
                            onFocusChanged = { isFocused ->
                                focused = isFocused
                                if (isFocused) {
                                    inRightPane = false
                                    activeKey = key
                                    listController.noteFocused(index, index == 0, index == items.lastIndex, scope)
                                }
                            },
                            onLongClick = { actions.onItemMenu(item) },
                            onClick = {
                                activeKey = key
                                inRightPane = true
                                runCatching { rightPlayFocus.requestFocus() }
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ThumbPoster(url = actions.imageUrlFor(item), title = item.resolvedTitle, width = 38.dp)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.resolvedTitle,
                                color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (meta?.isPermanent == true) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = "Pinned",
                                    tint = if (focused) MediaHubColors.Background else MediaHubColors.LocalBlue,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        val sub = listOfNotNull(
                            shortResolutionTag(meta?.specs).takeIf { it.isNotBlank() },
                            itemDisplaySizeBytes(item).takeIf { it > 0L }?.let { formatStorageBytes(it) },
                            meta?.driveLabel?.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                color = if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Right 60% live technical dossier
        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .weight(0.60f)
                .fillMaxHeight()
                .padding(bottom = 16.dp)
        ) {
            if (activeItem != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .tvVerticalScrollViewport(rightScrollController)
                        .verticalScroll(rightScrollState)
                        .onFocusChanged { if (it.hasFocus) inRightPane = true }
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(136.dp)
                                .aspectRatio(TvDimens.StillAspect)
                                .clipToShape(RoundedCornerShape(8.dp))
                                .background(MediaHubColors.Elevated)
                        ) {
                            AsyncImage(
                                model = rememberArtworkRequest(
                                    actions.backdropUrlFor(activeItem) ?: actions.imageUrlFor(activeItem),
                                    StillTargetWidth,
                                    StillTargetHeight
                                ),
                                contentDescription = activeItem.resolvedTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeItem.resolvedTitle,
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.headlineMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val metaLine = listOfNotNull(
                                activeItem.year.takeIf { it.isNotBlank() },
                                if (activeItem.mediaType == "tv") "Series" else "Film",
                                activeItem.downloadMeta?.driveLabel?.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }

                    DownloadFullInspectorBody(
                        item = activeItem,
                        episodeState = episodeState,
                        actions = actions,
                        compactSpecs = true,
                        showOverview = true,
                        playFocusRequester = rightPlayFocus,
                        episodeRowController = rightEpController,
                        blockUp = true,
                        blockDown = true,
                        onNavigateUp = { actions.onNavigateUp() },
                        onNavigateLeftAtStart = {
                            inRightPane = false
                            listController.focusRemembered(scope)
                        },
                        modifier = Modifier.tvVerticalScrollItem(
                            controller = rightScrollController,
                            isTopItem = true,
                            isBottomItem = true
                        )
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- Layout 4: cinematic-banners */

@Composable
internal fun CinematicBannersDownloadsLayout(
    items: List<MediaItemDto>,
    focusTick: Int,
    actions: DownloadsActionCallbacks
) {
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val episodeState = rememberEpisodeSpecState(actions.vm)
    var expandedKey by remember { mutableStateOf<String?>(null) }
    val playRequesters = remember { mutableMapOf<String, FocusRequester>() }
    fun playReq(key: String): FocusRequester = playRequesters.getOrPut(key) { FocusRequester() }

    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) listController.focusRemembered(scope)
    }
    RequestFocusOnAppear(listController.requesterFor(0), key = "cb-${items.isNotEmpty()}")

    val expandedIdx = expandedKey?.let { ek -> items.indexOfFirst { downloadItemKey(it) == ek } } ?: -1
    BackHandler(enabled = expandedIdx >= 0) {
        expandedKey = null
        listController.focusRemembered(scope, overrideIndex = expandedIdx.coerceAtLeast(0))
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvDimens.ScreenPaddingH,
            end = TvDimens.ScreenPaddingH,
            top = 8.dp,
            bottom = 52.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(items, key = { index, item -> "${downloadItemKey(item)}:$index" }) { index, item ->
            val key = downloadItemKey(item)
            val isExpanded = expandedKey == key
            val meta = item.downloadMeta
            val specs = meta?.specs
            val episodes = meta?.episodes.orEmpty()
            val hasPack = episodes.size > 1
            val epListState = rememberLazyListState()
            val epController = remember(key) { TvLazyRowController(epListState) }
            val pReq = playReq(key)
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(TvDimens.RadiusLarge)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(MediaHubColors.Surface)
                    .border(
                        width = if (focused) 2.dp else 1.dp,
                        color = when {
                            focused -> MediaHubColors.FocusFill
                            isExpanded -> MediaHubColors.Accent.copy(alpha = 0.6f)
                            else -> MediaHubColors.Border
                        },
                        shape = shape
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .blockDpadEdges(
                            left = true,
                            right = true,
                            down = index == items.lastIndex && !isExpanded
                        )
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    if (index == 0) {
                                        actions.onNavigateUp()
                                    } else {
                                        val prevKey = downloadItemKey(items[index - 1])
                                        if (expandedKey == prevKey) {
                                            runCatching { playReq(prevKey).requestFocus() }
                                        } else {
                                            listController.focusRemembered(scope, overrideIndex = index - 1)
                                        }
                                    }
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (isExpanded) {
                                        if (hasPack) epController.focusRemembered(scope, episodes.size)
                                        else runCatching { pReq.requestFocus() }
                                    } else if (index < items.lastIndex) {
                                        listController.focusRemembered(scope, overrideIndex = index + 1)
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                        .tvClickable(
                            focusRequester = listController.requesterFor(index),
                            onFocusChanged = { nowFocused ->
                                focused = nowFocused
                                if (nowFocused) {
                                    listController.noteFocused(
                                        layoutIndex = index,
                                        isTopItem = index == 0,
                                        isBottomItem = index == items.lastIndex && !isExpanded,
                                        scope = scope
                                    )
                                }
                            },
                            onLongClick = { actions.onItemMenu(item) },
                            onClick = { expandedKey = if (isExpanded) null else key }
                        )
                ) {
                    AsyncImage(
                        model = rememberArtworkRequest(
                            actions.backdropUrlFor(item) ?: actions.imageUrlFor(item),
                            StillTargetWidth,
                            StillTargetHeight
                        ),
                        contentDescription = item.resolvedTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0f to MediaHubColors.Background.copy(alpha = 0.94f),
                                    0.58f to MediaHubColors.Background.copy(alpha = 0.72f),
                                    1f to MediaHubColors.Background.copy(alpha = 0.28f)
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.65f to MediaHubColors.Surface.copy(alpha = 0.55f),
                                    1f to MediaHubColors.Surface
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = item.resolvedTitle,
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.headlineMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (item.year.isNotBlank()) {
                                Text(
                                    text = item.year,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            if (meta?.isPermanent == true) {
                                SpecBadge(
                                    text = "Pinned",
                                    background = MediaHubColors.LocalBlue.copy(alpha = 0.25f),
                                    textColor = MediaHubColors.LocalBlue,
                                    borderColor = MediaHubColors.LocalBlue.copy(alpha = 0.6f)
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CompactRowBadges(item = item, specs = specs, rowFocused = false)
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = if (isExpanded) "Press OK to collapse" else "Press OK for specs & actions",
                                color = if (focused) MediaHubColors.TextPrimary else MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        DownloadFullInspectorBody(
                            item = item,
                            episodeState = episodeState,
                            actions = actions,
                            showOverview = true,
                            playFocusRequester = pReq,
                            episodeRowController = epController,
                            blockDown = index == items.lastIndex,
                            onNavigateUp = { listController.focusRemembered(scope, overrideIndex = index) },
                            onNavigateDown = if (index < items.lastIndex) {
                                { listController.focusRemembered(scope, overrideIndex = index + 1) }
                            } else null
                        )
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- Layout 5: grouped-rails */

private enum class DownloadGroupMode(val label: String) {
    Drive("Group by Drive"),
    Quality("Group by Quality")
}

private data class DownloadShelf(
    val id: String,
    val title: String,
    val items: List<MediaItemDto>
)

private fun buildGroupedShelves(
    items: List<MediaItemDto>,
    mode: DownloadGroupMode
): List<DownloadShelf> {
    return when (mode) {
        DownloadGroupMode.Drive -> {
            items.groupBy { it.downloadMeta?.driveLabel?.ifBlank { "Primary Drive" } ?: "Primary Drive" }
                .entries
                .map { (drive, list) ->
                    DownloadShelf(id = "drive:$drive", title = drive, items = list)
                }
        }
        DownloadGroupMode.Quality -> {
            val uhd = mutableListOf<MediaItemDto>()
            val fhd = mutableListOf<MediaItemDto>()
            val other = mutableListOf<MediaItemDto>()
            items.forEach { item ->
                val res = shortResolutionTag(item.downloadMeta?.specs)
                val h = item.downloadMeta?.specs?.height ?: 0
                when {
                    res.contains("4K", ignoreCase = true) || h >= 2000 -> uhd += item
                    res.contains("1080", ignoreCase = true) || h in 1000..1999 -> fhd += item
                    else -> other += item
                }
            }
            buildList {
                if (uhd.isNotEmpty()) add(DownloadShelf("q:4k", "4K UHD", uhd))
                if (fhd.isNotEmpty()) add(DownloadShelf("q:1080p", "1080p Full HD", fhd))
                if (other.isNotEmpty()) add(DownloadShelf("q:other", "720p & Other", other))
            }
        }
    }
}

@Composable
internal fun GroupedRailsDownloadsLayout(
    items: List<MediaItemDto>,
    focusTick: Int,
    actions: DownloadsActionCallbacks
) {
    var groupMode by remember { mutableStateOf(DownloadGroupMode.Drive) }
    val shelves = remember(items, groupMode) { buildGroupedShelves(items, groupMode) }
    val shelvesListState = rememberLazyListState()
    val shelvesController = rememberTvLazyColumnController(shelvesListState)
    val rowControllers = remember { mutableMapOf<String, TvLazyRowController>() }
    val chip0Focus = remember { FocusRequester() }
    val inspectorPlayFocus = remember { FocusRequester() }
    val inspectorEpListState = rememberLazyListState()
    val inspectorEpController = rememberTvLazyRowController(inspectorEpListState)
    val inspectorScrollState = rememberScrollState()
    val inspectorScrollController = rememberTvVerticalScrollController(inspectorScrollState)
    val episodeState = rememberEpisodeSpecState(actions.vm)
    val scope = rememberCoroutineScope()

    var activeShelfIndex by remember { mutableIntStateOf(0) }
    var focusedItem by remember { mutableStateOf(items.firstOrNull()) }
    var inInspector by remember { mutableStateOf(false) }

    LaunchedEffect(items) {
        if (focusedItem == null || items.none { downloadItemKey(it) == downloadItemKey(focusedItem!!) }) {
            focusedItem = items.firstOrNull()
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && shelves.isNotEmpty()) {
            val shelfIdx = activeShelfIndex.coerceIn(0, shelves.lastIndex)
            val shelf = shelves[shelfIdx]
            rowControllers[shelf.id]?.focusRemembered(scope, shelf.items.size)
                ?: runCatching { chip0Focus.requestFocus() }
        }
    }
    RequestFocusOnAppear(chip0Focus, key = "gr-init")

    BackHandler(enabled = inInspector) {
        inInspector = false
        val shelfIdx = activeShelfIndex.coerceIn(0, shelves.lastIndex.coerceAtLeast(0))
        val shelf = shelves.getOrNull(shelfIdx)
        if (shelf != null) {
            rowControllers[shelf.id]?.focusRemembered(scope, shelf.items.size)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Toggle chip bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvDimens.ScreenPaddingH),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DownloadGroupMode.entries.forEachIndexed { idx, mode ->
                TvChip(
                    text = mode.label,
                    selected = groupMode == mode,
                    focusRequester = if (idx == 0) chip0Focus else null,
                    modifier = Modifier
                        .strictRowEdges(idx, DownloadGroupMode.entries.size)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> {
                                    actions.onNavigateUp()
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (shelves.isNotEmpty()) {
                                        val sIdx = activeShelfIndex.coerceIn(0, shelves.lastIndex)
                                        val shelf = shelves[sIdx]
                                        rowControllers[shelf.id]?.focusRemembered(scope, shelf.items.size)
                                    }
                                    true
                                }
                                else -> false
                            }
                        },
                    onClick = { groupMode = mode }
                )
            }
        }

        // Grouped horizontal shelves
        LazyColumn(
            state = shelvesListState,
            modifier = Modifier
                .weight(0.50f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(shelves, key = { _, shelf -> shelf.id }) { shelfIdx, shelf ->
                val rowListState = remember(shelf.id) { androidx.compose.foundation.lazy.LazyListState() }
                val rowController = remember(shelf.id) { TvLazyRowController(rowListState) }
                rowControllers[shelf.id] = rowController

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${shelf.title} (${shelf.items.size})",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = TvDimens.ScreenPaddingH)
                    )
                    LazyRow(
                        state = rowListState,
                        contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionUp -> {
                                        if (shelfIdx == 0) {
                                            runCatching { chip0Focus.requestFocus() }
                                        } else {
                                            val prevIdx = shelfIdx - 1
                                            val prevShelf = shelves[prevIdx]
                                            shelvesController.centerItem(prevIdx, prevIdx == 0, false, scope)
                                            rowControllers[prevShelf.id]?.focusRemembered(scope, prevShelf.items.size)
                                        }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (shelfIdx < shelves.lastIndex) {
                                            val nextIdx = shelfIdx + 1
                                            val nextShelf = shelves[nextIdx]
                                            shelvesController.centerItem(
                                                nextIdx,
                                                false,
                                                nextIdx == shelves.lastIndex,
                                                scope
                                            )
                                            rowControllers[nextShelf.id]?.focusRemembered(scope, nextShelf.items.size)
                                        } else {
                                            inInspector = true
                                            val eps = focusedItem?.downloadMeta?.episodes.orEmpty()
                                            if (eps.size > 1) {
                                                inspectorEpController.focusRemembered(scope, eps.size)
                                            } else {
                                                runCatching { inspectorPlayFocus.requestFocus() }
                                            }
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            }
                    ) {
                        itemsIndexed(
                            items = shelf.items,
                            key = { itemIdx, it -> "${shelf.id}:${downloadItemKey(it)}:$itemIdx" }
                        ) { itemIdx, item ->
                            RailDownloadTile(
                                item = item,
                                imageUrl = actions.backdropUrlFor(item) ?: actions.imageUrlFor(item),
                                selected = focusedItem?.let { downloadItemKey(it) == downloadItemKey(item) } == true,
                                focusRequester = rowController.requesterFor(itemIdx),
                                modifier = Modifier.tvLazyRowItem(
                                    controller = rowController,
                                    index = itemIdx,
                                    totalCount = shelf.items.size,
                                    onFocused = {
                                        inInspector = false
                                        activeShelfIndex = shelfIdx
                                        focusedItem = item
                                        shelvesController.noteFocused(
                                            shelfIdx,
                                            shelfIdx == 0,
                                            shelfIdx == shelves.lastIndex,
                                            scope
                                        )
                                    }
                                ),
                                onClick = {
                                    focusedItem = item
                                    inInspector = true
                                    runCatching { inspectorPlayFocus.requestFocus() }
                                },
                                onLongClick = { actions.onItemMenu(item) }
                            )
                        }
                    }
                }
            }
        }

        // Live expandable inline inspector panel below
        val active = focusedItem
        if (active != null) {
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                highlighted = inInspector,
                modifier = Modifier
                    .weight(0.50f)
                    .fillMaxWidth()
                    .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, bottom = 14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .tvVerticalScrollViewport(inspectorScrollController)
                        .verticalScroll(inspectorScrollState)
                        .onFocusChanged { if (it.hasFocus) inInspector = true }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = active.resolvedTitle,
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (inInspector) "Back to shelves" else "OK or Down to inspect",
                            color = MediaHubColors.TextDim,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    DownloadFullInspectorBody(
                        item = active,
                        episodeState = episodeState,
                        actions = actions,
                        compactSpecs = true,
                        playFocusRequester = inspectorPlayFocus,
                        episodeRowController = inspectorEpController,
                        blockDown = true,
                        onNavigateUp = {
                            inInspector = false
                            val shelfIdx = activeShelfIndex.coerceIn(0, shelves.lastIndex.coerceAtLeast(0))
                            val shelf = shelves.getOrNull(shelfIdx)
                            if (shelf != null) {
                                rowControllers[shelf.id]?.focusRemembered(scope, shelf.items.size)
                            }
                        },
                        modifier = Modifier.tvVerticalScrollItem(
                            controller = inspectorScrollController,
                            isTopItem = true,
                            isBottomItem = true
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun RailDownloadTile(
    item: MediaItemDto,
    imageUrl: String?,
    selected: Boolean,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    val meta = item.downloadMeta
    val specs = meta?.specs

    Box(
        modifier = modifier
            .width(214.dp)
            .height(120.dp)
            .graphicsLayer {
                scaleX = if (focused) 1.05f else 1f
                scaleY = if (focused) 1.05f else 1f
                this.shape = shape
            }
            .clipToShape(shape)
            .background(MediaHubColors.Elevated)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> MediaHubColors.FocusFill
                    selected -> MediaHubColors.Accent.copy(alpha = 0.65f)
                    else -> MediaHubColors.Border
                },
                shape = shape
            )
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
                        0f to Color.Transparent,
                        0.45f to MediaHubColors.Background.copy(alpha = 0.45f),
                        1f to MediaHubColors.Background.copy(alpha = 0.94f)
                    )
                )
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            shortResolutionTag(specs).takeIf { it.isNotBlank() }?.let {
                SpecBadge(
                    text = it,
                    background = MediaHubColors.Background.copy(alpha = 0.78f),
                    textColor = MediaHubColors.TextPrimary
                )
            }
            if (meta?.isPermanent == true) {
                SpecBadge(
                    text = "PIN",
                    background = MediaHubColors.LocalBlue.copy(alpha = 0.8f),
                    textColor = MediaHubColors.TextPrimary
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Text(
                text = item.resolvedTitle,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = listOfNotNull(
                itemDisplaySizeBytes(item).takeIf { it > 0L }?.let { formatStorageBytes(it) },
                specs?.videoCodec?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1
                )
            }
        }
    }
}

/* ----------------------------------------------------------- Layout 6: technical-ledger */

@Composable
internal fun TechnicalLedgerDownloadsLayout(
    items: List<MediaItemDto>,
    focusTick: Int,
    actions: DownloadsActionCallbacks
) {
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val scope = rememberCoroutineScope()
    val episodeState = rememberEpisodeSpecState(actions.vm)
    var expandedKey by remember { mutableStateOf<String?>(null) }
    val playRequesters = remember { mutableMapOf<String, FocusRequester>() }
    fun playReq(key: String): FocusRequester = playRequesters.getOrPut(key) { FocusRequester() }

    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) listController.focusRemembered(scope)
    }
    RequestFocusOnAppear(listController.requesterFor(0), key = "tl-${items.isNotEmpty()}")

    val expandedIdx = expandedKey?.let { ek -> items.indexOfFirst { downloadItemKey(it) == ek } } ?: -1
    BackHandler(enabled = expandedIdx >= 0) {
        expandedKey = null
        listController.focusRemembered(scope, overrideIndex = expandedIdx.coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Table header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvDimens.ScreenPaddingH, vertical = 6.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MediaHubColors.Elevated)
                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(8.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LedgerHeaderCell("TITLE", Modifier.weight(2.2f))
            LedgerHeaderCell("RES / HDR", Modifier.weight(1.2f))
            LedgerHeaderCell("VIDEO / AUDIO", Modifier.weight(1.6f))
            LedgerHeaderCell("SIZE", Modifier.weight(0.75f))
            LedgerHeaderCell("DRIVE", Modifier.weight(1.0f))
            LedgerHeaderCell("STATUS", Modifier.weight(1.05f))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = TvDimens.ScreenPaddingH,
                end = TvDimens.ScreenPaddingH,
                top = 4.dp,
                bottom = 52.dp
            ),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            itemsIndexed(items, key = { index, item -> "${downloadItemKey(item)}:$index" }) { index, item ->
                val key = downloadItemKey(item)
                val isExpanded = expandedKey == key
                val meta = item.downloadMeta
                val specs = meta?.specs
                val episodes = meta?.episodes.orEmpty()
                val hasPack = episodes.size > 1
                val epListState = rememberLazyListState()
                val epController = remember(key) { TvLazyRowController(epListState) }
                val pReq = playReq(key)
                var focused by remember { mutableStateOf(false) }

                val resHdr = listOfNotNull(
                    shortResolutionTag(specs).takeIf { it.isNotBlank() },
                    specs?.dynamicRange?.takeIf { it.isNotBlank() }
                ).joinToString(" · ").ifBlank { "—" }

                val audioSummary = specs?.audioTracks?.firstOrNull()?.let { track ->
                    val ch = if (track.channels >= 8) "7.1" else if (track.channels >= 6) "5.1" else "${track.channels}ch"
                    listOf(track.codec, ch).filter { it.isNotBlank() }.joinToString(" ")
                }.orEmpty()
                val vidAud = listOf(specs?.videoCodec.orEmpty(), audioSummary)
                    .filter { it.isNotBlank() }
                    .joinToString(" / ")
                    .ifBlank { "—" }

                val sizeText = itemDisplaySizeBytes(item).takeIf { it > 0L }?.let { formatStorageBytes(it) } ?: "—"
                val driveText = meta?.driveLabel?.ifBlank { "Primary" } ?: "Primary"
                val statusText = buildList {
                    if (meta?.isPermanent == true) add("Pinned")
                    if (meta?.isRemuxedMp4 == true) add("MP4")
                    else if ((meta?.episodeCount ?: 0) > 1) add("${meta?.episodeCount} eps")
                    else add("Ready")
                }.joinToString(" · ")

                val shape = RoundedCornerShape(8.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(MediaHubColors.Surface)
                        .border(
                            1.dp,
                            when {
                                focused -> MediaHubColors.FocusFill
                                isExpanded -> MediaHubColors.Accent.copy(alpha = 0.6f)
                                else -> MediaHubColors.Border
                            },
                            shape
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
                            .blockDpadEdges(
                                left = true,
                                right = true,
                                down = index == items.lastIndex && !isExpanded
                            )
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionUp -> {
                                        if (index == 0) {
                                            actions.onNavigateUp()
                                        } else {
                                            val prevKey = downloadItemKey(items[index - 1])
                                            if (expandedKey == prevKey) {
                                                runCatching { playReq(prevKey).requestFocus() }
                                            } else {
                                                listController.focusRemembered(scope, overrideIndex = index - 1)
                                            }
                                        }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (isExpanded) {
                                            if (hasPack) epController.focusRemembered(scope, episodes.size)
                                            else runCatching { pReq.requestFocus() }
                                        } else if (index < items.lastIndex) {
                                            listController.focusRemembered(scope, overrideIndex = index + 1)
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .tvClickable(
                                focusRequester = listController.requesterFor(index),
                                onFocusChanged = { nowFocused ->
                                    focused = nowFocused
                                    if (nowFocused) {
                                        listController.noteFocused(
                                            layoutIndex = index,
                                            isTopItem = index == 0,
                                            isBottomItem = index == items.lastIndex && !isExpanded,
                                            scope = scope
                                        )
                                    }
                                },
                                onLongClick = { actions.onItemMenu(item) },
                                onClick = { expandedKey = if (isExpanded) null else key }
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.resolvedTitle,
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(2.2f).padding(end = 8.dp)
                        )
                        LedgerCell(resHdr, focused, Modifier.weight(1.2f))
                        LedgerCell(vidAud, focused, Modifier.weight(1.6f))
                        LedgerCell(sizeText, focused, Modifier.weight(0.75f))
                        LedgerCell(driveText, focused, Modifier.weight(1.0f))
                        LedgerCell(
                            text = statusText,
                            focused = focused,
                            modifier = Modifier.weight(1.05f),
                            accentColor = when {
                                meta?.isPermanent == true -> MediaHubColors.LocalBlue
                                meta?.isRemuxedMp4 == true -> MediaHubColors.Success
                                else -> MediaHubColors.TextMuted
                            }
                        )
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            DownloadFullInspectorBody(
                                item = item,
                                episodeState = episodeState,
                                actions = actions,
                                playFocusRequester = pReq,
                                episodeRowController = epController,
                                blockDown = index == items.lastIndex,
                                onNavigateUp = { listController.focusRemembered(scope, overrideIndex = index) },
                                onNavigateDown = if (index < items.lastIndex) {
                                    { listController.focusRemembered(scope, overrideIndex = index + 1) }
                                } else null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerHeaderCell(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = MediaHubColors.TextDim,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
private fun LedgerCell(
    text: String,
    focused: Boolean,
    modifier: Modifier = Modifier,
    accentColor: Color = MediaHubColors.TextMuted
) {
    Text(
        text = text,
        color = if (focused) MediaHubColors.Background else accentColor,
        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(end = 6.dp)
    )
}

/* ----------------------------------------------------------- Layout 7: spotlight-filmstrip */

@Composable
internal fun SpotlightFilmstripDownloadsLayout(
    items: List<MediaItemDto>,
    focusTick: Int,
    actions: DownloadsActionCallbacks
) {
    val filmstripState = rememberLazyListState()
    val filmstripController = rememberTvLazyRowController(filmstripState)
    val scope = rememberCoroutineScope()
    val episodeState = rememberEpisodeSpecState(actions.vm)
    var activeKey by remember { mutableStateOf(items.firstOrNull()?.let(::downloadItemKey)) }
    val activeItem = items.firstOrNull { downloadItemKey(it) == activeKey } ?: items.firstOrNull()
    val spotlightPlayFocus = remember { FocusRequester() }
    val spotlightEpListState = rememberLazyListState()
    val spotlightEpController = rememberTvLazyRowController(spotlightEpListState)
    val spotlightScrollState = rememberScrollState()
    val spotlightScrollController = rememberTvVerticalScrollController(spotlightScrollState)
    var inSpotlightControls by remember { mutableStateOf(false) }

    LaunchedEffect(items) {
        if (items.isNotEmpty() && items.none { downloadItemKey(it) == activeKey }) {
            activeKey = downloadItemKey(items.first())
        }
    }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty()) {
            filmstripController.focusRemembered(scope, items.size)
        }
    }
    RequestFocusOnAppear(filmstripController.requesterFor(0), key = "sf-${items.isNotEmpty()}")

    BackHandler(enabled = inSpotlightControls) {
        inSpotlightControls = false
        filmstripController.focusRemembered(scope, items.size)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Upper 58% Spotlight Hero + full specs + Action Dock
        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .weight(0.58f)
                .fillMaxWidth()
                .padding(horizontal = TvDimens.ScreenPaddingH)
        ) {
            if (activeItem != null) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(0.32f)
                            .fillMaxHeight()
                            .clipToShape(RoundedCornerShape(TvDimens.Radius))
                            .background(MediaHubColors.Elevated)
                    ) {
                        AsyncImage(
                            model = rememberArtworkRequest(
                                actions.backdropUrlFor(activeItem) ?: actions.imageUrlFor(activeItem),
                                StillTargetWidth,
                                StillTargetHeight
                            ),
                            contentDescription = activeItem.resolvedTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.6f to MediaHubColors.Background.copy(alpha = 0.4f),
                                        1f to MediaHubColors.Background.copy(alpha = 0.92f)
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = activeItem.resolvedTitle,
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = listOfNotNull(
                                activeItem.year.takeIf { it.isNotBlank() },
                                if (activeItem.mediaType == "tv") "Series" else "Film"
                            ).joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.68f)
                            .fillMaxHeight()
                            .tvVerticalScrollViewport(spotlightScrollController)
                            .verticalScroll(spotlightScrollState)
                            .onFocusChanged { if (it.hasFocus) inSpotlightControls = true },
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DownloadFullInspectorBody(
                            item = activeItem,
                            episodeState = episodeState,
                            actions = actions,
                            compactSpecs = true,
                            showOverview = true,
                            playFocusRequester = spotlightPlayFocus,
                            episodeRowController = spotlightEpController,
                            onNavigateUp = { actions.onNavigateUp() },
                            onNavigateDown = {
                                inSpotlightControls = false
                                filmstripController.focusRemembered(scope, items.size)
                            },
                            modifier = Modifier.tvVerticalScrollItem(
                                controller = spotlightScrollController,
                                isTopItem = true,
                                isBottomItem = true
                            )
                        )
                    }
                }
            }
        }

        // Lower 42% Bottom Filmstrip Rail (strictly TvLazyRowController + 40dp edges)
        Column(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.Center
        ) {
            LazyRow(
                state = filmstripState,
                contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        if (event.key == Key.DirectionUp) {
                            inSpotlightControls = true
                            val eps = activeItem?.downloadMeta?.episodes.orEmpty()
                            if (eps.size > 1) {
                                spotlightEpController.focusRemembered(scope, eps.size)
                            } else {
                                runCatching { spotlightPlayFocus.requestFocus() }
                            }
                            true
                        } else {
                            false
                        }
                    }
            ) {
                itemsIndexed(
                    items = items,
                    key = { index, item -> "${downloadItemKey(item)}:$index" }
                ) { index, item ->
                    val key = downloadItemKey(item)
                    RailDownloadTile(
                        item = item,
                        imageUrl = actions.backdropUrlFor(item) ?: actions.imageUrlFor(item),
                        selected = activeItem != null && downloadItemKey(activeItem) == key,
                        focusRequester = filmstripController.requesterFor(index),
                        modifier = Modifier.tvLazyRowItem(
                            controller = filmstripController,
                            index = index,
                            totalCount = items.size,
                            blockDown = true,
                            onFocused = {
                                inSpotlightControls = false
                                activeKey = key
                            }
                        ),
                        onClick = {
                            activeKey = key
                            inSpotlightControls = true
                            runCatching { spotlightPlayFocus.requestFocus() }
                        },
                        onLongClick = { actions.onItemMenu(item) }
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- Layout 8: grid-slide-inspector */

@Composable
internal fun GridSlideInspectorDownloadsLayout(
    items: List<MediaItemDto>,
    focusTick: Int,
    actions: DownloadsActionCallbacks
) {
    val gridState = rememberLazyGridState()
    val gridController = rememberTvLazyGridController(gridState)
    val scope = rememberCoroutineScope()
    val episodeState = rememberEpisodeSpecState(actions.vm)
    var drawerKey by remember { mutableStateOf<String?>(null) }
    val drawerItem = drawerKey?.let { dk -> items.firstOrNull { downloadItemKey(it) == dk } }
    val drawerPlayFocus = remember { FocusRequester() }
    val drawerEpListState = rememberLazyListState()
    val drawerEpController = rememberTvLazyRowController(drawerEpListState)
    val drawerScrollState = rememberScrollState()
    val drawerScrollController = rememberTvVerticalScrollController(drawerScrollState)
    var currentCols by remember { mutableIntStateOf(5) }
    var cursorIndex by remember { mutableIntStateOf(0) }

    val gridFocusGate = remember { mutableStateOf(true) }
    SideEffect { gridFocusGate.value = drawerItem == null }

    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isNotEmpty() && drawerItem == null) {
            gridController.focusRemembered(scope)
        }
    }
    RequestFocusOnAppear(gridController.requesterFor(0), key = "gsi-${items.isNotEmpty()}")

    BackHandler(enabled = drawerItem != null) {
        drawerKey = null
        gridController.focusRemembered(scope)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalFocusGate provides gridFocusGate) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val availWidth = (maxWidth - TvDimens.ScreenPaddingH * 2).coerceAtLeast(320.dp)
                val cols = ((availWidth + 14.dp) / 168.dp).toInt().coerceIn(4, 6)
                LaunchedEffect(cols) { currentCols = cols }
                val gap = 14.dp
                val cardWidth = ((availWidth - gap * (cols - 1)) / cols).coerceIn(110.dp, 185.dp)
                val lastRow = ((items.size - 1).coerceAtLeast(0)) / cols

                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = TvDimens.ScreenPaddingH,
                        end = TvDimens.ScreenPaddingH,
                        top = 12.dp,
                        bottom = 52.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    gridItemsIndexed(
                        items = items,
                        key = { index, item -> "${downloadItemKey(item)}:$index" }
                    ) { index, item ->
                        val row = index / cols
                        val col = index % cols
                        val subtitle = buildList {
                            shortResolutionTag(item.downloadMeta?.specs).takeIf { it.isNotBlank() }?.let { add(it) }
                            itemDisplaySizeBytes(item).takeIf { it > 0L }?.let { add(formatStorageBytes(it)) }
                        }.joinToString(" · ").ifBlank { null }

                        PosterCard(
                            item = item,
                            imageUrl = actions.imageUrlFor(item),
                            width = cardWidth,
                            subtitleOverride = subtitle,
                            page = CoverPage.Downloads,
                            focusRequester = gridController.requesterFor(index),
                            modifier = Modifier
                                .blockDpadEdges(
                                    left = col == 0,
                                    right = col == cols - 1 || index >= items.lastIndex,
                                    down = row >= lastRow
                                )
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown || drawerItem != null) {
                                        return@onPreviewKeyEvent false
                                    }
                                    when (val move = resolveDownloadsGridMove(cursorIndex, items.size, currentCols, event.key)) {
                                        is DownloadsGridMove.Edge -> when (move.edge) {
                                            DownloadsGridEdge.EdgeUp -> {
                                                actions.onNavigateUp()
                                                true
                                            }
                                            DownloadsGridEdge.EdgeLeft,
                                            DownloadsGridEdge.Stay -> true
                                        }
                                        is DownloadsGridMove.MoveTo -> {
                                            val targetRow = move.index / currentCols
                                            cursorIndex = move.index
                                            gridController.focusTarget(
                                                scope = scope,
                                                targetLayoutIndex = move.index,
                                                isTopRow = targetRow == 0,
                                                isBottomRow = targetRow == lastRow
                                            )
                                            true
                                        }
                                        null -> false
                                    }
                                }
                                .onFocusChanged { focus ->
                                    if (focus.isFocused) {
                                        cursorIndex = index
                                        gridController.noteFocused(
                                            layoutIndex = index,
                                            isTopRow = row == 0,
                                            isBottomRow = row == lastRow,
                                            scope = scope
                                        )
                                    }
                                },
                            onClick = { drawerKey = downloadItemKey(item) },
                            onLongClick = { actions.onItemMenu(item) }
                        )
                    }
                }
            }
        }

        // Slide-over right-side full-height inspector drawer
        AnimatedVisibility(
            visible = drawerItem != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MediaHubColors.Scrim)
            )
        }

        AnimatedVisibility(
            visible = drawerItem != null,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            if (drawerItem != null) {
                val closeFocus = remember { FocusRequester() }
                RequestFocusOnAppear(drawerPlayFocus, key = downloadItemKey(drawerItem))

                Column(
                    modifier = Modifier
                        .width(520.dp)
                        .fillMaxHeight()
                        .background(MediaHubColors.Surface)
                        .border(1.dp, MediaHubColors.BorderStrong, RoundedCornerShape(topStart = TvDimens.RadiusLarge, bottomStart = TvDimens.RadiusLarge))
                        .tvVerticalScrollViewport(drawerScrollController)
                        .verticalScroll(drawerScrollState)
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = drawerItem.resolvedTitle,
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.headlineMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = listOfNotNull(
                                drawerItem.year.takeIf { it.isNotBlank() },
                                if (drawerItem.mediaType == "tv") "Series" else "Film",
                                drawerItem.downloadMeta?.driveLabel?.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    color = MediaHubColors.TextMuted,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                        TvButton(
                            text = "Close",
                            icon = Icons.Rounded.Close,
                            style = TvButtonStyle.Ghost,
                            focusRequester = closeFocus,
                            modifier = Modifier
                                .blockDpadEdges(left = true, right = true, up = true)
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                        val eps = drawerItem.downloadMeta?.episodes.orEmpty()
                                        if (eps.size > 1) {
                                            drawerEpController.focusRemembered(scope, eps.size)
                                        } else {
                                            runCatching { drawerPlayFocus.requestFocus() }
                                        }
                                        true
                                    } else false
                                },
                            onClick = {
                                drawerKey = null
                                gridController.focusRemembered(scope)
                            }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp)
                            .clipToShape(RoundedCornerShape(TvDimens.Radius))
                            .background(MediaHubColors.Elevated)
                    ) {
                        AsyncImage(
                            model = rememberArtworkRequest(
                                actions.backdropUrlFor(drawerItem) ?: actions.imageUrlFor(drawerItem),
                                StillTargetWidth,
                                StillTargetHeight
                            ),
                            contentDescription = drawerItem.resolvedTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    DownloadFullInspectorBody(
                        item = drawerItem,
                        episodeState = episodeState,
                        actions = actions,
                        compactSpecs = true,
                        showOverview = true,
                        playFocusRequester = drawerPlayFocus,
                        episodeRowController = drawerEpController,
                        blockDown = true,
                        onNavigateUp = { runCatching { closeFocus.requestFocus() } },
                        onNavigateLeftAtStart = { /* trapped inside drawer */ },
                        modifier = Modifier.tvVerticalScrollItem(
                            controller = drawerScrollController,
                            isTopItem = false,
                            isBottomItem = true
                        )
                    )
                }
            }
        }
    }
}
