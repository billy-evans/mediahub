package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.data.OpsInboxState
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpsInboxScreen(nav: NavHostController) {
    val repo = Graph.repo
    val scope = rememberCoroutineScope()

    var inbox by remember { mutableStateOf(OpsInboxState()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var noteInput by remember { mutableStateOf("") }
    val questionDrafts = remember { mutableStateMapOf<String, String>() }

    fun refreshInbox() {
        scope.launch {
            loading = true
            when (val r = repo.opsInbox()) {
                is NetResult.Ok -> inbox = r.value
                is NetResult.Err -> statusBanner = "Inbox load failed: ${r.message}"
            }
            loading = false
        }
    }

    fun sendNote() {
        val text = noteInput.trim()
        if (text.isEmpty() || busy) return
        scope.launch {
            busy = true
            when (val r = repo.addInboxNote(text)) {
                is NetResult.Ok -> {
                    inbox = r.value
                    noteInput = ""
                    statusBanner = "Note sent to Ops Inbox"
                }
                is NetResult.Err -> statusBanner = "Note failed: ${r.message}"
            }
            busy = false
        }
    }

    fun deleteNote(id: String) {
        if (busy) return
        scope.launch {
            busy = true
            when (val r = repo.deleteInboxNote(id)) {
                is NetResult.Ok -> {
                    inbox = r.value
                    statusBanner = "Note deleted"
                }
                is NetResult.Err -> statusBanner = "Delete failed: ${r.message}"
            }
            busy = false
        }
    }

    fun markNeedDone(id: String) {
        if (busy) return
        scope.launch {
            busy = true
            when (val r = repo.markInboxNeedDone(id)) {
                is NetResult.Ok -> {
                    inbox = r.value
                    statusBanner = "Marked done ✓"
                }
                is NetResult.Err -> statusBanner = "Update failed: ${r.message}"
            }
            busy = false
        }
    }

    fun sendReply(questionId: String, reply: String) {
        val clean = reply.trim()
        if (clean.isEmpty() || busy) return
        scope.launch {
            busy = true
            when (val r = repo.replyInboxQuestion(questionId, clean)) {
                is NetResult.Ok -> {
                    inbox = r.value
                    questionDrafts.remove(questionId)
                    statusBanner = "Reply saved ✓"
                }
                is NetResult.Err -> statusBanner = "Reply failed: ${r.message}"
            }
            busy = false
        }
    }

    LaunchedEffect(Unit) { refreshInbox() }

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
                title = {
                    Text(
                        "Ops Inbox",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(onClick = { refreshInbox() }) {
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
                        Text(
                            msg,
                            color = WtText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Quick Note Card
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "QUICK NOTE",
                            color = WtTextFaint,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = noteInput,
                                onValueChange = { noteInput = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        "Drop a request, bug, or priority…",
                                        color = WtTextMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = WtText),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { sendNote() }),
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
                                onClick = { sendNote() },
                                enabled = !busy && noteInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WtAccent,
                                    contentColor = WtText,
                                    disabledContainerColor = WtElevated,
                                    disabledContentColor = WtTextFaint
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text("Send", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }

                        if (inbox.notes.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                inbox.notes.forEach { note ->
                                    Surface(
                                        color = WtElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, WtBorder),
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
                                                    if (note.ack) "Seen ✓" else "Pending",
                                                    color = if (note.ack) WtHealthy else WtWarning,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                note.text,
                                                color = WtText,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { deleteNote(note.id) },
                                                enabled = !busy,
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Text(
                                                    "×",
                                                    color = if (busy) WtTextFaint else WtTextMuted,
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
                    }
                }
            }

            // Needs From You Card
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "NEEDS FROM YOU",
                                color = WtTextFaint,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (inbox.needs.isNotEmpty()) {
                                Surface(
                                    color = WtElevated,
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, WtBorder)
                                ) {
                                    Text(
                                        "${inbox.needs.size}",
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

                        if (loading && inbox.needs.isEmpty()) {
                            Text("Loading…", color = WtTextMuted, style = MaterialTheme.typography.bodySmall)
                        } else if (inbox.needs.isEmpty()) {
                            Text("All caught up — nothing needed right now.", color = WtTextMuted, style = MaterialTheme.typography.bodySmall)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                inbox.needs.forEach { need ->
                                    Surface(
                                        color = WtElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, WtBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    need.title,
                                                    color = WtText,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (need.optional) {
                                                    Surface(
                                                        color = WtBackground,
                                                        shape = RoundedCornerShape(6.dp),
                                                        border = BorderStroke(1.dp, WtBorder)
                                                    ) {
                                                        Text(
                                                            "Optional",
                                                            color = WtTextMuted,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            if (need.detail.isNotBlank()) {
                                                Text(
                                                    need.detail,
                                                    color = WtTextMuted,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                            Button(
                                                onClick = { markNeedDone(need.id) },
                                                enabled = !busy,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = WtHealthy,
                                                    contentColor = WtBackground,
                                                    disabledContainerColor = WtBackground,
                                                    disabledContentColor = WtTextFaint
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text("Done ✓", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Questions Card
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "QUESTIONS",
                            color = WtTextFaint,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (inbox.questions.isEmpty()) {
                            Text("No open questions.", color = WtTextMuted, style = MaterialTheme.typography.bodySmall)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                inbox.questions.forEach { q ->
                                    val draft = questionDrafts[q.id] ?: ""
                                    Surface(
                                        color = WtElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (q.reply.isNullOrBlank()) WtInfo else WtBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(q.prompt, color = WtText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            if (!q.reply.isNullOrBlank()) {
                                                Surface(
                                                    color = WtBackground,
                                                    shape = RoundedCornerShape(8.dp),
                                                    border = BorderStroke(1.dp, WtHealthy)
                                                ) {
                                                    Text(
                                                        "Replied: ${q.reply}",
                                                        color = WtHealthy,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }
                                            if (q.options.isNotEmpty()) {
                                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    items(q.options) { opt ->
                                                        val selected = q.reply.equals(opt, ignoreCase = true)
                                                        OutlinedButton(
                                                            onClick = { sendReply(q.id, opt) },
                                                            enabled = !busy,
                                                            border = BorderStroke(1.dp, if (selected) WtHealthy else WtBorderStrong),
                                                            colors = ButtonDefaults.outlinedButtonColors(
                                                                containerColor = if (selected) WtBackground else WtSurface,
                                                                contentColor = if (selected) WtHealthy else WtText
                                                            ),
                                                            shape = RoundedCornerShape(999.dp),
                                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                            modifier = Modifier.height(32.dp)
                                                        ) {
                                                            Text(
                                                                opt,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                OutlinedTextField(
                                                    value = draft,
                                                    onValueChange = { questionDrafts[q.id] = it },
                                                    singleLine = true,
                                                    placeholder = {
                                                        Text(
                                                            "Or type a reply…",
                                                            color = WtTextMuted,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    textStyle = MaterialTheme.typography.bodySmall.copy(color = WtText),
                                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                                    keyboardActions = KeyboardActions(onSend = { sendReply(q.id, draft) }),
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
                                                    onClick = { sendReply(q.id, draft) },
                                                    enabled = !busy && draft.isNotBlank(),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = WtInfo,
                                                        contentColor = WtText,
                                                        disabledContainerColor = WtBackground,
                                                        disabledContentColor = WtTextFaint
                                                    ),
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                                                ) {
                                                    Text("Send", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Updates Card
            item {
                Surface(
                    color = WtSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, WtBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "LIVE UPDATES",
                            color = WtTextFaint,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (inbox.updates.isEmpty()) {
                            Text("No release updates recorded yet.", color = WtTextMuted, style = MaterialTheme.typography.bodySmall)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                inbox.updates.forEach { upd ->
                                    Surface(
                                        color = WtElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, WtBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Surface(
                                                    color = WtBackground,
                                                    shape = RoundedCornerShape(6.dp),
                                                    border = BorderStroke(1.dp, WtBorder)
                                                ) {
                                                    Text(
                                                        upd.version,
                                                        color = WtInfo,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                if (upd.optional) {
                                                    Surface(
                                                        color = WtBackground,
                                                        shape = RoundedCornerShape(6.dp),
                                                        border = BorderStroke(1.dp, WtBorder)
                                                    ) {
                                                        Text(
                                                            "OPTIONAL",
                                                            color = WtWarning,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(upd.summary, color = WtText, style = MaterialTheme.typography.bodySmall)
                                            if (upd.rollbackCmd.isNotBlank()) {
                                                Text(
                                                    upd.rollbackCmd,
                                                    color = WtTextMuted,
                                                    style = MonoSmall,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
