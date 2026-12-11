package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.*
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

private val SORTS = listOf("added" to "Added", "speed" to "Speed", "progress" to "Progress", "size" to "Size")
private val STATES = listOf("All" to null, "Downloading" to "download", "Stalled" to "stalled", "Completed" to "upload", "Paused" to "paused", "Error" to "error", "Missing" to "missing")

@Composable
fun DownloadsScreen(nav: NavHostController) {
    val repo = Graph.repo
    var query by remember { mutableStateOf("") }
    var stateIdx by remember { mutableStateOf(0) }
    var sort by remember { mutableStateOf("added") }
    val loadable = remember { Loadable<DownloadsResponse>({ repo.downloads(query.ifBlank { null }, STATES[stateIdx].second, sort) }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    val selected = remember { mutableStateListOf<String>() }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmGlobal by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(stateIdx, sort) { loadable.load() }
    LaunchedEffect(Unit) { while (true) { delay(4000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle("Downloads", "qBittorrent queue", Modifier.weight(1f))
            IconButton(onClick = { nav.navigate(Routes.ADD_TORRENT) }) { Icon(Icons.Filled.Add, "Add torrent") }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Search releases") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(STATES) { (label, _) -> FilterChip(selected = STATES[stateIdx].first == label, onClick = { stateIdx = STATES.indexOfFirst { it.first == label } }, label = { Text(label) }) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SORTS) { (key, label) -> FilterChip(selected = sort == key, onClick = { sort = key }, label = { Text("Sort: $label") }) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { confirmGlobal = "resume" }) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Resume all") }
            OutlinedButton(onClick = { confirmGlobal = "pause" }) { Icon(Icons.Filled.Pause, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Pause all") }
            if (selected.isNotEmpty()) {
                Button(onClick = {
                    scope.launch {
                        selected.forEach { repo.torrentAction(it, "resume") }
                        selected.clear(); loadable.load(); message = "Resumed ${selected.size}"
                    }
                }) { Text("Resume ${selected.size}") }
            }
        }
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 5)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("Queue empty", "No torrent is downloading.", "Add a torrent") { nav.navigate(Routes.ADD_TORRENT) }
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MetricTile("Down", Fmt.speed(s.data.totals.dlSpeed), accent = WtHealthy, modifier = Modifier.weight(1f))
                        MetricTile("Up", Fmt.speed(s.data.totals.upSpeed), accent = WtInfo, modifier = Modifier.weight(1f))
                        MetricTile("Active", "${s.data.totals.downloading}", accent = WtText, modifier = Modifier.weight(1f))
                    }
                }
                items(s.data.items) { t ->
                    TorrentCard(t, selected.contains(t.hash), onSelect = {
                        if (selected.contains(t.hash)) selected.remove(t.hash) else selected.add(t.hash)
                    }, onClick = { nav.navigate(Routes.torrent(t.hash)) })
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
    if (message != null) Snackbar(action = { TextButton(onClick = { message = null }) { Text("OK") } }) { Text(message!!) }
    if (confirmGlobal != null) {
        ConfirmDialog(
            title = if (confirmGlobal == "pause") "Pause all torrents?" else "Resume all torrents?",
            impact = "This affects every torrent in the qBittorrent queue, not just the ones shown.",
            confirmLabel = if (confirmGlobal == "pause") "Pause all" else "Resume all",
            destructive = confirmGlobal == "pause",
            onConfirm = {
                val action = confirmGlobal!!
                confirmGlobal = null
                scope.launch { when (repo.globalDownloads(action)) { is NetResult.Ok -> message = "Global $action sent"; else -> message = "Failed" }; loadable.load() }
            },
            onDismiss = { confirmGlobal = null }
        )
    }
}

@Composable
fun TorrentCard(t: Torrent, selected: Boolean, onSelect: () -> Unit, onClick: () -> Unit) {
    val progress = (t.progress * 100).toInt()
    val barColor = when {
        t.verifyStatus == "failed" -> WtDanger
        t.progress >= 1.0 -> WtHealthy
        t.dlspeed == 0L && progress < 100 -> WtWarning
        else -> WtInfo
    }
    WatchCard(accent = if (t.isPermanent) WtAi else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = selected, onCheckedChange = { onSelect() })
            Column(Modifier.weight(1f).clickable { onClick() }) {
                Text(t.name, style = MaterialTheme.typography.titleSmall, color = WtText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.isPermanent) { StatusPill("PERMANENT", WtAi); Spacer(Modifier.width(6.dp)) }
                    Text(t.state, style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                }
            }
            Text("$progress%", style = MonoSmall, color = barColor)
        }
        Spacer(Modifier.height(8.dp))
        WtProgress(t.progress.toFloat(), barColor)
        Spacer(Modifier.height(6.dp))
        Row {
            MiniStat("SIZE", Fmt.bytes(t.size))
            MiniStat("DOWN", Fmt.speed(t.dlspeed))
            MiniStat("UP", Fmt.speed(t.upspeed))
            MiniStat("ETA", if (t.dlEta != null && t.dlEta > 0) Fmt.duration(t.dlEta) else "—")
            MiniStat("RATIO", String.format("%.2f", t.ratio))
        }
        if (t.remuxStatus != null) { Spacer(Modifier.height(4.dp)); Text("Remux: ${t.remuxStatus} ${t.remuxProgressPct?.let { "${it.toInt()}%" } ?: ""}", style = MaterialTheme.typography.bodySmall, color = WtAi) }
        if (t.verifyStatus != null) { Text("Verify: ${t.verifyStatus} ${t.verifyDetails ?: ""}", style = MaterialTheme.typography.bodySmall, color = if (t.verifyStatus == "failed") WtDanger else WtInfo) }
    }
}

