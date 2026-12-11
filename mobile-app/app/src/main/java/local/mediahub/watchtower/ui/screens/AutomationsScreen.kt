package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.Automation
import local.mediahub.watchtower.domain.AutomationsResponse
import local.mediahub.watchtower.domain.Fmt
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

@Composable
fun AutomationsScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<AutomationsResponse>({ repo.automations() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { loadable.load(); while (true) { delay(10000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Automations", "Scheduled agent runs", Modifier.padding(horizontal = 20.dp))
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No automations", "Nothing is scheduled.")
            is UiState.Content -> LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(s.data.items) { a -> AutomationCard(a) { nav.navigate(Routes.automation(a.id)) } }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
fun AutomationCard(a: Automation, onClick: () -> Unit) {
    val statusColor = when (a.status) {
        "active" -> WtHealthy; "paused" -> WtWarning; "done" -> WtTextMuted; else -> WtTextFaint
    }
    WatchCard(accent = statusColor, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Schedule, null, tint = statusColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.titleMedium, color = WtText)
                Text("${a.triggerHuman ?: a.trigger?.type ?: "?"} · ${a.status}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
            }
            if (a.nextInSec != null && a.status == "active") {
                StatusPill("in ${Fmt.duration(a.nextInSec)}", WtInfo)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row {
            MiniStat("RUNS", a.runCount.toString())
            MiniStat("FAILURES", a.failures.toString(), if (a.failures > 0) WtDanger else WtText)
            MiniStat("LAST", a.lastOutcome ?: "—")
            if (a.expiresAt != null) MiniStat("EXPIRES", Fmt.duration((a.expiresAt - System.currentTimeMillis()) / 1000))
        }
    }
}

@Composable
fun AutomationDetailScreen(nav: NavHostController, id: String) {
    val repo = Graph.repo
    val loadable = remember(id) { Loadable<AutomationsResponse>({ repo.automations() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(id) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Automation", null, Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val a = s.data.items.firstOrNull { it.id == id }
                if (a == null) { EmptyState("Not found", "This automation no longer exists."); return@Column }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard {
                            Text(a.name, style = MaterialTheme.typography.titleLarge, color = WtText)
                            Spacer(Modifier.height(4.dp))
                            StatusPill(a.status.uppercase(), if (a.status == "active") WtHealthy else WtWarning)
                            Spacer(Modifier.height(10.dp))
                            InfoRow("Trigger", a.triggerHuman ?: "—")
                            InfoRow("Timezone", a.tz ?: "—")
                            InfoRow("Next run", if (a.nextInSec != null) "in ${Fmt.duration(a.nextInSec)}" else "—")
                            InfoRow("Run count", a.runCount.toString())
                            InfoRow("Failures", a.failures.toString(), valueColor = if (a.failures > 0) WtDanger else WtText)
                            InfoRow("Last run", Fmt.ago(a.lastRunAt))
                            InfoRow("Last outcome", a.lastOutcome ?: "—")
                            InfoRow("Expires", a.expiresAt?.let { Fmt.ago(it) } ?: "never")
                            Spacer(Modifier.height(8.dp))
                            CopyableId("Automation ID", a.id)
                            if (a.sessionId != null) {
                                Spacer(Modifier.height(6.dp))
                                CopyableId("Target session", a.sessionId)
                            }
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Prompt (redacted)")
                            Text(a.promptSummary ?: "—", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Last output")
                            Text(a.lastOutput ?: "—", style = MonoSmall, color = WtTextMuted)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Control")
                            Text(
                                "OpenCode owns the automation table. Watchtower is read-only here by design — it never writes to the OpenCode database. Pausing is available from the OpenCode side.",
                                style = MaterialTheme.typography.bodySmall, color = WtTextMuted
                            )
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No automation", "Nothing to show.")
        }
    }
}
