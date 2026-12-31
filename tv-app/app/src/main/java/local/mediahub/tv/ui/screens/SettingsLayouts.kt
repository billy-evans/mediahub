package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.BuildConfig
import local.mediahub.tv.core.CacheFormat
import local.mediahub.tv.core.ServerProbe
import local.mediahub.tv.core.ServerProbeResult
import local.mediahub.tv.core.SubPrefsDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.intro.IntroCatalogue
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.CountPill
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvVerticalScrollController
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberRowContainer
import local.mediahub.tv.ui.components.rememberRowItem
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.rememberTvVerticalScrollController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.components.tvVerticalScrollItem
import local.mediahub.tv.ui.components.tvVerticalScrollViewport
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

internal data class SettingsUiModel(
    val url: String,
    val fallbackUrl: String = "",
    val message: String?,
    val busy: Boolean,
    val prefs: SubPrefsDto,
    val savingPrefs: Boolean,
    val editingServer: Boolean,
    val editingFallback: Boolean = false,
    val testingServers: Boolean = false,
    val primaryProbe: ServerProbeResult? = null,
    val fallbackProbe: ServerProbeResult? = null,
    val introOn: Boolean,
    val introId: String,
    val tracksStatus: String,
    val trackNames: List<String>,
    val pinnedTrack: String,
    val lastPlayed: String,
    val deviceName: String,
    val activeProfileName: String,
    val imageCacheBytes: Long = 0L,
    val updateLabel: String = "Check updates",
    val updateStatusText: String = "Up to date"
)

internal data class SettingsUiCallbacks(
    val onUrlChange: (String) -> Unit,
    val onFallbackUrlChange: (String) -> Unit = {},
    val onSetEditingServer: (Boolean) -> Unit,
    val onSetEditingFallback: (Boolean) -> Unit = {},
    val onSaveServer: () -> Unit,
    val onTestServers: () -> Unit = {},
    val onPersistPrefs: (SubPrefsDto) -> Unit,
    val onToggleIntro: (Boolean) -> Unit,
    val onChooseIntro: (String) -> Unit,
    val onPreviewIntro: () -> Unit,
    val onRefreshTracks: () -> Unit,
    val onManageProfiles: () -> Unit,
    val onClearImageCache: () -> Unit = {},
    val onRestartApp: () -> Unit = {},
    val onCheckOrInstallUpdate: () -> Unit = {},
    val onClose: () -> Unit
)

private enum class SettingsCategory(val title: String, val icon: ImageVector) {
    Subtitles("Subtitles", Icons.Rounded.Subtitles),
    Intro("Intro & Tunes", Icons.Rounded.MovieFilter),
    Server("Server", Icons.Rounded.Storage),
    About("About", Icons.Rounded.Info)
}

internal data class SubtitleChoiceSpec(
    val rowId: String,
    val label: String,
    val description: String,
    val options: List<Pair<String, String>>,
    val selected: (SubPrefsDto) -> String,
    val apply: (SubPrefsDto, String) -> SubPrefsDto
)

