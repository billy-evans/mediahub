package local.mediahub.tv.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import local.mediahub.tv.core.DriveTelemetryDto
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.SortBar
import local.mediahub.tv.ui.components.SortOrder
import local.mediahub.tv.ui.components.TvChip
import local.mediahub.tv.ui.components.sortedFor
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.upToNavBar
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

enum class DownloadsFilter(val label: String) {
    All("All"),
    Uhd4k("4K"),
    Hd1080("1080p"),
    Pinned("Pinned"),
    Unpinned("Unpinned")
}

internal fun isUhd4kDownload(item: MediaItemDto): Boolean {
    val specs = item.downloadMeta?.specs ?: return false
    return specs.height >= 2000 ||
        specs.width >= 3800 ||
        specs.resolutionLabel.contains("4K", ignoreCase = true) ||
        specs.resolutionLabel.contains("2160", ignoreCase = true)
}

internal fun isHd1080Download(item: MediaItemDto): Boolean {
    if (isUhd4kDownload(item)) return false
    val specs = item.downloadMeta?.specs ?: return false
    return specs.height >= 1000 ||
        specs.width >= 1900 ||
        specs.resolutionLabel.contains("1080", ignoreCase = true)
}

fun List<MediaItemDto>.filteredFor(filter: DownloadsFilter): List<MediaItemDto> = when (filter) {
    DownloadsFilter.All -> this
    DownloadsFilter.Uhd4k -> filter(::isUhd4kDownload)
    DownloadsFilter.Hd1080 -> filter(::isHd1080Download)
    DownloadsFilter.Pinned -> filter { it.downloadMeta?.isPermanent == true }
    DownloadsFilter.Unpinned -> filter { it.downloadMeta?.isPermanent != true }
}

/**
 * Titles that are genuinely on the drive right now — completed torrents whose
 * files qBittorrent holds on disk — rendered in the active TV Control downloads
 * layout with ffprobe technical specs, multi-episode inspection, pin toggle,
 * and safe delete confirmation.
 */
