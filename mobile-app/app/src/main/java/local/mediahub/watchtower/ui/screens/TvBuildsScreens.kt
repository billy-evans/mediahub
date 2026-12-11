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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.*
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

@Composable
fun TvScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<TvResponse>({ repo.tv() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadable.load(); while (true) { delay(5000); loadable.refresh() } }

    fun cmd(body: String) = scope.launch {
        when (val r = repo.tvCommand(body)) {
            is NetResult.Ok -> { message = "Sent"; delay(600); loadable.load() }
            is NetResult.Err -> message = "Failed: ${r.message}"
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("TV", "Google TV Streamer", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val tv = s.data.state
                val online = tv?.online == true
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard(accent = if (online) WtHealthy else WtTextFaint) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("DEVICE", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                                    Text(tv?.deviceName ?: "Google TV Streamer 4K", style = MaterialTheme.typography.titleMedium, color = WtText)
                                }
                                StatusPill(if (online) "ONLINE" else "OFFLINE", if (online) WtHealthy else WtTextFaint)
                            }
                            Spacer(Modifier.height(8.dp))
                            if (online) {
                                Text(tv?.title?.ifBlank { "Nothing playing" } ?: "Nothing playing", style = MaterialTheme.typography.titleLarge, color = WtText)
                                Text("${tv?.mediaType ?: ""} ${if ((tv?.season ?: 0) > 0) "S${tv?.season}E${tv?.episode}" else ""} · ${tv?.playbackState ?: ""}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                                if ((tv?.durationSec ?: 0.0) > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    WtProgress((tv!!.positionSec / tv.durationSec).toFloat(), WtAccent)
                                    Text("${Fmt.duration(tv.positionSec.toLong())} / ${Fmt.duration(tv.durationSec.toLong())}", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                                }
                            } else {
                                Text("The TV app is not reporting. It may be off, or not on the same network.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                            }
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Transport")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledIconButton(onClick = { cmd("""{"command":"toggle"}""") }) { Icon(Icons.Filled.PlayArrow, "Play/pause") }
                                IconButton(onClick = { cmd("""{"command":"stop"}""") }) { Icon(Icons.Filled.Stop, "Stop") }
                                IconButton(onClick = { cmd("""{"command":"seek","positionSec":${((tv?.positionSec ?: 0.0) - 10).coerceAtLeast(0.0)}}""") }) { Icon(Icons.Filled.Replay10, "Back 10s") }
                                IconButton(onClick = { cmd("""{"command":"seek","positionSec":${(tv?.positionSec ?: 0.0) + 10}}""") }) { Icon(Icons.Filled.Forward10, "Forward 10s") }
                                IconButton(onClick = { cmd("""{"command":"setVolume","valueMs":0}""") }) { Icon(Icons.Filled.VolumeMute, "Mute") }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { cmd("""{"command":"subtitleOffset","deltaMs":-250}""") }) { Text("Sub -0.25s") }
                                OutlinedButton(onClick = { cmd("""{"command":"subtitleOffset","deltaMs":250}""") }) { Text("Sub +0.25s") }
                                Text("offset ${tv?.subtitleOffsetMs ?: 0} ms", style = MaterialTheme.typography.bodySmall, color = WtTextMuted, modifier = Modifier.align(Alignment.CenterVertically))
                            }
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Search on the TV")
                            OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Query") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { cmd(buildJsonObject { put("command", "search"); put("title", search) }.toString()) }, enabled = search.isNotBlank()) { Text("Send search") }
                        }
                    }
                    if (message != null) item { Text(message!!, style = MaterialTheme.typography.bodySmall, color = WtHealthy) }
                    s.data.latestBuild?.let { b ->
                        item {
                            WatchCard {
                                SectionHeader("Latest TV build")
                                Text("#${b.code} · ${b.builtAt ?: ""}", style = MonoSmall, color = WtTextMuted)
                                Text(b.note ?: "", style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No TV data", "Nothing to show.")
        }
    }
}

@Composable
fun BuildsScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<BuildsResponse>({ repo.builds() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Builds", "TV and mobile releases", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (s.data.mobile.isNotEmpty()) {
                    item { SectionHeader("Watchtower (mobile)") }
                    items(s.data.mobile) { m ->
                        WatchCard {
                            Text(m.file, style = MaterialTheme.typography.titleSmall, color = WtText)
                            Text("${Fmt.bytes(m.sizeBytes)} · ${m.builtAt ?: ""}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    }
                }
                item { SectionHeader("MediaHub TV") }
                items(s.data.tv) { b -> BuildCard(b) { nav.navigate("build/${b.code}") } }
                item { Spacer(Modifier.height(24.dp)) }
            }
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No builds", "No published build found.")
        }
    }
}

@Composable
private fun BuildCard(b: Build, onClick: () -> Unit) {
    WatchCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("#${b.code} · v${b.version}", style = MaterialTheme.typography.titleSmall, color = WtText)
                Text("${b.lane ?: "app"} · ${b.builtAt ?: ""} · ${Fmt.bytes(b.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
            }
        }
        if (!b.note.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(b.note, style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun BuildDetailScreen(nav: NavHostController, code: Int) {
    val repo = Graph.repo
    val loadable = remember { Loadable<BuildsResponse>({ repo.builds() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Build #$code", null, Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val b = s.data.tv.firstOrNull { it.code == code }
                if (b == null) { EmptyState("Not found", "No build with that number."); return@Column }
                val url = "http://192.168.1.100:8090/builds/${b.file}"
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        WatchCard {
                            Text("Build #${b.code}", style = MaterialTheme.typography.headlineSmall, color = WtText)
                            InfoRow("Version", b.version)
                            InfoRow("Lane", b.lane ?: "app")
                            InfoRow("Built", b.builtAt ?: "—")
                            InfoRow("Size", Fmt.bytes(b.sizeBytes))
                            InfoRow("File", b.file ?: "—", mono = true)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Release notes")
                            Text(b.note ?: "—", style = MaterialTheme.typography.bodyMedium, color = WtTextMuted)
                        }
                    }
                    item {
                        WatchCard {
                            SectionHeader("Download")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(url)); message = "APK URL copied" }) { Text("Copy APK URL") }
                            }
                            if (b.file != null) { Spacer(Modifier.height(12.dp)); QrImage(url) }
                            if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No build", "Nothing to show.")
        }
    }
}
