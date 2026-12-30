package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.data.UnpinnedDownloadCandidate
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.*
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

@Composable
fun DrivesScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<DrivesResponse>({ repo.drives() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var label by remember { mutableStateOf("") }
    var hostPath by remember { mutableStateOf("") }
    var qbitPath by remember { mutableStateOf("") }
    var isDefault by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf<DriveTelemetry?>(null) }

    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Drives", "Storage hub & download routing", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (message != null) item { Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                items(s.data.drives) { d -> DriveCard(d, onDefault = {
                    scope.launch { repo.driveSetDefault(d.id); message = "Default set to ${d.label}"; loadable.load() }
                }, onRemove = { confirmRemove = d }) }
                item {
                    WatchCard {
                        SectionHeader("Add a drive or mount point")
                        OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = hostPath, onValueChange = { hostPath = it }, label = { Text("Host path (e.g. /mnt/external/downloads)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = qbitPath, onValueChange = { qbitPath = it }, label = { Text("qBittorrent path (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isDefault, onCheckedChange = { isDefault = it })
                            Text("Set as default download drive", color = WtText)
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    when (val r = repo.driveAdd(label.trim(), hostPath.trim(), qbitPath.trim().ifBlank { hostPath.trim() }, isDefault)) {
                                        is NetResult.Ok -> { message = "Drive added"; label = ""; hostPath = ""; qbitPath = ""; isDefault = false; loadable.load() }
                                        is NetResult.Err -> message = "Failed: ${r.message}"
                                    }
                                }
                            },
                            enabled = label.isNotBlank() && hostPath.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Add drive") }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No drives", "No drives are configured.")
        }
    }
    confirmRemove?.let { d ->
        ConfirmDialog(
            title = "Remove ${d.label}?",
            impact = "This removes the drive configuration from MediaHub (${d.hostPath}). Files on disk are NOT deleted. If it is the default route, downloads will fall back to the primary drive.",
            confirmLabel = "Remove drive",
            onConfirm = {
                confirmRemove = null
                scope.launch { repo.driveDelete(d.id); message = "Drive removed"; loadable.load() }
            },
            onDismiss = { confirmRemove = null }
        )
    }
}

@Composable
fun DriveCard(d: DriveTelemetry, onDefault: () -> Unit, onRemove: () -> Unit) {
    WatchCard(accent = if (d.isDefault) WtInfo else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.label, style = MaterialTheme.typography.titleSmall, color = WtText)
                    if (d.isDefault) { Spacer(Modifier.width(6.dp)); StatusPill("DEFAULT", WtInfo) }
                }
                Text("${d.hostPath ?: ""} → ${d.qbitPath ?: ""}", style = MonoSmall, color = WtTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            StatusPill(if (d.isOnline) "MOUNTED" else "OFFLINE", if (d.isOnline) WtHealthy else WtDanger)
        }
        Spacer(Modifier.height(8.dp))
        SegmentedBar(d)
        Spacer(Modifier.height(4.dp))
        Row { MiniStat("USED", Fmt.bytes(d.usedBytes)); MiniStat("FREE", Fmt.bytes(d.freeBytes)); MiniStat("OF", Fmt.bytes(d.totalBytes)) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!d.isDefault) OutlinedButton(onClick = onDefault) { Text("Set default") }
            if (d.id != "primary") OutlinedButton(onClick = onRemove) { Text("Remove", color = WtDanger) }
        }
    }
}

@Composable
fun SegmentedBar(d: DriveTelemetry) {
    val total = (d.totalBytes).coerceAtLeast(1)
    val dl = (d.downloadsBytes.toFloat() / total)
    val db = (d.databaseBytes.toFloat() / total)
    val other = (d.otherUsedBytes.toFloat() / total)
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(99.dp)).background(WtSurface)) {
        Box(Modifier.fillMaxHeight().weight(dl.coerceAtLeast(0.001f)).background(WtDownload))
        Box(Modifier.fillMaxHeight().weight(db.coerceAtLeast(0.001f)).background(WtDatabase))
        Box(Modifier.fillMaxHeight().weight(other.coerceAtLeast(0.001f)).background(WtOther))
        Box(Modifier.fillMaxHeight().weight((1f - dl - db - other).coerceAtLeast(0.001f)).background(WtElevated))
    }
}

