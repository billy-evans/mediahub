package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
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

@Composable
fun SystemScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<SystemInfo>({ repo.system() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { loadable.load(); while (true) { delay(5000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("System", "hub-server telemetry", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Content -> {
                val h = s.data
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile("CPU", "${h.cpuPercent}%", sub = "${h.cpuCores} cores · load ${h.loadAvg1m ?: "—"}", accent = if (h.cpuPercent > 85) WtDanger else WtHealthy, progress = h.cpuPercent / 100f, modifier = Modifier.weight(1f))
                            MetricTile("GPU", if (h.gpuActive) (h.gpuActivity ?: "active") else "${h.gpuPercent}%", sub = "Vega 8", accent = WtAi, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile("RAM", "${h.ramPercent}%", sub = "${Fmt.bytes(h.ramUsedBytes)} / ${Fmt.bytes(h.ramTotalBytes)}", accent = if (h.ramPercent > 85) WtDanger else WtInfo, progress = h.ramPercent / 100f, modifier = Modifier.weight(1f))
                            MetricTile("Disk", "${h.diskPercent}%", sub = "${Fmt.bytes(h.diskFreeBytes)} free", accent = WtWarning, progress = h.diskPercent / 100f, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Host")
                            InfoRow("Uptime", "${h.uptimeHours?.toInt() ?: 0} h")
                            InfoRow("DB size", Fmt.bytes(h.dbSizeBytes))
                            h.meminfo?.let {
                                InfoRow("Mem available", Fmt.bytes(it.available))
                                InfoRow("Cached", Fmt.bytes(it.cached))
                            }
                            if (h.swap.isNotEmpty()) {
                                InfoRow("Swap", h.swap.joinToString(", ") { "${it.name}: ${Fmt.bytes(it.used)} / ${Fmt.bytes(it.size)}" })
                            }
                        }
                    }
                    item { SectionHeader("Drives") }
                    items(h.drives) { d ->
                        WatchCard {
                            Text(d.label, style = MaterialTheme.typography.titleSmall, color = WtText)
                            Text("${d.hostPath ?: ""} → ${d.qbitPath ?: ""}", style = MonoSmall, color = WtTextMuted)
                            Spacer(Modifier.height(6.dp))
                            WtProgress((d.usedPercent / 100).toFloat(), if (d.usedPercent > 90) WtDanger else WtInfo)
                            Spacer(Modifier.height(4.dp))
                            Row { MiniStat("USED", Fmt.bytes(d.usedBytes)); MiniStat("FREE", Fmt.bytes(d.freeBytes)); MiniStat("DB", Fmt.bytes(d.databaseBytes)); MiniStat("DL", Fmt.bytes(d.downloadsBytes)) }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { nav.navigate(Routes.SERVICES) }) { Text("Services") }
                            OutlinedButton(onClick = { nav.navigate(Routes.LOGS) }) { Text("Logs") }
                            OutlinedButton(onClick = { nav.navigate(Routes.NETWORK) }) { Text("Network") }
                            OutlinedButton(onClick = { nav.navigate(Routes.BACKUPS) }) { Text("Backups") }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            else -> EmptyState("No telemetry", "The server did not return health data.")
        }
    }
}

@Composable
fun ServicesScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<ServicesResponse>({ repo.services() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { loadable.load(); while (true) { delay(8000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Services", "systemd · docker · pm2", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val grouped = s.data.items.groupBy { it.kind }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    grouped.forEach { (kind, list) ->
                        item { SectionHeader(kind) }
                        items(list) { svc ->
                            ServiceRow(svc) { nav.navigate(Routes.service(svc.kind, svc.name)) }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 6)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No services", "Nothing reported.")
        }
    }
}

@Composable
private fun ServiceRow(svc: ServiceItem, onClick: () -> Unit) {
    WatchCard(accent = if (svc.active) WtHealthy else WtDanger, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(99.dp)).background(if (svc.active) WtHealthy else WtDanger))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(svc.name, style = MaterialTheme.typography.titleSmall, color = WtText)
                Text(svc.description ?: svc.status, style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(svc.kind, style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
        }
    }
}

private val RESTART_ALLOW = setOf("mediahub-staging.service", "mediahub-dashboard.service")

@Composable
fun ServiceDetailScreen(nav: NavHostController, kind: String, name: String) {
    val repo = Graph.repo
    val loadable = remember(kind, name) { Loadable<ServiceDetail>({ repo.serviceDetail(kind, name) }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmRestart by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(kind, name) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle(name, kind, Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                item {
                    WatchCard {
                        SectionHeader("Control")
                        val allowed = kind == "systemd" && name in RESTART_ALLOW
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { confirmRestart = true }, enabled = allowed) { Text("Restart") }
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(s.data.logs.joinToString("\n"))); message = "Log copied" }) { Text("Copy log") }
                        }
                        if (!allowed) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Restart is disabled for this unit. Only staging and the build dashboard are in the safe restart allow-list; production and shared containers are restarted deliberately, by hand.",
                                style = MaterialTheme.typography.bodySmall, color = WtTextMuted
                            )
                        }
                        if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item { SectionHeader("Recent log (redacted)") }
                items(s.data.logs.takeLast(80).reversed()) { line ->
                    Text(line, style = MonoSmall, color = WtTextMuted, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp))
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No detail", "Nothing to show.")
        }
    }
    if (confirmRestart) {
        ConfirmDialog(
            title = "Restart $name?",
            impact = "The unit will stop and start. Staging and the dashboard are safe to restart; anything else would need a deliberate, hand-run restart.",
            confirmLabel = "Restart",
            onConfirm = {
                confirmRestart = false
                scope.launch {
                    when (val r = repo.restartService(kind, name)) {
                        is NetResult.Ok -> message = "Restarted at ${Fmt.shortTime(System.currentTimeMillis())}"
                        is NetResult.Err -> message = "Failed: ${r.message}"
                    }
                }
            },
            onDismiss = { confirmRestart = false }
        )
    }
}

@Composable
fun LogsScreen(nav: NavHostController) {
    val repo = Graph.repo
    var unit by remember { mutableStateOf("mediahub-staging") }
    var level by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val loadable = remember { Loadable<LogsResponse>({ repo.logs(unit, 200, level, query.ifBlank { null }) }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(unit, level) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Log explorer", unit, Modifier.weight(1f))
            IconButton(onClick = {
                val text = (loadable.state.value as? UiState.Content)?.data?.lines?.joinToString("\n") ?: ""
                clipboard.setText(AnnotatedString(text)); message = "Bundle copied"
            }) { Icon(Icons.Filled.ContentCopy, "Copy diagnostic bundle") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("mediahub-staging", "mediahub", "mediahub-dashboard", "postgresql@18-main", "tailscaled").forEach { u ->
                FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u.substringBefore('.').take(16)) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(null, "error", "warn", "info").forEach { lv ->
                FilterChip(selected = level == lv, onClick = { level = lv }, label = { Text(lv ?: "all") })
            }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Filter lines (press enter to search)") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        if (message != null) Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp))
        when (val s = state) {
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                item { Text("${s.data.count} lines · secrets redacted", style = MaterialTheme.typography.bodySmall, color = WtTextFaint) }
                items(s.data.lines.reversed()) { line ->
                    Text(line, style = MonoSmall, color = WtTextMuted, modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp))
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No lines", "No log lines matched.")
        }
    }
}

@Composable
fun NetworkScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<NetworkInfo>({ repo.network() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var reach by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Network", "Interfaces & Tailscale", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                item {
                    WatchCard {
                        SectionHeader("Reachability")
                        Button(onClick = {
                            scope.launch {
                                val t0 = System.currentTimeMillis()
                                when (val r = repo.me()) {
                                    is NetResult.Ok -> reach = "Server reachable in ${System.currentTimeMillis() - t0} ms as ${r.value.username}"
                                    is NetResult.Err -> reach = "Unreachable: ${r.message}"
                                }
                            }
                        }) { Text("Check the phone can reach the server") }
                        if (reach != null) { Spacer(Modifier.height(8.dp)); Text(reach!!, style = MaterialTheme.typography.bodySmall, color = WtTextMuted) }
                    }
                }
                item { SectionHeader("Interfaces") }
                items(s.data.interfaces) { i -> InfoRow(i.name, i.address, mono = true) }
                item { SectionHeader("Tailscale peers") }
                items(s.data.peers) { p ->
                    WatchCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(99.dp)).background(if (p.online) WtHealthy else WtTextFaint))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, color = WtText)
                                Text("${p.os ?: "?"} · ${p.ip ?: "?"}${if (p.direct) " · direct" else ""}", style = MonoSmall, color = WtTextMuted)
                            }
                            Text(if (p.online) "online" else Fmt.ago(parseIso(p.lastSeen?.let { epochToIsoLocal(it) })), style = MaterialTheme.typography.labelSmall, color = if (p.online) WtHealthy else WtTextFaint)
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No network data", "Nothing to show.")
        }
    }
}