@Composable
fun TorrentDetailScreen(nav: NavHostController, hash: String) {
    val repo = Graph.repo
    val loadable = remember(hash) { Loadable<DownloadsResponse>({ repo.downloads() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf<Torrent?>(null) }

    LaunchedEffect(hash) { loadable.load(); while (true) { delay(3000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Torrent", null, Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val t = s.data.items.firstOrNull { it.hash.equals(hash, true) }
                if (t == null) { EmptyState("Torrent gone", "This torrent is no longer in the queue."); return@Column }
                current = t
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard {
                            Text(t.name, style = MaterialTheme.typography.titleMedium, color = WtText)
                            Spacer(Modifier.height(8.dp))
                            WtProgress(t.progress.toFloat(), if (t.progress >= 1) WtHealthy else WtInfo)
                            Spacer(Modifier.height(6.dp))
                            Text("${(t.progress * 100).toInt()}% · ${t.state}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            Spacer(Modifier.height(10.dp))
                            InfoRow("Size", Fmt.bytes(t.size))
                            InfoRow("Downloaded", Fmt.bytes((t.size * t.progress).toLong()))
                            InfoRow("Down speed", Fmt.speed(t.dlspeed))
                            InfoRow("Up speed", Fmt.speed(t.upspeed))
                            InfoRow("ETA", t.dlEta?.takeIf { it > 0 }?.let { Fmt.duration(it) } ?: "—")
                            InfoRow("Ratio", String.format("%.2f", t.ratio))
                            InfoRow("Save path", t.savePath ?: "—", mono = true)
                            InfoRow("Permanent", if (t.isPermanent) "yes" else "no")
                            Spacer(Modifier.height(8.dp))
                            CopyableId("Info hash", t.hash)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Actions")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { scope.launch { repo.torrentAction(t.hash, "pause"); loadable.load() } }) { Text("Pause") }
                                Button(onClick = { scope.launch { repo.torrentAction(t.hash, "resume"); loadable.load() } }) { Text("Resume") }
                                OutlinedButton(onClick = { scope.launch { repo.torrentAction(t.hash, "verify"); message = "Verification started"; loadable.load() } }) { Text("Verify") }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val r = repo.torrentAction(t.hash, "permanent", mapOf("title" to t.name, "isPermanent" to (!t.isPermanent).toString()))
                                        message = if (r is NetResult.Ok) "Permanent flag updated" else "Failed"; loadable.load()
                                    }
                                }) { Text(if (t.isPermanent) "Unpin permanent" else "Pin permanent") }
                                OutlinedButton(onClick = { confirm = "delete" }) { Text("Delete", color = WtDanger) }
                            }
                            if (message != null) { Spacer(Modifier.height(8.dp)); Text(message!!, style = MaterialTheme.typography.bodySmall, color = WtHealthy) }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No torrent", "Nothing to show.")
        }
    }
    if (confirm == "delete") {
        val t = current
        ConfirmDialog(
            title = "Delete this torrent and its files?",
            impact = "${t?.name ?: "This torrent"} — ${t?.let { Fmt.bytes(it.size) } ?: ""}. This removes the data from disk and cannot be undone. If it is pinned permanent, the server will refuse without the permanent-delete permission.",
            confirmLabel = "Delete files", typedWord = "DELETE",
            onConfirm = {
                confirm = null
                scope.launch { when (repo.torrentAction(hash, "delete", mapOf("deleteFiles" to "true", "confirm" to "DELETE"))) { is NetResult.Ok -> nav.popBackStack(); else -> message = "Delete failed" } }
            },
            onDismiss = { confirm = null }
        )
    }
}

@Composable
fun AddTorrentScreen(nav: NavHostController) {
    val repo = Graph.repo
    val scope = rememberCoroutineScope()
    var magnet by remember { mutableStateOf("") }
    var savePath by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Add torrent", "Magnet link", Modifier.weight(1f))
        }
        WatchCard {
            OutlinedTextField(
                value = magnet, onValueChange = { magnet = it },
                label = { Text("Magnet link") },
                placeholder = { Text("magnet:?xt=urn:btih:…") },
                modifier = Modifier.fillMaxWidth(), minLines = 2
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = savePath, onValueChange = { savePath = it },
                label = { Text("Save path (optional)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    scope.launch {
                        busy = true; error = null; message = null
                        when (val r = repo.addTorrent(magnet.trim(), null, savePath.ifBlank { null })) {
                            is NetResult.Ok -> { message = "Added to qBittorrent"; magnet = "" }
                            is NetResult.Err -> error = "${r.message} (${r.diagnosticId})"
                        }
                        busy = false
                    }
                },
                enabled = !busy && magnet.startsWith("magnet:"),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Adding…" else "Add magnet") }
            if (message != null) { Spacer(Modifier.height(8.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
            if (error != null) { Spacer(Modifier.height(8.dp)); Text(error!!, color = WtDanger, style = MaterialTheme.typography.bodySmall) }
        }
        Spacer(Modifier.height(12.dp))
        WatchCard {
            SectionHeader("Share target")
            Text(
                "You can also share a magnet link or a .torrent file into Watchtower from any app; it opens this screen for review before adding.",
                style = MaterialTheme.typography.bodySmall, color = WtTextMuted
            )
        }
    }
}
