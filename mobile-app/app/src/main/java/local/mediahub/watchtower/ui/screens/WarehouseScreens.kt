package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

private val RATE_PRESETS = listOf(1.0, 2.0, 5.0, 10.0, 20.0, 30.0, 40.0)

@Composable
fun WarehouseScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<WarehouseStatus>({ repo.warehouseStatus() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var concurrency by remember { mutableStateOf(4) }
    var delayMs by remember { mutableStateOf(320) }

    LaunchedEffect(Unit) { loadable.load(); while (true) { delay(3000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Warehouse", "local_media_catalog", Modifier.weight(1f))
            IconButton(onClick = { nav.navigate(Routes.HYDRATOR) }) { Icon(Icons.Filled.Water, "Hydrator") }
        }
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Content -> {
                val w = s.data
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard(accent = if (w.isRunning && !w.isPaused) WtHealthy else WtWarning) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("HYDRATION", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                                    Text(Fmt.pct(w.percentage), style = MaterialTheme.typography.displaySmall, color = WtText)
                                }
                                StatusPill(
                                    when { w.isPaused -> "PAUSED"; w.isRunning -> "RUNNING"; else -> "STOPPED" },
                                    when { w.isPaused -> WtWarning; w.isRunning -> WtHealthy; else -> WtTextMuted }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            WtProgress((w.percentage / 100.0).toFloat(), WtHealthy)
                            Spacer(Modifier.height(6.dp))
                            Text(w.currentPhase ?: "—", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile("Total", Fmt.compact(w.totalCatalogCount), accent = WtInfo, modifier = Modifier.weight(1f))
                            MetricTile("Hydrated", Fmt.compact(w.hydratedCount), accent = WtHealthy, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile("Films", Fmt.compact(w.moviesCount), accent = WtText, modifier = Modifier.weight(1f))
                            MetricTile("TV", Fmt.compact(w.tvCount), accent = WtText, modifier = Modifier.weight(1f))
                            MetricTile("Rate", "${w.itemsPerSec}/s", accent = WtInfo, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("This session")
                            InfoRow("Processed", "${w.sessionProcessed} / ${w.sessionTarget}")
                            InfoRow("ETA", w.etaFormatted ?: Fmt.eta(w.etaSeconds))
                            InfoRow("Concurrency", w.concurrency.toString())
                            InfoRow("Batch delay", "${w.batchDelayMs} ms")
                            InfoRow("Last sync", w.lastSyncAt ?: "never")
                            InfoRow("Next hourly", w.nextHourlySyncAt ?: "—")
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Import control")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { scope.launch { repo.warehouseControl(action = "pause"); loadable.load(); message = "Import paused" } }) { Text("Pause") }
                                Button(onClick = { scope.launch { repo.warehouseControl(action = "resume"); loadable.load(); message = "Import resumed" } }) { Text("Resume") }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Concurrency", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(2, 4, 6, 8, 12, 16, 24).forEach { c ->
                                    FilterChip(selected = concurrency == c, onClick = { concurrency = c; scope.launch { repo.warehouseControl(concurrency = c) } }, label = { Text("${c}x") })
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("Batch delay", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(500, 320, 150, 100, 50, 25).forEach { d ->
                                    FilterChip(selected = delayMs == d, onClick = { delayMs = d; scope.launch { repo.warehouseControl(batchDelayMs = d) } }, label = { Text("${d}ms") })
                                }
                            }
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Sync & maintenance")
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { scope.launch { repo.warehouseSyncHourly(); message = "Hourly sync requested" } }, modifier = Modifier.fillMaxWidth()) { Text("Force hourly incremental sync") }
                                OutlinedButton(onClick = { scope.launch { repo.warehouseVacuum(); message = "Vacuum requested" } }, modifier = Modifier.fillMaxWidth()) { Text("Vacuum & optimise indexes") }
                                OutlinedButton(onClick = { confirm = "purge" }, modifier = Modifier.fillMaxWidth()) { Text("Purge & reset catalogue", color = WtDanger) }
                            }
                        }
                    }
                    item {
                        WatchCard(onClick = { nav.navigate(Routes.TITLE_DIAG) }) {
                            SectionHeader("Diagnostics")
                            Text("Title diagnostic — why is this film not here?", style = MaterialTheme.typography.bodyMedium, color = WtText)
                            Text("Tap to search a title and see exactly which gap it falls into.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                    item {
                        WatchCard(onClick = { nav.navigate(Routes.QUALITY) }) {
                            SectionHeader("Catalogue quality")
                            Text("Coverage, duplicates and orphaned files", style = MaterialTheme.typography.bodyMedium, color = WtText)
                        }
                    }
                    item {
                        WatchCard(onClick = { nav.navigate(Routes.CACHED) }) {
                            SectionHeader("Cached streams")
                            Text("Search and remove cached torrent rows", style = MaterialTheme.typography.bodyMedium, color = WtText)
                        }
                    }
                    if (message != null) item { Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Empty -> EmptyState("No warehouse", "Nothing to show.")
        }
    }
    if (confirm == "purge") {
        ConfirmDialog(
            title = "Purge the metadata catalogue?",
            impact = "This deletes every row in local_media_catalog (about ${(state as? UiState.Content)?.data?.totalCatalogCount ?: 0} titles) and cannot be undone. Only the master admin can do this; the server will refuse otherwise.",
            confirmLabel = "Purge catalogue", typedWord = "PURGE",
            onConfirm = {
                confirm = null
                scope.launch {
                    when (val r = repo.warehousePurge()) {
                        is NetResult.Ok -> message = "Catalogue purged"
                        is NetResult.Err -> message = "Refused: ${r.message}"
                    }
                    loadable.load()
                }
            },
            onDismiss = { confirm = null }
        )
    }
}

@Composable
fun HydratorScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<Hydrator>({ repo.hydrator() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    val samples = remember { mutableStateListOf<Float>() }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loadable.load()
        while (true) {
            delay(2500)
            loadable.refresh()
            (loadable.state.value as? UiState.Content)?.data?.let { h ->
                samples.add(h.requestsPerSec.toFloat())
                if (samples.size > 60) samples.removeAt(0)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Hydrator", "Background metadata worker", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Content -> {
                val h = s.data
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard(accent = if (h.paused) WtWarning else if (h.running) WtHealthy else WtTextMuted) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("WORKER", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                                    Text(h.job ?: "idle", style = MaterialTheme.typography.headlineSmall, color = WtText)
                                    Text("${h.requestsPerSec}/s of ${h.targetRate}/s · ${h.inFlight} in flight", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                                }
                                StatusPill(if (h.paused) "PAUSED" else if (h.running) "RUNNING" else "STOPPED", if (h.paused) WtWarning else if (h.running) WtHealthy else WtTextMuted)
                            }
                            Spacer(Modifier.height(10.dp))
                            Sparkline(samples.toList(), WtInfo)
                            Text("Rate over the last ~2 minutes", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Overall backfill")
                            Text("${Fmt.pct(h.backfillCoverage)} · ${Fmt.compact(h.backfillDone)} / ${Fmt.compact(h.backfillTotalWork)} done · ${Fmt.compact(h.backfillRemaining)} left", style = MaterialTheme.typography.bodyMedium, color = WtText)
                            Spacer(Modifier.height(6.dp))
                            WtProgress((h.backfillCoverage / 100).toFloat(), WtHealthy)
                            Spacer(Modifier.height(4.dp))
                            Text("ETA ${Fmt.eta(h.backfillEtaSeconds)}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                    item { QueueCard("Full cast & crew", h.creditsCoverage, h.creditsRemaining, h.creditsDoneTotal, h.creditsEtaSeconds, WtInfo) }
                    item { QueueCard("Vote data", h.votesCoverage, h.votesRemaining, h.votesDoneTotal, h.votesEtaSeconds, WtAi) }
                    item { QueueCard("Studio links", h.studiosCoverage, h.studiosRemaining, h.studiosDoneTotal, h.studiosEtaSeconds, WtHealthy) }
                    item {
                        WatchCard {
                            SectionHeader("Speed")
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                RATE_PRESETS.forEach { r ->
                                    FilterChip(
                                        selected = kotlin.math.abs(h.targetRate - r) < 0.5,
                                        onClick = { scope.launch { repo.hydratorControl("speed", r); message = "Rate set to ${r.toInt()}/s"; loadable.load() } },
                                        label = { Text("${r.toInt()}") }
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { scope.launch { repo.hydratorControl("toggle"); loadable.load() } }) { Text(if (h.paused) "Resume" else "Pause") }
                                OutlinedButton(onClick = { scope.launch { repo.hydratorControl("restart"); message = "Worker restarted"; loadable.load() } }) { Text("Restart") }
                            }
                            if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    if (!h.lastError.isNullOrBlank()) {
                        item { WatchCard(accent = WtDanger) { SectionHeader("Last error"); Text(h.lastError ?: "", style = MonoSmall, color = WtDanger) } }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            else -> EmptyState("Hydrator unavailable", "The worker status could not be read.")
        }
    }
}

@Composable
private fun QueueCard(title: String, coverage: Double, remaining: Long, done: Long, eta: Long?, color: androidx.compose.ui.graphics.Color) {
    WatchCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = WtText, modifier = Modifier.weight(1f))
            Text(Fmt.pct(coverage), style = MaterialTheme.typography.titleSmall, color = color)
        }
        Spacer(Modifier.height(6.dp))
        WtProgress((coverage / 100).toFloat(), color)
        Spacer(Modifier.height(4.dp))
        Row {
            MiniStat("LEFT", Fmt.compact(remaining))
            MiniStat("DONE", Fmt.compact(done))
            MiniStat("ETA", Fmt.eta(eta))
        }
    }
}

@Composable
fun DiscoveryScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<DiscoveryResponse>({ repo.discovery() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Discovery", "Curated feed cache", Modifier.weight(1f))
            IconButton(onClick = { scope.launch { repo.discoveryRefresh(); message = "Refresh requested"; delay(1500); loadable.load() } }) { Icon(Icons.Filled.Refresh, "Refresh") }
        }
        when (val s = state) {
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (message != null) item { Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                items(s.data.feeds) { f ->
                    val ok = f.status == "success"
                    WatchCard(accent = if (ok) WtHealthy else WtWarning) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.label ?: f.feed_key, style = MaterialTheme.typography.titleSmall, color = WtText)
                                Text("${f.item_count} items · ${f.feed_key}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            }
                            StatusPill((f.status ?: "?").uppercase(), if (ok) WtHealthy else WtWarning)
                        }
                        Spacer(Modifier.height(6.dp))
                        InfoRow("Last success", Fmt.ago(parseIso(f.last_success_at)))
                        InfoRow("Next refresh", f.next_refresh_at?.let { Fmt.ago(parseIso(it)) } ?: "—")
                        if (!f.last_error.isNullOrBlank()) Text("Error: ${f.last_error}", style = MaterialTheme.typography.bodySmall, color = WtDanger)
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No feeds", "The discovery cache is empty.")
        }
    }
}

@Composable
fun CachedScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<List<CachedRow>>({ repo.cachedTorrents() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var confirmFlush by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Cached streams", "torrent_streams", Modifier.weight(1f))
            IconButton(onClick = { confirmFlush = true }) { Icon(Icons.Filled.DeleteSweep, "Flush") }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Search cached releases") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        when (val s = state) {
            is UiState.Content -> {
                val filtered = s.data.filter { query.isBlank() || it.release_title.contains(query, true) }
                if (filtered.isEmpty()) {
                    EmptyState("No matches", "No cached stream matches that search.")
                } else {
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                        item { Text("${filtered.size} of ${s.data.size} rows (server caps the list at 500)", style = MaterialTheme.typography.bodySmall, color = WtTextFaint) }
                        if (message != null) item { Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                        items(filtered.take(300)) { row ->
                            WatchCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(row.release_title, style = MaterialTheme.typography.bodyMedium, color = WtText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text("${row.quality ?: "?"} · ${row.seeders} seeders · ${row.source_indexer ?: "?"} · ${Fmt.bytes(row.size_bytes.toLongOrNull())}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                                    }
                                    if (row.is_permanent) StatusPill("PIN", WtAi)
                                    IconButton(onClick = {
                                        scope.launch { repo.cachedDelete(row.info_hash); message = "Removed"; loadable.load() }
                                    }) { Icon(Icons.Filled.Delete, "Remove", tint = WtDanger) }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
            is UiState.Loading -> LoadingState(rows = 5)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("Cache empty", "No cached streams.")
        }
    }
    if (confirmFlush) {
        ConfirmDialog(
            title = "Flush all cached streams?",
            impact = "This truncates torrent_streams — every cached stream row is removed. Sources will be re-discovered on demand. This cannot be undone.",
            confirmLabel = "Flush", typedWord = "FLUSH",
            onConfirm = { confirmFlush = false; scope.launch { repo.flushCache(); message = "Flushed"; loadable.load() } },
            onDismiss = { confirmFlush = false }
        )
    }
}
