package local.mediahub.watchtower.ui

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import local.mediahub.watchtower.BuildConfig
import local.mediahub.watchtower.DeepLinks
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.AppUpdate
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.screens.*
import local.mediahub.watchtower.ui.theme.*

@Composable
fun AppRoot() {
    var onboarded by remember { mutableStateOf<Boolean?>(null) }
    var locked by remember { mutableStateOf(false) }
    var biometricEnabled by remember { mutableStateOf(false) }
    var autoLockSeconds by remember { mutableStateOf(60) }

    var update by remember { mutableStateOf<AppUpdate?>(null) }

    suspend fun refreshUpdate() {
        val r = Graph.repo.appUpdate()
        if (r is NetResult.Ok && r.value.available && r.value.versionCode > BuildConfig.VERSION_CODE) {
            update = r.value
        }
    }

    LaunchedEffect(Unit) {
        onboarded = Graph.prefs.isOnboarded() && Graph.api.hasSession()
        biometricEnabled = Graph.prefs.biometric.first()
        autoLockSeconds = Graph.prefs.autoLockSeconds.first()
        locked = biometricEnabled
        if (onboarded == true) {
            Graph.configureRepo()
            runCatching { refreshUpdate() }
        }
    }

    // While the app is open, deliver the agent's updates within about ten
    // seconds instead of leaving them to the 15-minute background worker. The
    // queue dedupes on a local high-water mark, so this is safe beside the
    // service and the worker. Every sixth tick (~1 min) it also checks for a
    // published app update, which raises the blocking gate.
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            if (Graph.api.hasSession()) {
                Graph.configureRepo()
                runCatching { local.mediahub.watchtower.work.UpdateNotifier.poll(appContext) }
                if (tick % 6 == 0) runCatching { refreshUpdate() }
            }
            tick++
            kotlinx.coroutines.delay(10_000)
        }
    }

    // Auto-lock when returning after the configured idle window. The lifecycle
    // owner comes from the Activity context, NOT
    // androidx.lifecycle.compose.LocalLifecycleOwner: with Compose < 1.7 that
    // CompositionLocal is provided by a reflection bridge into the old
    // androidx.compose.ui.platform one, which R8 strips in release builds — it
    // then throws "CompositionLocal LocalLifecycleOwner not present".
    val lifecycleOwner = LocalContext.current.findLifecycleOwner()
    DisposableEffect(lifecycleOwner, biometricEnabled, autoLockSeconds) {
        if (lifecycleOwner == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START && biometricEnabled && autoLockSeconds > 0) {
                    val bg = local.mediahub.watchtower.MainActivity.lastBackgroundAt
                    if (bg > 0 && System.currentTimeMillis() - bg > autoLockSeconds * 1000L) locked = true
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    when (onboarded) {
        null -> Box(Modifier.fillMaxSize().background(WtBackground))
        false -> OnboardingScreen(onDone = { onboarded = true })
        true -> {
            val pending = update
            when {
                // A published update blocks the whole app until it is installed.
                pending != null -> UpdateGateScreen(pending, onClear = { update = null })
                locked && biometricEnabled -> LockScreen(onUnlock = { locked = false }, onSignOut = {
                    locked = false; onboarded = false
                })
                else -> MainScaffold()
            }
        }
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var error by remember { mutableStateOf<String?>(null) }

    fun authenticate() {
        if (activity == null) { onUnlock(); return }
        val can = BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) { onUnlock(); return }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onUnlock() }
                override fun onAuthenticationError(code: Int, msg: CharSequence) { error = msg.toString() }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Watchtower")
                .setSubtitle("Admin console")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
        )
    }

    LaunchedEffect(Unit) { authenticate() }

    Column(
        Modifier.fillMaxSize().background(WtBackground).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Watchtower is locked", style = MaterialTheme.typography.headlineSmall, color = WtText)
        Spacer(Modifier.height(8.dp))
        Text(error ?: "Authenticate to continue", color = WtTextMuted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        Button(onClick = { authenticate() }) { Text("Unlock") }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onSignOut) { Text("Sign out", color = WtTextMuted) }
    }
}

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