@Composable
fun StorageScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<Forecast>({ repo.forecast() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var freeGb by remember { mutableStateOf("") }
    var unpinned by remember { mutableStateOf<List<UnpinnedDownloadCandidate>>(emptyList()) }
    var loadingCleanup by remember { mutableStateOf(true) }
    var cleanupBusy by remember { mutableStateOf(false) }
    var cleanupMessage by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<UnpinnedDownloadCandidate?>(null) }

    fun refreshCleanup() {
        scope.launch {
            loadingCleanup = true
            when (val r = repo.unpinnedDownloads()) {
                is NetResult.Ok -> unpinned = r.value
                is NetResult.Err -> cleanupMessage = "Cleanup scan failed: ${r.message}"
            }
            loadingCleanup = false
        }
    }

    LaunchedEffect(Unit) {
        loadable.load()
        refreshCleanup()
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Storage", "Capacity & forecast", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val f = s.data
                val primary = f.drives.firstOrNull()
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    primary?.let { d ->
                        item {
                            WatchCard(accent = if (d.usedPercent > 90) WtDanger else WtInfo) {
                                Text("PRIMARY DRIVE", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                                Text(Fmt.bytes(d.freeBytes), style = MaterialTheme.typography.displaySmall, color = WtText)
                                Text("free of ${Fmt.bytes(d.totalBytes)} · ${Fmt.pct(d.usedPercent, 0)} used", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                                Spacer(Modifier.height(8.dp))
                                SegmentedBar(d)
                                Spacer(Modifier.height(6.dp))
                                Text(f.note ?: "", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                            }
                        }
                    }
                    item {
                        val reclaimableBytes = unpinned.sumOf { it.sizeBytes }
                        WatchCard(accent = if (unpinned.isNotEmpty()) WtWarning else WtHealthy) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "SMART STORAGE CLEANUP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WtTextFaint,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (unpinned.isNotEmpty()) {
                                    StatusPill("${Fmt.bytes(reclaimableBytes)} freeable", WtWarning)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Unpinned downloads only — permanent pinned titles are never shown here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = WtTextMuted
                            )
                            cleanupMessage?.let { msg ->
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (msg.startsWith("Deleted")) WtHealthy else WtDanger,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            if (loadingCleanup && unpinned.isEmpty()) {
                                Text("Scanning unpinned downloads…", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            } else if (unpinned.isEmpty()) {
                                Text("All completed downloads are pinned or drive is clean.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    unpinned.take(15).forEach { item ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(WtElevated)
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    item.title,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = WtText,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    buildString {
                                                        append(Fmt.bytes(item.sizeBytes))
                                                        if (item.addedAt.isNotBlank()) {
                                                            append(" · ")
                                                            append(item.addedAt.take(10))
                                                        }
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = WtTextMuted,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { confirmDelete = item },
                                                enabled = !cleanupBusy,
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text(
                                                    "Delete",
                                                    color = if (cleanupBusy) WtTextFaint else WtDanger,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Cleanup simulator")
                            Text("If I delete this much, what do I get back?", style = MaterialTheme.typography.bodyMedium, color = WtText)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = freeGb, onValueChange = { freeGb = it.filter { c -> c.isDigit() } },
                                label = { Text("Gigabytes to free") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                            val gb = freeGb.toLongOrNull() ?: 0
                            if (primary != null && gb > 0) {
                                Spacer(Modifier.height(8.dp))
                                val freed = gb * 1024L * 1024 * 1024
                                Text("Deleting ${gb} GB frees ${Fmt.bytes(freed)} → ${Fmt.bytes(primary.freeBytes + freed)} free (${Fmt.pct(100.0 * (primary.usedBytes - freed) / primary.totalBytes, 0)} used).", style = MaterialTheme.typography.bodySmall, color = WtHealthy)
                                if (freed > primary.downloadsBytes) Text("That is more than the downloads footprint (${Fmt.bytes(primary.downloadsBytes)}); the rest would come from other data.", style = MaterialTheme.typography.bodySmall, color = WtWarning)
                            }
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Permanent torrents")
                            Text("${f.permanent?.count ?: 0} pinned. Permanent torrents are exempt from automatic cleanup.", style = MaterialTheme.typography.bodyMedium, color = WtText)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Days until full")
                            Text(
                                f.daysToFull?.let { "${it.toInt()} days at the current rate." }
                                    ?: "Not enough history yet — Watchtower keeps a trend and will estimate once it has samples.",
                                style = MaterialTheme.typography.bodyMedium, color = WtTextMuted
                            )
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No storage data", "Nothing to show.")
        }
    }
    confirmDelete?.let { candidate ->
        ConfirmDialog(
            title = "Delete ${candidate.title}?",
            impact = "Permanently removes this unpinned download (${Fmt.bytes(candidate.sizeBytes)}) from disk to reclaim storage space.",
            confirmLabel = "Delete from disk",
            onConfirm = {
                confirmDelete = null
                scope.launch {
                    cleanupBusy = true
                    when (val r = repo.deleteDownload(candidate.infoHash)) {
                        is NetResult.Ok -> {
                            cleanupMessage = "Deleted ${candidate.title}"
                            unpinned = unpinned.filterNot { it.infoHash == candidate.infoHash }
                            loadable.load()
                            refreshCleanup()
                        }
                        is NetResult.Err -> cleanupMessage = "Delete failed: ${r.message}"
                    }
                    cleanupBusy = false
                }
            },
            onDismiss = { confirmDelete = null }
        )
    }
}
