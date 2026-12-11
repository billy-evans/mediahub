package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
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
import local.mediahub.watchtower.data.AlertsResponse
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.*
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

@Composable
fun AlertsScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<AlertsResponse>({ repo.alerts() }) }
    val rules = remember { Loadable<AlertRulesResponse>({ repo.alertRules() }) }
    val state by loadable.state.collectAsState()
    val rulesState by rules.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { loadable.load(); rules.load(); while (true) { delay(8000); loadable.refresh() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Alerts", "Rules, severity and acknowledgements", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Content -> {
                val data = s.data
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item { HealthRing(data.health.state, data.health.alertCount, data.health.reason) }
                    if (data.items.isEmpty()) {
                        item { EmptyState("No alerts", "Everything is okay. Alerts appear here when something needs attention.") }
                    } else {
                        items(data.items) { a -> AlertCard(a, nav) { id -> scope.launch { when (repo.ackAlert(id)) { is NetResult.Ok -> loadable.load(); else -> {} } } } }
                    }
                    item { SectionHeader("Alert rules") }
                    when (val rs = rulesState) {
                        is UiState.Content -> items(rs.data.items) { rule -> RuleRow(rule) { nav.navigate(Routes.alertRule(rule.id)) } }
                        else -> item { Text("Rules unavailable.", color = WtTextMuted, style = MaterialTheme.typography.bodySmall) }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Empty -> EmptyState("No alerts", "Everything is okay.")
        }
    }
    if (message != null) {
        Snackbar(action = { TextButton(onClick = { message = null }) { Text("OK") } }) { Text(message!!) }
    }
}

