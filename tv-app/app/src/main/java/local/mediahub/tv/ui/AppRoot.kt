package local.mediahub.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import kotlinx.coroutines.launch
import local.mediahub.tv.BuildConfig
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.WatchlistDto
import local.mediahub.tv.ui.components.AdaptiveNavigationShell
import local.mediahub.tv.ui.components.AppDpadThrottle
import local.mediahub.tv.ui.components.FrameStats
import local.mediahub.tv.ui.components.LocalFocusGate
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MainTabs
import local.mediahub.tv.ui.components.ProvideScreenMetrics
import local.mediahub.tv.ui.components.RowFocusCoordinator
import local.mediahub.tv.ui.components.restoreWhenReady
import local.mediahub.tv.ui.components.ToastHost
import local.mediahub.tv.ui.components.TvActionMenu
import local.mediahub.tv.ui.components.VoiceSearchHost
import local.mediahub.tv.ui.screens.AuthScreen
import local.mediahub.tv.ui.screens.BootScreen
import local.mediahub.tv.ui.screens.BrowseScreen
import local.mediahub.tv.ui.screens.DetailScreen
import local.mediahub.tv.ui.screens.EmptyState
import local.mediahub.tv.ui.screens.HomeScreen
import local.mediahub.tv.ui.screens.DownloadsScreen
import local.mediahub.tv.ui.screens.VideoIntroScreen
import local.mediahub.tv.ui.components.AppLoadingScreen
import local.mediahub.tv.ui.screens.IntroScreen
import local.mediahub.tv.ui.screens.MyListScreen
import local.mediahub.tv.ui.screens.PartyScreen
import local.mediahub.tv.ui.screens.PlayerScreen
import local.mediahub.tv.ui.screens.ProfileGate
import local.mediahub.tv.ui.screens.SearchScreen
import local.mediahub.tv.ui.screens.FullCreditsScreen
import local.mediahub.tv.ui.screens.PersonScreen
import local.mediahub.tv.ui.screens.StudioScreen
import local.mediahub.tv.ui.screens.SeasonEpisodesScreen
import local.mediahub.tv.ui.screens.SettingsScreen
import local.mediahub.tv.ui.screens.SourcesScreen
import local.mediahub.tv.ui.screens.WelcomeScreen
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion

/**
 * How close together two Back presses on Home have to be to count as the
 * deliberate "I want to leave" gesture rather than two separate "take me to the
 * nav bar" presses.
 */
private const val DOUBLE_BACK_MS = 700L

@Composable
fun AppRoot(
    vm: AppViewModel,
    deepLink: String? = null,
    onDeepLinkConsumed: () -> Unit = {}
) {
    LaunchedEffect(Unit) { if (vm.serverUrl.isEmpty()) vm.boot() }

    // Remember when the app was last used so the next launch can tell whether
    // it has been "a while". Recording on STOP means the timestamp reflects the
    // last time the TV was actually being used, not merely the last launch.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) vm.recordLastOpenedAt()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Links can arrive before sign-in (from Watch Next after a reboot); hold
    // them until the shell exists, then hand them over.
    var queuedLink by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(deepLink) { if (deepLink != null) queuedLink = deepLink }
    LaunchedEffect(vm.phase, queuedLink) {
        val link = queuedLink ?: return@LaunchedEffect
        if (vm.phase == SessionPhase.Ready) {
            queuedLink = null
            onDeepLinkConsumed()
            vm.handleDeepLink(link)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MediaHubColors.Background)) {
        // The cold-start intro covers everything for a couple of seconds. While
        // the stored preference is still unknown the shell holds on black, so
        // the intro is never preceded by a flash of the boot screen.
        val introWanted = vm.introWanted
        if (introWanted == true && !vm.introDone) {
            val introSpec = local.mediahub.tv.intro.IntroCatalogue.byId(vm.introId)
            if (introSpec.videoUrl != null) {
                VideoIntroScreen(
                    hub = vm.hub,
                    spec = introSpec,
                    onFinished = { vm.finishIntro() }
                )
            } else {
                IntroScreen(
                    hub = vm.hub,
                    spec = introSpec,
                    onFinished = { vm.finishIntro() }
                )
            }
        } else if (introWanted != null) {
            when (vm.phase) {
                SessionPhase.Booting -> BootScreen()

                SessionPhase.Failed -> BootScreen(
                    error = vm.bootError,
                    onRetry = { vm.retry() },
                    onDemoMode = { vm.enterDemoMode() }
                )

                SessionPhase.SignedOut -> {
                    var showSettings by remember { mutableStateOf(false) }
                    if (showSettings) {
                        BackHandler { showSettings = false }
                        ProvideScreenMetrics("settingsLayout") {
                            SettingsScreen(vm = vm, onClose = { showSettings = false })
                        }
                    } else {
                        AuthScreen(vm = vm, onOpenSettings = { showSettings = true })
                    }
                }

                SessionPhase.Ready -> if (vm.showWelcome) {
                    ProvideScreenMetrics("profilesLayout") {
                        WelcomeScreen(vm)
                    }
                } else {
                    MainShell(vm)
                }
            }
        }

        if (vm.showPerfHud) {
            PerfHudOverlay(
                vm = vm,
                modifier = Modifier.align(Alignment.TopStart)
            )
        }
    }
}

