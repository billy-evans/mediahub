package local.mediahub.watchtower.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.data.SmartSearchItem
import local.mediahub.watchtower.data.TvFleetDevice
import local.mediahub.watchtower.data.TvQueueItem
import local.mediahub.watchtower.data.TvRemoteCommands
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvRemoteScreen(nav: NavHostController) {
    val repo = Graph.repo
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val serverUrl by Graph.prefs.serverUrl.collectAsState(initial = "")

    var devices by remember { mutableStateOf<List<TvFleetDevice>>(emptyList()) }
    var selectedId by remember { mutableStateOf("all") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var screenBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var capturingScreen by remember { mutableStateOf(false) }
    var logLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var loadingLogs by remember { mutableStateOf(false) }
    var logFilter by remember { mutableStateOf("") }
    var queue by remember { mutableStateOf<List<TvQueueItem>>(emptyList()) }
    var loadingQueue by remember { mutableStateOf(false) }
    var queueBusy by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<SmartSearchItem>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchExecuted by remember { mutableStateOf(false) }
    var tvVolume by remember { mutableStateOf(50) }
    var tvMuted by remember { mutableStateOf(false) }

    fun fetchLogs() {
        val target = selectedId.takeIf { it.isNotBlank() && it != "all" }
            ?: devices.firstOrNull { it.adbTarget.isNotBlank() }?.deviceId
            ?: devices.firstOrNull()?.deviceId
        if (target.isNullOrBlank()) {
            statusBanner = "No TV available to fetch logs."
            return
        }
        scope.launch {
            loadingLogs = true
            statusBanner = "Fetching live TV logcat…"
            when (val r = repo.tvLogcat(target, 100)) {
                is NetResult.Ok -> {
                    logLines = r.value.lines
                    statusBanner = "Fetched ${r.value.lines.size} logcat lines"
                }
                is NetResult.Err -> statusBanner = "Logcat failed: ${r.message}"
            }
            loadingLogs = false
        }
    }

    fun captureScreen() {
        val target = selectedId.takeIf { it.isNotBlank() && it != "all" }
            ?: devices.firstOrNull { it.adbTarget.isNotBlank() }?.deviceId
            ?: devices.firstOrNull()?.deviceId
        if (target.isNullOrBlank()) {
            statusBanner = "No TV available to capture."
            return
        }
        scope.launch {
            capturingScreen = true
            statusBanner = "Capturing live TV screen…"
            when (val r = repo.tvScreenshotBytes(target)) {
                is NetResult.Ok -> {
                    val bmp = withContext(Dispatchers.Default) {
                        BitmapFactory.decodeByteArray(r.value, 0, r.value.size)?.asImageBitmap()
                    }
                    if (bmp != null) {
                        screenBitmap = bmp
                        statusBanner = "Live TV screen captured (${r.value.size / 1024} KB)"
                    } else {
                        statusBanner = "Could not decode TV screenshot PNG."
                    }
                }
                is NetResult.Err -> statusBanner = "Capture failed: ${r.message}"
            }
            capturingScreen = false
        }
    }

    fun refreshFleet() {
        scope.launch {
            loading = true
            when (val r = repo.tvControlDevices()) {
                is NetResult.Ok -> {
                    devices = r.value.devices
                    if (selectedId == "all" && devices.isNotEmpty()) {
                        selectedId = devices.firstOrNull { it.online }?.deviceId ?: devices.first().deviceId
                    }
                }
                is NetResult.Err -> statusBanner = "Fleet load failed: ${r.message}"
            }
            loading = false
        }
    }

    fun sendCmd(command: String, extras: Map<String, Any> = emptyMap()) {
        val target = selectedId.ifBlank { "all" }
        val body = buildJsonObject {
            put("command", command)
            extras.forEach { (k, v) ->
                when (v) {
                    is String -> put(k, v)
                    is Int -> put(k, v)
                    is Boolean -> put(k, v)
                }
            }
        }.toString()
        scope.launch {
            when (val r = repo.sendTvControlCommand(target, body)) {
                is NetResult.Ok -> statusBanner = "Sent: $command"
                is NetResult.Err -> statusBanner = "Failed: ${r.message}"
            }
        }
    }

    fun refreshQueue() {
        scope.launch {
            loadingQueue = true
            when (val r = repo.tvQueue()) {
                is NetResult.Ok -> queue = r.value
                is NetResult.Err -> statusBanner = "Queue load failed: ${r.message}"
            }
            loadingQueue = false
        }
    }

    fun playNextOnTv() {
        if (queue.isEmpty() || queueBusy) return
        val target = selectedId.ifBlank { "all" }
        scope.launch {
            queueBusy = true
            when (val r = repo.playNextQueued(target)) {
                is NetResult.Ok -> {
                    statusBanner = r.value.message ?: "Playing next queued item"
                    when (val q = repo.tvQueue()) {
                        is NetResult.Ok -> queue = q.value
                        is NetResult.Err -> statusBanner = "Queue refresh failed: ${q.message}"
                    }
                }
                is NetResult.Err -> statusBanner = "Play next failed: ${r.message}"
            }
            queueBusy = false
        }
    }

    fun removeQueueItem(item: TvQueueItem) {
        if (queueBusy) return
        scope.launch {
            queueBusy = true
            when (val r = repo.removeTvQueueItem(item.id)) {
                is NetResult.Ok -> {
                    queue = r.value
                    statusBanner = "Removed from queue: ${item.title}"
                }
                is NetResult.Err -> statusBanner = "Remove failed: ${r.message}"
            }
            queueBusy = false
        }
    }

    fun clearQueue() {
        if (queue.isEmpty() || queueBusy) return
        scope.launch {
            queueBusy = true
            when (val r = repo.clearTvQueue()) {
                is NetResult.Ok -> {
                    queue = r.value
                    statusBanner = "Shared queue cleared"
                }
                is NetResult.Err -> statusBanner = "Clear queue failed: ${r.message}"
            }
            queueBusy = false
        }
    }

    fun runSmartSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            searchResults = emptyList()
            searchExecuted = false
            return
        }
        scope.launch {
            searching = true
            when (val r = repo.searchSmart(q, limit = 20)) {
                is NetResult.Ok -> {
                    searchResults = r.value.take(6)
                    searchExecuted = true
                }
                is NetResult.Err -> {
                    statusBanner = "Search failed: ${r.message}"
                    searchExecuted = true
                }
            }
            searching = false
        }
    }

    fun queueSearchItem(item: SmartSearchItem) {
        if (queueBusy) return
        val isTv = item.resolvedMediaType == "tv"
        scope.launch {
            queueBusy = true
            when (val r = repo.addTvQueueItem(
                mediaType = item.resolvedMediaType,
                tmdbId = item.id,
                title = item.resolvedTitle,
                season = if (isTv) 1 else null,
                episode = if (isTv) 1 else null
            )) {
                is NetResult.Ok -> {
                    queue = r.value
                    statusBanner = "Queued: ${item.resolvedTitle}"
                }
                is NetResult.Err -> statusBanner = "Queue add failed: ${r.message}"
            }
            queueBusy = false
        }
    }

    fun castSearchItem(item: SmartSearchItem) {
        if (queueBusy) return
        val target = selectedId.ifBlank { "all" }
        val isTv = item.resolvedMediaType == "tv"
        scope.launch {
            queueBusy = true
            when (val r = repo.castToTv(
                deviceId = target,
                mediaType = item.resolvedMediaType,
                tmdbId = item.id,
                title = item.resolvedTitle,
                season = if (isTv) 1 else null,
                episode = if (isTv) 1 else null
            )) {
                is NetResult.Ok -> statusBanner = r.value.message ?: "Casting to TV: ${item.resolvedTitle}"
                is NetResult.Err -> statusBanner = "Cast failed: ${r.message}"
            }
            queueBusy = false
        }
    }

    LaunchedEffect(Unit) {
        refreshFleet()
        refreshQueue()
    }

    Scaffold(
        containerColor = WtBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = WtSurface, titleContentColor = WtText),
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = WtText)
                    }
                },
                title = { Text("TV Remote & Fleet", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = {
                        refreshFleet()
                        refreshQueue()
                    }) {
                        Icon(Icons.Filled.Refresh, "Refresh", tint = WtText)
                    }
                }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 14.dp)
        ) {
            statusBanner?.let { msg ->
                item {
                    Surface(
                        color = WtElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, WtInfo),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(msg, color = WtText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                    }
                }
            }

            // Fleet Selector
            item {
                Text("CONNECTED TV FLEET", color = WtTextFaint, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(6.dp))
                if (loading && devices.isEmpty()) {
                    Text("Loading TVs…", color = WtTextMuted, style = MaterialTheme.typography.bodySmall)
                } else if (devices.isEmpty()) {
                    Text("No TVs registered yet. Open MediaHub TV to pair automatically.", color = WtTextMuted, style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        devices.forEach { dev ->
                            val isSelected = dev.deviceId == selectedId
                            val label = dev.friendlyName.ifBlank { dev.modelName.ifBlank { dev.deviceId } }
                            val ls = dev.lastState
                            Surface(
                                color = if (isSelected) WtElevated else WtSurface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (isSelected) WtAccent else WtBorder),
                                modifier = Modifier.fillMaxWidth().clickable { selectedId = dev.deviceId }
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(
                                            Modifier.size(9.dp).clip(CircleShape)
                                                .background(if (dev.online) WtHealthy else WtTextFaint)
                                        )
                                        Text(label, color = WtText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Build ${dev.buildCode}", color = WtTextMuted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    val metaParts = buildList {
                                        if (ls.currentScreen.isNotBlank()) add(ls.currentScreen)
                                        if (ls.heapUsedMb != null && ls.heapMaxMb != null) add("RAM ${ls.heapUsedMb.toInt()}/${ls.heapMaxMb.toInt()} MB")
                                        if (ls.rttMs != null) add("${ls.rttMs.toInt()} ms")
                                        if (ls.playerEngine.isNotBlank()) add(ls.playerEngine)
                                        if (ls.videoResolution.isNotBlank()) add(ls.videoResolution)
                                    }
                                    if (metaParts.isNotEmpty()) {
                                        Text(metaParts.joinToString(" · "), color = WtTextMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (ls.title.isNotBlank()) {
                                        Text("Now Playing: ${ls.title}", color = WtInfo, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Native Touch D-Pad
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("VIRTUAL TV D-PAD", color = WtTextFaint, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                        DpadKey("▲", Modifier.width(78.dp)) { sendCmd("dpad", mapOf("key" to "up")) }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DpadKey("◀", Modifier.width(78.dp)) { sendCmd("dpad", mapOf("key" to "left")) }
                            Button(
                                onClick = { sendCmd("dpad", mapOf("key" to "center")) },
                                colors = ButtonDefaults.buttonColors(containerColor = WtAccent, contentColor = WtText),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.width(78.dp).height(52.dp)
                            ) { Text("OK", fontWeight = FontWeight.Black) }
                            DpadKey("▶", Modifier.width(78.dp)) { sendCmd("dpad", mapOf("key" to "right")) }
                        }
                        DpadKey("▼", Modifier.width(78.dp)) { sendCmd("dpad", mapOf("key" to "down")) }
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ActionChip("Back", Modifier.weight(1f)) { sendCmd("dpad", mapOf("key" to "back")) }
                            ActionChip("Home", Modifier.weight(1f)) { sendCmd("dpad", mapOf("key" to "home")) }
                            ActionChip("Menu", Modifier.weight(1f)) { sendCmd("dpad", mapOf("key" to "menu")) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            ActionChip("Play/Pause", Modifier.weight(1.25f)) { sendCmd("toggle") }
                            ActionChip("Vol −", Modifier.weight(1f)) {
                                tvVolume = TvRemoteCommands.stepVolume(tvVolume, -10)
                                tvMuted = false
                                sendCmd("setVolume", mapOf("volume" to tvVolume))
                            }
                            ActionChip(if (tvMuted) "Unmute" else "Mute", Modifier.weight(1f)) {
                                tvMuted = !tvMuted
                                sendCmd("mute", mapOf("muted" to tvMuted))
                            }
                            ActionChip("Vol +", Modifier.weight(1f)) {
                                tvVolume = TvRemoteCommands.stepVolume(tvVolume, 10)
                                tvMuted = false
                                sendCmd("setVolume", mapOf("volume" to tvVolume))
                            }
                        }
                    }
                }
            }

            // Playback & Subtitles
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("PLAYBACK & SUBTITLES", color = WtTextFaint, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ActionChip("Play / Pause", Modifier.weight(1f)) { sendCmd("toggle") }
                            ActionChip("Stop", Modifier.weight(1f)) { sendCmd("stop") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ActionChip("Sub -100ms", Modifier.weight(1f)) { sendCmd("subtitleOffset", mapOf("deltaMs" to -100)) }
                            ActionChip("Sub +100ms", Modifier.weight(1f)) { sendCmd("subtitleOffset", mapOf("deltaMs" to 100)) }
                        }
                    }
                }
            }

            // Live TV Screen Capture Card
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("LIVE TV SCREEN", color = WtTextFaint, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                            Button(
                                onClick = { captureScreen() },
                                enabled = !capturingScreen,
                                colors = ButtonDefaults.buttonColors(containerColor = WtInfo, contentColor = WtText),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(if (capturingScreen) "Capturing…" else "Capture Screen", maxLines = 1, softWrap = false)
                            }
                        }
                        screenBitmap?.let { bmp ->
                            Image(
                                bitmap = bmp,
                                contentDescription = "Live TV Screenshot",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(WtBackground)
                            )
                        }
                    }
                }
            }

            // Live TV Logcat Card
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "LIVE TV LOGCAT",
                                color = WtTextMuted,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black
                            )
                            Button(
                                onClick = { fetchLogs() },
                                enabled = !loadingLogs,
                                colors = ButtonDefaults.buttonColors(containerColor = WtInfo, contentColor = WtText),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(if (loadingLogs) "Fetching…" else "Fetch Logs", maxLines = 1, softWrap = false)
                            }
                        }
                        if (logLines.isNotEmpty()) {
                            val filteredLines = remember(logLines, logFilter) {
                                val q = logFilter.trim()
                                if (q.isEmpty()) logLines else logLines.filter { it.contains(q, ignoreCase = true) }
                            }
                            OutlinedTextField(
                                value = logFilter,
                                onValueChange = { logFilter = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        "Filter logs (e.g. MediaHub, Error)…",
                                        color = WtTextMuted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = WtText),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = WtInfo,
                                    unfocusedBorderColor = WtBorder,
                                    focusedContainerColor = WtBackground,
                                    unfocusedContainerColor = WtBackground,
                                    cursorColor = WtAccent,
                                    focusedTextColor = WtText,
                                    unfocusedTextColor = WtText
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Surface(
                                color = WtBackground,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, WtBorder),
                                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)
                            ) {
                                val logScroll = rememberScrollState()
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(logScroll)
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (filteredLines.isEmpty()) {
                                        Text(
                                            "No log lines match \"$logFilter\".",
                                            style = MonoSmall,
                                            color = WtTextMuted
                                        )
                                    } else {
                                        filteredLines.forEach { line ->
                                            Text(
                                                text = line,
                                                style = MonoSmall,
                                                color = WtText
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Shared Up-Next Queue Card
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    "SHARED UP-NEXT QUEUE",
                                    color = WtTextFaint,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (queue.isNotEmpty()) {
                                    Surface(
                                        color = WtElevated,
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, WtBorder)
                                    ) {
                                        Text(
                                            "${queue.size}",
                                            color = WtTextMuted,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { clearQueue() },
                                enabled = queue.isNotEmpty() && !queueBusy,
                                border = BorderStroke(1.dp, WtBorderStrong),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = WtElevated,
                                    contentColor = WtText,
                                    disabledContentColor = WtTextFaint
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Clear", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (loadingQueue && queue.isEmpty()) {
                            Text(
                                "Loading queue…",
                                color = WtTextMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (queue.isEmpty()) {
                            Text(
                                "Queue is empty",
                                color = WtTextMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                queue.forEachIndexed { index, item ->
                                    val isTv = item.mediaType.equals("tv", ignoreCase = true)
                                    Surface(
                                        color = WtElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (index == 0) WtAccent else WtBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                                        ) {
                                            Surface(
                                                color = WtBackground,
                                                shape = RoundedCornerShape(6.dp),
                                                border = BorderStroke(1.dp, WtBorder)
                                            ) {
                                                Text(
                                                    item.badgeLabel(),
                                                    color = if (isTv) WtInfo else WtTextMuted,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                item.title,
                                                color = WtText,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { removeQueueItem(item) },
                                                enabled = !queueBusy,
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Text(
                                                    "×",
                                                    color = if (queueBusy) WtTextFaint else WtTextMuted,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = { playNextOnTv() },
                            enabled = queue.isNotEmpty() && !queueBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WtAccent,
                                contentColor = WtText,
                                disabledContainerColor = WtElevated,
                                disabledContentColor = WtTextFaint
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (queueBusy) "Updating Queue…" else "Play Next on TV",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        HorizontalDivider(color = WtBorder)

                        // Compact Search & Queue / Cast bar
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        "Search movie or show…",
                                        color = WtTextMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = WtText),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { runSmartSearch() }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = WtInfo,
                                    unfocusedBorderColor = WtBorder,
                                    focusedContainerColor = WtBackground,
                                    unfocusedContainerColor = WtBackground,
                                    cursorColor = WtAccent,
                                    focusedTextColor = WtText,
                                    unfocusedTextColor = WtText
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { runSmartSearch() },
                                enabled = !searching && searchQuery.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WtInfo,
                                    contentColor = WtText,
                                    disabledContainerColor = WtElevated,
                                    disabledContentColor = WtTextFaint
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    if (searching) "…" else "Search",
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (searchResults.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                searchResults.forEach { result ->
                                    val isTv = result.resolvedMediaType == "tv"
                                    val displayTitle = if (result.year.isNotBlank()) {
                                        "${result.resolvedTitle} (${result.year})"
                                    } else {
                                        result.resolvedTitle
                                    }
                                    Surface(
                                        color = WtBackground,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, WtBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Surface(
                                                color = WtElevated,
                                                shape = RoundedCornerShape(6.dp),
                                                border = BorderStroke(1.dp, WtBorder)
                                            ) {
                                                Text(
                                                    result.badgeLabel(),
                                                    color = if (isTv) WtInfo else WtTextMuted,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                displayTitle,
                                                color = WtText,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedButton(
                                                onClick = { queueSearchItem(result) },
                                                enabled = !queueBusy,
                                                border = BorderStroke(1.dp, WtBorderStrong),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = WtElevated,
                                                    contentColor = WtText,
                                                    disabledContentColor = WtTextFaint
                                                ),
                                                shape = RoundedCornerShape(7.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text(
                                                    "+ Queue",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                            Button(
                                                onClick = { castSearchItem(result) },
                                                enabled = !queueBusy,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = WtAccent,
                                                    contentColor = WtText,
                                                    disabledContainerColor = WtElevated,
                                                    disabledContentColor = WtTextFaint
                                                ),
                                                shape = RoundedCornerShape(7.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text(
                                                    "▶ Cast",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (searchExecuted && !searching) {
                            Text(
                                "No matches found",
                                color = WtTextMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Lifecycle, OTA & Studio Link
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("APP LIFECYCLE & OTA UPDATES", color = WtTextFaint, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { sendCmd("installUpdate") },
                                colors = ButtonDefaults.buttonColors(containerColor = WtHealthy, contentColor = WtBackground),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("Push OTA Update", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                            ActionChip("Full Web Studio ↗", Modifier.weight(1f)) {
                                val base = serverUrl.trimEnd('/')
                                if (base.startsWith("http")) {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$base/tv-control")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ActionChip("Restart TV", Modifier.weight(1f)) { sendCmd("restart", mapOf("mode" to "in-app")) }
                            ActionChip("Perf HUD", Modifier.weight(1f)) { sendCmd("togglePerfHud") }
                        }
                        ActionChip("Clear Cache", Modifier.fillMaxWidth()) { sendCmd("clearImageCache") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DpadKey(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, WtBorderStrong),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = WtElevated, contentColor = WtText),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.height(52.dp)
    ) {
        Text(label, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ActionChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, WtBorderStrong),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = WtElevated, contentColor = WtText),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
    }
}
