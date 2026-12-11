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
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.*
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

private val FILTERS = listOf("All" to null, "Working" to "working", "Waiting" to "waiting", "Idle" to "idle", "Stalled" to "stalled", "Failed" to "failed")

@Composable
fun AgentsScreen(nav: NavHostController) {
    val repo = Graph.repo
    var filter by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    val loadable = remember { Loadable<AgentsResponse>({ repo.agents(FILTERS[filter].second, query.ifBlank { null }) }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(filter, query) { loadable.load() }
    LaunchedEffect(Unit) {
        while (true) { delay(6000); loadable.refresh() }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Agents", "Every OpenCode session, live", Modifier.padding(horizontal = 20.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Search title, model or agent") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(FILTERS) { (label, _) ->
                FilterChip(
                    selected = FILTERS[filter].first == label,
                    onClick = { filter = FILTERS.indexOfFirst { it.first == label } },
                    label = { Text(label) }
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 5)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No sessions", "No agent session matches this filter.")
            is UiState.Content -> LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                items(s.data.items) { session -> SessionCard(session) { nav.navigate(Routes.agent(session.id)) } }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
fun SessionCard(session: Session, onClick: () -> Unit) {
    val state = session.stateEnum
    WatchCard(accent = aiStateColor(state), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(session.title, style = MaterialTheme.typography.titleMedium, color = WtText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    listOfNotNull(session.model, session.variant, session.provider).joinToString(" · "),
                    style = MonoSmall, color = WtTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            AiStatusPill(state)
        }
        Spacer(Modifier.height(8.dp))
        Row {
            MiniStat("STEP", session.currentTool ?: "—")
            MiniStat("ELAPSED", Fmt.duration(session.elapsedSec))
            MiniStat("TOKENS", Fmt.compact(session.tokens.total))
            MiniStat("COST", Fmt.usd(session.cost))
        }
        if (!session.currentStepSummary.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(session.currentStepSummary!!, style = MonoSmall, color = WtTextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!session.stateReason.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(session.stateReason!!, style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
        }
    }
}

@Composable
fun MiniStat(label: String, value: String, color: androidx.compose.ui.graphics.Color = WtText) {
    Column(Modifier.padding(end = 14.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
        Text(value, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1)
    }
}

@Composable
fun AgentDetailScreen(nav: NavHostController, id: String) {
    val repo = Graph.repo
    val loadable = remember(id) { Loadable<AgentDetail>({ repo.agentDetail(id) }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showExplain by remember { mutableStateOf(false) }

    LaunchedEffect(id) { loadable.load() }
    LaunchedEffect(id) { while (true) { delay(5000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Agent", null, Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No session", "This session could not be read.")
            is UiState.Content -> {
                val d = s.data
                val session = d.session ?: return@Column
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    item {
                        WatchCard(accent = aiStateColor(session.stateEnum)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(session.title, style = MaterialTheme.typography.titleLarge, color = WtText)
                                    Text(listOfNotNull(session.model, session.variant, session.provider).joinToString(" · "), style = MonoSmall, color = WtTextMuted)
                                }
                                AiStatusPill(session.stateEnum, onClick = { showExplain = true })
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(session.stateReason ?: "", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Session")
                            InfoRow("Agent", session.agent ?: "—")
                            InfoRow("Directory", session.directory ?: "—", mono = true)
                            InfoRow("Started", Fmt.shortTime(session.lastActivityAt?.minus(session.elapsedSec * 1000)))
                            InfoRow("Elapsed", Fmt.duration(session.elapsedSec))
                            InfoRow("Last activity", Fmt.agoFromSec(session.lastActivitySec))
                            InfoRow("Outcome", session.outcome ?: "—", valueColor = if (session.outcome == "failed") WtDanger else WtText)
                            InfoRow("Parts", session.parts.toString())
                            Spacer(Modifier.height(8.dp))
                            CopyableId("Session ID", session.id)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Tokens & cost")
                            Row {
                                MiniStat("INPUT", Fmt.compact(session.tokens.input))
                                MiniStat("OUTPUT", Fmt.compact(session.tokens.output))
                                MiniStat("REASON", Fmt.compact(session.tokens.reasoning))
                                MiniStat("CACHE", Fmt.compact(session.tokens.cacheRead))
                            }
                            Spacer(Modifier.height(8.dp))
                            InfoRow("Total cost", Fmt.usd(session.cost), valueColor = WtWarning)
                            InfoRow("Files changed", "${session.files.changed} · +${session.files.added} / -${session.files.deleted}")
                        }
                    }
                    if (d.filesTouched.isNotEmpty()) {
                        item {
                            WatchCard {
                                SectionHeader("Files touched")
                                d.filesTouched.take(12).forEach { f ->
                                    Text(f, style = MonoSmall, color = WtTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 2.dp))
                                }
                            }
                        }
                    }
                    if (d.steps.isNotEmpty()) {
                        item {
                            WatchCard {
                                SectionHeader("Recent steps (cost per step)")
                                d.steps.take(10).forEach { step ->
                                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("#${step.index}", style = MonoSmall, color = WtTextFaint, modifier = Modifier.width(38.dp))
                                        Text(step.finish ?: "—", style = MaterialTheme.typography.bodySmall, color = WtTextMuted, modifier = Modifier.weight(1f))
                                        Text(step.tokens?.let { Fmt.compact(it.input + it.output) } ?: "—", style = MonoSmall, color = WtTextMuted, modifier = Modifier.width(60.dp))
                                        Text(Fmt.usd(step.cost), style = MonoSmall, color = WtWarning, modifier = Modifier.width(64.dp))
                                    }
                                }
                            }
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Timeline (redacted)")
                            d.parts.take(30).forEach { p ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val c = when (p.status) {
                                        "error" -> WtDanger; "running" -> WtHealthy; "completed" -> WtTextFaint; else -> WtInfo
                                    }
                                    Box(Modifier.size(6.dp).clip(RoundedCornerShape(99.dp)).background(c))
                                    Spacer(Modifier.width(8.dp))
                                    Text(p.name ?: p.kind, style = MaterialTheme.typography.labelSmall, color = WtTextMuted, modifier = Modifier.width(64.dp))
                                    Text(p.summary ?: "", style = MonoSmall, color = WtTextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    if (p.durationMs != null) Text("${p.durationMs}ms", style = MonoSmall, color = WtTextFaint)
                                }
                            }
                        }
                    }
                    if (d.automation != null) {
                        item {
                            WatchCard(onClick = { nav.navigate(Routes.automation(d.automation!!.id)) }) {
                                SectionHeader("Driven by automation")
                                Text(d.automation!!.name, style = MaterialTheme.typography.titleMedium, color = WtText)
                                Text("${d.automation!!.triggerHuman} · next in ${Fmt.duration(d.automation!!.nextInSec)}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }

                if (showExplain) {
                    AlertDialog(
                        onDismissRequest = { showExplain = false },
                        title = { Text("How this state was derived") },
                        text = {
                            Column {
                                Text("State: ${session.stateEnum.label}", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(6.dp))
                                Text(session.stateReason ?: "No reason recorded.", style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Rule: a session is Working when it is marked busy and a tool call or message arrived within ~90s. It is Stalled when it claims to be busy but nothing has happened for over 5 minutes (10 for a running tool).",
                                    style = MaterialTheme.typography.bodySmall, color = WtTextMuted
                                )
                            }
                        },
                        confirmButton = { TextButton(onClick = { showExplain = false }) { Text("Got it") } }
                    )
                }
            }
        }
    }
}
