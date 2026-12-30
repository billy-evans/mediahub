package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.SharedQueueShelfEntry
import local.mediahub.tv.ui.SharedQueueShelfPolicy
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.CatalogGrid
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.SortBar
import local.mediahub.tv.ui.components.SortOrder
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.sortedFor
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.components.upToNavBar
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens
import local.mediahub.tv.ui.toMediaItem

/**
 * My List mirrors the account watchlist, newest additions first, and refreshes
 * every time the tab is opened so changes made on a phone appear immediately.
 */
@Composable
fun MyListScreen(
    vm: AppViewModel,
    onOpenItem: (MediaItemDto, String) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    focusTick: Int = 0,
    onNavigateUp: () -> Unit = {}
) {
    var items by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var sortOrder by remember { mutableStateOf(SortOrder.RecentlyAdded) }
    var downloadedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val sortFocus = remember { FocusRequester() }
    val queueRowState = rememberLazyListState()
    val queueRowController = rememberTvLazyRowController(queueRowState)
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density
    val queueEntries = remember(vm.sharedQueue) { SharedQueueShelfPolicy.toShelfEntries(vm.sharedQueue) }

    suspend fun refresh() {
        loading = true
        error = null
        vm.refreshSharedQueue()
        try {
            items = vm.hub.watchlist()
                .sortedByDescending { it.addedAt }
                .map { it.toMediaItem() }
            downloadedIds = runCatching {
                vm.hub.downloads().items
                    .map { "${it.mediaType}:${it.tmdbId.takeIf { id -> id > 0 } ?: it.id}" }
                    .toSet()
            }.getOrDefault(emptySet())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load My List"
        } finally {
            loading = false
        }
    }

    // My List belongs to a profile, so reload it when the profile changes.
    LaunchedEffect(vm.profiles?.activeProfileId) { refresh() }
    // Refresh chosen in the exit menu reloads whatever page is showing; here
    // that is the saved list, and the viewer stays exactly where they are.
    LaunchedEffect(vm.refreshTick) { if (vm.refreshTick > 0) refresh() }
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && items.isEmpty() && !loading) {
            runCatching { sortFocus.requestFocus() }
        }
    }

    ScreenAtmosphere {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 72.dp)
                .upToNavBar(onNavigateUp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "My List",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineLarge
                )
                CountPill(
                    text = if (loading) "Loading…" else "${items.size} saved"
                )
            }
            Spacer(Modifier.weight(1f))
            SortBar(
                selected = sortOrder,
                onSelect = { sortOrder = it },
                firstFocus = sortFocus,
                modifier = Modifier
                    .upToNavBar(onNavigateUp)
                    .blockDpadEdges(down = items.isEmpty() && queueEntries.isEmpty())
            )
        }

        if (queueEntries.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            SharedQueueStrip(
                entries = queueEntries,
                rowState = queueRowState,
                rowController = queueRowController,
                blockDown = items.isEmpty(),
                onNavigateUp = { runCatching { sortFocus.requestFocus() } },
                onPlay = { vm.playSharedQueueItem(it.item) }
            )
        }

        Spacer(Modifier.height(10.dp))

        Box(modifier = Modifier.weight(1f)) {
            when {
                error != null && items.isEmpty() -> ErrorState(error.orEmpty()) {
                    scope.launch { refresh() }
                }
                // Skeleton tiles in the final grid positions while the list is
                // fetched; they fade out under the first posters.
                loading && items.isEmpty() -> CatalogGrid(
                    items = emptyList(),
                    imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                    backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                    onClick = {},
                    loading = true,
                    onNavigateUp = { runCatching { sortFocus.requestFocus() } }
                )
                items.isEmpty() -> EmptyState(
                    "Your list is empty",
                    "Hold OK on any poster and choose Add to My List to save it here."
                )
                else -> AdaptiveCatalogContent(
                    layoutId = LocalTvDesignConfig.current.myListLayout,
                    items = items.sortedFor(sortOrder),
                    imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                    backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                    onClick = { onOpenItem(it, "watchlist") },
                    onLongClick = onItemMenu,
                    onFocusItem = vm::prefetchHoverDetails,
                    resolveItem = vm::hoverDetailsFor,
                    downloadedIds = downloadedIds,
                    page = CoverPage.MyList,
                    autoFocusFirst = true,
                    focusTick = focusTick,
                    resetKey = sortOrder,
                    onNavigateUp = {
                        if (queueEntries.isNotEmpty()) {
                            queueRowController.focusRemembered(scope, queueEntries.size)
                        } else {
                            runCatching { sortFocus.requestFocus() }
                        }
                    }
                )
            }
        }
    }
    }
}

@Composable
private fun SharedQueueStrip(
    entries: List<SharedQueueShelfEntry>,
    rowState: LazyListState,
    rowController: TvLazyRowController,
    blockDown: Boolean,
    onNavigateUp: () -> Unit,
    onPlay: (SharedQueueShelfEntry) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvDimens.ScreenPaddingH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Shared TV Queue",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            CountPill(text = "${entries.size} queued")
            Spacer(Modifier.weight(1f))
            Text(
                text = "Press OK to play now",
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = TvDimens.ScreenPaddingH),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(entries, key = { _, e -> e.item.id }) { index, entry ->
                var focused by remember { mutableStateOf(false) }
                val cardShape = RoundedCornerShape(10.dp)
                val isTv = entry.item.mediaType.equals("tv", ignoreCase = true)
                Row(
                    modifier = Modifier
                        .width(248.dp)
                        .clip(cardShape)
                        .background(if (focused) MediaHubColors.Elevated else MediaHubColors.Surface)
                        .border(
                            width = if (focused) 2.dp else 1.dp,
                            color = if (focused) MediaHubColors.Accent else MediaHubColors.Border,
                            shape = cardShape
                        )
                        .tvLazyRowItem(
                            controller = rowController,
                            index = index,
                            totalCount = entries.size,
                            blockDown = blockDown
                        )
                        .strictRowEdges(
                            index = index,
                            count = entries.size,
                            blockDown = blockDown
                        )
                        .onFocusChanged { focused = it.hasFocus }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                onNavigateUp()
                                true
                            } else false
                        }
                        .tvClickable(onClick = { onPlay(entry) })
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MediaHubColors.Background)
                            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = entry.badge,
                            color = if (isTv) MediaHubColors.Accent else MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        text = entry.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