@Composable
fun AlertCard(a: Alert, nav: NavHostController, onAck: (String) -> Unit) {
    val color = severityColor(a.severity)
    WatchCard(accent = color, onClick = { nav.navigate(Routes.alert(a.id)) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(a.severity.uppercase(), color)
            Spacer(Modifier.width(8.dp))
            Text(a.source, style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
            Spacer(Modifier.weight(1f))
            Text(Fmt.ago(a.since), style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
        }
        Spacer(Modifier.height(8.dp))
        Text(a.title, style = MaterialTheme.typography.titleMedium, color = WtText)
        if (!a.detail.isNullOrBlank()) {
            Text(a.detail, style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (a.link != null) TextButton(onClick = { a.link?.let { nav.navigate(deepLinkToRoute(it)) } }) { Text("Open") }
            TextButton(onClick = { onAck(a.id) }) { Text("Acknowledge") }
        }
    }
}

@Composable
private fun RuleRow(rule: AlertRule, onEdit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(WtSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusPill(rule.severity.uppercase(), severityColor(rule.severity))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(rule.kind.replace('_', ' '), style = MaterialTheme.typography.bodyMedium, color = WtText)
            Text(if (rule.enabled) "enabled" else "disabled", style = MaterialTheme.typography.bodySmall, color = if (rule.enabled) WtHealthy else WtTextFaint)
        }
        if (rule.threshold != null) Text(rule.threshold.toString(), style = MonoSmall, color = WtTextMuted)
    }
}

fun deepLinkToRoute(link: String): String {
    // mediahub://agent/{id} etc → nav route
    val rest = link.removePrefix("mediahub://")
    val parts = rest.split("/")
    return when (parts.firstOrNull()) {
        "agent" -> parts.getOrNull(1)?.let { Routes.agent(it) } ?: Routes.AGENTS
        "torrent" -> parts.getOrNull(1)?.let { Routes.torrent(it) } ?: Routes.DOWNLOADS
        "alert" -> parts.getOrNull(1)?.let { Routes.alert(it) } ?: Routes.ALERTS
        "spend" -> Routes.SPEND
        "storage" -> Routes.STORAGE
        "system" -> Routes.SYSTEM
        "warehouse" -> Routes.WAREHOUSE
        else -> Routes.HOME
    }
}

@Composable
fun AlertDetailScreen(nav: NavHostController, id: String) {
    val repo = Graph.repo
    val loadable = remember { Loadable<AlertsResponse>({ repo.alerts() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showSnooze by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Alert", null, Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val a = s.data.items.firstOrNull { it.id == id }
                if (a == null) {
                    EmptyState("Alert cleared", "This alert is no longer active — that is good news.")
                    return@Column
                }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard(accent = severityColor(a.severity)) {
                            StatusPill(a.severity.uppercase(), severityColor(a.severity))
                            Spacer(Modifier.height(8.dp))
                            Text(a.title, style = MaterialTheme.typography.titleLarge, color = WtText)
                            Text(a.detail ?: "", style = MaterialTheme.typography.bodyMedium, color = WtTextMuted)
                            Spacer(Modifier.height(8.dp))
                            InfoRow("Source", a.source)
                            InfoRow("Since", Fmt.ago(a.since))
                            InfoRow("Acknowledged", a.ackedAt?.let { Fmt.ago(it) } ?: "no")
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("How this was derived")
                            Text(derivationFor(a), style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Runbook")
                            Text(Runbooks.forAlert(a.runbook ?: a.source), style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Actions")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { scope.launch { repo.ackAlert(a.id); result = "Acknowledged"; loadable.load() } }) { Text("Acknowledge") }
                                OutlinedButton(onClick = { showSnooze = true }) { Text("Snooze") }
                                if (a.link != null) OutlinedButton(onClick = { nav.navigate(deepLinkToRoute(a.link!!)) }) { Text("Open component") }
                            }
                            if (result != null) { Spacer(Modifier.height(8.dp)); Text(result!!, style = MaterialTheme.typography.bodySmall, color = WtHealthy) }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No alert", "Nothing to show.")
        }
    }
    if (showSnooze) {
        AlertDialog(
            onDismissRequest = { showSnooze = false },
            title = { Text("Snooze this alert") },
            text = { Text("Hide it for a while. It returns when the condition is still true.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repo.snoozeAlert(id, 30); result = "Snoozed 30 min"; loadable.load() }
                    showSnooze = false
                }) { Text("30 minutes") }
            },
            dismissButton = { TextButton(onClick = { showSnooze = false }) { Text("Cancel") } }
        )
    }
}

private fun derivationFor(a: Alert): String = when {
    a.id.startsWith("stall:") -> "Derived from a session that is marked busy but has had no tool call or message for over 5 minutes."
    a.id.startsWith("fail:") -> "Derived from the session's last idle outcome being failed, or its last tool erroring."
    a.id.startsWith("auto:") -> "Derived from the automation's last outcome recording an error."
    a.id.startsWith("credit:") -> "Derived from the Observatory: remaining credit is below the threshold."
    a.id == "disk:high" -> "Derived from drive telemetry: used space is above 90%."
    a.id == "cpu:high" -> "Derived from server health: CPU load is above 90%."
    a.id == "wh:stopped" -> "Derived from the warehouse state: the import worker is not running."
    else -> "Derived from a Watchtower alert rule."
}

@Composable
fun AlertRuleEditorScreen(nav: NavHostController, id: String) {
    val repo = Graph.repo
    val loadable = remember { Loadable<AlertRulesResponse>({ repo.alertRules() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var threshold by remember { mutableStateOf("") }
    var severity by remember { mutableStateOf("warning") }
    var enabled by remember { mutableStateOf(true) }
    var saved by remember { mutableStateOf(false) }
    var rule by remember { mutableStateOf<AlertRule?>(null) }

    LaunchedEffect(Unit) { loadable.load() }
    LaunchedEffect(state) {
        (state as? UiState.Content)?.data?.items?.firstOrNull { it.id == id }?.let {
            rule = it; threshold = it.threshold?.toString() ?: ""; severity = it.severity; enabled = it.enabled
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Alert rule", id, Modifier.weight(1f))
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            WatchCard {
                Text(rule?.kind?.replace('_', ' ') ?: id, style = MaterialTheme.typography.titleMedium, color = WtText)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = threshold, onValueChange = { threshold = it }, label = { Text("Threshold") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Enabled", Modifier.weight(1f), color = WtText)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Spacer(Modifier.height(8.dp))
                Text("Severity", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("info", "warning", "critical").forEach { sev ->
                        FilterChip(selected = severity == sev, onClick = { severity = sev }, label = { Text(sev) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val r = AlertRule(id = id, kind = rule?.kind ?: id, enabled = enabled, severity = severity, threshold = threshold.toDoubleOrNull(), channels = listOf("local"))
                        scope.launch { when (repo.saveAlertRule(r)) { is NetResult.Ok -> saved = true; else -> {} } }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save rule") }
                if (saved) { Spacer(Modifier.height(8.dp)); Text("Saved.", color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
