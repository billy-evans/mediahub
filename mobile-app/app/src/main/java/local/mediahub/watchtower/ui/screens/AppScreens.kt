package local.mediahub.watchtower.ui.screens

import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import local.mediahub.watchtower.BuildConfig
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.data.fallbackFor
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.*
import local.mediahub.watchtower.ui.components.*
import local.mediahub.watchtower.ui.nav.AllDestinations
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.theme.*

@Composable
fun ProfilesScreen(nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf("") }
    var env by remember { mutableStateOf("staging") }
    var readOnlyProd by remember { mutableStateOf(true) }
    var username by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        server = Graph.prefs.currentServerUrl(); env = Graph.prefs.currentEnv()
        readOnlyProd = Graph.prefs.readOnlyProd.first(); username = Graph.prefs.currentUsername()
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Server profiles", "Production vs staging", Modifier.weight(1f))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WatchCard {
                SectionHeader("Current profile")
                InfoRow("Signed in as", username)
                InfoRow("Environment", env.uppercase(), valueColor = if (env == "production") WtWarning else WtInfo)
                InfoRow("Base URL", server, mono = true)
            }
            WatchCard {
                SectionHeader("Switch profile")
                OutlinedTextField(value = server, onValueChange = { server = it }, label = { Text("Server URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { server = BuildConfig.STAGING_SERVER_URL }) { Text("Staging :3001") }
                    OutlinedButton(onClick = { server = BuildConfig.PRODUCTION_SERVER_URL }) { Text("Production :3000") }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    scope.launch {
                        val e = if (server.contains(":3001")) "staging" else "production"
                        Graph.prefs.setServer(server, e)
                        Graph.repo.configure(server, e, fallbackFor(server, e))
                        env = e
                        message = "Switched to $e. Sign in again if the session expired."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Use this profile") }
                if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
            }
            WatchCard {
                SectionHeader("Production guard")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Read-only on production", Modifier.weight(1f), color = WtText)
                    Switch(checked = readOnlyProd, onCheckedChange = { readOnlyProd = it; scope.launch { Graph.prefs.setReadOnlyProd(it) } })
                }
                Text("When on, destructive actions against production require an extra, environment-aware confirmation.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
            }
        }
    }
}

@Composable
fun SecurityScreen(nav: NavHostController) {
    SecureScreen()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var biometric by remember { mutableStateOf(false) }
    var autoLock by remember { mutableStateOf(60) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val canBiometric = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
    LaunchedEffect(Unit) { biometric = Graph.prefs.biometric.first(); autoLock = Graph.prefs.autoLockSeconds.first() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Security", "Lock, sessions and secrets", Modifier.weight(1f))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WatchCard {
                SectionHeader("Biometric lock")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Require fingerprint / face on open", Modifier.weight(1f), color = WtText)
                    Switch(checked = biometric, enabled = canBiometric, onCheckedChange = { biometric = it; scope.launch { Graph.prefs.setBiometric(it) } })
                }
                if (!canBiometric) Text("No biometric or device credential is enrolled on this device.", style = MaterialTheme.typography.bodySmall, color = WtWarning)
                Spacer(Modifier.height(8.dp))
                Text("Auto-lock after", style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30 to "30s", 60 to "1m", 300 to "5m", 0 to "never").forEach { (v, l) ->
                        FilterChip(selected = autoLock == v, onClick = { autoLock = v; scope.launch { Graph.prefs.setAutoLock(v) } }, label = { Text(l) })
                    }
                }
            }
            WatchCard {
                SectionHeader("Sessions")
                Text("Signing out all devices clears every server session except this one. Use it if the phone is lost.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { confirmSignOut = true }) { Text("Sign out all other devices", color = WtDanger) }
                if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
            }
            WatchCard {
                SectionHeader("Secrets")
                Text("Watchtower never stores the account password. The session cookie lives in the Android Keystore. Integration keys are shown masked and are never written to logs or screenshots.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
            }
        }
    }
    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out all other devices?",
            impact = "Every other session token for your account is deleted. This device stays signed in.",
            confirmLabel = "Sign out others",
            onConfirm = {
                confirmSignOut = false
                scope.launch { Graph.api.logoutAll(); message = "Other devices signed out" }
            },
            onDismiss = { confirmSignOut = false }
        )
    }
}