@Composable
private fun MainScaffold() {
    val nav = rememberNavController()
    val bottom = listOf(
        BottomItem(Routes.HOME, "Home", Icons.Filled.Home),
        BottomItem(Routes.AGENTS, "AI", Icons.Filled.SmartToy),
        BottomItem(Routes.DOWNLOADS, "Downloads", Icons.Filled.Download),
        BottomItem(Routes.SYSTEM, "System", Icons.Filled.Memory),
        BottomItem(Routes.MORE, "More", Icons.Filled.Bolt)
    )
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    Scaffold(
        containerColor = WtBackground,
        bottomBar = {
            NavigationBar(containerColor = WtSurface, tonalElevation = 0.dp) {
                bottom.forEach { item ->
                    NavigationBarItem(
                        selected = current == item.route,
                        onClick = {
                            nav.navigate(item.route) {
                                popUpTo(Routes.HOME) { inclusive = item.route == Routes.HOME }
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(item.icon, item.label) },
                        label = { Text(item.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = WtAccent,
                            selectedTextColor = WtAccent,
                            indicatorColor = WtAccent.copy(alpha = 0.12f),
                            unselectedIconColor = WtTextFaint,
                            unselectedTextColor = WtTextFaint
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            WatchtowerNavHost(nav)
        }
    }

    // Deep links
    val deepUri by DeepLinks.uri.collectAsState()
    LaunchedEffect(deepUri) {
        val uri = deepUri ?: return@LaunchedEffect
        handleDeepLink(nav, uri)
        DeepLinks.consume()
    }
}

private fun handleDeepLink(nav: NavHostController, uri: Uri) {
    val segments = uri.pathSegments
    val host = uri.host.orEmpty()
    val target: String? = when (host) {
        "agent" -> segments.firstOrNull()?.let { Routes.agent(it) }
        "torrent" -> segments.firstOrNull()?.let { Routes.torrent(it) }
        "alert" -> segments.firstOrNull()?.let { Routes.alert(it) }
        "title" -> Routes.TITLE_DIAG
        "spend" -> Routes.SPEND
        "home" -> Routes.HOME
        "incident" -> Routes.INCIDENT
        // Every screen is deep-linkable: mediahub://open/<route> (and the
        // short form mediahub://<route>). Unknown routes fall through to Home
        // rather than crashing.
        "open" -> segments.firstOrNull()?.let { route ->
            when (route) {
                Routes.HOME, Routes.MORE -> route
                else -> local.mediahub.watchtower.ui.nav.destinationFor(route)?.route
            }
        }
        else -> local.mediahub.watchtower.ui.nav.destinationFor(host)?.route
    }
    if (target != null) nav.navigate(target) { launchSingleTop = true }
}

@Composable
private fun WatchtowerNavHost(nav: NavHostController) {
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScreen(nav) }
        composable(Routes.TV_REMOTE) { TvRemoteScreen(nav) }
        composable(Routes.OPS_INBOX) { OpsInboxScreen(nav) }
        composable(Routes.MORE) { MoreScreen(nav) }
        composable(Routes.AGENTS) { AgentsScreen(nav) }
        composable(
            Routes.AGENT_DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
            deepLinks = listOf(navDeepLink { uriPattern = "mediahub://agent/{id}" })
        ) { entry -> AgentDetailScreen(nav, entry.arguments?.getString("id").orEmpty()) }
        composable(Routes.AUTOMATIONS) { AutomationsScreen(nav) }
        composable(
            Routes.AUTOMATION_DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { entry -> AutomationDetailScreen(nav, entry.arguments?.getString("id").orEmpty()) }
        composable(Routes.SPEND) { SpendScreen(nav) }
        composable(Routes.ALERTS) { AlertsScreen(nav) }
        composable(
            Routes.ALERT_DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
            deepLinks = listOf(navDeepLink { uriPattern = "mediahub://alert/{id}" })
        ) { entry -> AlertDetailScreen(nav, entry.arguments?.getString("id").orEmpty()) }
        composable(
            Routes.ALERT_RULE,
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { entry -> AlertRuleEditorScreen(nav, entry.arguments?.getString("id").orEmpty()) }
        composable(Routes.DOWNLOADS) { DownloadsScreen(nav) }
        composable(
            Routes.TORRENT_DETAIL,
            arguments = listOf(navArgument("hash") { type = NavType.StringType }),
            deepLinks = listOf(navDeepLink { uriPattern = "mediahub://torrent/{hash}" })
        ) { entry -> TorrentDetailScreen(nav, entry.arguments?.getString("hash").orEmpty()) }
        composable(Routes.ADD_TORRENT) { AddTorrentScreen(nav) }
        composable(Routes.DRIVES) { DrivesScreen(nav) }
        composable(Routes.STORAGE) { StorageScreen(nav) }
        composable(Routes.WAREHOUSE) { WarehouseScreen(nav) }
        composable(Routes.HYDRATOR) { HydratorScreen(nav) }
        composable(Routes.DISCOVERY) { DiscoveryScreen(nav) }
        composable(Routes.CACHED) { CachedScreen(nav) }
        composable(Routes.TITLE_DIAG) { TitleDiagnosticScreen(nav) }
        composable(Routes.QUALITY) { QualityScreen(nav) }
        composable(Routes.SYSTEM) { SystemScreen(nav) }
        composable(Routes.SERVICES) { ServicesScreen(nav) }
        composable(
            Routes.SERVICE_DETAIL,
            arguments = listOf(
                navArgument("kind") { type = NavType.StringType },
                navArgument("name") { type = NavType.StringType }
            )
        ) { entry -> ServiceDetailScreen(nav, entry.arguments?.getString("kind").orEmpty(), entry.arguments?.getString("name").orEmpty()) }
        composable(Routes.LOGS) { LogsScreen(nav) }
        composable(Routes.NETWORK) { NetworkScreen(nav) }
        composable(Routes.BACKUPS) { BackupsScreen(nav) }
        composable(Routes.USERS) { UsersScreen(nav) }
        composable(
            Routes.USER_DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.IntType })
        ) { entry -> UserDetailScreen(nav, entry.arguments?.getInt("id") ?: 0) }
        composable(Routes.INVITES) { InvitesScreen(nav) }
        composable(Routes.AUDIT) { AuditScreen(nav) }
        composable(Routes.SETTINGS) { SettingsScreen(nav) }
        composable(Routes.INTEGRATIONS) { IntegrationsScreen(nav) }
        composable(Routes.TV) { TvScreen(nav) }
        composable(Routes.BUILDS) { BuildsScreen(nav) }
        composable(
            Routes.BUILD_DETAIL,
            arguments = listOf(navArgument("code") { type = NavType.IntType })
        ) { entry -> BuildDetailScreen(nav, entry.arguments?.getInt("code") ?: 0) }
        composable(Routes.ABOUT) { AboutScreen(nav) }
        composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(nav) }
        composable(Routes.PAIRING) { PairingScreen(nav) }
        composable(Routes.PROFILES) { ProfilesScreen(nav) }
        composable(Routes.SECURITY) { SecurityScreen(nav) }
        composable(Routes.DIGEST) { DigestScreen(nav) }
        composable(Routes.INCIDENT) { IncidentScreen(nav) }
        composable(Routes.ONCALL) { OnCallScreen(nav) }
        composable(Routes.WATCH) { WatchScreen(nav) }
        composable(Routes.PALETTE) { PaletteScreen(nav) }
        composable(Routes.ASSISTANT) { AssistantScreen(nav) }
        composable(Routes.RUNBOOKS) { RunbooksScreen(nav) }
    }
}

/** Walk the ContextWrapper chain to the Activity, which is the LifecycleOwner. */
private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}
