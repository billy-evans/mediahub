package local.mediahub.watchtower.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.*
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.state.Loadable
import local.mediahub.watchtower.ui.state.UiState
import local.mediahub.watchtower.ui.theme.*

@Composable
fun UsersScreen(nav: NavHostController) {
    SecureScreen()
    val repo = Graph.repo
    val loadable = remember { Loadable<List<UserRow>>({ repo.users() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Users", "Accounts, roles & quotas", Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(s.data) { u -> UserCard(u) { nav.navigate("user/${u.id}") } }
                item { Spacer(Modifier.height(24.dp)) }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No users", "No accounts.")
        }
    }
}

@Composable
private fun UserCard(u: UserRow, onClick: () -> Unit) {
    WatchCard(accent = if (u.is_immutable_master) WtAccent else null, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(u.username, style = MaterialTheme.typography.titleMedium, color = WtText)
                Text(
                    listOfNotNull(
                        if (u.is_immutable_master) "immune master" else if (u.is_admin) "admin" else "user",
                        "max ${u.max_streams} streams",
                        u.discord_username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = WtTextMuted
                )
            }
            if (u.is_immutable_master) StatusPill("MASTER", WtAccent) else StatusPill(if (u.is_admin) "ADMIN" else "USER", if (u.is_admin) WtHealthy else WtTextMuted)
        }
    }
}

