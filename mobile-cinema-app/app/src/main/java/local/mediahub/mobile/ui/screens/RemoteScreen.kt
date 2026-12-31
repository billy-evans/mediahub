package local.mediahub.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import local.mediahub.mobile.core.TvFleetDevice
import local.mediahub.mobile.core.TvQueueItem
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.theme.MediaHubColors

@Composable
fun RemoteScreen(vm: MobileViewModel) {
    if (vm.demoMode) {
        Box(
            Modifier.fillMaxSize().background(MediaHubColors.Background).padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("TV Remote", color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Connect your MediaHub server in Settings to control TVs and manage the Shared Up-Next Queue.",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        return
    }

    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<TvFleetDevice>>(emptyList()) }
    var selectedId by remember { mutableStateOf("all") }
    var queue by remember { mutableStateOf<List<TvQueueItem>>(emptyList()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var tvVolume by remember { mutableStateOf(50) }
    var tvMuted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun refreshAll() {
        scope.launch {
            runCatching { vm.api.tvDevices() }.onSuccess { list ->
                devices = list
                if (selectedId == "all" && list.isNotEmpty()) {
                    selectedId = list.firstOrNull { it.online }?.deviceId ?: list.first().deviceId
                }
            }
            runCatching { vm.api.tvQueue() }.onSuccess { queue = it }
        }
    }

    fun sendCmd(command: String, extras: Map<String, Any> = emptyMap()) {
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
            runCatching { vm.api.sendTvCommand(selectedId, body) }
                .onSuccess { statusText = "Sent: $command" }
                .onFailure { statusText = "Failed: ${it.message}" }
        }
    }

    LaunchedEffect(Unit) { refreshAll() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MediaHubColors.Background).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("TV Remote", color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                IconButton(onClick = { refreshAll() }) {
                    Icon(Icons.Filled.Refresh, "Refresh", tint = MediaHubColors.TextPrimary)
                }
            }
        }

        statusText?.let { msg ->
            item {
                Surface(
                    color = MediaHubColors.Elevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MediaHubColors.LocalBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(msg, color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp))
                }
            }
        }

        // Device Selector
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("CONNECTED TVS", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                if (devices.isEmpty()) {
                    Text("No TVs connected yet.", color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodySmall)
                } else {
                    devices.forEach { dev ->
                        val active = dev.deviceId == selectedId
                        Surface(
                            color = if (active) MediaHubColors.Elevated else MediaHubColors.Surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) MediaHubColors.Accent else MediaHubColors.Border),
                            modifier = Modifier.fillMaxWidth().clickable { selectedId = dev.deviceId }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(if (dev.online) MediaHubColors.Success else MediaHubColors.TextDim))
                                Text(
                                    dev.friendlyName.ifBlank { dev.modelName.ifBlank { dev.deviceId } },
                                    color = MediaHubColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("Build ${dev.buildCode}", color = MediaHubColors.TextMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        // D-Pad + Transport & Volume
        item {
            Surface(
                color = MediaHubColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MediaHubColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("D-PAD & PLAYBACK", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                    RemoteKey("▲", Modifier.width(74.dp)) { sendCmd("dpad", mapOf("key" to "up")) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RemoteKey("◀", Modifier.width(74.dp)) { sendCmd("dpad", mapOf("key" to "left")) }
                        Button(
                            onClick = { sendCmd("dpad", mapOf("key" to "center")) },
                            colors = ButtonDefaults.buttonColors(containerColor = MediaHubColors.Accent, contentColor = MediaHubColors.TextPrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.width(74.dp).height(46.dp)
                        ) { Text("OK", fontWeight = FontWeight.Black, maxLines = 1, softWrap = false) }
                        RemoteKey("▶", Modifier.width(74.dp)) { sendCmd("dpad", mapOf("key" to "right")) }
                    }
                    RemoteKey("▼", Modifier.width(74.dp)) { sendCmd("dpad", mapOf("key" to "down")) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        RemoteChip("Back", Modifier.weight(1f)) { sendCmd("dpad", mapOf("key" to "back")) }
                        RemoteChip("Home", Modifier.weight(1f)) { sendCmd("dpad", mapOf("key" to "home")) }
                        RemoteChip("Menu", Modifier.weight(1f)) { sendCmd("dpad", mapOf("key" to "menu")) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        RemoteChip("Play/Pause", Modifier.weight(1.25f)) { sendCmd("toggle") }
                        RemoteChip("Vol −", Modifier.weight(1f)) {
                            tvVolume = (tvVolume - 10).coerceIn(0, 100)
                            tvMuted = false
                            sendCmd("setVolume", mapOf("volume" to tvVolume))
                        }
                        RemoteChip(if (tvMuted) "Unmute" else "Mute", Modifier.weight(1f)) {
                            tvMuted = !tvMuted
                            sendCmd("mute", mapOf("muted" to tvMuted))
                        }
                        RemoteChip("Vol +", Modifier.weight(1f)) {
                            tvVolume = (tvVolume + 10).coerceIn(0, 100)
                            tvMuted = false
                            sendCmd("setVolume", mapOf("volume" to tvVolume))
                        }
                    }
                }
            }
        }

        // Shared Up-Next Queue
        item {
            Surface(
                color = MediaHubColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MediaHubColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("SHARED UP-NEXT QUEUE", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
                        OutlinedButton(
                            onClick = {
                                if (busy || queue.isEmpty()) return@OutlinedButton
                                scope.launch {
                                    busy = true
                                    runCatching { vm.api.clearTvQueue() }.onSuccess { queue = it; statusText = "Queue cleared" }
                                    busy = false
                                }
                            },
                            enabled = queue.isNotEmpty() && !busy,
                            border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) { Text("Clear", color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                    }
                    if (queue.isEmpty()) {
                        Text("Queue is empty", color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        queue.forEach { qItem ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MediaHubColors.Elevated).padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(qItem.badgeLabel(), color = MediaHubColors.LocalBlue, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                Text(qItem.title, color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        if (busy) return@IconButton
                                        scope.launch {
                                            busy = true
                                            runCatching { vm.api.removeTvQueueItem(qItem.id) }.onSuccess { queue = it }
                                            busy = false
                                        }
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) { Text("×", color = MediaHubColors.TextMuted, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                    Button(
                        onClick = {
                            if (busy || queue.isEmpty()) return@Button
                            scope.launch {
                                busy = true
                                runCatching { vm.api.playNextQueued(selectedId) }
                                    .onSuccess { statusText = "Playing next queued item"; refreshAll() }
                                    .onFailure { statusText = "Play next failed: ${it.message}" }
                                busy = false
                            }
                        },
                        enabled = queue.isNotEmpty() && !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = MediaHubColors.Accent, contentColor = MediaHubColors.TextPrimary),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Play Next on TV", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
                }
            }
        }
    }
}

@Composable
private fun RemoteKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = MediaHubColors.Elevated, contentColor = MediaHubColors.TextPrimary),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.height(46.dp)
    ) { Text(label, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
}

@Composable
private fun RemoteChip(label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = MediaHubColors.Elevated, contentColor = MediaHubColors.TextPrimary),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        modifier = modifier
    ) { Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
}
