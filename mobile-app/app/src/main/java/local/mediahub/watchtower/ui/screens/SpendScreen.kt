package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import kotlinx.coroutines.launch
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.Fmt
import local.mediahub.watchtower.domain.Spend
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

private val RANGES = listOf("24h", "7d", "30d", "all")

@Composable
fun SpendScreen(nav: NavHostController) {
    val repo = Graph.repo
    var range by remember { mutableStateOf("30d") }
    val loadable = remember(range) { Loadable<Spend>({ repo.spend(range) }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(range) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Spend", "OpenRouter credits and usage", Modifier.weight(1f))
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(RANGES) { r ->
                FilterChip(selected = range == r, onClick = { range = r }, label = { Text(r) })
            }
        }
        Spacer(Modifier.height(6.dp))
        when (val s = state) {
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No spend data", "The observatory returned nothing.")
            is UiState.Content -> {
                val sp = s.data
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard(accent = if (sp.credits.remaining < 10) WtWarning else WtHealthy) {
                            Text("REMAINING CREDIT", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                            Text(Fmt.usd(sp.credits.remaining), style = MaterialTheme.typography.displaySmall, color = if (sp.credits.remaining < 10) WtWarning else WtHealthy)
                            Text("of ${Fmt.usd(sp.credits.total)} · ${Fmt.usd(sp.credits.used)} used", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            Spacer(Modifier.height(8.dp))
                            WtProgress(if (sp.credits.total > 0) (sp.credits.used / sp.credits.total).toFloat() else 0f, WtAccent)
                        }
                    }
                    sp.totals?.let { t ->
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                MetricTile("Requests", Fmt.compact(t.requests), accent = WtInfo, modifier = Modifier.weight(1f))
                                MetricTile("Tokens", Fmt.compact(t.totalTokens), accent = WtAi, modifier = Modifier.weight(1f))
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                MetricTile("Usage ($range)", Fmt.usd(t.usage), accent = WtWarning, modifier = Modifier.weight(1f))
                                MetricTile("Cache hit", Fmt.pct(t.cacheHitRate), accent = WtHealthy, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (sp.accounts.isNotEmpty()) {
                        item { SectionHeader("Accounts") }
                        items(sp.accounts) { acc ->
                            WatchCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(acc.name, style = MaterialTheme.typography.titleMedium, color = WtText)
                                        Text(acc.keyMask ?: "—", style = MonoSmall, color = WtTextMuted)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(Fmt.usd(acc.remaining), style = MaterialTheme.typography.titleMedium, color = if (acc.remaining < 3) WtDanger else WtText)
                                        Text("of ${Fmt.usd(acc.totalCredits)}", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                                    }
                                }
                                if (acc.lastSyncAt != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Text("last sync ${acc.lastSyncStatus ?: "?"} · ${Fmt.ago(parseIso(acc.lastSyncAt))}", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                                }
                            }
                        }
                    }
                    if (sp.heatmap.isNotEmpty()) {
                        item { SectionHeader("365-day activity") }
                        item {
                            WatchCard {
                                Heatmap(sp.heatmap.map { it.day.hashCode().toLong() to it.usage })
                                Spacer(Modifier.height(6.dp))
                                Text("Shading is spend per day.", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                            }
                        }
                    }
                    if (sp.topModels.isNotEmpty()) {
                        item { SectionHeader("Top models") }
                        items(sp.topModels.take(12)) { m ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(m.modelName ?: m.model, style = MaterialTheme.typography.bodyMedium, color = WtText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("${m.providerCount} provider(s)", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                            }
                        }
                    }
                    if (sp.syncLogs.isNotEmpty()) {
                        item { SectionHeader("Sync log") }
                        items(sp.syncLogs) { l ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(l.accountName ?: "—", style = MonoSmall, color = WtTextMuted, modifier = Modifier.width(70.dp))
                                Text(l.status ?: "—", style = MaterialTheme.typography.bodySmall, color = if (l.status == "ok") WtHealthy else WtWarning, modifier = Modifier.width(50.dp))
                                Text(l.message ?: "${l.records} records", style = MaterialTheme.typography.bodySmall, color = WtTextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}