@Composable
fun PairingScreen(nav: NavHostController) {
    SecureScreen()
    val repo = Graph.repo
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf<List<Device>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        (repo.devices() as? NetResult.Ok)?.let { devices = it.value.items }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Pairing", "One-time device codes", Modifier.weight(1f))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WatchCard {
                SectionHeader("Pair a device")
                Text("Generate a one-time code (valid 5 minutes). Scan or type it on another device to pair without a password.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                Spacer(Modifier.height(10.dp))
                Button(onClick = {
                    scope.launch {
                        when (val r = repo.pairCreate()) {
                            is NetResult.Ok -> { code = r.value.code; message = "Code valid for ${r.value.ttlSec}s" }
                            is NetResult.Err -> message = "Failed: ${r.message}"
                        }
                    }
                }) { Text("Create pairing code") }
                code?.let {
                    Spacer(Modifier.height(12.dp))
                    QrImage("watchtower://pair?code=$it")
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MonoSmall, color = WtText)
                }
                if (message != null) { Spacer(Modifier.height(6.dp)); Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall) }
            }
            WatchCard {
                SectionHeader("Paired devices")
                if (devices.isEmpty()) Text("No paired devices.", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                devices.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = MaterialTheme.typography.bodyMedium, color = WtText)
                            Text("paired ${Fmt.ago(d.createdAt)}", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                        }
                        TextButton(onClick = { scope.launch { repo.revokeDevice(d.id); devices = devices.filter { it.id != d.id } } }) { Text("Revoke", color = WtDanger) }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen(nav: NavHostController) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("About", null, Modifier.weight(1f))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WatchCard {
                Text("MediaHub Watchtower", style = MaterialTheme.typography.titleLarge, color = WtText)
                Text("The whole operation, in your pocket.", style = MaterialTheme.typography.bodyMedium, color = WtTextMuted)
                Spacer(Modifier.height(10.dp))
                InfoRow("Version", BuildConfig.VERSION_NAME)
                InfoRow("Build code", BuildConfig.VERSION_CODE.toString())
                InfoRow("Environment", Graph.api.env)
                InfoRow("Base URL", Graph.api.baseUrl, mono = true)
                InfoRow("Package", BuildConfig.APPLICATION_ID, mono = true)
            }
            WatchCard(onClick = { nav.navigate(Routes.DIAGNOSTICS) }) {
                SectionHeader("Diagnostics")
                Text("Recent failed requests, with redacted details", style = MaterialTheme.typography.bodyMedium, color = WtText)
            }
            WatchCard(onClick = { nav.navigate(Routes.RUNBOOKS) }) {
                SectionHeader("Runbooks")
                Text("Short \"if X, do Y\" pages", style = MaterialTheme.typography.bodyMedium, color = WtText)
            }
        }
    }
}

@Composable
fun DiagnosticsScreen(nav: NavHostController) {
    val clipboard = LocalClipboardManager.current
    var entries by remember { mutableStateOf(Graph.diagnostics.entries()) }
    var message by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Diagnostics", "Failed requests & ids", Modifier.weight(1f))
            IconButton(onClick = {
                clipboard.setText(AnnotatedString(entries.joinToString("\n") { "${it.id}\t${it.method} ${it.path}\t${it.status}\t${it.message}" }))
                message = "Copied ${entries.size} entries"
            }) { Icon(Icons.Filled.Bolt, "Copy all") }
        }
        if (message != null) Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp))
        if (entries.isEmpty()) {
            EmptyState("No failures recorded", "Every request has succeeded since the app started.")
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(entries) { e ->
                    WatchCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(if (e.status == 0) "NETWORK" else "HTTP ${e.status}", if (e.status == 0) WtWarning else WtDanger)
                            Spacer(Modifier.width(8.dp))
                            Text(e.path, style = MonoSmall, color = WtTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(e.message, style = MaterialTheme.typography.bodySmall, color = WtText)
                        Text("${e.id} · ${Fmt.ago(e.at)}", style = MonoSmall, color = WtTextFaint)
                    }
                }
            }
        }
    }
}

