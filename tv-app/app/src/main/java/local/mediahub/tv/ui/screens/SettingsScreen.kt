package local.mediahub.tv.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import local.mediahub.tv.intro.IntroCatalogue
import local.mediahub.tv.ui.IntroTracks
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.LocalRowFocusMemory
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.TvVerticalScrollController
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowFocusMemory
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.rememberTvVerticalScrollController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvVerticalScrollItem
import local.mediahub.tv.ui.components.tvVerticalScrollViewport
import kotlinx.coroutines.async
import local.mediahub.tv.BuildConfig
import local.mediahub.tv.core.CacheFormat
import local.mediahub.tv.core.ServerProbe
import local.mediahub.tv.core.ServerProbeResult
import local.mediahub.tv.core.SettingsStore
import local.mediahub.tv.core.SubPrefsDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Device settings.
 *
 * Subtitle size and colour live on the account (the same fields the web app
 * writes), so a change here follows you to the phone and back. The server
 * address is device-local and is the escape hatch if the hub moves.
 */
@Composable
fun SettingsScreen(vm: AppViewModel, onClose: () -> Unit) {
    var url by remember { mutableStateOf(vm.serverUrl) }
    var fallbackUrl by remember { mutableStateOf(vm.fallbackServerUrl) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var prefs by remember { mutableStateOf(vm.me?.user?.subPrefs ?: SubPrefsDto()) }
    var savingPrefs by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf(false) }
    var editingFallback by remember { mutableStateOf(false) }
    var testingServers by remember { mutableStateOf(false) }
    var primaryProbe by remember { mutableStateOf<ServerProbeResult?>(null) }
    var fallbackProbe by remember { mutableStateOf<ServerProbeResult?>(null) }
    var introOn by remember { mutableStateOf(vm.introWanted ?: true) }
    var introId by remember { mutableStateOf(vm.introId) }
    var tracksStatus by remember { mutableStateOf("") }
    // What the server can see, and what the app actually played last time.
    var trackNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var pinnedTrack by remember { mutableStateOf("") }
    var lastPlayed by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    suspend fun loadTrackListing() {
        runCatching { vm.hub.introTracks() }
            .onSuccess {
                trackNames = it.tracks.map { t -> t.name }
                pinnedTrack = it.pick
            }
        lastPlayed = IntroTracks.lastPlayed(context)
    }

    LaunchedEffect(Unit) {
        loadTrackListing()
        vm.refreshImageCacheSize()
    }
    LaunchedEffect(vm.fallbackServerUrl) {
        if (!editingFallback) fallbackUrl = vm.fallbackServerUrl
    }
    val firstChipFocus = remember { FocusRequester() }
    // Every choice row and button row on this page remembers its own position,
    // so walking down the page and back does not land on a different option.
    val rowMemory = rememberRowFocusMemory()
    val fieldFocus = remember { FocusRequester() }
    val fallbackFieldFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scrollController = rememberTvVerticalScrollController(scrollState)
    var focusInSubtitles by remember { mutableStateOf(true) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val layoutId = LocalTvDesignConfig.current.settingsLayout

    LaunchedEffect(editingServer, editingFallback) {
        if (editingServer || editingFallback) {
            kotlinx.coroutines.delay(120)
            keyboard?.show()
        }
    }

    androidx.activity.compose.BackHandler(enabled = editingServer || editingFallback) {
        keyboard?.hide()
        editingServer = false
        editingFallback = false
    }

    fun saveServerSettings() {
        keyboard?.hide()
        editingServer = false
        editingFallback = false
        busy = true
        scope.launch {
            val fallbackErr = vm.updateFallbackServerUrl(fallbackUrl)
            if (fallbackErr != null) {
                busy = false
                message = fallbackErr
                return@launch
            }
            val primaryChanged = SettingsStore.normaliseServerUrl(url) != vm.serverUrl
            if (primaryChanged) {
                val err = vm.updateServerUrl(url)
                busy = false
                if (err == null) {
                    message = "Saved. Signing you out so the new server can be used."
                    vm.signOut()
                } else {
                    message = err
                }
            } else {
                busy = false
                message = if (vm.fallbackServerUrl.isBlank()) {
                    "Saved. Fallback server cleared."
                } else {
                    "Saved fallback server URL."
                }
            }
        }
    }

    fun testServers() {
        if (testingServers) return
        testingServers = true
        scope.launch {
            val primaryTarget = url.trim()
            val fallbackTarget = fallbackUrl.trim()
            val pJob = async { ServerProbe.probeServerHealth(primaryTarget) }
            val fJob = async { ServerProbe.probeServerHealth(fallbackTarget) }
            primaryProbe = pJob.await()
            fallbackProbe = fJob.await()
            testingServers = false
        }
    }

    // Landing on Settings should show the settings, not a keyboard: focus the
    // first choice row, and only open the IME when OK is pressed on the field.
    if (layoutId == "settings-classic" || layoutId.isBlank()) {
        RequestFocusOnAppear(firstChipFocus)
    }

    fun persistPrefs(next: SubPrefsDto) {
        prefs = next
        savingPrefs = true
        scope.launch {
            val error = runCatching { vm.hub.saveSubPrefs(next) }.exceptionOrNull()
            savingPrefs = false
            if (error == null) {
                vm.refreshMe()
            } else {
                message = error.message ?: "Could not save subtitle settings"
            }
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalRowFocusMemory provides rowMemory) {
    ScreenAtmosphere {
        if (layoutId != "settings-classic" && layoutId.isNotBlank()) {
            val activeProfileName = remember(vm.profiles) {
                val activeId = vm.profiles?.activeProfileId ?: vm.me?.user?.activeProfileId ?: 0
                vm.profiles?.profiles?.firstOrNull { it.id == activeId }?.name.orEmpty()
            }
            SettingsAdaptiveBody(
                layoutId = layoutId,
                model = SettingsUiModel(
                    url = url,
                    fallbackUrl = fallbackUrl,
                    message = message,
                    busy = busy,
                    prefs = prefs,
                    savingPrefs = savingPrefs,
                    editingServer = editingServer,
                    editingFallback = editingFallback,
                    testingServers = testingServers,
                    primaryProbe = primaryProbe,
                    fallbackProbe = fallbackProbe,
                    introOn = introOn,
                    introId = introId,
                    tracksStatus = tracksStatus,
                    trackNames = trackNames,
                    pinnedTrack = pinnedTrack,
                    lastPlayed = lastPlayed,
                    deviceName = vm.deviceName,
                    activeProfileName = activeProfileName,
                    imageCacheBytes = vm.imageCacheBytes,
                    updateLabel = when {
                        vm.updateDownloading -> "Downloading ${vm.updateProgress}%"
                        vm.updateChecking -> "Checking…"
                        vm.availableUpdate != null -> "Update to Build ${vm.availableUpdate!!.buildCode}"
                        else -> "Check updates"
                    },
                    updateStatusText = when {
                        vm.updateDownloading -> "Downloading Build ${vm.availableUpdate?.buildCode ?: ""} (${vm.updateProgress}%)"
                        vm.availableUpdate != null -> "Update ready: v${vm.availableUpdate!!.versionName} (Build ${vm.availableUpdate!!.buildCode})"
                        else -> "Up to date (Build ${BuildConfig.VERSION_CODE})"
                    }
                ),
                callbacks = SettingsUiCallbacks(
                    onUrlChange = { url = it },
                    onFallbackUrlChange = { fallbackUrl = it },
                    onSetEditingServer = { editingServer = it },
                    onSetEditingFallback = { editingFallback = it },
                    onSaveServer = { saveServerSettings() },
                    onTestServers = { testServers() },
                    onPersistPrefs = { persistPrefs(it) },
                    onToggleIntro = { enabled ->
                        introOn = enabled
                        vm.setIntroEnabled(enabled)
                    },
                    onChooseIntro = { id ->
                        introId = id
                        vm.chooseIntro(id)
                    },
                    onPreviewIntro = {
                        onClose()
                        vm.previewIntro()
                    },
                    onRefreshTracks = {
                        scope.launch {
                            tracksStatus = "Refreshing…"
                            IntroTracks.forget(context)
                            val resolved = IntroTracks.resolve(context, vm.hub)
                            tracksStatus = if (resolved != null) {
                                "Ready: ${resolved.name.substringAfterLast('/')}"
                            } else {
                                "No tracks on the server, so the built-in sting will play."
                            }
                            loadTrackListing()
                        }
                    },
                    onManageProfiles = {
                        vm.openProfileGate()
                        onClose()
                    },
                    onClearImageCache = { vm.clearImageCacheNow() },
                    onRestartApp = { vm.requestAppRestart() },
                    onCheckOrInstallUpdate = { vm.installAvailableUpdate() },
                    onClose = onClose
                )
            )
        } else {
        Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .tvVerticalScrollViewport(scrollController)
                .verticalScroll(scrollState)
                .padding(horizontal = 64.dp, vertical = 34.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .tvVerticalScrollItem(scrollController, isTopItem = true)
                        .blockDpadEdges(left = true, right = true, up = true)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                runCatching { firstChipFocus.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                ) {
                    BackButton(onClick = onClose)
                }
                Text(
                    text = "Settings",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineLarge
                )
                Spacer(Modifier.weight(1f))
                CountPill(text = "v${BuildConfig.VERSION_NAME}")
            }

            // ---- Card 1: Subtitles + Live Preview ----
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    SectionHeader(
                        icon = Icons.Rounded.Subtitles,
                        title = "Subtitles",
                        subtitle = if (savingPrefs) "Saving changes…" else "Shared with your other devices."
                    )
                    Spacer(Modifier.height(14.dp))
                    SubtitleLivePreview(prefs = prefs)
                    Spacer(Modifier.height(14.dp))

                    ChoiceRow(
                        rowId = "settings-size", label = "Size",
                        description = "How large the subtitle text is drawn.",
                        options = listOf(
                            "12px" to "Tiny", "14px" to "Small", "18px" to "Medium",
                            "22px" to "Large", "28px" to "Huge"
                        ),
                        selected = prefs.fontSize,
                        firstChipFocus = firstChipFocus,
                        scrollController = scrollController,
                        isTopItem = true,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(fontSize = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-colour", label = "Colour",
                        description = "The colour of the subtitle text itself.",
                        options = listOf(
                            "#ffffff" to "White", "#ffe082" to "Yellow", "#8fd6ff" to "Blue",
                            "#a5e6a5" to "Green", "#ffb3d9" to "Rose"
                        ),
                        selected = prefs.color,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(color = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-background", label = "Background",
                        description = "The plate drawn behind the words so they stay readable.",
                        options = listOf("0.0" to "Off", "0.45" to "Soft", "0.75" to "Solid", "0.9" to "Heavy"),
                        selected = prefs.bgOpacity,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(bgOpacity = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-backdrop", label = "Backdrop",
                        description = "How dark that plate is.",
                        options = listOf("#000000" to "Black", "#1f232b" to "Graphite", "#0b1e3a" to "Navy", "#3a1010" to "Wine"),
                        selected = prefs.bgColor,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(bgColor = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-weight", label = "Weight",
                        description = "How heavy the text looks.",
                        options = listOf("normal" to "Normal", "semibold" to "Medium", "bold" to "Bold"),
                        selected = prefs.weight,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(weight = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-edge", label = "Edge",
                        description = "An outline around the letters, for bright scenes.",
                        options = listOf("none" to "None", "shadow" to "Shadow", "outline" to "Outline"),
                        selected = prefs.edge,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(edge = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-position", label = "Position",
                        description = "Where the subtitles sit on the screen.",
                        options = listOf("low" to "Low", "normal" to "Normal", "high" to "High"),
                        selected = prefs.position,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(position = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-font", label = "Font",
                        description = "The typeface subtitles are drawn in.",
                        options = listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono"),
                        selected = prefs.font,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(font = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-start", label = "Start",
                        description = "Whether subtitles turn on automatically when playback starts.",
                        options = listOf("off" to "Off", "auto" to "Auto", "on" to "On"),
                        selected = prefs.defaultOn,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(defaultOn = it)) }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-lines", label = "Lines",
                        description = "The most lines shown at once.",
                        options = listOf(
                            "1" to "1 line", "2" to "2 lines", "3" to "3 lines", "0" to "Any"
                        ),
                        selected = prefs.maxLines,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = true },
                        onSelect = { persistPrefs(prefs.copy(maxLines = it)) }
                    )
                }
            }

            // ---- Card 2: Profiles ----
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    SectionHeader(
                        icon = Icons.Rounded.Group,
                        title = "Profiles",
                        subtitle = "Add, rename or remove the profiles on this account."
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(
                            text = "Manage profiles",
                            style = TvButtonStyle.Secondary,
                            modifier = Modifier
                                .tvVerticalScrollItem(scrollController)
                                .blockDpadEdges(left = true, right = true)
                                .onFocusChanged { if (it.hasFocus) focusInSubtitles = false },
                            onClick = {
                                vm.openProfileGate()
                                onClose()
                            }
                        )
                    }
                }
            }

            // ---- Card 3: Launch ----
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    SectionHeader(
                        icon = Icons.Rounded.MovieFilter,
                        title = "Launch",
                        subtitle = "The branded intro that plays when the app starts."
                    )
                    Spacer(Modifier.height(12.dp))
                    ChoiceRow(
                        rowId = "settings-intro", label = "Intro",
                        description = "Play the branded MediaHub intro when the app opens.",
                        options = listOf("on" to "Play", "off" to "Skip"),
                        selected = if (introOn) "on" else "off",
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = false },
                        onSelect = {
                            introOn = it == "on"
                            vm.setIntroEnabled(introOn)
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(
                        rowId = "settings-style", label = "Style",
                        description = "The look of the intro's title card.",
                        options = IntroCatalogue.all.map { it.id to it.name },
                        selected = introId,
                        scrollController = scrollController,
                        onRowFocus = { focusInSubtitles = false },
                        onSelect = {
                            introId = it
                            vm.chooseIntro(it)
                        }
                    )
                    Text(
                        text = IntroCatalogue.byId(introId).description,
                        modifier = Modifier.padding(start = 130.dp, top = 6.dp),
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(
                            text = "Preview",
                            style = TvButtonStyle.Primary,
                            modifier = Modifier
                                .tvVerticalScrollItem(scrollController)
                                .strictRowEdges(0, 2)
                                .onFocusChanged { if (it.hasFocus) focusInSubtitles = false },
                            onClick = {
                                // Close Settings first so the intro covers the whole app,
                                // exactly as it does on a cold start.
                                onClose()
                                vm.previewIntro()
                            }
                        )
                        TvButton(
                            text = "Refresh intro tracks",
                            style = TvButtonStyle.Secondary,
                            modifier = Modifier
                                .tvVerticalScrollItem(scrollController)
                                .strictRowEdges(1, 2)
                                .onFocusChanged { if (it.hasFocus) focusInSubtitles = false },
                            onClick = {
                                scope.launch {
                                    tracksStatus = "Refreshing…"
                                    IntroTracks.forget(context)
                                    val resolved = IntroTracks.resolve(context, vm.hub)
                                    tracksStatus = if (resolved != null) {
                                        "Ready: ${resolved.name.substringAfterLast('/')}"
                                    } else {
                                        "No tracks on the server, so the built-in sting will play."
                                    }
                                    loadTrackListing()
                                }
                            }
                        )
                    }
                    if (trackNames.isNotEmpty()) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "On the server (${trackNames.size})",
                                color = MediaHubColors.TextPrimary,
                                style = MaterialTheme.typography.titleMedium
                            )
                            trackNames.forEach { name ->
                                val short = name.substringAfterLast('/')
                                val marks = buildList {
                                    if (pinnedTrack.equals(name, true) ||
                                        pinnedTrack.equals(short, true)
                                    ) add("pinned")
                                    if (lastPlayed.equals(name, true) ||
                                        lastPlayed.equals(short, true)
                                    ) add("played last")
                                }
                                Text(
                                    text = short + if (marks.isEmpty()) "" else "  ·  " + marks.joinToString(", "),
                                    color = if (marks.isEmpty()) MediaHubColors.TextMuted else MediaHubColors.Accent,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                    Text(
                        text = tracksStatus.ifEmpty {
                            "Tracks live in the server's intro-tracks folder. Refresh after replacing a file " +
                                "of the same name, or after uploading a new one."
                        },
                        modifier = Modifier.padding(top = 8.dp),
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // ---- Card 4: Server ----
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    SectionHeader(
                        icon = Icons.Rounded.Storage,
                        title = "Server",
                        subtitle = "Where this TV looks for your MediaHub library."
                    )
                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = "Primary server URL",
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        singleLine = true,
                        // Read-only until OK, exactly like Search: a TV remote has no
                        // keyboard, so opening the IME on arrival would bury the page.
                        readOnly = !editingServer,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MediaHubColors.TextPrimary,
                            unfocusedTextColor = MediaHubColors.TextPrimary,
                            focusedBorderColor = MediaHubColors.TextPrimary,
                            unfocusedBorderColor = MediaHubColors.Border,
                            cursorColor = MediaHubColors.Accent,
                            focusedContainerColor = MediaHubColors.Elevated,
                            unfocusedContainerColor = MediaHubColors.Elevated
                        ),
                        modifier = Modifier
                            .width(420.dp)
                            .tvVerticalScrollItem(scrollController)
                            .focusRequester(fieldFocus)
                            .onFocusChanged {
                                if (it.hasFocus) {
                                    focusInSubtitles = false
                                } else if (editingServer) {
                                    keyboard?.hide()
                                    editingServer = false
                                }
                            }
                            .blockDpadEdges(left = !editingServer, right = !editingServer)
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionDown -> {
                                        if (editingServer) {
                                            keyboard?.hide()
                                            editingServer = false
                                        }
                                        runCatching { fallbackFieldFocus.requestFocus() }
                                        true
                                    }
                                    Key.DirectionCenter, Key.Enter -> {
                                        if (!editingServer) {
                                            editingServer = true
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    else -> false
                                }
                            }
                    )

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Fallback server URL (off-LAN / Tailscale)",
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = fallbackUrl,
                        onValueChange = { fallbackUrl = it },
                        singleLine = true,
                        readOnly = !editingFallback,
                        placeholder = {
                            Text(
                                text = "Optional — e.g. https://media.example.com",
                                color = MediaHubColors.TextDim,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MediaHubColors.TextPrimary,
                            unfocusedTextColor = MediaHubColors.TextPrimary,
                            focusedBorderColor = MediaHubColors.TextPrimary,
                            unfocusedBorderColor = MediaHubColors.Border,
                            cursorColor = MediaHubColors.Accent,
                            focusedContainerColor = MediaHubColors.Elevated,
                            unfocusedContainerColor = MediaHubColors.Elevated
                        ),
                        modifier = Modifier
                            .width(420.dp)
                            .tvVerticalScrollItem(scrollController)
                            .focusRequester(fallbackFieldFocus)
                            .onFocusChanged {
                                if (it.hasFocus) {
                                    focusInSubtitles = false
                                } else if (editingFallback) {
                                    keyboard?.hide()
                                    editingFallback = false
                                }
                            }
                            .blockDpadEdges(left = !editingFallback, right = !editingFallback)
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionUp -> {
                                        if (editingFallback) {
                                            keyboard?.hide()
                                            editingFallback = false
                                        }
                                        runCatching { fieldFocus.requestFocus() }
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (editingFallback) {
                                            keyboard?.hide()
                                            editingFallback = false
                                        }
                                        runCatching { saveFocus.requestFocus() }
                                        true
                                    }
                                    Key.DirectionCenter, Key.Enter -> {
                                        if (!editingFallback) {
                                            editingFallback = true
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    else -> false
                                }
                            }
                    )

                    if (message != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = message.orEmpty(),
                            color = if (message!!.startsWith("Saved", true)) MediaHubColors.Success else MediaHubColors.Danger,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (primaryProbe != null || fallbackProbe != null) {
                        Spacer(Modifier.height(8.dp))
                        primaryProbe?.let { res ->
                            Text(
                                text = ServerProbe.formatStatusLine("Primary", res),
                                color = if (res.online) MediaHubColors.Success else MediaHubColors.Danger,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        fallbackProbe?.let { res ->
                            Text(
                                text = ServerProbe.formatStatusLine("Fallback", res),
                                color = when {
                                    res.online -> MediaHubColors.Success
                                    res.detail == "Not configured" -> MediaHubColors.TextMuted
                                    else -> MediaHubColors.Danger
                                },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    val showSelfUpdate = local.mediahub.tv.core.TvPlatformUpdater.isSelfUpdateSupported
                    val footerCount = if (showSelfUpdate) 5 else 4
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(
                            text = if (busy) "Saving…" else "Save & reconnect",
                            style = TvButtonStyle.Primary,
                            enabled = !busy,
                            focusRequester = saveFocus,
                            modifier = Modifier
                                .tvVerticalScrollItem(scrollController, isBottomItem = true)
                                .strictRowEdges(0, footerCount, blockDown = true)
                                .onFocusChanged { if (it.hasFocus) focusInSubtitles = false },
                            onClick = { saveServerSettings() }
                        )
                        TvButton(
                            text = if (testingServers) "Testing…" else "Test Servers",
                            style = TvButtonStyle.Secondary,
                            enabled = !testingServers,
                            modifier = Modifier
                                .tvVerticalScrollItem(scrollController, isBottomItem = true)
                                .strictRowEdges(1, footerCount, blockDown = true)
                                .onFocusChanged { if (it.hasFocus) focusInSubtitles = false },
                            onClick = { testServers() }
                        )
                        if (showSelfUpdate) {
                            TvButton(
                                text = when {
                                    vm.updateDownloading -> "Downloading ${vm.updateProgress}%"
                                    vm.updateChecking -> "Checking…"
                                    vm.availableUpdate != null -> "Update (Build ${vm.availableUpdate!!.buildCode})"
                                    else -> "Check updates"
                                },
                                style = TvButtonStyle.Secondary,
                                modifier = Modifier
                                    .tvVerticalScrollItem(scrollController, isBottomItem = true)
                                    .strictRowEdges(2, footerCount, blockDown = true)
                                    .onFocusChanged { if (it.hasFocus) focusInSubtitles = false },
                                onClick = { vm.installAvailableUpdate() }
                            )
                        }
                        TvButton(
                            text = CacheFormat.clearCacheButtonLabel(vm.imageCacheBytes),
                            style = TvButtonStyle.Secondary,
                            modifier = Modifier
                                .tvVerticalScrollItem(scrollController, isBottomItem = true)
                                .strictRowEdges(if (showSelfUpdate) 3 else 2, footerCount, blockDown = true)
                                .onFocusChanged { if (it.hasFocus) focusInSubtitles = false },
                            onClick = { vm.clearImageCache() }
                        )
                        TvButton(
                            text = "Back",
                            style = TvButtonStyle.Secondary,
                            modifier = Modifier
                                .tvVerticalScrollItem(scrollController, isBottomItem = true)
                                .strictRowEdges(if (showSelfUpdate) 4 else 3, footerCount, blockDown = true)
                                .onFocusChanged { if (it.hasFocus) focusInSubtitles = false },
                            onClick = onClose
                        )
                    }

                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "MediaHub TV ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) · Control Studio: ${if (vm.controlConnected) "Connected" else "Reconnecting"} · Device: ${vm.deviceName}",
                        color = MediaHubColors.TextDim,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Sticky Live Subtitle Preview: stays visible at the top whenever the user
        // scrolls past the inline preview while still adjusting Subtitle options.
        AnimatedVisibility(
            visible = focusInSubtitles && scrollState.value > 110,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MediaHubColors.Background)
                    .padding(horizontal = 64.dp, vertical = 12.dp)
            ) {
                SubtitleLivePreview(prefs = prefs)
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MediaHubColors.Border)
                )
            }
        }
        }
        }
    }
    }
}

@Composable
internal fun SectionHeader(icon: ImageVector, title: String, subtitle: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MediaHubColors.Accent.copy(alpha = 0.16f))
                .border(1.dp, MediaHubColors.Accent.copy(alpha = 0.4f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MediaHubColors.Accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Text(
                text = title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = subtitle,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
internal fun SubtitleLivePreview(prefs: SubPrefsDto) {
    val textColor = remember(prefs.color) {
        runCatching { Color(android.graphics.Color.parseColor(prefs.color)) }.getOrDefault(Color.White)
    }
    val plateBase = remember(prefs.bgColor) {
        runCatching { Color(android.graphics.Color.parseColor(prefs.bgColor)) }.getOrDefault(Color.Black)
    }
    val plateAlpha = prefs.bgOpacity.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.75f
    val fontSizeSp = (prefs.fontSize.removeSuffix("px").toFloatOrNull() ?: 18f)
        .coerceIn(11f, 24f)
    val fontWeight = when (prefs.weight.lowercase()) {
        "bold" -> FontWeight.Bold
        "semibold", "medium" -> FontWeight.SemiBold
        else -> FontWeight.Normal
    }
    val fontFamily = when (prefs.font.lowercase()) {
        "serif" -> FontFamily.Serif
        "mono" -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }
    val posAlignment = when (prefs.position.lowercase()) {
        "high" -> Alignment.TopCenter
        "normal" -> Alignment.Center
        else -> Alignment.BottomCenter
    }
    val textShadow = when (prefs.edge.lowercase()) {
        "shadow" -> Shadow(Color.Black, Offset(2f, 2f), blurRadius = 6f)
        "outline" -> Shadow(Color.Black, Offset(1f, 1f), blurRadius = 2f)
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp)
            .clip(RoundedCornerShape(TvDimens.Radius))
            .background(MediaHubColors.Background)
            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.Radius))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text = "LIVE PREVIEW",
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            ),
            modifier = Modifier.align(Alignment.TopStart)
        )
        Text(
            text = "The quick brown fox jumps over the lazy dog.",
            color = textColor,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp + 4f).sp,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                shadow = textShadow
            ),
            modifier = Modifier
                .align(posAlignment)
                .clip(RoundedCornerShape(6.dp))
                .background(plateBase.copy(alpha = plateAlpha))
                .padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}

/** A row of single-choice chips; one D-pad step moves between options. */
@Composable
internal fun ChoiceRow(
    rowId: String,
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    description: String? = null,
    firstChipFocus: FocusRequester? = null,
    scrollController: TvVerticalScrollController? = null,
    isTopItem: Boolean = false,
    onRowFocus: (() -> Unit)? = null,
    onSelect: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .then(
                if (scrollController != null) {
                    Modifier.tvVerticalScrollItem(scrollController, isTopItem = isTopItem)
                } else {
                    Modifier
                }
            )
            .onFocusChanged { if (it.hasFocus) onRowFocus?.invoke() }
    ) {
    Row(
        modifier = Modifier.rememberRowContainer(rowId),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            color = MediaHubColors.TextMuted,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(120.dp)
        )
        options.forEachIndexed { index, (value, text) ->
            SettingChip(
                text = text,
                active = value == selected,
                focusRequester = if (index == 0) firstChipFocus else null,
                modifier = Modifier
                    .strictRowEdges(index = index, count = options.size)
                    .rememberRowItem(rowId, index),
                onClick = { if (value != selected) onSelect(value) }
            )
        }
    }
    // the default pick: every row explains itself.
    if (description != null) {
        Text(
            text = description,
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 130.dp, top = 3.dp)
        )
    }
    }
}

@Composable
internal fun SettingChip(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .graphicsLayer {
                shadowElevation = if (focused) 12f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(
                when {
                    focused -> MediaHubColors.FocusFill
                    active -> MediaHubColors.Accent
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                width = 1.dp,
                color = when {
                    focused -> MediaHubColors.FocusFill
                    active -> MediaHubColors.Accent
                    else -> MediaHubColors.Border
                },
                shape = shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = when {
                focused -> Color(0xFF07080C)
                active -> Color.White
                else -> MediaHubColors.TextPrimary
            },
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (active || focused) FontWeight.SemiBold else FontWeight.Normal
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
