package local.mediahub.tv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.CoverPage
import local.mediahub.tv.ui.components.CatalogGrid
import local.mediahub.tv.ui.components.ArtworkSize
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.SortBar
import local.mediahub.tv.ui.components.SortOrder
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.sortedFor
import local.mediahub.tv.ui.components.upToNavBar
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Titles that are genuinely on the drive right now — a completed torrent whose
 * file qBittorrent can point at — so pressing one plays it immediately, with no
 * indexer search and no wait.
 */
@Composable
fun DownloadsScreen(
    vm: AppViewModel,
    onPlay: (MediaItemDto) -> Unit,
    onItemMenu: (MediaItemDto) -> Unit,
    focusTick: Int = 0,
    onNavigateUp: () -> Unit = {}
) {
    var items by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var drives by remember { mutableStateOf<List<local.mediahub.tv.core.DriveTelemetryDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var sortOrder by remember { mutableStateOf(SortOrder.RecentlyAdded) }
    val sortFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val artDensity = LocalDensity.current.density

    suspend fun refresh() {
        loading = true
        error = null
        try {
            items = vm.hub.downloads().items
            drives = runCatching { vm.hub.drives().drives }.getOrDefault(emptyList())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load downloads"
        } finally {
            loading = false
        }
    }

    // The drive changes as torrents finish, so refresh whenever the tab opens,
    // and again whenever Refresh is chosen from the exit menu.
    LaunchedEffect(Unit) { refresh() }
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
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Downloads",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineLarge
                )
                CountPill(
                    text = if (loading) "Checking drive…" else "${items.size} ready to play",
                    accent = items.isNotEmpty()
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

        if (drives.isNotEmpty()) {
            CinemaPanel(
                cornerRadius = TvDimens.Radius,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 12.dp)
            ) {
                StorageBars(
                    drives = drives,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Box(modifier = Modifier.weight(1f)) {
            when {
                error != null && items.isEmpty() -> ErrorState(error.orEmpty()) {
                    scope.launch { refresh() }
                }
                loading && items.isEmpty() -> LoadingState("Checking the drive…")
                items.isEmpty() -> EmptyState(
                    "Nothing downloaded yet",
                    "Titles show up here once a torrent has finished and its file is on the drive."
                )
                else -> CatalogGrid(
                    items = items.sortedFor(sortOrder),
                    imageUrlFor = { vm.api.imageUrl(it.posterPath, "w500") },
                    backdropUrlFor = { vm.api.imageUrl(it.backdropPath ?: it.posterPath, ArtworkSize.backdrop(500.dp, artDensity)) },
                    onClick = { onPlay(it) },
                    onLongClick = onItemMenu,
                    onFocusItem = vm::prefetchHoverDetails,
                    resolveItem = vm::hoverDetailsFor,
                    page = CoverPage.Downloads,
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
/**
 * Capacity at a glance, above the titles.
 *
 * One thin row per volume the server can see: a segmented bar showing how much
 * of the drive is MediaHub downloads, how much is the database and how much is
 * everything else, then the free figure. A drive that is not mounted is greyed
 * rather than hidden, so its absence is visible.
 */
@Composable
private fun StorageBars(
    drives: List<local.mediahub.tv.core.DriveTelemetryDto>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        drives.forEach { drive ->
            val total = drive.totalBytes.coerceAtLeast(1L)
            val online = drive.isOnline
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = drive.label.ifBlank { drive.id },
                    color = if (online) MediaHubColors.TextMuted else MediaHubColors.TextDim,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(210.dp)
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(MediaHubColors.Elevated)
                ) {
                    if (online) {
                        Segment(
                            fraction = (drive.downloadsBytes.toDouble() / total).toFloat(),
                            color = MediaHubColors.Accent
                        )
                        // Everything that is not a download is one blue
                        // block: the database and the rest of the drive are
                        // both simply "not MediaHub", and only the downloads
                        // figure matters here.
                        Segment(
                            fraction = ((drive.databaseBytes + drive.otherUsedBytes).toDouble() / total).toFloat(),
                            color = MediaHubColors.LocalBlue
                        )
                    }
                }
                Text(
                    text = if (!online) "Not mounted"
                    else "${formatBytes(drive.freeBytes)} free of ${formatBytes(drive.totalBytes)}",
                    color = if (online) MediaHubColors.TextDim else MediaHubColors.Danger,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .width(230.dp)
                )
            }
        }
        // The same colour language as the web admin panel, so the bar reads the
        // same wherever it is seen.
        Row(
            modifier = Modifier.padding(start = 210.dp, top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LegendSwatch("Downloads", MediaHubColors.Accent)
            LegendSwatch("Other", MediaHubColors.LocalBlue)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Segment(fraction: Float, color: androidx.compose.ui.graphics.Color) {
    val clean = fraction.coerceIn(0f, 1f)
    if (clean <= 0f) return
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .weight(clean)
            .background(color)
    )
}

@Composable
private fun LegendSwatch(label: String, colour: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .height(7.dp)
                .width(7.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colour)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

/** "3.6 TB", "512 GB", "980 MB": enough precision to see a drive filling up. */
private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000_000L -> String.format("%.1f TB", bytes / 1_000_000_000_000.0)
    bytes >= 1_000_000_000L -> String.format("%.0f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format("%.0f MB", bytes / 1_000_000.0)
    else -> "${bytes / 1000} KB"
}