@Composable
fun PaletteScreen(nav: NavHostController) {
    val repo = Graph.repo
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    data class PaletteAction(val label: String, val group: String, val run: () -> Unit)
    val actions = remember {
        listOf(
            PaletteAction("What is the AI doing?", "Ask", { nav.navigate(Routes.AGENTS) }),
            PaletteAction("Pause the hydrator", "Action", { scope.launch { repo.hydratorControl("pause"); } }),
            PaletteAction("Resume the hydrator", "Action", { scope.launch { repo.hydratorControl("resume"); } }),
            PaletteAction("Resume all torrents", "Action", { scope.launch { repo.globalDownloads("resume"); } }),
            PaletteAction("Pause all torrents", "Action", { scope.launch { repo.globalDownloads("pause"); } }),
            PaletteAction("Refresh discovery", "Action", { scope.launch { repo.discoveryRefresh(); } }),
            PaletteAction("Find a title", "Navigate", { nav.navigate(Routes.TITLE_DIAG) }),
            PaletteAction("Open incident mode", "Navigate", { nav.navigate(Routes.INCIDENT) }),
            PaletteAction("Vacuum the warehouse", "Action", { scope.launch { repo.warehouseVacuum(); } })
        )
    }
    val results = actions.filter { query.isBlank() || it.label.contains(query, true) } +
        AllDestinations.filter { query.isNotBlank() && (it.title.contains(query, true) || it.group.contains(query, true)) }
            .map { PaletteAction(it.title, it.group, { nav.navigate(it.route) }) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Command palette", "Everything, one tap", Modifier.weight(1f))
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Search actions and screens") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )
        if (message != null) Text(message!!, color = WtHealthy, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp))
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(results) { a ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(WtSurface)
                        .clickable { a.run() }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(a.label, style = MaterialTheme.typography.bodyLarge, color = WtText, modifier = Modifier.weight(1f))
                    Text(a.group, style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
                }
            }
        }
    }
}

