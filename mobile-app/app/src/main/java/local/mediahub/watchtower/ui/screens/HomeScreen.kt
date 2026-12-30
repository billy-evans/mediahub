package local.mediahub.watchtower.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.data.OpsInboxSummary
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.*
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

@Composable
fun HomeScreen(nav: NavHostController) {
    val repo = Graph.repo
    val overview = remember { Loadable<Overview>({ repo.overview() }) }
    val timeline = remember { Loadable<TimelineResponse>({ repo.timeline(limit = 10) }) }
    val state by overview.state.collectAsState()
    val tl by timeline.state.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    var inboxSummary by remember { mutableStateOf<OpsInboxSummary?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val currentServerUrl by Graph.prefs.serverUrl.collectAsState(initial = "")

    fun openServerPath(pathSuffix: String) {
        val base = Graph.api.baseUrl.ifBlank { currentServerUrl }.trimEnd('/')
        if (base.startsWith("http")) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$base$pathSuffix")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    suspend fun refreshInboxSummary() {
        val r = repo.opsInbox()
        if (r is NetResult.Ok) inboxSummary = r.value.summary
    }

    LaunchedEffect(Unit) {
        overview.load(); timeline.load()
        launch { runCatching { refreshInboxSummary() } }
        while (true) {
            delay(5000)
            overview.refresh(); timeline.refresh()
        }
    }

    WtPullToRefresh(refreshing = refreshing, onRefresh = {
        scope.launch {
            refreshing = true
            overview.load(); timeline.load()
            runCatching { refreshInboxSummary() }
            refreshing = false
        }
    }) {
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 5)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { overview.load() } }
            is UiState.Empty -> EmptyState("No data", "The server returned nothing.")
            is UiState.Content -> {
                val o = s.data
                LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item { Spacer(Modifier.height(8.dp)) }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EnvBanner(o.env ?: "staging", readOnly = false, online = !s.offline, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            if (!s.offline) LiveIndicator()
                        }
                    }
                    if (s.offline) {
                        item { OfflineBanner(s.staleAgeMs) { scope.launch { overview.load() } } }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { nav.navigate(Routes.TV_REMOTE) },
                                colors = ButtonDefaults.buttonColors(containerColor = WtAccent, contentColor = WtText),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("TV Remote", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { openServerPath("/") },
                                border = androidx.compose.foundation.BorderStroke(1.dp, WtBorderStrong),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Cinema", color = WtText, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { nav.navigate(Routes.SERVICES) },
                                border = androidx.compose.foundation.BorderStroke(1.dp, WtBorderStrong),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Services", color = WtText, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    item {
                        val badgeCount = inboxSummary?.badgeCount ?: 0
                        val inboxSub = inboxSummary?.let {
                            if (badgeCount > 0) "${it.openNeeds} needs · ${it.unansweredQuestions} questions" else "All caught up"
                        } ?: "Notes, needs & swarm updates"
                        Surface(
                            color = WtSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (badgeCount > 0) WtAccent else WtBorder),
                            modifier = Modifier.fillMaxWidth().clickable { nav.navigate(Routes.OPS_INBOX) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)
                            ) {
                                Icon(Icons.Filled.Inbox, null, tint = if (badgeCount > 0) WtAccent else WtInfo, modifier = Modifier.size(20.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Ops Inbox",
                                        color = WtText,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        inboxSub,
                                        color = WtTextMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (badgeCount > 0) {
                                    Surface(
                                        color = WtAccent,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            "$badgeCount",
                                            color = WtText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Icon(Icons.Filled.ChevronRight, null, tint = WtTextFaint, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    item { AiHeroCard(o, nav) }
                    item { HealthRing(o.health.state, o.health.alertCount, o.health.reason) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile(
                                "Downloads", o.downloads?.let { "${it.cached}" } ?: "—",
                                sub = o.downloads?.let { "${it.permanent} permanent · ${it.activeSessions} sessions" } ?: "—",
                                accent = WtInfo, modifier = Modifier.weight(1f),
                                onClick = { nav.navigate(Routes.DOWNLOADS) }
                            )
                            MetricTile(
                                "Warehouse", o.warehouse?.let { Fmt.compact(it.hydrated) } ?: "—",
                                sub = o.warehouse?.let { "${Fmt.pct(it.percent)} · ${if (it.running) "running" else "stopped"}" } ?: "—",
                                accent = WtHealthy, modifier = Modifier.weight(1f),
                                progress = o.warehouse?.let { (it.percent / 100.0).toFloat() },
                                onClick = { nav.navigate(Routes.WAREHOUSE) }
                            )
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricTile(
                                "Storage", o.storage?.let { Fmt.bytes(it.freeBytes) } ?: "—",
                                sub = o.storage?.let { "free · ${Fmt.pct(it.percent, 0)} used" } ?: "—",
                                accent = WtAi, modifier = Modifier.weight(1f),
                                onClick = { nav.navigate(Routes.STORAGE) }
                            )
                            MetricTile(
                                "Server", o.system?.let { "${it.cpuPercent}% CPU" } ?: "—",
                                sub = o.system?.let { "RAM ${it.ramPercent}% · load ${it.loadAvg1m ?: "—"}" } ?: "—",
                                accent = WtWarning, modifier = Modifier.weight(1f),
                                onClick = { nav.navigate(Routes.SYSTEM) }
                            )
                        }
                    }
                    item {
                        MetricTile(
                            "OpenRouter credit", o.spend?.let { Fmt.usd(it.remaining) } ?: "—",
                            sub = o.spend?.let { "of ${Fmt.usd(it.total)} · ${o.alerts.count { a -> a.source == "spend" }} spend alerts" } ?: "—",
                            accent = if ((o.spend?.remaining ?: 99.0) < 10) WtWarning else WtHealthy,
                            onClick = { nav.navigate(Routes.SPEND) }
                        )
                    }
                    item { QuickActions(o, nav) }
                    item { SectionHeader("Live activity") }
                    when (val t = tl) {
                        is UiState.Content -> if (t.data.items.isEmpty()) {
                            item { Text("No recent events.", color = WtTextMuted, style = MaterialTheme.typography.bodySmall) }
                        } else {
                            items(t.data.items) { ev -> TimelineRow(ev) }
                        }
                        is UiState.Loading -> item { LoadingState(rows = 2) }
                        else -> item { Text("Activity unavailable.", color = WtTextMuted, style = MaterialTheme.typography.bodySmall) }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun AiHeroCard(o: Overview, nav: NavHostController) {
    val hero = o.ai.hero
    val working = o.ai.workingCount
    WatchCard(accent = aiStateColor(AiState.from(o.ai.state)), onClick = {
        if (hero != null) nav.navigate(Routes.agent(hero.id)) else nav.navigate(Routes.AGENTS)
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AI RUNTIME", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(aiStateColor(AiState.from(o.ai.state)), active = working > 0)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            !o.ai.available -> "AI status unavailable"
                            working > 1 -> "$working agents working"
                            working == 1 -> "Working"
                            o.ai.state == "stalled" -> "Stalled"
                            o.ai.state == "failed" -> "Failed"
                            else -> "Idle"
                        },
                        style = MaterialTheme.typography.headlineSmall, color = WtText
                    )
                }
            }
            StatusPill(o.ai.state.uppercase(), aiStateColor(AiState.from(o.ai.state)))
        }

        if (hero != null) {
            Spacer(Modifier.height(10.dp))
            Text(hero.title, style = MaterialTheme.typography.titleMedium, color = WtText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                listOfNotNull(
                    hero.model,
                    hero.variant?.let { "v$it" },
                    hero.provider
                ).joinToString(" · "),
                style = MonoSmall, color = WtTextMuted
            )
            Spacer(Modifier.height(10.dp))
            Row {
                HeroStat("STEP", hero.currentTool ?: (hero.currentStepSummary?.take(24) ?: "—"), Modifier.weight(1f))
                HeroStat("ELAPSED", Fmt.duration(hero.elapsedSec), Modifier.weight(1f))
                HeroStat("COST", Fmt.usd(hero.cost), Modifier.weight(1f))
                HeroStat("IDLE", Fmt.agoFromSec(hero.lastActivitySec), Modifier.weight(1f))
            }
            if (!hero.currentStepSummary.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(hero.currentStepSummary, style = MonoSmall, color = WtTextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Spacer(Modifier.height(8.dp))
            val next = o.nextAutomation
            Text(
                if (next != null) "Next run: ${next.name} in ${Fmt.duration(next.inSec)}" else "No scheduled automation.",
                style = MaterialTheme.typography.bodyMedium, color = WtTextMuted
            )
        }
        if (!o.ai.available && o.ai.error != null) {
            Spacer(Modifier.height(6.dp))
            Text(o.ai.error, style = MaterialTheme.typography.bodySmall, color = WtDanger)
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
        Text(value, style = MaterialTheme.typography.titleSmall, color = WtText, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickActions(o: Overview, nav: NavHostController) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = { nav.navigate(Routes.AGENTS) }, label = { Text("Agents") }, leadingIcon = { Icon(Icons.Filled.SmartToy, null, Modifier.size(16.dp)) })
        AssistChip(onClick = { nav.navigate(Routes.ALERTS) }, label = { Text("Alerts (${o.health.alertCount})") }, leadingIcon = { Icon(Icons.Filled.NotificationsActive, null, Modifier.size(16.dp)) })
        AssistChip(onClick = { nav.navigate(Routes.INCIDENT) }, label = { Text("Incident") }, leadingIcon = { Icon(Icons.Filled.Warning, null, Modifier.size(16.dp)) })
    }
}

@Composable
private fun TimelineRow(ev: TimelineItem) {
    val color = severityColor(ev.severity)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(WtSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(99.dp)).background(color))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(ev.title, style = MaterialTheme.typography.bodyMedium, color = WtText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!ev.detail.isNullOrBlank()) Text(ev.detail, style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(Fmt.ago(parseIso(ev.at)), style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
    }
}

fun parseIso(iso: String?): Long? = try {
    if (iso.isNullOrBlank()) null else java.time.Instant.parse(iso).toEpochMilli()
} catch (_: Exception) {
    try { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() } catch (_: Exception) { null }
}
