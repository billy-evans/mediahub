package local.mediahub.tv.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.CatalogGrid
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.SortBar
import local.mediahub.tv.ui.components.SortOrder
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.sortedFor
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
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density

    suspend fun refresh() {
        loading = true
        error = null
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
                    .blockDpadEdges(down = items.isEmpty())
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
                    onNavigateUp = { runCatching { sortFocus.requestFocus() } }
                )
            }
        }
    }
    }
}