@Composable
fun AssistantScreen(nav: NavHostController) {
    val repo = Graph.repo
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var log by remember { mutableStateOf(listOf<Pair<Boolean, String>>()) }
    var pending by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    fun respond(text: String) {
        val intent = NlParser.classify(text)
        scope.launch {
            when (intent) {
                NlIntent.AI_STATUS, NlIntent.AGENTS -> when (val r = repo.overview()) {
                    is NetResult.Ok -> {
                        val o = r.value
                        val hero = o.ai.hero
                        log = log + (true to if (hero != null)
                            "${o.ai.workingCount} agent(s) working. ${hero.title} on ${hero.model} — step: ${hero.currentTool ?: hero.currentStepSummary ?: "—"}, ${Fmt.duration(hero.elapsedSec)} in, ${Fmt.usd(hero.cost)}."
                        else "No agent is working. Next automation: ${o.nextAutomation?.name ?: "none"} in ${Fmt.duration(o.nextAutomation?.inSec)}.")
                    }
                    is NetResult.Err -> log = log + (false to "Could not read the AI runtime: ${r.message}")
                }
                NlIntent.DOWNLOADS_STATUS -> when (val r = repo.downloads()) {
                    is NetResult.Ok -> log = log + (true to "${r.value.total} torrents, ${r.value.totals.downloading} downloading at ${Fmt.speed(r.value.totals.dlSpeed)}.")
                    is NetResult.Err -> log = log + (false to r.message)
                }
                NlIntent.PAUSE_DOWNLOADS -> pending = "Pause all torrents" to { scope.launch { repo.globalDownloads("pause") } }
                NlIntent.RESUME_DOWNLOADS -> pending = "Resume all torrents" to { scope.launch { repo.globalDownloads("resume") } }
                NlIntent.PAUSE_HYDRATOR -> pending = "Pause the hydrator" to { scope.launch { repo.hydratorControl("pause") } }
                NlIntent.STORAGE -> when (val r = repo.overview()) {
                    is NetResult.Ok -> log = log + (true to "Storage: ${Fmt.bytes(r.value.storage?.freeBytes)} free of ${Fmt.bytes(r.value.storage?.totalBytes)} (${Fmt.pct(r.value.storage?.percent, 0)} used).")
                    is NetResult.Err -> log = log + (false to r.message)
                }
                NlIntent.WAREHOUSE -> when (val r = repo.overview()) {
                    is NetResult.Ok -> log = log + (true to "Warehouse ${Fmt.pct(r.value.warehouse?.percent)} hydrated, ${if (r.value.warehouse?.running == true) "running" else "stopped"}, ETA ${Fmt.eta(r.value.warehouse?.etaSec)}.")
                    is NetResult.Err -> log = log + (false to r.message)
                }
                NlIntent.CREDIT -> when (val r = repo.spend("30d")) {
                    is NetResult.Ok -> log = log + (true to "OpenRouter: ${Fmt.usd(r.value.credits.remaining)} remaining of ${Fmt.usd(r.value.credits.total)}.")
                    is NetResult.Err -> log = log + (false to r.message)
                }
                NlIntent.ALERTS -> when (val r = repo.alerts()) {
                    is NetResult.Ok -> log = log + (true to if (r.value.items.isEmpty()) "Nothing is broken — no alerts." else "${r.value.items.size} alert(s): ${r.value.items.take(3).joinToString("; ") { it.title }}")
                    is NetResult.Err -> log = log + (false to r.message)
                }
                NlIntent.SERVICES -> when (val r = repo.services()) {
                    is NetResult.Ok -> log = log + (true to "${r.value.items.count { it.active }}/${r.value.items.size} services active.")
                    is NetResult.Err -> log = log + (false to r.message)
                }
                NlIntent.WHAT_CHANGED -> when (val r = repo.digest("day")) {
                    is NetResult.Ok -> log = log + (true to "Today: ${r.value.ai.sessions} AI sessions costing ${Fmt.usd(r.value.ai.cost)}, ${r.value.adminEvents} admin events, ${r.value.builds.size} builds.")
                    is NetResult.Err -> log = log + (false to r.message)
                }
                NlIntent.UNKNOWN -> log = log + (false to "I did not understand that. Try one of the examples below — I work offline and never send your data anywhere.")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.ArrowBack, "Back") }
            ScreenTitle("Ops assistant", "Offline, deterministic", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = input, onValueChange = { input = it }, placeholder = { Text("Ask or command") }, singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { if (input.isNotBlank()) { log = log + (false to input); respond(input); input = "" } }) { Text("Ask") }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(log) { (fromBot, text) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromBot) Arrangement.Start else Arrangement.End) {
                    Box(Modifier.fillMaxWidth(0.86f).clip(RoundedCornerShape(14.dp)).background(if (fromBot) WtSurface else WtAccent.copy(alpha = 0.16f)).padding(12.dp)) {
                        Text(text, style = MaterialTheme.typography.bodyMedium, color = WtText)
                    }
                }
            }
            if (log.isEmpty()) {
                item {
                    WatchCard {
                        SectionHeader("Try")
                        NlParser.examples().forEach { ex ->
                            Text(ex, style = MaterialTheme.typography.bodyMedium, color = WtInfo, modifier = Modifier.padding(vertical = 3.dp).clickable { input = ex; log = log + (false to ex); respond(ex); input = "" })
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("This assistant is a local intent parser. It works with no network and never sends data to a third party.", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
                    }
                }
            }
        }
    }
    pending?.let { (label, run) ->
        ConfirmDialog(
            title = label,
            impact = "This is a write action. It will be sent to the server and audited.",
            confirmLabel = label,
            onConfirm = { pending = null; run(); log = log + (true to "Done: $label") },
            onDismiss = { pending = null }
        )
    }
}
