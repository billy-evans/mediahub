package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.flow.first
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
fun TitleDiagnosticScreen(nav: NavHostController) {
    val repo = Graph.repo
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<LookupResponse?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun run() {
        if (query.isBlank()) return
        scope.launch {
            loading = true; error = null
            when (val r = repo.catalogue(query.trim())) {
                is NetResult.Ok -> result = r.value
                is NetResult.Err -> error = "${r.message} (${r.diagnosticId})"
            }
            loading = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Title diagnostic", "Why is this title here — or not?", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Title or TMDB id") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true, modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { run() }, enabled = query.isNotBlank() && !loading) { Text("Check") }
        }
        when {
            loading -> LoadingState(rows = 3)
            error != null -> ErrorState(error!!, "local") { run() }
            result != null -> {
                val r = result!!
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    if (!r.found) {
                        item {
                            WatchCard(accent = WtWarning) {
                                SectionHeader("Not in the catalogue")
                                Text(r.explanation ?: "Not present.", style = MaterialTheme.typography.bodyMedium, color = WtText)
                                Spacer(Modifier.height(6.dp))
                                Text("Next step: the hydrator's importer is the likely gap. Try the hourly sync from the Warehouse screen, then re-check.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            }
                        }
                    }
                    items(r.items) { item -> LookupCard(item) }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            else -> EmptyState("Search a title", "Type a title or a TMDB id to see its state in the warehouse.")
        }
    }
}

@Composable
private fun LookupCard(item: LookupItem) {
    WatchCard(accent = if (item.gaps.isEmpty()) WtHealthy else WtWarning) {
        Text(item.title, style = MaterialTheme.typography.titleMedium, color = WtText)
        Text("${item.mediaType} · ${item.releaseDate ?: "?"} · TMDB ${item.tmdbId}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
        Spacer(Modifier.height(8.dp))
        Row {
            Check("Present", true)
            Check("Hydrated", item.hydrated)
            Check("Credits", (item.credits ?: 0) > 0)
            Check("Studios", (item.studios ?: 0) > 0)
            Check("Streamable", item.streamable)
        }
        if (item.gaps.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Gaps: ${item.gaps.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = WtWarning)
        } else {
            Spacer(Modifier.height(8.dp))
            Text("Complete — every check passes.", style = MaterialTheme.typography.bodySmall, color = WtHealthy)
        }
        if (item.cached.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("Cached sources: ${item.cached.joinToString(", ") { "${it.quality ?: "?"} (${it.seeders})" }}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
        }
        Spacer(Modifier.height(6.dp))
        Text("Rating ${item.rating ?: "—"} · ${item.votes ?: 0} votes", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
    }
}

@Composable
private fun Check(label: String, ok: Boolean) {
    Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(if (ok) WtHealthy else WtDanger))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (ok) WtHealthy else WtDanger)
    }
}

@Composable
fun QualityScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<Quality>({ repo.quality() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        loadable.load()
        // The first pass over 1.5M rows takes about a minute; poll until it lands.
        while (true) {
            delay(5000)
            val c = loadable.state.value
            if (c is UiState.Content && !c.data.computing) break
            loadable.refresh()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Catalogue quality", "Completeness score", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val q = s.data
                if (q.computing) {
                    ComputingCard("Computing catalogue quality", "Scanning 1.5M warehouse rows for posters, votes, credits and studios. This takes about a minute and is cached for ten.")
                    return@Column
                }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard(accent = if ((q.score ?: 0.0) > 90.0) WtHealthy else WtWarning) {
                            Text("QUALITY SCORE", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                            Text(q.score?.let { "${it}/100" } ?: "—", style = MaterialTheme.typography.displaySmall, color = WtText)
                            Text("Across ${Fmt.compact(q.total)} titles", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                    item { CoverageRow("Posters", q.coverage.poster, q.missingPoster) }
                    item { CoverageRow("Votes", q.coverage.votes, q.missingVotes) }
                    item { CoverageRow("Credits", q.coverage.credits, q.missingCredits) }
                    item { CoverageRow("Studios", q.coverage.studios, q.missingStudios) }
                    item {
                        WatchCard {
                            SectionHeader("Other")
                            InfoRow("Duplicate titles", Fmt.num(q.duplicates))
                            Text("Duplicates are same-title, same-type rows — often an importer artefact.", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No quality data", "Nothing to show.")
        }
    }
}

@Composable
private fun CoverageRow(label: String, pct: Double?, missing: Long?) {
    WatchCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = WtText, modifier = Modifier.weight(1f))
            Text(Fmt.pct(pct), style = MaterialTheme.typography.titleSmall, color = if ((pct ?: 0.0) > 95.0) WtHealthy else WtWarning)
        }
        Spacer(Modifier.height(6.dp))
        WtProgress(((pct ?: 0.0) / 100.0).toFloat(), if ((pct ?: 0.0) > 95.0) WtHealthy else WtWarning)
        Spacer(Modifier.height(4.dp))
        Text("${Fmt.compact(missing)} titles missing", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
    }
}

@Composable
fun DigestScreen(nav: NavHostController) {
    val repo = Graph.repo
    var range by remember { mutableStateOf("day") }
    val loadable = remember(range) { Loadable<Digest>({ repo.digest(range) }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(range) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("What changed", "Digest", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = range == "day", onClick = { range = "day" }, label = { Text("Today") })
            FilterChip(selected = range == "week", onClick = { range = "week" }, label = { Text("This week") })
        }
        when (val s = state) {
            is UiState.Content -> {
                val d = s.data
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile("AI sessions", d.ai.sessions.toString(), sub = "${d.ai.working} working", accent = WtAi, modifier = Modifier.weight(1f))
                            MetricTile("AI spend", Fmt.usd(d.ai.cost), accent = WtWarning, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile("Admin events", d.adminEvents.toString(), accent = WtInfo, modifier = Modifier.weight(1f))
                            MetricTile("Builds", d.builds.size.toString(), accent = WtHealthy, modifier = Modifier.weight(1f))
                        }
                    }
                    if (d.builds.isNotEmpty()) {
                        item { SectionHeader("Builds published") }
                        items(d.builds) { b ->
                            WatchCard {
                                Text("Build #${b.code}", style = MaterialTheme.typography.titleSmall, color = WtText)
                                Text(b.note ?: "", style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    item { SectionHeader("Notable events") }
                    items(d.topEvents) { e ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(e.type ?: "", style = MaterialTheme.typography.labelSmall, color = WtInfo, modifier = Modifier.width(120.dp))
                            Text(e.detail ?: "", style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("Nothing changed", "No activity in this window.")
        }
    }
}

@Composable
fun IncidentScreen(nav: NavHostController) {
    val repo = Graph.repo
    val alerts = remember { Loadable<local.mediahub.watchtower.data.AlertsResponse>({ repo.alerts() }) }
    val state by alerts.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { alerts.load(); while (true) { kotlinx.coroutines.delay(6000); alerts.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Incident mode", "What is red and what to do", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val critical = s.data.items.filter { it.severity == "critical" || it.severity == "warning" }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item { HealthRing(s.data.health.state, s.data.health.alertCount, s.data.health.reason) }
                    if (critical.isEmpty()) {
                        item { EmptyState("All clear", "No incident is active. This screen is ready when one is.") }
                    }
                    items(critical) { a ->
                        WatchCard(accent = severityColor(a.severity)) {
                            Text(a.title, style = MaterialTheme.typography.titleMedium, color = WtText)
                            Text(a.detail ?: "", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            Spacer(Modifier.height(8.dp))
                            Text(Runbooks.forAlert(a.runbook ?: a.source), style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (a.link != null) OutlinedButton(onClick = { nav.navigate(deepLinkToRoute(a.link!!)) }) { Text("Open component") }
                                OutlinedButton(onClick = { scope.launch { repo.ackAlert(a.id); message = "Acknowledged"; alerts.load() } }) { Text("Acknowledge") }
                            }
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Safe remediations")
                            Text("One tap, always confirmed:", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            Spacer(Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { scope.launch { when (repo.hydratorControl("pause")) { is NetResult.Ok -> message = "Hydrator paused"; else -> message = "Failed" } } }, modifier = Modifier.fillMaxWidth()) { Text("Pause the hydrator") }
                                OutlinedButton(onClick = { scope.launch { when (repo.globalDownloads("resume")) { is NetResult.Ok -> message = "Resumed all torrents"; else -> message = "Failed" } } }, modifier = Modifier.fillMaxWidth()) { Text("Resume all torrents") }
                                OutlinedButton(onClick = { scope.launch { when (repo.restartService("systemd", "mediahub-staging.service")) { is NetResult.Ok -> message = "Staging restarted"; else -> message = "Failed" } } }, modifier = Modifier.fillMaxWidth()) { Text("Restart staging") }
                            }
                            if (message != null) { Spacer(Modifier.height(8.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { alerts.load() } }
            else -> EmptyState("No incident", "Nothing to show.")
        }
    }
}

@Composable
fun OnCallScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<Overview>({ repo.overview() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var onCall by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        onCall = Graph.prefs.onCall.first()
        loadable.load(); while (true) { kotlinx.coroutines.delay(8000); loadable.refresh() }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("On-call", "Quiet hours & one-tap status", Modifier.weight(1f))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (val s = state) {
                is UiState.Content -> {
                    val o = s.data
                    WatchCard(accent = healthColor(o.health.state)) {
                        Text(if (o.health.alertCount == 0) "EVERYTHING IS OKAY" else "ATTENTION NEEDED", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                        Text(o.health.reason, style = MaterialTheme.typography.titleLarge, color = WtText)
                        Spacer(Modifier.height(6.dp))
                        Text("${o.health.alertCount} alerts · ${o.ai.workingCount} agents working · warehouse ${Fmt.pct(o.warehouse?.percent)}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                    }
                }
                is UiState.Loading -> LoadingState(rows = 2)
                else -> EmptyState("No status", "Could not read health.")
            }
            WatchCard {
                SectionHeader("Do not disturb")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("On-call mode (suppress info notifications)", Modifier.weight(1f), color = WtText)
                    Switch(checked = onCall, onCheckedChange = { onCall = it; scope.launch { Graph.prefs.setOnCall(it) } })
                }
                Text("Critical alerts always break through.", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
            }
            WatchCard(onClick = { nav.navigate(Routes.INCIDENT) }) {
                SectionHeader("Incident mode")
                Text("A focused screen for when something is red.", style = MaterialTheme.typography.bodyMedium, color = WtText)
            }
        }
    }
}

@Composable
fun WatchScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<StreamsResponse>({ repo.streams() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { loadable.load(); while (true) { kotlinx.coroutines.delay(6000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Watch activity", "Active streams (read-only)", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> if (s.data.items.isEmpty()) {
                EmptyState("Nobody is watching", "No active stream on the server right now.")
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(s.data.items) { st ->
                        WatchCard {
                            Text("User ${st.userId}", style = MaterialTheme.typography.titleSmall, color = WtText)
                            Text("stream ${st.streamId.take(12)} · ${Fmt.duration(st.sinceSec)}", style = MonoSmall, color = WtTextMuted)
                        }
                    }
                }
            }
            is UiState.Loading -> LoadingState(rows = 2)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No streams", "Nothing to show.")
        }
    }
}

@Composable
fun RunbooksScreen(nav: NavHostController) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Runbooks", "If X, do Y", Modifier.weight(1f))
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(Runbooks.all()) { (id, text) ->
                WatchCard {
                    Text(id.replace('-', ' ').replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall, color = WtText)
                    Spacer(Modifier.height(4.dp))
                    Text(text, style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