@Composable
fun DownloadsScreen(
    vm: AppViewModel,
    onPlay: (MediaItemDto) -> Unit,
    onOpenDetail: (MediaItemDto) -> Unit = onPlay,
    onItemMenu: (MediaItemDto) -> Unit,
    focusTick: Int = 0,
    onNavigateUp: () -> Unit = {}
) {
    var items by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var drives by remember { mutableStateOf<List<DriveTelemetryDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var sortOrder by remember { mutableStateOf(SortOrder.RecentlyAdded) }
    var selectedFilter by remember { mutableStateOf(DownloadsFilter.All) }
    var layoutFocusTick by remember { mutableIntStateOf(0) }
    var pinBusyHashes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteTarget by remember { mutableStateOf<MediaItemDto?>(null) }
    var deleting by remember { mutableStateOf(false) }

    val sortFocus = remember { FocusRequester() }
    val filterFocusRequesters = remember { List(DownloadsFilter.entries.size) { FocusRequester() } }
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density
    val designConfig = LocalTvDesignConfig.current

    suspend fun refresh(silent: Boolean = false) {
        if (!silent) loading = true
        error = null
        try {
            items = vm.hub.downloads().items
            drives = runCatching { vm.hub.drives().drives }.getOrDefault(drives)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!silent || items.isEmpty()) {
                error = e.message ?: "Could not load downloads"
            } else {
                vm.toasts.error(e.message ?: "Could not refresh downloads")
            }
        } finally {
            loading = false
        }
    }

    val sortedItems = remember(items, sortOrder) { items.sortedFor(sortOrder) }
    val filteredItems = remember(sortedItems, selectedFilter) { sortedItems.filteredFor(selectedFilter) }

    LaunchedEffect(Unit) { refresh() }
    LaunchedEffect(vm.refreshTick) { if (vm.refreshTick > 0) refresh(silent = items.isNotEmpty()) }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && filteredItems.isEmpty() && !loading) {
            val target = if (items.isNotEmpty()) {
                filterFocusRequesters[selectedFilter.ordinal]
            } else {
                sortFocus
            }
            runCatching { target.requestFocus() }
        }
    }
    val totalFootprint = remember(items) { totalDownloadsFootprintBytes(items) }
    val breakdown = remember(items) {
        var count4k = 0
        var count1080 = 0
        var reclaimableBytes = 0L
        items.forEach { item ->
            val specs = item.downloadMeta?.specs
            val h = specs?.height ?: 0
            val w = specs?.width ?: 0
            when {
                h >= 2000 || w >= 3800 -> count4k++
                h >= 1000 || w >= 1900 -> count1080++
            }
            if (item.downloadMeta?.isPermanent != true) {
                reclaimableBytes += itemDisplaySizeBytes(item)
            }
        }
        Triple(count4k, count1080, reclaimableBytes)
    }
    val compactStorageBars = designConfig.downloadsLayout == "spotlight-filmstrip" ||
        designConfig.downloadsLayout == "split-inspector"

    val actionCallbacks = remember(vm, artDensity, onPlay, onOpenDetail, onItemMenu) {
        DownloadsActionCallbacks(
            vm = vm,
            imageUrlFor = { item -> vm.api.imageUrl(item.posterPath, "w500") },
            backdropUrlFor = { item ->
                vm.api.imageUrl(
                    item.backdropPath ?: item.posterPath,
                    ArtworkSize.backdrop(500.dp, artDensity)
                )
            },
            onPlayItem = { item, ep ->
                if (ep != null && ep.season > 0 && ep.episode > 0) {
                    vm.openDirectPlayer(item, ep.season, ep.episode)
                } else {
                    onPlay(item)
                }
            },
            onOpenDetail = onOpenDetail,
            onTogglePermanent = { item ->
                val hash = itemInfoHash(item)
                val key = hash.lowercase()
                if (hash.isNotBlank() && key !in pinBusyHashes) {
                    val nextPermanent = item.downloadMeta?.isPermanent != true
                    pinBusyHashes = pinBusyHashes + key
                    scope.launch {
                        try {
                            vm.toggleDownloadPermanent(item, nextPermanent)
                            vm.toasts.show(
                                if (nextPermanent) "Pinned as Permanent" else "Unpinned"
                            )
                            refresh(silent = true)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            vm.toasts.error(e.message ?: "Could not update permanent pin")
                        } finally {
                            pinBusyHashes = pinBusyHashes - key
                        }
                    }
                }
            },
            onRequestDelete = { item ->
                if (itemInfoHash(item).isBlank()) {
                    vm.toasts.error("Download info hash is unavailable")
                } else {
                    deleteTarget = item
                }
            },
            onBlockedDeleteNotice = {
                vm.toasts.error("Pinned as Permanent — only Admins can delete Permanent downloads.")
            },
            onItemMenu = onItemMenu,
            isPinBusy = { item -> itemInfoHash(item).lowercase() in pinBusyHashes },
            onNavigateUp = { runCatching { filterFocusRequesters[selectedFilter.ordinal].requestFocus() } }
        )
    }

    ScreenAtmosphere {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header row: title, count & footprint pills, and SortBar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 70.dp)
                    .upToNavBar(onNavigateUp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Downloads",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineLarge
                    )
                    CountPill(
                        text = if (loading && items.isEmpty()) "Checking drive…" else "${items.size} ready to play",
                        accent = items.isNotEmpty()
                    )
                    if (totalFootprint > 0L) {
                        CountPill(text = formatStorageBytes(totalFootprint))
                    }
                    if (breakdown.first > 0) {
                        CountPill(text = "${breakdown.first} 4K", accent = true)
                    }
                    if (breakdown.second > 0) {
                        CountPill(text = "${breakdown.second} 1080p")
                    }
                    if (breakdown.third > 0L && breakdown.third < totalFootprint) {
                        CountPill(text = "${formatStorageBytes(breakdown.third)} unpinned")
                    }
                }
                Spacer(Modifier.weight(1f))
                SortBar(
                    selected = sortOrder,
                    onSelect = { sortOrder = it },
                    firstFocus = sortFocus,
                    options = listOf(
                        SortOrder.RecentlyAdded,
                        SortOrder.Largest,
                        SortOrder.HighestRes,
                        SortOrder.Title,
                        SortOrder.Release
                    ),
                    modifier = Modifier
                        .upToNavBar(onNavigateUp)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.key == Key.DirectionDown
                            ) {
                                runCatching { filterFocusRequesters[selectedFilter.ordinal].requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                )
            }

            // Quick filter chips row: SortBar -> FilterRow -> DownloadsLayout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DownloadsFilter.entries.forEachIndexed { index, filter ->
                    TvChip(
                        text = filter.label,
                        selected = filter == selectedFilter,
                        focusRequester = filterFocusRequesters[index],
                        modifier = Modifier
                            .strictRowEdges(
                                index = index,
                                count = DownloadsFilter.entries.size,
                                blockDown = filteredItems.isEmpty()
                            )
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionUp -> {
                                        runCatching { sortFocus.requestFocus() }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (filteredItems.isNotEmpty()) {
                                            layoutFocusTick++
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                        onClick = { selectedFilter = filter }
                    )
                }
            }

            if (drives.isNotEmpty()) {
                UnusedStorageBars(
                    drives = drives,
                    compact = compactStorageBars,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 10.dp)
                )
            }

            Spacer(Modifier.height(8.dp))

            Box(modifier = Modifier.weight(1f)) {
                when {
                    error != null && items.isEmpty() -> ErrorState(error.orEmpty()) {
                        scope.launch { refresh() }
                    }
                    loading && items.isEmpty() -> LoadingState("Checking the drive…")
                    filteredItems.isEmpty() -> if (items.isNotEmpty()) {
                        EmptyState(
                            "No ${selectedFilter.label} downloads",
                            "Select another filter above to view your ${items.size} downloaded titles."
                        )
                    } else {
                        EmptyState(
                            "Nothing downloaded yet",
                            "Titles show up here once a torrent has finished and its file is on the drive."
                        )
                    }
                    else -> {
                        val effectiveFocusTick = focusTick + layoutFocusTick
                        Crossfade(
                            targetState = designConfig.downloadsLayout,
                            animationSpec = tween(Motion.FastMs),
                            label = "downloadsLayout"
                        ) { layoutId ->
                            when (layoutId) {
                                "poster-inline-drawer" -> PosterInlineDrawerDownloadsLayout(
                                    items = filteredItems,
                                    focusTick = effectiveFocusTick,
                                    actions = actionCallbacks
                                )
                                "split-inspector" -> SplitInspectorDownloadsLayout(
                                    items = filteredItems,
                                    focusTick = effectiveFocusTick,
                                    actions = actionCallbacks
                                )
                                "cinematic-banners" -> CinematicBannersDownloadsLayout(
                                    items = filteredItems,
                                    focusTick = effectiveFocusTick,
                                    actions = actionCallbacks
                                )
                                "grouped-rails" -> GroupedRailsDownloadsLayout(
                                    items = filteredItems,
                                    focusTick = effectiveFocusTick,
                                    actions = actionCallbacks
                                )
                                "technical-ledger" -> TechnicalLedgerDownloadsLayout(
                                    items = filteredItems,
                                    focusTick = effectiveFocusTick,
                                    actions = actionCallbacks
                                )
                                "spotlight-filmstrip" -> SpotlightFilmstripDownloadsLayout(
                                    items = filteredItems,
                                    focusTick = effectiveFocusTick,
                                    actions = actionCallbacks
                                )
                                "grid-slide-inspector" -> GridSlideInspectorDownloadsLayout(
                                    items = filteredItems,
                                    focusTick = effectiveFocusTick,
                                    actions = actionCallbacks
                                )
                                else -> AccordionExpandDownloadsLayout(
                                    items = filteredItems,
                                    focusTick = effectiveFocusTick,
                                    actions = actionCallbacks
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        DeleteDownloadConfirmDialog(
            item = target,
            deleting = deleting,
            onConfirm = { unpinPermanent ->
                if (deleting) return@DeleteDownloadConfirmDialog
                val hash = itemInfoHash(target)
                deleting = true
                scope.launch {
                    try {
                        val result = vm.deleteDownload(hash, unpinPermanent = unpinPermanent)
                        if (result.success) {
                            val freed = result.freedBytes.takeIf { it > 0L }
                                ?: target.downloadMeta?.totalSizeBytes?.takeIf { it > 0L }
                                ?: itemDisplaySizeBytes(target)
                            items = items.filterNot { itemInfoHash(it).equals(hash, ignoreCase = true) }
                            deleteTarget = null
                            vm.toasts.show("Deleted ${target.resolvedTitle} · Freed ${formatStorageBytes(freed)}")
                            refresh(silent = true)
                        } else {
                            vm.toasts.error(result.error ?: "Could not delete download")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        vm.toasts.error(e.message ?: "Could not delete download")
                    } finally {
                        deleting = false
                    }
                }
            },
            onDismiss = {
                if (!deleting) deleteTarget = null
            }
        )
    }
}