@Composable
fun UserDetailScreen(nav: NavHostController, id: Int) {
    val repo = Graph.repo
    val loadable = remember { Loadable<List<UserRow>>({ repo.users() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("User", null, Modifier.weight(1f))
        }
        when (val s = state) {
            is UiState.Content -> {
                val u = s.data.firstOrNull { it.id == id }
                if (u == null) { EmptyState("Not found", "This account no longer exists."); return@Column }
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WatchCard {
                        Text(u.username, style = MaterialTheme.typography.titleLarge, color = WtText)
                        InfoRow("Role", if (u.is_immutable_master) "Immune master" else if (u.is_admin) "Admin" else "User")
                        InfoRow("Discord", u.discord_username?.takeIf { it.isNotBlank() } ?: "—")
                        InfoRow("Created", u.created_at ?: "—")
                        InfoRow("Max streams", u.max_streams.toString())
                        InfoRow("Can delete permanent", if (u.can_delete_permanent) "yes" else "no")
                    }
                    if (u.is_immutable_master) {
                        WatchCard(accent = WtAccent) {
                            SectionHeader("Protected")
                            Text("The master account has hardcoded immunity. The server refuses to demote or restrict it (HTTP 403).", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                        }
                    } else {
                        WatchCard {
                            SectionHeader("Change role & limits")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    scope.launch { repo.userRole(u.id, isAdmin = !u.is_admin); message = "Admin set to ${!u.is_admin}"; loadable.load() }
                                }) { Text(if (u.is_admin) "Revoke admin" else "Make admin") }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Max concurrent streams", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1, 2, 3, 5, 10, 20).forEach { n ->
                                    FilterChip(selected = u.max_streams == n, onClick = { scope.launch { repo.userRole(u.id, maxStreams = n); message = "Max streams $n"; loadable.load() } }, label = { Text("$n") })
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Can delete permanent torrents", Modifier.weight(1f), color = WtText)
                                Switch(checked = u.can_delete_permanent, onCheckedChange = {
                                    scope.launch { repo.userRole(u.id, canDeletePermanent = it); loadable.load() }
                                })
                            }
                            if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
            is UiState.Loading -> LoadingState(rows = 3)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            else -> EmptyState("No user", "Nothing to show.")
        }
    }
}

@Composable
fun InvitesScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<List<InviteRow>>({ repo.invites() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var customCode by remember { mutableStateOf("") }
    var maxUses by remember { mutableStateOf("1") }
    var expiry by remember { mutableStateOf("60") }
    var grantsAdmin by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var qrFor by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Invites", "Codes, QR and claims", Modifier.weight(1f))
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            item {
                WatchCard {
                    SectionHeader("Generate an invite")
                    OutlinedTextField(value = customCode, onValueChange = { customCode = it.uppercase() }, label = { Text("Custom code (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("1", "5", "10", "25", "100").forEach { n ->
                            FilterChip(selected = maxUses == n, onClick = { maxUses = n }, label = { Text("$n uses") })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("5" to "5m", "60" to "1h", "1440" to "24h", "10080" to "7d", "0" to "never").forEach { (v, l) ->
                            FilterChip(selected = expiry == v, onClick = { expiry = v }, label = { Text(l) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = grantsAdmin, onCheckedChange = { grantsAdmin = it })
                        Text("Grants admin", color = if (grantsAdmin) WtDanger else WtText)
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                when (val r = repo.inviteCreate(customCode.ifBlank { null }, maxUses.toIntOrNull() ?: 1, expiry.toIntOrNull() ?: 60, grantsAdmin)) {
                                    is NetResult.Ok -> { message = "Invite created"; customCode = ""; loadable.load() }
                                    is NetResult.Err -> message = "Failed: ${r.message}"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Generate invite") }
                    if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
                }
            }
            when (val s = state) {
                is UiState.Content -> {
                    if (s.data.isEmpty()) item { EmptyState("No invites", "Generate one above.") }
                    items(s.data) { inv ->
                        val active = inv.is_active && inv.uses < inv.max_uses && (inv.expires_at == null || (parseIso(inv.expires_at) ?: Long.MAX_VALUE) > System.currentTimeMillis())
                        WatchCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(inv.code, style = MaterialTheme.typography.titleMedium, color = WtText)
                                    Text("${inv.uses}/${inv.max_uses} uses · ${if (inv.grants_admin) "admin" else "user"} · ${inv.claimed_by_username ?: "unclaimed"}", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                                }
                                StatusPill(if (active) "ACTIVE" else "CLOSED", if (active) WtHealthy else WtTextMuted)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { qrFor = inv.code }) { Text("QR") }
                                OutlinedButton(onClick = { clipboard.setText(AnnotatedString("http://192.168.1.100:3000/?invite=${inv.code}")); message = "Link copied" }) { Text("Copy link") }
                                OutlinedButton(onClick = { confirmDelete = inv.code }) { Text("Revoke", color = WtDanger) }
                            }
                        }
                    }
                }
                is UiState.Loading -> item { LoadingState(rows = 2) }
                is UiState.Error -> item { ErrorState(s.message, s.diagnosticId) }
                else -> {}
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
    qrFor?.let { code ->
        AlertDialog(
            onDismissRequest = { qrFor = null },
            title = { Text("Invite QR") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QrImage("http://192.168.1.100:3000/?invite=$code")
                    Spacer(Modifier.height(8.dp))
                    Text(code, style = MonoSmall, color = WtTextMuted)
                }
            },
            confirmButton = { TextButton(onClick = { qrFor = null }) { Text("Done") } }
        )
    }
    confirmDelete?.let { code ->
        ConfirmDialog(
            title = "Revoke invite $code?",
            impact = "The code stops working immediately. Anyone who already claimed it keeps their account.",
            confirmLabel = "Revoke",
            onConfirm = { confirmDelete = null; scope.launch { repo.inviteDelete(code); loadable.load() } },
            onDismiss = { confirmDelete = null }
        )
    }
}

@Composable
fun QrImage(content: String) {
    val bmp = remember(content) { generateQr(content) }
    if (bmp != null) Image(bitmap = bmp.asImageBitmap(), contentDescription = "QR code", modifier = Modifier.size(180.dp))
}

private fun generateQr(content: String): Bitmap? = try {
    val size = 512
    val bits = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) for (y in 0 until size) {
        bmp.setPixel(x, y, if (bits[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
    bmp
} catch (_: Exception) { null }

@Composable
fun AuditScreen(nav: NavHostController) {
    val repo = Graph.repo
    val loadable = remember { Loadable<List<AuditRow>>({ repo.audit() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Audit log", "Every admin action", Modifier.weight(1f))
            IconButton(onClick = {
                val rows = (loadable.state.value as? UiState.Content)?.data ?: emptyList()
                clipboard.setText(AnnotatedString(rows.joinToString("\n") { "${it.created_at}\t${it.username}\t${it.event_type}\t${it.details}" }))
                message = "Copied ${rows.size} rows"
            }) { Icon(Icons.Filled.ContentCopy, "Export") }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Filter events, users or details") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        if (message != null) Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp))
        when (val s = state) {
            is UiState.Content -> {
                val filtered = s.data.filter {
                    query.isBlank() || it.event_type.contains(query, true) || (it.details ?: "").contains(query, true) || (it.username ?: "").contains(query, true)
                }
                if (filtered.isEmpty()) EmptyState("No events", "No audit entry matches.")
                else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item { Text("${filtered.size} of ${s.data.size} (server caps at 150)", style = MaterialTheme.typography.bodySmall, color = WtTextFaint) }
                    items(filtered) { a ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(a.event_type, style = MaterialTheme.typography.labelSmall, color = severityColor(if (a.event_type.contains("DELETE") || a.event_type.contains("PURGE")) "warning" else "info"))
                                Text(a.details ?: "", style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${a.username ?: "system"} · ${a.ip_address ?: "—"} · ${a.created_at ?: ""}", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            is UiState.Loading -> LoadingState(rows = 4)
            is UiState.Error -> ErrorState(s.message, s.diagnosticId) { scope.launch { loadable.load() } }
            is UiState.Empty -> EmptyState("No audit entries", "Nothing logged yet.")
        }
    }
}

@Composable
fun SettingsScreen(nav: NavHostController) {
    SecureScreen()
    val repo = Graph.repo
    val loadable = remember { Loadable<AdminSettings>({ repo.adminSettings() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var cleanupEnabled by remember { mutableStateOf(false) }
    var maxDays by remember { mutableStateOf("14") }
    var minRatio by remember { mutableStateOf("1.0") }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { loadable.load() }
    LaunchedEffect(state) {
        val c = (state as? UiState.Content)?.data?.cleanup_rules
        if (c != null && !initialized) {
            cleanupEnabled = c.enabled; maxDays = c.maxInactiveDays.toString(); minRatio = c.minRatio.toString(); initialized = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Settings", "Cleanup rules & integrations", Modifier.weight(1f))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WatchCard {
                SectionHeader("Automatic cleanup")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-purge completed torrents", Modifier.weight(1f), color = WtText)
                    Switch(checked = cleanupEnabled, onCheckedChange = { cleanupEnabled = it })
                }
                Text("Permanent torrents are always exempt.", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = maxDays, onValueChange = { maxDays = it.filter { c -> c.isDigit() } }, label = { Text("Max inactive days") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = minRatio, onValueChange = { minRatio = it }, label = { Text("Target seed ratio") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Button(onClick = {
                    scope.launch {
                        val json = """{"enabled":$cleanupEnabled,"maxInactiveDays":${maxDays.toIntOrNull() ?: 14},"minRatio":${minRatio.toDoubleOrNull() ?: 1.0}}"""
                        when (repo.saveSetting("cleanup_rules", json)) { is NetResult.Ok -> message = "Cleanup rules saved"; else -> message = "Failed" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Save cleanup rules") }
                if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
            }
            WatchCard(onClick = { nav.navigate(Routes.INTEGRATIONS) }) {
                SectionHeader("Integrations")
                Text("OMDb, Discord bot & webhook (masked)", style = MaterialTheme.typography.bodyMedium, color = WtText)
                Text("Values are shown masked; secrets never leave the server in full.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
            }
            WatchCard(onClick = { nav.navigate(Routes.SECURITY) }) {
                SectionHeader("Security")
                Text("Biometric lock, auto-lock and sign out all devices", style = MaterialTheme.typography.bodyMedium, color = WtText)
            }
            WatchCard(onClick = { nav.navigate(Routes.PROFILES) }) {
                SectionHeader("Server profiles")
                Text("Production vs staging, read-only guards", style = MaterialTheme.typography.bodyMedium, color = WtText)
            }
        }
    }
}

@Composable
fun IntegrationsScreen(nav: NavHostController) {
    SecureScreen()
    val repo = Graph.repo
    val loadable = remember { Loadable<IntegrationsView>({ repo.integrations() }) }
    val state by loadable.state.collectAsState()
    val scope = rememberCoroutineScope()
    var omdb by remember { mutableStateOf("") }
    var bot by remember { mutableStateOf("") }
    var webhook by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var testResult by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { loadable.load() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Integrations", "Masked keys", Modifier.weight(1f))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val iv = (state as? UiState.Content)?.data
            WatchCard {
                SectionHeader("OMDb API key")
                Text("Current: ${iv?.omdb?.masked ?: "not set"}", style = MonoSmall, color = WtTextMuted)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = omdb, onValueChange = { omdb = it }, label = { Text("Replace key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { scope.launch { testResult = runTest(repo, "omdb") } }) { Text("Test") }
                    Button(onClick = {
                        scope.launch {
                            val json = "{\"omdbApiKey\":\"${escape(omdb)}\",\"discordBotToken\":\"${iv?.discordBot?.masked ?: ""}\",\"webhookUrl\":\"${iv?.webhook?.masked ?: ""}\"}"
                            message = if (repo.saveSetting("integrations_config", json) is NetResult.Ok) "Saved" else "Failed"
                        }
                    }) { Text("Save") }
                }
            }
            WatchCard {
                SectionHeader("Discord bot token")
                Text("Current: ${iv?.discordBot?.masked ?: "not set"}", style = MonoSmall, color = WtTextMuted)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = bot, onValueChange = { bot = it }, label = { Text("Replace token") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            WatchCard {
                SectionHeader("Discord webhook")
                Text("Current: ${iv?.webhook?.masked ?: "not set"}", style = MonoSmall, color = WtTextMuted)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = webhook, onValueChange = { webhook = it }, label = { Text("Replace webhook URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { scope.launch { testResult = runTest(repo, "webhook") } }) { Text("Test webhook") }
            }
            if (testResult != null) Text(testResult!!, style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
            if (message != null) Text(message!!, style = MaterialTheme.typography.bodySmall, color = WtHealthy)
        }
    }
}

private suspend fun runTest(repo: local.mediahub.watchtower.data.WatchtowerRepository, which: String): String =
    when (val r = repo.testIntegration(which)) {
        is NetResult.Ok -> if (r.value.ok) "OK: ${r.value.message}" else "Failed: ${r.value.message}"
        is NetResult.Err -> "Error: ${r.message}"
    }

private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