@Composable
private fun PerfHudOverlay(
    vm: AppViewModel,
    modifier: Modifier = Modifier
) {
    var heapUsedMb by remember { mutableLongStateOf(0L) }
    var heapMaxMb by remember { mutableLongStateOf(1L) }

    LaunchedEffect(Unit) {
        while (true) {
            val rt = Runtime.getRuntime()
            heapUsedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).coerceAtLeast(0L)
            heapMaxMb = (rt.maxMemory() / (1024L * 1024L)).coerceAtLeast(1L)
            kotlinx.coroutines.delay(1_000L)
        }
    }

    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .padding(start = 20.dp, top = 16.dp)
            .clip(shape)
            .background(MediaHubColors.Surface)
            .border(1.dp, MediaHubColors.Border, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = "Build ${BuildConfig.VERSION_CODE} · RAM ${heapUsedMb}/${heapMaxMb} MB · SSE ${if (vm.controlConnected) "Live" else "Off"}",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MainShell(vm: AppViewModel) {
    val coordinator = remember { RowFocusCoordinator() }
    var menuItem by remember { mutableStateOf<MediaItemDto?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(vm.openSettingsTick) {
        if (vm.openSettingsTick > 0) {
            showSettings = true
        }
    }

    LaunchedEffect(vm.closeSettingsTick) {
        if (vm.closeSettingsTick > 0) {
            showSettings = false
        }
    }

    val activeScreenKey = when {
        showSettings -> "settings"
        vm.showProfileGate -> "profiles"
        else -> vm.stack.lastOrNull()?.key ?: vm.tab
    }
    LaunchedEffect(vm.tab, activeScreenKey) {
        vm.reportCurrentScreen(vm.tab, activeScreenKey)
    }

    // One focus target per nav pill plus the profile chip, owned here so the
    // top bar can hand focus between its two ends.
    val tabFocuses = remember { MainTabs.map { FocusRequester() } }
    val profileFocus = remember { FocusRequester() }

    // Hand focus back to the nav bar. Used by screens whose top element is a
    // text field: the field swallows Up, so the screen calls this instead.
    fun focusActiveTab() {
        val index = MainTabs.indexOfFirst { it.id == vm.tab }.coerceAtLeast(0)
        runCatching { tabFocuses.getOrNull(index)?.requestFocus() }
    }

    // Down from the top bar cannot reach content by geometry (the hero image
    // and the bar's flexible spacer sit in the way), so the bar increments
    // this and each screen moves focus onto its own first element.
    var focusContentTick by remember { mutableIntStateOf(0) }

    // Where focus was, for the screen that is showing. The watchdog below uses
    // these to give focus back when nothing has it at all — after a route
    // returns, a tab changes, a profile is picked, or a page finishes loading.
    // Containment (v47) keeps focus *inside* a route; this covers arriving.
    //
    // One recorder per open route, keyed by route.key. Pages stay composed
    // underneath each other (see the route layer below), so each page keeps its
    // own "where the viewer was" — coming Back from a person's page lands on the
    // cast card that was opened, with the page's tab still selected and its data
    // still loaded, instead of the page rebuilding from scratch.
    val routeFocusRecorders =
        remember { mutableMapOf<String, local.mediahub.tv.ui.components.FocusRecorder>() }
    val tabFocusRecorder = remember { local.mediahub.tv.ui.components.FocusRecorder() }
    var appHasFocus by remember { androidx.compose.runtime.mutableStateOf(true) }

    // A popped page must not leave an element behind to be focused later.
    androidx.compose.runtime.LaunchedEffect(vm.stack.size) {
        val open = vm.stack.map { it.key }.toSet()
        routeFocusRecorders.keys.retainAll(open)
    }

    // Nothing in the window holds focus: hand it to the screen that is showing,
    // and to the last element the viewer was on within it. A short grace first,
    // because a focus change mid-composition looks like "nothing focused" for a
    // frame or two and must not be fought.
    androidx.compose.runtime.LaunchedEffect(appHasFocus, vm.stack.isEmpty(), vm.tab) {
        if (appHasFocus) return@LaunchedEffect
        repeat(6) {
            androidx.compose.runtime.withFrameNanos { }
            kotlinx.coroutines.delay(80)
            if (appHasFocus) return@LaunchedEffect
        }
        val topKey = vm.stack.lastOrNull()?.key
        val restored = if (topKey != null) {
            routeFocusRecorders[topKey]?.restore() ?: false
        } else {
            tabFocusRecorder.restore()
        }
        if (!restored) focusActiveTab()
    }

    fun openItem(item: MediaItemDto) {
        // Start the title page's own artwork now, whatever surface the card was
        // opened from (a shelf warms it on focus; a grid does not), so the page's
        // hero is a cache hit by the time its reveal starts.
        vm.warmTitlePageArt(item)
        val tmdbId = item.tmdbId.takeIf { it > 0 } ?: item.id
        vm.push(
            Route.Detail(
                mediaType = item.mediaType,
                tmdbId = tmdbId,
                title = item.resolvedTitle,
                posterPath = item.posterPath,
                backdropPath = item.backdropPath,
                logoPath = item.logoPath,
                season = item.seasonNumber.takeIf { it > 0 } ?: 1,
                episode = item.episodeNumber.takeIf { it > 0 } ?: 1
            )
        )
    }

    val openItemLambda: (MediaItemDto, String) -> Unit = { item, _ -> openItem(item) }

    // Coming back from a detail or player screen should return the remote to the
    // card that was opened, not to the top of the page.
    LaunchedEffect(vm.stack.isEmpty()) {
        if (vm.stack.isEmpty() && vm.tab == "home") {
            kotlinx.coroutines.delay(60)
            coordinator.restoreWhenReady()
        }
    }

    val route = vm.stack.lastOrNull()

    // Hard containment. While a page is open, the tab layer under it is not
    // focusable at all: Compose's D-pad search looks through the whole window
    // and does not know the page below is covered, so a press past the edge of
    // the top page used to walk into the page behind it — the highlight
    // vanished until the route recorder noticed and put it back. The gate is a
    // State, so closing it costs no recomposition of the tab content; the focus
    // system reads it at search time, which is exactly when a leak would occur.
    val tabFocusGate = remember { androidx.compose.runtime.mutableStateOf(true) }
    androidx.compose.runtime.SideEffect { tabFocusGate.value = route == null }

    // Coming back from a page: the tab layer was closed while the page was
    // open, so focus went with the page's node. Hand it straight back to the
    // card the viewer left from, on the first frames after the page is gone —
    // not half a second later when the app-level watchdog runs.
    var lastRouteKey by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(route?.key) {
        val closedRoute = lastRouteKey
        lastRouteKey = route?.key
        if (closedRoute != null && route == null) {
            repeat(6) {
                androidx.compose.runtime.withFrameNanos { }
                if (tabFocusRecorder.restore()) return@LaunchedEffect
                kotlinx.coroutines.delay(20)
            }
            focusActiveTab()
        }
    }

    // Frame timing for whatever is showing — a tab, or the route over it.
    // Debug builds only; see FrameStats.
    FrameStats(label = {
        if (vm.stack.isEmpty()) "tab:${vm.tab}" else "route:${vm.stack.last().key}"
    })

    val context = LocalContext.current
    var exitConfirm by remember { mutableStateOf(false) }

    // The whole app loads behind one screen: intro → loading → homepage. It
    // lifts once the first home payload is in (or has failed), so the nav bar
    // and billboard never appear half-populated while the shelves fill in.
    var appReady by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // A deep link can open a tab that is not Home; HomeScreen is the usual
        // trigger for the load, so start it here when it is not composed.
        if (vm.tab != "home" && vm.homeRows.isEmpty()) {
            runCatching { vm.loadHome(force = true) }
        }
    }
    androidx.compose.runtime.LaunchedEffect(
        vm.homeRows.isNotEmpty(), vm.homeLoading, vm.homeWarming, vm.homeError
    ) {
        if (!appReady && (
                vm.homeError != null ||
                    (!vm.homeLoading && !vm.homeWarming && vm.homeRows.isNotEmpty())
            )
        ) {
            appReady = true
            // The gate was covering the screen it was composed under; give the
            // visible tab its content focus now that it can be seen. Without
            // this a tab opened while the gate was up (a deep link) landed with
            // nothing focused, and the first key went to the nav bar.
            focusContentTick++
        }
    }

    // Back never leaves a main page directly. With a pushed screen on the stack
    // it pops that screen; anywhere else — Home, Search, Browse, My List, Party
    // — it moves the remote up to the nav bar and lands on the tab the viewer
    // is already on, so Back is always "take me to the navigation". The only
    // gesture that leaves the app is a second Back press on Home within
    // DOUBLE_BACK_MS, which raises a prompt with Cancel already focused.
    // Exiting otherwise requires the Exit control on the nav bar or the TV's
    // own Home button. Screen-level handlers (the player, the search keyboard,
    // dialogs) are composed later and still win.
    var lastBackAtMs by remember { mutableLongStateOf(0L) }

    BackHandler(enabled = !exitConfirm) {
        // A voice search that started over a film leaves a title page to
        // return to: Back on the results goes there, not to Home.
        val voiceReturn =
            if (vm.tab == "search" && vm.stack.isEmpty()) vm.consumeVoiceReturn() else null
        when {
            voiceReturn != null -> vm.push(voiceReturn)
            vm.stack.isNotEmpty() -> vm.pop()
            else -> {
                // Any main page: put the remote on the nav bar, over the tab
                // that is open, without changing which tab that is.
                focusActiveTab()
                if (vm.tab == "home") {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastBackAtMs <= DOUBLE_BACK_MS) {
                        lastBackAtMs = 0L
                        exitConfirm = true
                    } else {
                        lastBackAtMs = now
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // The app-wide navigation pace. Holding a direction used to repeat
            // at the OS rate on surfaces without their own timer, which could
            // outrun the prefetch and leave a card arriving with no artwork;
            // this caps every move at six a second, on every page. The player
            // is exempt: scrubbing through a film is a deliberate fast seek,
            // not navigation.
            .onPreviewKeyEvent { event ->
                val scrubbing = route is Route.Player ||
                    vm.stack.any { it is Route.Player }
                event.type == KeyEventType.KeyDown &&
                    !scrubbing &&
                    AppDpadThrottle.shouldDrop(
                        event.key,
                        android.os.SystemClock.elapsedRealtime()
                    )
            }
            .onFocusChanged { appHasFocus = it.hasFocus }
    ) {
        // Everything is full-bleed. A margin here made the whole app read as a
        // window sitting inside the TV rather than as the TV's interface, and
        // each screen already keeps its own content clear of the edges.
        Box(modifier = Modifier.fillMaxSize()) {
            AdaptiveNavigationShell(
                layoutId = LocalTvDesignConfig.current.navShellLayout,
                activeTab = vm.tab,
                profile = vm.activeProfile,
                tabFocuses = tabFocuses,
                profileFocus = profileFocus,
                showNav = vm.stack.isEmpty(),
                onTabSelected = { vm.selectTab(it) },
                onProfileClick = { vm.openProfileGate() },
                onNavigateToContent = { focusContentTick++ },
                onExit = { exitConfirm = true },
                modifier = Modifier.fillMaxSize()
            ) { contentModifier ->
                // Tabs cross-fade instead of cutting: the nav shell stays put, so a
                // short dissolve keeps the change of context legible without any
                // sliding chrome. The outgoing screen is disposed after the fade.
                Box(modifier = contentModifier) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        local.mediahub.tv.ui.components.LocalFocusRecorder provides tabFocusRecorder,
                        LocalFocusGate provides tabFocusGate
                    ) {
                        Crossfade(
                            targetState = vm.tab,
                            animationSpec = tween(Motion.StandardMs, easing = Motion.EaseStandard),
                            label = "tabContent"
                        ) { tab ->
                            when (tab) {
                                "home" -> ProvideScreenMetrics("homeLayout") {
                                    HomeScreen(
                                        vm = vm,
                                        coordinator = coordinator,
                                        onOpenItem = openItemLambda,
                                        onItemMenu = { menuItem = it },
                                        focusTick = focusContentTick,
                                        onNavigateUp = ::focusActiveTab
                                    )
                                }
                                "search" -> ProvideScreenMetrics("searchLayout") {
                                    SearchScreen(
                                        vm = vm,
                                        onOpenPerson = { id, name -> vm.push(Route.Person(personId = id, name = name)) },
                                        onOpenStudio = { id, name, kind ->
                                            vm.push(Route.Studio(studioId = id, name = name, kind = kind))
                                        },
                                        onOpenItem = openItemLambda,
                                        onItemMenu = { menuItem = it },
                                        focusTick = focusContentTick,
                                        onNavigateUp = ::focusActiveTab
                                    )
                                }
                                "browse" -> ProvideScreenMetrics("browseLayout") {
                                    BrowseScreen(
                                        vm = vm,
                                        onOpenItem = openItemLambda,
                                        onItemMenu = { menuItem = it },
                                        focusTick = focusContentTick,
                                        onNavigateUp = ::focusActiveTab
                                    )
                                }
                                "list" -> ProvideScreenMetrics("myListLayout") {
                                    MyListScreen(
                                        vm = vm,
                                        onOpenItem = openItemLambda,
                                        onItemMenu = { menuItem = it },
                                        focusTick = focusContentTick,
                                        onNavigateUp = ::focusActiveTab
                                    )
                                }
                                "downloads" -> ProvideScreenMetrics("downloadsLayout") {
                                    DownloadsScreen(
                                        vm = vm,
                                        onPlay = { item -> vm.openDirectPlayer(item) },
                                        onOpenDetail = { item -> openItemLambda(item, "downloads") },
                                        onItemMenu = { menuItem = it },
                                        focusTick = focusContentTick,
                                        onNavigateUp = ::focusActiveTab
                                    )
                                }
                                "party" -> ProvideScreenMetrics("partyLayout") {
                                    PartyScreen(
                                        vm = vm,
                                        focusTick = focusContentTick,
                                        onNavigateUp = ::focusActiveTab
                                    )
                                }
                                else -> EmptyState("Unknown tab", "This tab is not implemented.")
                            }
                        }
                    }
                }
            }

            if (vm.stack.isNotEmpty()) {
                // A page owns Back while one is open. Registered after the tab
                // screens, so it outranks a tab's own Back handler (Browse's
                // bench climb, Search's rung) that stays composed underneath —
                // and every screen inside the page is composed later still, so
                // its handler (the player's, Sources' filter climb) keeps first
                // say.
                BackHandler { vm.pop() }

                val topKey = vm.stack.last().key

                // Every page stays composed underneath the one above it. That
                // is what makes Back land where the viewer came from: a title
                // page opened from a person's filmography keeps its loaded
                // data, its selected tab and its focused card, instead of
                // rebuilding from Play every time. Only the top page is
                // focusable; the gate is a State so shutting a page costs no
                // recomposition of the page itself.
                val routeGates = remember {
                    mutableMapOf<String, androidx.compose.runtime.MutableState<Boolean>>()
                }
                androidx.compose.runtime.SideEffect {
                    routeGates.keys.retainAll(vm.stack.map { it.key }.toSet())
                    routeGates.forEach { (key, gate) -> gate.value = key == topKey }
                }

                // Back from a child page: hand the remote to the element the
                // viewer was on in the page below, on the first frames after
                // the child is gone.
                var previousTopKey by remember { mutableStateOf<String?>(null) }
                androidx.compose.runtime.LaunchedEffect(topKey) {
                    val previous = previousTopKey
                    previousTopKey = topKey
                    if (previous != null && previous != topKey) {
                        repeat(6) {
                            androidx.compose.runtime.withFrameNanos { }
                            if (routeFocusRecorders[topKey]?.restore() == true) {
                                return@LaunchedEffect
                            }
                            kotlinx.coroutines.delay(16)
                        }
                    }
                }

                vm.stack.forEachIndexed { index, r ->
                    androidx.compose.runtime.key(r.key) {
                        val routeFocus = routeFocusRecorders.getOrPut(r.key) {
                            local.mediahub.tv.ui.components.FocusRecorder()
                        }
                        val gate = routeGates.getOrPut(r.key) {
                            androidx.compose.runtime.mutableStateOf(index == vm.stack.lastIndex)
                        }
                        val isTop = index == vm.stack.lastIndex
                        var routeHasFocus by remember {
                            androidx.compose.runtime.mutableStateOf(true)
                        }
                        androidx.compose.runtime.CompositionLocalProvider(
                            local.mediahub.tv.ui.components.LocalFocusRecorder provides routeFocus,
                            LocalFocusGate provides gate
                        ) {
                            androidx.compose.foundation.layout.Box(
                                modifier = androidx.compose.ui.Modifier
                                    .fillMaxSize()
                                    .onFocusChanged { routeHasFocus = it.hasFocus }
                            ) {
                                when (r) {
                                    is Route.Detail -> ProvideScreenMetrics("detailLayout") {
                                        DetailScreen(
                                            vm = vm,
                                            route = r,
                                            onClose = { vm.pop() },
                                            onOpenSources = { season, episode ->
                                                vm.push(
                                                    Route.Sources(
                                                        mediaType = r.mediaType,
                                                        tmdbId = r.tmdbId,
                                                        title = r.title,
                                                        season = season,
                                                        episode = episode,
                                                        posterPath = r.posterPath,
                                                        backdropPath = r.backdropPath
                                                    )
                                                )
                                            },
                                            onPlay = { playerRoute -> vm.push(playerRoute) },
                                            onPersonClick = { id, name ->
                                                vm.push(Route.Person(personId = id, name = name))
                                            }
                                        )
                                    }

                                    is Route.Sources -> ProvideScreenMetrics("sourcesLayout") {
                                        SourcesScreen(
                                            vm = vm,
                                            route = r,
                                            onClose = { vm.pop() },
                                            onPlay = { player -> vm.push(player) }
                                        )
                                    }

                                    is Route.Player -> ProvideScreenMetrics("playerHudLayout") {
                                        PlayerScreen(
                                            vm = vm,
                                            route = r,
                                            onClose = { vm.pop() },
                                            onFinished = {
                                                vm.pop()
                                                vm.refreshHome()
                                            },
                                            onEpisode = { season, episode ->
                                                // Manual only: leave this player, then let the
                                                // resolver pick the next episode's source.
                                                vm.pop()
                                                vm.quickPlay(r.mediaType, r.tmdbId, season, episode)
                                            }
                                        )
                                    }

                                    is Route.FullCredits -> ProvideScreenMetrics("fullCreditsLayout") {
                                        FullCreditsScreen(
                                            vm = vm,
                                            route = r,
                                            onClose = { vm.pop() },
                                            onPersonClick = { id, name ->
                                                vm.push(Route.Person(personId = id, name = name))
                                            }
                                        )
                                    }

                                    is Route.SeasonEpisodes -> ProvideScreenMetrics("seasonEpisodesLayout") {
                                        SeasonEpisodesScreen(
                                            vm = vm,
                                            route = r,
                                            onClose = { vm.pop() },
                                            onEpisode = { season, episode ->
                                                vm.pop()
                                                vm.quickPlay("tv", r.tmdbId, season, episode)
                                            }
                                        )
                                    }

                                    Route.Profiles -> ProvideScreenMetrics("profilesLayout") {
                                        ProfileGate(
                                            vm = vm,
                                            allowDismiss = true,
                                            onDismiss = { vm.pop() },
                                            onSettings = { vm.push(Route.Settings) }
                                        )
                                    }

                                    Route.Settings -> ProvideScreenMetrics("settingsLayout") {
                                        SettingsScreen(vm = vm, onClose = { vm.pop() })
                                    }

                                    is Route.Person -> ProvideScreenMetrics("personLayout") {
                                        PersonScreen(
                                            vm = vm,
                                            route = r,
                                            onClose = { vm.pop() },
                                            onOpenTitle = { item -> openItemLambda(item, "person") }
                                        )
                                    }

                                    is Route.Studio -> ProvideScreenMetrics("studioLayout") {
                                        StudioScreen(
                                            vm = vm,
                                            route = r,
                                            onClose = { vm.pop() },
                                            onOpenTitle = { item -> openItemLambda(item, "studio") }
                                        )
                                    }
                                }
                            }
                        }

                        // A leak out of the top page is impossible with the gate
                        // closed over everything below it, but a page that never
                        // takes focus at all would leave the remote dead; this
                        // still names that case.
                        if (isTop) {
                            androidx.compose.runtime.LaunchedEffect(routeHasFocus, r.key) {
                                if (!routeHasFocus) {
                                    kotlinx.coroutines.delay(200)
                                    if (routeHasFocus) return@LaunchedEffect
                                    androidx.compose.runtime.withFrameNanos { }
                                    if (!routeFocus.restore()) {
                                        android.util.Log.w(
                                            "MediaHubFocus",
                                            "route ${r.key} has no focused element and nothing recorded to restore"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Overlays stay full-bleed so their scrims cover the whole screen.
        if (vm.showProfileGate) {
            ProvideScreenMetrics("profilesLayout") {
                ProfileGate(
                    vm = vm,
                    allowDismiss = true,
                    onDismiss = { vm.closeProfileGate() },
                    onSettings = {
                        vm.closeProfileGate()
                        showSettings = true
                    }
                )
            }
        }

        if (showSettings) {
            BackHandler { showSettings = false }
            ProvideScreenMetrics("settingsLayout") {
                SettingsScreen(vm = vm, onClose = { showSettings = false })
            }
        }

        menuItem?.let { item ->
            ItemActionMenu(
                vm = vm,
                item = item,
                onDismiss = { menuItem = null },
                onOpen = {
                    menuItem = null
                    openItem(item)
                }
            )
        }

        // The remote's mic is heard once, here, over whatever is on screen.
        // A press never navigates on its own; only recognised words do.
        VoiceSearchHost(vm = vm)

        ToastHost(vm.toasts)

        // 1-Click OTA Update Banner on Home whenever a newer build is ready or downloading (direct flavor only)
        val pendingUpdate = vm.availableUpdate
        if (local.mediahub.tv.core.TvPlatformUpdater.isSelfUpdateSupported &&
            (pendingUpdate != null || vm.updateDownloading) &&
            vm.stack.isEmpty() && vm.tab == "home" && !vm.showWelcome && !vm.showProfileGate
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 40.dp, bottom = 28.dp)
            ) {
                local.mediahub.tv.ui.components.TvButton(
                    text = if (vm.updateDownloading) {
                        "Updating… ${vm.updateProgress}%"
                    } else {
                        "Update Ready (Build ${pendingUpdate?.buildCode ?: ""}) · Press OK"
                    },
                    style = local.mediahub.tv.ui.components.TvButtonStyle.Primary,
                    onClick = { vm.installAvailableUpdate() }
                )
            }
        }

        if (exitConfirm) {
            TvActionMenu(
                title = "MediaHub",
                actions = listOf(
                    "Refresh" to {
                        exitConfirm = false
                        vm.refreshAll()
                        vm.toasts.show("Refreshed")
                    },
                    // the default pick: four items, Settings among them.
                    "Settings" to {
                        exitConfirm = false
                        showSettings = true
                    },
                    "Switch profile" to {
                        exitConfirm = false
                        vm.openProfileGate()
                    },
                    "Exit" to {
                        exitConfirm = false
                        (context as? android.app.Activity)?.finish()
                    }
                ),
                // Opens on Refresh: nothing here is destructive until the
                // viewer deliberately chooses Exit, so the safe option leads.
                initialFocusIndex = 0,
                onDismiss = { exitConfirm = false }
            )
        }

        // The full-screen loading gate, drawn last so it covers the nav bar and
        // the billboard. It fades out once the first home payload is ready, so
        // the change from loading to Home is a dissolve rather than a cut.
        androidx.compose.animation.AnimatedVisibility(
            visible = !appReady,
            enter = androidx.compose.animation.fadeIn(
                animationSpec = androidx.compose.animation.core.tween(1)
            ),
            exit = androidx.compose.animation.fadeOut(
                animationSpec = androidx.compose.animation.core.tween(420)
            )
        ) {
            AppLoadingScreen()
        }
    }
}

@Composable
private fun ItemActionMenu(
    vm: AppViewModel,
    item: MediaItemDto,
    onDismiss: () -> Unit,
    onOpen: () -> Unit
) {
    var inList by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(item.id, item.mediaType) {
        inList = runCatching {
            vm.hub.watchlist().any { it.tmdbId == (item.tmdbId.takeIf { t -> t > 0 } ?: item.id) && it.mediaType == item.mediaType }
        }.getOrDefault(false)
    }

    fun toggle() {
        val tmdbId = item.tmdbId.takeIf { it > 0 } ?: item.id
        scope.launch {
            try {
                if (inList) {
                    vm.hub.removeWatchlist(tmdbId, item.mediaType)
                    inList = false
                    vm.toasts.show("Removed from My List")
                } else {
                    vm.hub.addWatchlist(
                        WatchlistDto(
                            tmdbId = tmdbId,
                            mediaType = item.mediaType,
                            title = item.resolvedTitle,
                            posterPath = item.posterPath,
                            releaseYear = item.year
                        ),
                        releaseYear = item.year
                    )
                    inList = true
                    vm.toasts.show("Added to My List")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.toasts.error(e.message ?: "Could not update My List")
            }
        }
    }

    val tmdbId = item.tmdbId.takeIf { it > 0 } ?: item.id
    val season = item.seasonNumber.takeIf { it > 0 } ?: 1
    val episode = item.episodeNumber.takeIf { it > 0 } ?: 1
    // A part-watched title offers Resume and can be dropped from Continue
    // Watching; a fresh one offers Play.
    val hasProgress = item.progressFraction > 0f

    fun removeFromContinueWatching() {
        scope.launch {
            try {
                vm.hub.deleteProgress(tmdbId, item.mediaType, season, episode)
                vm.toasts.show("Removed from Continue Watching")
                vm.refreshHome()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.toasts.error(e.message ?: "Could not remove from Continue Watching")
            }
        }
    }

    val actions = buildList {
        // Straight to playback, resolving the best source the same way the
        // title page does.
        add((if (hasProgress) "Resume" else "Play") to {
            vm.quickPlay(item.mediaType, tmdbId, season, episode)
        })
        if (!BuildConfig.IS_PLAY_STORE) {
            add("Sources" to {
                vm.push(
                    Route.Sources(
                        mediaType = item.mediaType,
                        tmdbId = tmdbId,
                        title = item.resolvedTitle,
                        season = season,
                        episode = episode,
                        posterPath = item.posterPath,
                        backdropPath = item.backdropPath
                    )
                )
            })
        }
        add("Open details" to onOpen)
        add((if (inList) "Remove from My List" else "Add to My List") to { toggle() })
        if (hasProgress) {
            add("Remove from Continue Watching" to { removeFromContinueWatching() })
        }
    }

    TvActionMenu(
        title = item.resolvedTitle,
        actions = actions,
        onDismiss = onDismiss
    )
}