internal val SubtitleChoiceSpecs = listOf(
    SubtitleChoiceSpec(
        rowId = "settings-size",
        label = "Size",
        description = "How large the subtitle text is drawn.",
        options = listOf("12px" to "Tiny", "14px" to "Small", "18px" to "Medium", "22px" to "Large", "28px" to "Huge"),
        selected = { it.fontSize },
        apply = { p, v -> p.copy(fontSize = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-colour",
        label = "Colour",
        description = "The colour of the subtitle text itself.",
        options = listOf("#ffffff" to "White", "#ffe082" to "Yellow", "#8fd6ff" to "Blue", "#a5e6a5" to "Green", "#ffb3d9" to "Rose"),
        selected = { it.color },
        apply = { p, v -> p.copy(color = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-background",
        label = "Background",
        description = "The plate drawn behind the words so they stay readable.",
        options = listOf("0.0" to "Off", "0.45" to "Soft", "0.75" to "Solid", "0.9" to "Heavy"),
        selected = { it.bgOpacity },
        apply = { p, v -> p.copy(bgOpacity = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-backdrop",
        label = "Backdrop",
        description = "How dark that plate is.",
        options = listOf("#000000" to "Black", "#1f232b" to "Graphite", "#0b1e3a" to "Navy", "#3a1010" to "Wine"),
        selected = { it.bgColor },
        apply = { p, v -> p.copy(bgColor = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-weight",
        label = "Weight",
        description = "How heavy the text looks.",
        options = listOf("normal" to "Normal", "semibold" to "Medium", "bold" to "Bold"),
        selected = { it.weight },
        apply = { p, v -> p.copy(weight = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-edge",
        label = "Edge",
        description = "An outline around the letters, for bright scenes.",
        options = listOf("none" to "None", "shadow" to "Shadow", "outline" to "Outline"),
        selected = { it.edge },
        apply = { p, v -> p.copy(edge = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-position",
        label = "Position",
        description = "Where the subtitles sit on the screen.",
        options = listOf("low" to "Low", "normal" to "Normal", "high" to "High"),
        selected = { it.position },
        apply = { p, v -> p.copy(position = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-font",
        label = "Font",
        description = "The typeface subtitles are drawn in.",
        options = listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono"),
        selected = { it.font },
        apply = { p, v -> p.copy(font = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-start",
        label = "Start",
        description = "Whether subtitles turn on automatically when playback starts.",
        options = listOf("off" to "Off", "auto" to "Auto", "on" to "On"),
        selected = { it.defaultOn },
        apply = { p, v -> p.copy(defaultOn = v) }
    ),
    SubtitleChoiceSpec(
        rowId = "settings-lines",
        label = "Lines",
        description = "The most lines shown at once.",
        options = listOf("1" to "1 line", "2" to "2 lines", "3" to "3 lines", "0" to "Any"),
        selected = { it.maxLines },
        apply = { p, v -> p.copy(maxLines = v) }
    )
)

@Composable
internal fun SettingsAdaptiveBody(
    layoutId: String,
    model: SettingsUiModel,
    callbacks: SettingsUiCallbacks
) {
    val metrics = LocalTvDesignConfig.current.metricsFor("settingsLayout")
    when (layoutId) {
        "settings-sidebar-categories" -> SettingsSidebarCategoriesLayout(model, metrics, callbacks)
        "settings-top-tabs" -> SettingsTopTabsLayout(model, metrics, callbacks)
        "settings-split-preview" -> SettingsSplitPreviewLayout(model, metrics, callbacks)
    }
}

/* ----------------------------------------------------------- 1. Sidebar Categories */

@Composable
private fun SettingsSidebarCategoriesLayout(
    model: SettingsUiModel,
    metrics: TvDesignMetricsDto,
    callbacks: SettingsUiCallbacks
) {
    val categories = SettingsCategory.entries
    var selectedCat by remember { mutableStateOf(SettingsCategory.Subtitles) }
    val catRequesters = remember { List(categories.size) { FocusRequester() } }
    val backFocus = remember { FocusRequester() }
    val contentFirstFocus = remember { FocusRequester() }

    RequestFocusOnAppear(catRequesters[0], key = "settings-sidebar")

    val padH = metrics.safeScreenPaddingH.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsTopBar(
            backFocus = backFocus,
            onDown = { runCatching { catRequesters[selectedCat.ordinal].requestFocus() } },
            onClose = callbacks.onClose
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(210.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEachIndexed { idx, cat ->
                    var focused by remember { mutableStateOf(false) }
                    val active = cat == selectedCat
                    val shape = RoundedCornerShape(TvDimens.Radius)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .blockDpadEdges(left = true, down = idx == categories.lastIndex)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.key) {
                                    Key.DirectionUp -> if (idx == 0) {
                                        runCatching { backFocus.requestFocus() }
                                        true
                                    } else false
                                    Key.DirectionRight -> {
                                        runCatching { contentFirstFocus.requestFocus() }
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .clip(shape)
                            .background(
                                when {
                                    focused -> MediaHubColors.FocusFill
                                    active -> MediaHubColors.Accent.copy(alpha = 0.20f)
                                    else -> MediaHubColors.Surface
                                }
                            )
                            .border(
                                1.dp,
                                when {
                                    focused -> MediaHubColors.FocusFill
                                    active -> MediaHubColors.Accent.copy(alpha = 0.6f)
                                    else -> MediaHubColors.Border
                                },
                                shape
                            )
                            .tvClickable(
                                focusRequester = catRequesters[idx],
                                onFocusChanged = { now ->
                                    focused = now
                                    if (now) selectedCat = cat
                                },
                                onClick = {
                                    selectedCat = cat
                                    runCatching { contentFirstFocus.requestFocus() }
                                }
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = cat.icon,
                            contentDescription = null,
                            tint = when {
                                focused -> MediaHubColors.Background
                                active -> MediaHubColors.Accent
                                else -> MediaHubColors.TextMuted
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = cat.title,
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                val panelScroll = rememberScrollState()
                val panelController = rememberTvVerticalScrollController(panelScroll)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .tvVerticalScrollViewport(panelController)
                        .verticalScroll(panelScroll)
                        .padding(22.dp)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && !model.editingServer) {
                                // Only if focus wants to leave left edge, handled per-row via leftReturnFocus
                                false
                            } else false
                        },
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CategoryPanelContent(
                        category = selectedCat,
                        model = model,
                        callbacks = callbacks,
                        scrollController = panelController,
                        firstFocus = contentFirstFocus,
                        onNavigateUp = { runCatching { backFocus.requestFocus() } },
                        onNavigateLeftEdge = { runCatching { catRequesters[selectedCat.ordinal].requestFocus() } }
                    )
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 2. Top Tabs + 2-Column */

@Composable
private fun SettingsTopTabsLayout(
    model: SettingsUiModel,
    metrics: TvDesignMetricsDto,
    callbacks: SettingsUiCallbacks
) {
    val categories = SettingsCategory.entries
    var selectedIdx by remember { mutableIntStateOf(0) }
    val selectedCat = categories[selectedIdx]
    val tabsState = rememberLazyListState()
    val tabsController = rememberTvLazyRowController(tabsState)
    val backFocus = remember { FocusRequester() }
    val contentFirstFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    RequestFocusOnAppear(tabsController.requesterFor(0), key = "settings-toptabs")

    val padH = metrics.safeScreenPaddingH.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsTopBar(
            backFocus = backFocus,
            onDown = { tabsController.focusRemembered(scope, categories.size) },
            onClose = callbacks.onClose
        )

        LazyRow(
            state = tabsState,
            contentPadding = PaddingValues(horizontal = 0.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(categories, key = { _, c -> c.name }) { idx, cat ->
                val selected = idx == selectedIdx
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(TvDimens.RadiusPill)
                Row(
                    modifier = Modifier
                        .tvLazyRowItem(
                            controller = tabsController,
                            index = idx,
                            totalCount = categories.size,
                            onFocused = { selectedIdx = idx }
                        )
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionUp -> { runCatching { backFocus.requestFocus() }; true }
                                Key.DirectionDown -> { runCatching { contentFirstFocus.requestFocus() }; true }
                                else -> false
                            }
                        }
                        .clip(shape)
                        .background(
                            when {
                                focused -> MediaHubColors.FocusFill
                                selected -> MediaHubColors.Accent.copy(alpha = 0.22f)
                                else -> MediaHubColors.Elevated
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                focused -> MediaHubColors.FocusFill
                                selected -> MediaHubColors.Accent.copy(alpha = 0.6f)
                                else -> MediaHubColors.Border
                            },
                            shape
                        )
                        .tvClickable(
                            focusRequester = tabsController.requesterFor(idx),
                            onFocusChanged = { focused = it },
                            onClick = {
                                selectedIdx = idx
                                runCatching { contentFirstFocus.requestFocus() }
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = cat.icon,
                        contentDescription = null,
                        tint = when {
                            focused -> MediaHubColors.Background
                            selected -> MediaHubColors.Accent
                            else -> MediaHubColors.TextMuted
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = cat.title,
                        color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val scroll = rememberScrollState()
        val scrollController = rememberTvVerticalScrollController(scroll)

        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .tvVerticalScrollViewport(scrollController)
                    .verticalScroll(scroll)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedCat) {
                    SettingsCategory.Subtitles -> {
                        SubtitleLivePreview(prefs = model.prefs)
                        val leftSpecs = SubtitleChoiceSpecs.take(5)
                        val rightSpecs = SubtitleChoiceSpecs.drop(5)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                leftSpecs.forEachIndexed { idx, spec ->
                                    CompactChoiceRow(
                                        spec = spec,
                                        prefs = model.prefs,
                                        firstChipFocus = if (idx == 0) contentFirstFocus else null,
                                        scrollController = scrollController,
                                        isTopItem = idx == 0,
                                        onUpAtTop = { tabsController.focusRemembered(scope, categories.size) },
                                        onSelect = { callbacks.onPersistPrefs(spec.apply(model.prefs, it)) }
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rightSpecs.forEachIndexed { idx, spec ->
                                    CompactChoiceRow(
                                        spec = spec,
                                        prefs = model.prefs,
                                        scrollController = scrollController,
                                        isTopItem = idx == 0,
                                        onUpAtTop = { tabsController.focusRemembered(scope, categories.size) },
                                        onSelect = { callbacks.onPersistPrefs(spec.apply(model.prefs, it)) }
                                    )
                                }
                            }
                        }
                    }

                    SettingsCategory.Intro -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                IntroControlsSection(
                                    model = model,
                                    callbacks = callbacks,
                                    scrollController = scrollController,
                                    firstFocus = contentFirstFocus,
                                    onNavigateUp = { tabsController.focusRemembered(scope, categories.size) }
                                )
                            }
                            Column(
                                modifier = Modifier.weight(0.75f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IntroTrackListPanel(model = model)
                            }
                        }
                    }

                    SettingsCategory.Server -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ServerControlsSection(
                                    model = model,
                                    callbacks = callbacks,
                                    scrollController = scrollController,
                                    firstFocus = contentFirstFocus,
                                    onNavigateUp = { tabsController.focusRemembered(scope, categories.size) }
                                )
                            }
                            Column(
                                modifier = Modifier.weight(0.8f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TelemetryPanel(model = model, callbacks = callbacks, focusableManage = false)
                            }
                        }
                    }

                    SettingsCategory.About -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AboutControlsSection(
                                    model = model,
                                    callbacks = callbacks,
                                    scrollController = scrollController,
                                    firstFocus = contentFirstFocus,
                                    onNavigateUp = { tabsController.focusRemembered(scope, categories.size) }
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SubtitleLivePreview(prefs = model.prefs)
                                TelemetryPanel(model = model, callbacks = callbacks, focusableManage = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 3. Split Persistent Preview */

@Composable
private fun SettingsSplitPreviewLayout(
    model: SettingsUiModel,
    metrics: TvDesignMetricsDto,
    callbacks: SettingsUiCallbacks
) {
    val firstChipFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scrollController = rememberTvVerticalScrollController(scrollState)

    RequestFocusOnAppear(firstChipFocus, key = "settings-split")

    val padH = metrics.safeScreenPaddingH.dp
    val previewRatio = metrics.safePreviewPanelRatio.coerceIn(0.28f, 0.48f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsTopBar(
            backFocus = backFocus,
            onDown = { runCatching { firstChipFocus.requestFocus() } },
            onClose = callbacks.onClose
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f - previewRatio)
                    .fillMaxHeight()
                    .tvVerticalScrollViewport(scrollController)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CinemaPanel(cornerRadius = TvDimens.RadiusLarge, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionHeader(
                            icon = Icons.Rounded.Subtitles,
                            title = "Subtitles",
                            subtitle = if (model.savingPrefs) "Saving changes…" else "Preview updates live on the right."
                        )
                        SubtitleChoiceSpecs.forEachIndexed { idx, spec ->
                            CompactChoiceRow(
                                spec = spec,
                                prefs = model.prefs,
                                firstChipFocus = if (idx == 0) firstChipFocus else null,
                                scrollController = scrollController,
                                isTopItem = idx == 0,
                                onUpAtTop = { runCatching { backFocus.requestFocus() } },
                                onSelect = { callbacks.onPersistPrefs(spec.apply(model.prefs, it)) }
                            )
                        }
                    }
                }

                CinemaPanel(cornerRadius = TvDimens.RadiusLarge, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionHeader(
                            icon = Icons.Rounded.Group,
                            title = "Profiles",
                            subtitle = "Add, rename or remove profiles on this account."
                        )
                        TvButton(
                            text = "Manage profiles",
                            style = TvButtonStyle.Secondary,
                            modifier = Modifier
                                .tvVerticalScrollItem(scrollController)
                                .blockDpadEdges(left = true, right = true),
                            onClick = callbacks.onManageProfiles
                        )
                    }
                }

                CinemaPanel(cornerRadius = TvDimens.RadiusLarge, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IntroControlsSection(
                            model = model,
                            callbacks = callbacks,
                            scrollController = scrollController,
                            firstFocus = null,
                            onNavigateUp = null
                        )
                    }
                }

                CinemaPanel(cornerRadius = TvDimens.RadiusLarge, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ServerControlsSection(
                            model = model,
                            callbacks = callbacks,
                            scrollController = scrollController,
                            firstFocus = null,
                            onNavigateUp = null,
                            isBottomBlock = true
                        )
                    }
                }
            }

            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier
                    .weight(previewRatio)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "LIVE SUBTITLE PREVIEW",
                        color = MediaHubColors.Accent,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    SubtitleLivePreview(prefs = model.prefs)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsInfoChip(model.prefs.fontSize)
                        SettingsInfoChip(model.prefs.font.uppercase())
                        SettingsInfoChip(model.prefs.edge.uppercase())
                        SettingsInfoChip("${model.prefs.maxLines} lines")
                    }
                    Spacer(Modifier.height(4.dp))
                    TelemetryPanel(model = model, callbacks = callbacks, focusableManage = false)
                }
            }
        }
    }
}

/* ----------------------------------------------------------- Shared Sections */

@Composable
private fun SettingsTopBar(
    backFocus: FocusRequester,
    onDown: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .blockDpadEdges(left = true, right = true, up = true)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                        onDown()
                        true
                    } else false
                }
        ) {
            BackButton(onClick = onClose, focusRequester = backFocus)
        }
        Text(
            text = "Settings",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.headlineLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.weight(1f))
        CountPill(text = "v${BuildConfig.VERSION_NAME}")
    }
}

@Composable
private fun CategoryPanelContent(
    category: SettingsCategory,
    model: SettingsUiModel,
    callbacks: SettingsUiCallbacks,
    scrollController: TvVerticalScrollController,
    firstFocus: FocusRequester,
    onNavigateUp: () -> Unit,
    onNavigateLeftEdge: () -> Unit
) {
    when (category) {
        SettingsCategory.Subtitles -> {
            SectionHeader(
                icon = Icons.Rounded.Subtitles,
                title = "Subtitles",
                subtitle = if (model.savingPrefs) "Saving changes…" else "Shared with your other devices."
            )
            SubtitleLivePreview(prefs = model.prefs)
            SubtitleChoiceSpecs.forEachIndexed { idx, spec ->
                CompactChoiceRow(
                    spec = spec,
                    prefs = model.prefs,
                    firstChipFocus = if (idx == 0) firstFocus else null,
                    scrollController = scrollController,
                    isTopItem = idx == 0,
                    onUpAtTop = onNavigateUp,
                    onLeftEdge = onNavigateLeftEdge,
                    onSelect = { callbacks.onPersistPrefs(spec.apply(model.prefs, it)) }
                )
            }
        }

        SettingsCategory.Intro -> {
            IntroControlsSection(
                model = model,
                callbacks = callbacks,
                scrollController = scrollController,
                firstFocus = firstFocus,
                onNavigateUp = onNavigateUp,
                onLeftEdge = onNavigateLeftEdge
            )
            IntroTrackListPanel(model = model)
        }

        SettingsCategory.Server -> {
            ServerControlsSection(
                model = model,
                callbacks = callbacks,
                scrollController = scrollController,
                firstFocus = firstFocus,
                onNavigateUp = onNavigateUp,
                onLeftEdge = onNavigateLeftEdge,
                isBottomBlock = true
            )
        }

        SettingsCategory.About -> {
            AboutControlsSection(
                model = model,
                callbacks = callbacks,
                scrollController = scrollController,
                firstFocus = firstFocus,
                onNavigateUp = onNavigateUp,
                onLeftEdge = onNavigateLeftEdge
            )
        }
    }
}

@Composable
private fun CompactChoiceRow(
    spec: SubtitleChoiceSpec,
    prefs: SubPrefsDto,
    firstChipFocus: FocusRequester? = null,
    scrollController: TvVerticalScrollController,
    isTopItem: Boolean = false,
    onUpAtTop: (() -> Unit)? = null,
    onLeftEdge: (() -> Unit)? = null,
    onSelect: (String) -> Unit
) {
    val current = spec.selected(prefs)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tvVerticalScrollItem(scrollController, isTopItem = isTopItem)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .rememberRowContainer(spec.rowId),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = spec.label,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(96.dp)
            )
            spec.options.forEachIndexed { idx, (value, label) ->
                SettingChip(
                    text = label,
                    active = value == current,
                    focusRequester = if (idx == 0) firstChipFocus else null,
                    modifier = Modifier
                        .strictRowEdges(index = idx, count = spec.options.size)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                idx == 0 && ev.key == Key.DirectionLeft && onLeftEdge != null -> {
                                    onLeftEdge()
                                    true
                                }
                                isTopItem && ev.key == Key.DirectionUp && onUpAtTop != null -> {
                                    onUpAtTop()
                                    true
                                }
                                else -> false
                            }
                        }
                        .rememberRowItem(spec.rowId, idx),
                    onClick = { if (value != current) onSelect(value) }
                )
            }
        }
        Text(
            text = spec.description,
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 104.dp, top = 2.dp)
        )
    }
}

@Composable
private fun IntroControlsSection(
    model: SettingsUiModel,
    callbacks: SettingsUiCallbacks,
    scrollController: TvVerticalScrollController,
    firstFocus: FocusRequester?,
    onNavigateUp: (() -> Unit)?,
    onLeftEdge: (() -> Unit)? = null
) {
    SectionHeader(
        icon = Icons.Rounded.MovieFilter,
        title = "Launch & Intro",
        subtitle = "The branded intro that plays when the app starts."
    )
    ChoiceRow(
        rowId = "settings-intro-ad",
        label = "Intro",
        description = "Play the branded MediaHub intro when the app opens.",
        options = listOf("on" to "Play", "off" to "Skip"),
        selected = if (model.introOn) "on" else "off",
        firstChipFocus = firstFocus,
        scrollController = scrollController,
        isTopItem = onNavigateUp != null,
        onSelect = { callbacks.onToggleIntro(it == "on") }
    )
    val styleOptions = IntroCatalogue.all.map { it.id to it.name }
    ChoiceRow(
        rowId = "settings-style-ad",
        label = "Style",
        description = IntroCatalogue.byId(model.introId).description,
        options = styleOptions,
        selected = model.introId,
        scrollController = scrollController,
        onSelect = callbacks.onChooseIntro
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TvButton(
            text = "Preview",
            style = TvButtonStyle.Primary,
            modifier = Modifier
                .tvVerticalScrollItem(scrollController)
                .strictRowEdges(0, 2)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && onLeftEdge != null) {
                        onLeftEdge(); true
                    } else false
                },
            onClick = callbacks.onPreviewIntro
        )
        TvButton(
            text = "Refresh intro tracks",
            style = TvButtonStyle.Secondary,
            modifier = Modifier
                .tvVerticalScrollItem(scrollController)
                .strictRowEdges(1, 2),
            onClick = callbacks.onRefreshTracks
        )
    }
    Text(
        text = model.tracksStatus.ifEmpty {
            "Tracks live in the server's intro-tracks folder. Refresh after replacing or uploading."
        },
        color = MediaHubColors.TextMuted,
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun IntroTrackListPanel(model: SettingsUiModel) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TvDimens.Radius))
            .background(MediaHubColors.Elevated)
            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.Radius))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "On the server (${model.trackNames.size})",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (model.trackNames.isEmpty()) {
            Text(
                text = "No custom server tracks found; bundled sting is active.",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            model.trackNames.forEach { name ->
                val short = name.substringAfterLast('/')
                val marks = buildList {
                    if (model.pinnedTrack.equals(name, true) || model.pinnedTrack.equals(short, true)) add("pinned")
                    if (model.lastPlayed.equals(name, true) || model.lastPlayed.equals(short, true)) add("played last")
                }
                Text(
                    text = short + if (marks.isEmpty()) "" else " · " + marks.joinToString(", "),
                    color = if (marks.isEmpty()) MediaHubColors.TextMuted else MediaHubColors.Accent,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ServerControlsSection(
    model: SettingsUiModel,
    callbacks: SettingsUiCallbacks,
    scrollController: TvVerticalScrollController,
    firstFocus: FocusRequester?,
    onNavigateUp: (() -> Unit)?,
    onLeftEdge: (() -> Unit)? = null,
    isBottomBlock: Boolean = false
) {
    val localPrimaryFocus = remember { FocusRequester() }
    val primaryFocus = firstFocus ?: localPrimaryFocus
    val fallbackFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    SectionHeader(
        icon = Icons.Rounded.Storage,
        title = "Server",
        subtitle = "Where this TV looks for your MediaHub library."
    )
    Text(
        text = "Primary server URL",
        color = MediaHubColors.TextMuted,
        style = MaterialTheme.typography.bodySmall
    )
    OutlinedTextField(
        value = model.url,
        onValueChange = callbacks.onUrlChange,
        singleLine = true,
        readOnly = !model.editingServer,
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
            .fillMaxWidth()
            .tvVerticalScrollItem(scrollController, isTopItem = onNavigateUp != null)
            .focusRequester(primaryFocus)
            .onFocusChanged {
                if (!it.hasFocus && model.editingServer) callbacks.onSetEditingServer(false)
            }
            .blockDpadEdges(left = !model.editingServer && onLeftEdge == null, right = !model.editingServer)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> if (!model.editingServer && onLeftEdge != null) {
                        onLeftEdge(); true
                    } else false
                    Key.DirectionUp -> if (onNavigateUp != null) {
                        if (model.editingServer) callbacks.onSetEditingServer(false)
                        onNavigateUp(); true
                    } else false
                    Key.DirectionDown -> {
                        if (model.editingServer) callbacks.onSetEditingServer(false)
                        runCatching { fallbackFocus.requestFocus() }
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (!model.editingServer) {
                            callbacks.onSetEditingServer(true)
                            true
                        } else false
                    }
                    else -> false
                }
            }
    )
    Text(
        text = "Fallback server URL (off-LAN / Tailscale)",
        color = MediaHubColors.TextMuted,
        style = MaterialTheme.typography.bodySmall
    )
    OutlinedTextField(
        value = model.fallbackUrl,
        onValueChange = callbacks.onFallbackUrlChange,
        singleLine = true,
        readOnly = !model.editingFallback,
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
            .fillMaxWidth()
            .tvVerticalScrollItem(scrollController)
            .focusRequester(fallbackFocus)
            .onFocusChanged {
                if (!it.hasFocus && model.editingFallback) callbacks.onSetEditingFallback(false)
            }
            .blockDpadEdges(left = !model.editingFallback && onLeftEdge == null, right = !model.editingFallback)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> if (!model.editingFallback && onLeftEdge != null) {
                        onLeftEdge(); true
                    } else false
                    Key.DirectionUp -> {
                        if (model.editingFallback) callbacks.onSetEditingFallback(false)
                        runCatching { primaryFocus.requestFocus() }
                        true
                    }
                    Key.DirectionDown -> {
                        if (model.editingFallback) callbacks.onSetEditingFallback(false)
                        runCatching { saveFocus.requestFocus() }
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (!model.editingFallback) {
                            callbacks.onSetEditingFallback(true)
                            true
                        } else false
                    }
                    else -> false
                }
            }
    )
    if (model.message != null) {
        Text(
            text = model.message,
            color = if (model.message.startsWith("Saved", true)) MediaHubColors.Success else MediaHubColors.Danger,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
    model.primaryProbe?.let { res ->
        Text(
            text = ServerProbe.formatStatusLine("Primary", res),
            color = if (res.online) MediaHubColors.Success else MediaHubColors.Danger,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
    model.fallbackProbe?.let { res ->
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
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TvButton(
            text = if (model.busy) "Saving…" else "Save & reconnect",
            style = TvButtonStyle.Primary,
            enabled = !model.busy,
            focusRequester = saveFocus,
            modifier = Modifier
                .tvVerticalScrollItem(scrollController, isBottomItem = isBottomBlock)
                .strictRowEdges(0, 3, blockDown = isBottomBlock)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && onLeftEdge != null) {
                        onLeftEdge(); true
                    } else false
                },
            onClick = callbacks.onSaveServer
        )
        TvButton(
            text = if (model.testingServers) "Testing…" else "Test Servers",
            style = TvButtonStyle.Secondary,
            enabled = !model.testingServers,
            modifier = Modifier
                .tvVerticalScrollItem(scrollController, isBottomItem = isBottomBlock)
                .strictRowEdges(1, 3, blockDown = isBottomBlock),
            onClick = callbacks.onTestServers
        )
        TvButton(
            text = "Back",
            style = TvButtonStyle.Secondary,
            modifier = Modifier
                .tvVerticalScrollItem(scrollController, isBottomItem = isBottomBlock)
                .strictRowEdges(2, 3, blockDown = isBottomBlock),
            onClick = callbacks.onClose
        )
    }
}

@Composable
private fun AboutControlsSection(
    model: SettingsUiModel,
    callbacks: SettingsUiCallbacks,
    scrollController: TvVerticalScrollController,
    firstFocus: FocusRequester,
    onNavigateUp: () -> Unit,
    onLeftEdge: (() -> Unit)? = null
) {
    SectionHeader(
        icon = Icons.Rounded.Info,
        title = "About & Profiles",
        subtitle = "Build details, active device identity and profile gate."
    )
    TelemetryPanel(model = model, callbacks = callbacks, focusableManage = true, firstFocus = firstFocus, scrollController = scrollController, onNavigateUp = onNavigateUp, onLeftEdge = onLeftEdge)
}

@Composable
private fun TelemetryPanel(
    model: SettingsUiModel,
    callbacks: SettingsUiCallbacks,
    focusableManage: Boolean,
    firstFocus: FocusRequester? = null,
    scrollController: TvVerticalScrollController? = null,
    onNavigateUp: (() -> Unit)? = null,
    onLeftEdge: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TvDimens.Radius))
            .background(MediaHubColors.Elevated)
            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.Radius))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "DEVICE & CONNECTION",
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, letterSpacing = 0.8.sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        val rt = Runtime.getRuntime()
        val heapUsedMb = ((rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L) / (1024L * 1024L)).toInt()
        val heapMaxMb = (rt.maxMemory().coerceAtLeast(0L) / (1024L * 1024L)).toInt()
        TelemetryLine("Version", "MediaHub TV ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
        TelemetryLine("Device", model.deviceName.ifBlank { "Android TV" })
        TelemetryLine("Profile", model.activeProfileName.ifBlank { "Default" })
        TelemetryLine("Memory", "$heapUsedMb / $heapMaxMb MB JVM Heap")
        TelemetryLine("Image cache", CacheFormat.formatCacheBytes(model.imageCacheBytes))
        TelemetryLine("Updates", model.updateStatusText)
        TelemetryLine("Server", model.url.ifBlank { "Not configured" })
        if (model.fallbackUrl.isNotBlank()) {
            TelemetryLine("Fallback", model.fallbackUrl)
        }
        if (focusableManage) {
            val showSelfUpdate = local.mediahub.tv.core.TvPlatformUpdater.isSelfUpdateSupported
            val btnCount = if (showSelfUpdate) 4 else 3
            var btnIdx = 0
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showSelfUpdate) {
                    val idx = btnIdx++
                    TvButton(
                        text = model.updateLabel,
                        style = TvButtonStyle.Primary,
                        focusRequester = firstFocus,
                        modifier = Modifier
                            .then(if (scrollController != null) Modifier.tvVerticalScrollItem(scrollController, isTopItem = true, isBottomItem = true) else Modifier)
                            .strictRowEdges(index = idx, count = btnCount, blockDown = true)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    ev.key == Key.DirectionLeft && onLeftEdge != null -> { onLeftEdge(); true }
                                    ev.key == Key.DirectionUp && onNavigateUp != null -> { onNavigateUp(); true }
                                    else -> false
                                }
                            },
                        onClick = callbacks.onCheckOrInstallUpdate
                    )
                }
                val profilesIdx = btnIdx++
                TvButton(
                    text = "Manage profiles",
                    icon = Icons.Rounded.Group,
                    style = if (showSelfUpdate) TvButtonStyle.Secondary else TvButtonStyle.Primary,
                    focusRequester = if (showSelfUpdate) null else firstFocus,
                    modifier = Modifier
                        .then(if (scrollController != null) Modifier.tvVerticalScrollItem(scrollController, isTopItem = true, isBottomItem = true) else Modifier)
                        .strictRowEdges(index = profilesIdx, count = btnCount, blockDown = true)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                !showSelfUpdate && ev.key == Key.DirectionLeft && onLeftEdge != null -> { onLeftEdge(); true }
                                ev.key == Key.DirectionUp && onNavigateUp != null -> { onNavigateUp(); true }
                                else -> false
                            }
                        },
                    onClick = callbacks.onManageProfiles
                )
                val cacheIdx = btnIdx++
                TvButton(
                    text = CacheFormat.clearCacheButtonLabel(model.imageCacheBytes),
                    style = TvButtonStyle.Secondary,
                    modifier = Modifier
                        .then(if (scrollController != null) Modifier.tvVerticalScrollItem(scrollController, isTopItem = true, isBottomItem = true) else Modifier)
                        .strictRowEdges(index = cacheIdx, count = btnCount, blockDown = true)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp && onNavigateUp != null) {
                                onNavigateUp(); true
                            } else false
                        },
                    onClick = callbacks.onClearImageCache
                )
                val restartIdx = btnIdx
                TvButton(
                    text = "Restart app",
                    style = TvButtonStyle.Secondary,
                    modifier = Modifier
                        .then(if (scrollController != null) Modifier.tvVerticalScrollItem(scrollController, isTopItem = true, isBottomItem = true) else Modifier)
                        .strictRowEdges(index = restartIdx, count = btnCount, blockDown = true)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp && onNavigateUp != null) {
                                onNavigateUp(); true
                            } else false
                        },
                    onClick = callbacks.onRestartApp
                )
            }
        }
    }
}

@Composable
private fun TelemetryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = MediaHubColors.TextMuted,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsInfoChip(text: String) {
    Text(
        text = text,
        color = MediaHubColors.TextMuted,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MediaHubColors.Elevated)
            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}