private fun epochToIsoLocal(v: String): String = v

@Composable
fun BackupsScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<BackupsResponse>({ repo.backups() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Backups", "Database dumps", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                s.data.last?.let { last ->
                    item {
                        WatchCard(accent = if (last.ageSec < 36 * 3600) WtHealthy else WtWarning) {
                            Text("LATEST BACKUP", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                            Text(Fmt.ago(System.currentTimeMillis() - last.ageSec * 1000), style = MaterialTheme.typography.headlineSmall, color = WtText)
                            Text("${last.name} · ${Fmt.bytes(last.sizeBytes)}", style = MonoSmall, color = WtTextMuted)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (last.ageSec < 36 * 3600) "Recent — within the daily schedule." else "Older than 36 hours — check the backup cron.",
                                style = MaterialTheme.typography.bodySmall, color = if (last.ageSec < 36 * 3600) WtHealthy else WtWarning
                            )
                        }
                    }
                }
                item { SectionHeader("All backups") }
                items(s.data.items) { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.name, style = MonoSmall, color = WtText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(b.dir, style = MaterialTheme.typography.bodySmall, color = WtTextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Fmt.bytes(b.sizeBytes), style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            Text(Fmt.ago(System.currentTimeMillis() - b.ageSec * 1000), style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No backups found", "No database dumps are present in the backup directories.")
        }
    }
}
