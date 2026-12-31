package local.mediahub.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import local.mediahub.mobile.core.OpsInboxState
import local.mediahub.mobile.core.ServerProbeResult
import local.mediahub.mobile.core.ServerRouter
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.theme.MediaHubColors

@Composable
fun InboxScreen(vm: MobileViewModel) {
    if (vm.demoMode) {
        Box(
            Modifier.fillMaxSize().background(MediaHubColors.Background).padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ops Inbox", color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Sign in as an administrator on your MediaHub server to view live server health, notes, and release updates.",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        return
    }

    val scope = rememberCoroutineScope()
    var inbox by remember { mutableStateOf(OpsInboxState()) }
    var health by remember { mutableStateOf<ServerProbeResult?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var noteInput by remember { mutableStateOf("") }
    val drafts = remember { mutableStateMapOf<String, String>() }
    var busy by remember { mutableStateOf(false) }
    var restricted by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            restricted = false
            health = ServerRouter.probeServer(vm.api.activeUrl)
            runCatching { vm.api.getInbox() }
                .onSuccess { inbox = it }
                .onFailure { err ->
                    if (err.message?.contains("403") == true || err.message?.contains("401") == true) {
                        restricted = true
                    } else {
                        statusText = err.message ?: "Inbox unavailable"
                    }
                }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MediaHubColors.Background).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ops Inbox", color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    health?.let { h ->
                        Surface(
                            color = MediaHubColors.Elevated,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, if (h.online) MediaHubColors.Success else MediaHubColors.Danger)
                        ) {
                            Text(
                                h.detail,
                                color = if (h.online) MediaHubColors.Success else MediaHubColors.Danger,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = { refresh() }) {
                    Icon(Icons.Filled.Refresh, "Refresh", tint = MediaHubColors.TextPrimary)
                }
            }
        }

        if (restricted) {
            item {
                Surface(
                    color = MediaHubColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MediaHubColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Administrator sign-in is required to view Ops Inbox.",
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            return@LazyColumn
        }

        statusText?.let { msg ->
            item {
                Text(msg, color = MediaHubColors.LocalBlue, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }

        // Quick Note
        item {
            Surface(color = MediaHubColors.Surface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MediaHubColors.Border), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("QUICK NOTE", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = noteInput,
                            onValueChange = { noteInput = it },
                            placeholder = { Text("Drop a note or priority…", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val t = noteInput.trim()
                                if (t.isEmpty() || busy) return@Button
                                scope.launch {
                                    busy = true
                                    runCatching { vm.api.addNote(t) }.onSuccess { inbox = it; noteInput = ""; statusText = "Note sent ✓" }
                                    busy = false
                                }
                            },
                            enabled = !busy && noteInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = MediaHubColors.Accent, contentColor = MediaHubColors.TextPrimary)
                        ) { Text("Send", maxLines = 1, softWrap = false) }
                    }
                    inbox.notes.forEach { n ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (n.ack) "Seen ✓" else "Pending", color = if (n.ack) MediaHubColors.Success else MediaHubColors.Warning, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            Text(n.text, color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    if (busy) return@IconButton
                                    scope.launch {
                                        busy = true
                                        runCatching { vm.api.deleteNote(n.id) }.onSuccess { inbox = it }
                                        busy = false
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) { Text("×", color = MediaHubColors.TextMuted, maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }
        }

        // Needs
        item {
            Surface(color = MediaHubColors.Surface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MediaHubColors.Border), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("NEEDS FROM YOU", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                    if (inbox.needs.isEmpty()) {
                        Text("All caught up.", color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        inbox.needs.forEach { need ->
                            Column(
                                Modifier.fillMaxWidth().background(MediaHubColors.Elevated, RoundedCornerShape(10.dp)).padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(need.title, color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                if (need.detail.isNotBlank()) Text(need.detail, color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = {
                                        if (busy) return@Button
                                        scope.launch {
                                            busy = true
                                            runCatching { vm.api.markNeedDone(need.id) }.onSuccess { inbox = it; statusText = "Marked done ✓" }
                                            busy = false
                                        }
                                    },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = MediaHubColors.Success, contentColor = MediaHubColors.Background)
                                ) { Text("Done ✓", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
            }
        }

        // Questions
        item {
            Surface(color = MediaHubColors.Surface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MediaHubColors.Border), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("QUESTIONS", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                    if (inbox.questions.isEmpty()) {
                        Text("No open questions.", color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        inbox.questions.forEach { q ->
                            val draft = drafts[q.id] ?: ""
                            Column(
                                Modifier.fillMaxWidth().background(MediaHubColors.Elevated, RoundedCornerShape(10.dp)).padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(q.prompt, color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                if (!q.reply.isNullOrBlank()) {
                                    Text("Replied: ${q.reply}", color = MediaHubColors.Success, style = MaterialTheme.typography.bodySmall)
                                }
                                if (q.options.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(q.options) { opt ->
                                            OutlinedButton(
                                                onClick = {
                                                    if (busy) return@OutlinedButton
                                                    scope.launch {
                                                        busy = true
                                                        runCatching { vm.api.replyQuestion(q.id, opt) }.onSuccess { inbox = it; statusText = "Reply saved ✓" }
                                                        busy = false
                                                    }
                                                },
                                                enabled = !busy,
                                                border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
                                                shape = RoundedCornerShape(999.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) { Text(opt, color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = draft,
                                        onValueChange = { drafts[q.id] = it },
                                        placeholder = { Text("Type a reply…", maxLines = 1, softWrap = false) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            val r = draft.trim()
                                            if (r.isEmpty() || busy) return@Button
                                            scope.launch {
                                                busy = true
                                                runCatching { vm.api.replyQuestion(q.id, r) }.onSuccess { inbox = it; drafts.remove(q.id); statusText = "Reply saved ✓" }
                                                busy = false
                                            }
                                        },
                                        enabled = !busy && draft.isNotBlank(),
                                        colors = ButtonDefaults.buttonColors(containerColor = MediaHubColors.LocalBlue, contentColor = MediaHubColors.TextPrimary)
                                    ) { Text("Send", maxLines = 1, softWrap = false) }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Updates
        item {
            Surface(color = MediaHubColors.Surface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MediaHubColors.Border), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("LIVE UPDATES", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                    if (inbox.updates.isEmpty()) {
                        Text("No updates recorded yet.", color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodySmall)
                    } else {
                        inbox.updates.take(10).forEach { upd ->
                            Column(Modifier.fillMaxWidth().background(MediaHubColors.Elevated, RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(upd.version, color = MediaHubColors.LocalBlue, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                Text(upd.summary, color = MediaHubColors.TextPrimary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
