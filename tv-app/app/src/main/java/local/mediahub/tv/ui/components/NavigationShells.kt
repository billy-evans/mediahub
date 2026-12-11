package local.mediahub.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import local.mediahub.tv.core.ProfileDto
import local.mediahub.tv.core.TvDesignConfigDto
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Live TV design configuration provided at the root of the app so every shell
 * and screen switches structural layouts immediately on Control Panel updates.
 */
val LocalTvDesignConfig = compositionLocalOf { TvDesignConfigDto() }

@Composable
fun AdaptiveNavigationShell(
    layoutId: String,
    activeTab: String,
    profile: ProfileDto?,
    tabFocuses: List<FocusRequester>,
    profileFocus: FocusRequester,
    showNav: Boolean,
    onTabSelected: (String) -> Unit,
    onProfileClick: () -> Unit,
    onNavigateToContent: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit
) {
    var railHasFocus by remember { mutableStateOf(false) }

    val contentStartPadding by animateDpAsState(
        targetValue = when {
            !showNav -> 0.dp
            layoutId == "left-sidebar-rail" && railHasFocus -> 220.dp
            layoutId == "left-sidebar-rail" -> 72.dp
            else -> 0.dp
        },
        animationSpec = tween(Motion.FastMs),
        label = "shellStartPad"
    )
    val contentTopPadding = if (showNav && layoutId == "stacked-masthead") 34.dp else 0.dp
    val contentBottomPadding = if (showNav && layoutId == "bottom-cinema-dock") 70.dp else 0.dp

    Box(modifier = modifier.fillMaxSize()) {
        content(
            Modifier
                .fillMaxSize()
                .padding(
                    start = contentStartPadding,
                    top = contentTopPadding,
                    bottom = contentBottomPadding
                )
        )

        if (showNav) {
            when (layoutId) {
                "centered-pill-dock" -> CenteredPillDockBar(
                    activeTab = activeTab,
                    profile = profile,
                    tabFocuses = tabFocuses,
                    profileFocus = profileFocus,
                    onTabSelected = onTabSelected,
                    onProfileClick = onProfileClick,
                    onNavigateDown = onNavigateToContent,
                    onExit = onExit,
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                "left-sidebar-rail" -> LeftSidebarRail(
                    activeTab = activeTab,
                    profile = profile,
                    tabFocuses = tabFocuses,
                    profileFocus = profileFocus,
                    expanded = railHasFocus,
                    onFocusChanged = { railHasFocus = it },
                    onTabSelected = onTabSelected,
                    onProfileClick = onProfileClick,
                    onNavigateRight = onNavigateToContent,
                    onExit = onExit,
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                "stacked-masthead" -> StackedMastheadBar(
                    activeTab = activeTab,
                    profile = profile,
                    tabFocuses = tabFocuses,
                    profileFocus = profileFocus,
                    onTabSelected = onTabSelected,
                    onProfileClick = onProfileClick,
                    onNavigateDown = onNavigateToContent,
                    onExit = onExit,
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                "bottom-cinema-dock" -> BottomCinemaDockBar(
                    activeTab = activeTab,
                    profile = profile,
                    tabFocuses = tabFocuses,
                    profileFocus = profileFocus,
                    onTabSelected = onTabSelected,
                    onProfileClick = onProfileClick,
                    onNavigateUp = onNavigateToContent,
                    onExit = onExit,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )

                else -> TopBar(
                    activeTab = activeTab,
                    profile = profile,
                    tabFocuses = tabFocuses,
                    profileFocus = profileFocus,
                    onTabSelected = onTabSelected,
                    onProfileClick = onProfileClick,
                    onNavigateDown = onNavigateToContent,
                    onExit = onExit,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        }
    }
}

@Composable
private fun CenteredPillDockBar(
    activeTab: String,
    profile: ProfileDto?,
    tabFocuses: List<FocusRequester>,
    profileFocus: FocusRequester,
    onTabSelected: (String) -> Unit,
    onProfileClick: () -> Unit,
    onNavigateDown: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val exitFocus = remember { FocusRequester() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TvDimens.TopBarHeight)
            .background(
                Brush.verticalGradient(
                    0f to MediaHubColors.Background,
                    0.65f to MediaHubColors.Background,
                    1f to Color.Transparent
                )
            )
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    onNavigateDown()
                    true
                } else {
                    false
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvDimens.ScreenPaddingH)
                .align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MediaHubBrandMark(compact = true)

            Spacer(modifier = Modifier.weight(1f))

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(TvDimens.RadiusPill))
                    .background(MediaHubColors.Surface)
                    .border(1.dp, MediaHubColors.BorderStrong, RoundedCornerShape(TvDimens.RadiusPill))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MainTabs.forEachIndexed { index, tab ->
                    ShellTabPill(
                        spec = tab,
                        active = tab.id == activeTab,
                        focusRequester = tabFocuses.getOrNull(index),
                        onClick = { onTabSelected(tab.id) },
                        modifier = Modifier
                            .blockDpadEdges(left = index == 0, up = true)
                            .then(
                                if (index == MainTabs.lastIndex) {
                                    Modifier.onPreviewKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                                            runCatching { exitFocus.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShellExitPill(
                    onClick = onExit,
                    focusRequester = exitFocus,
                    modifier = Modifier
                        .blockDpadEdges(up = true)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    runCatching { tabFocuses.lastOrNull()?.requestFocus() }
                                    true
                                }
                                Key.DirectionRight -> {
                                    runCatching { profileFocus.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        }
                )
                ShellProfileChip(
                    profile = profile,
                    focusRequester = profileFocus,
                    onClick = onProfileClick,
                    modifier = Modifier
                        .blockDpadEdges(right = true, up = true)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                runCatching { exitFocus.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                )
            }
        }
    }
}

@Composable
private fun LeftSidebarRail(
    activeTab: String,
    profile: ProfileDto?,
    tabFocuses: List<FocusRequester>,
    profileFocus: FocusRequester,
    expanded: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onTabSelected: (String) -> Unit,
    onProfileClick: () -> Unit,
    onNavigateRight: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val exitFocus = remember { FocusRequester() }
    val railWidth by animateDpAsState(
        targetValue = if (expanded) 220.dp else 72.dp,
        animationSpec = tween(Motion.FastMs),
        label = "leftRailWidth"
    )

    Row(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .background(MediaHubColors.Surface)
            .onFocusChanged { onFocusChanged(it.hasFocus) }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                    onNavigateRight()
                    true
                } else {
                    false
                }
            }
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (expanded) {
                MediaHubBrandMark(
                    compact = true,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(MediaHubColors.Accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            MainTabs.forEachIndexed { index, tab ->
                RailTabItem(
                    spec = tab,
                    active = tab.id == activeTab,
                    expanded = expanded,
                    focusRequester = tabFocuses.getOrNull(index),
                    onClick = { onTabSelected(tab.id) },
                    modifier = Modifier
                        .blockDpadEdges(left = true, up = index == 0)
                        .then(
                            if (index == MainTabs.lastIndex) {
                                Modifier.onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                        runCatching { profileFocus.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            RailProfileItem(
                profile = profile,
                expanded = expanded,
                focusRequester = profileFocus,
                onClick = onProfileClick,
                modifier = Modifier
                    .blockDpadEdges(left = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionUp -> {
                                runCatching { tabFocuses.lastOrNull()?.requestFocus() }
                                true
                            }
                            Key.DirectionDown -> {
                                runCatching { exitFocus.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
            )

            RailExitItem(
                expanded = expanded,
                focusRequester = exitFocus,
                onClick = onExit,
                modifier = Modifier
                    .blockDpadEdges(left = true, down = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                            runCatching { profileFocus.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MediaHubColors.Border)
        )
    }
}

@Composable
private fun StackedMastheadBar(
    activeTab: String,
    profile: ProfileDto?,
    tabFocuses: List<FocusRequester>,
    profileFocus: FocusRequester,
    onTabSelected: (String) -> Unit,
    onProfileClick: () -> Unit,
    onNavigateDown: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val exitFocus = remember { FocusRequester() }
    val activeIdx = MainTabs.indexOfFirst { it.id == activeTab }.coerceAtLeast(0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to MediaHubColors.Background,
                    0.82f to MediaHubColors.Surface,
                    1f to MediaHubColors.Background.copy(alpha = 0.92f)
                )
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = TvDimens.ScreenPaddingH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MediaHubBrandMark(compact = true)
            Spacer(modifier = Modifier.weight(1f))
            ShellExitPill(
                onClick = onExit,
                focusRequester = exitFocus,
                modifier = Modifier
                    .blockDpadEdges(left = true, up = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionRight -> {
                                runCatching { profileFocus.requestFocus() }
                                true
                            }
                            Key.DirectionDown -> {
                                runCatching { tabFocuses.getOrNull(activeIdx)?.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
            )
            ShellProfileChip(
                profile = profile,
                focusRequester = profileFocus,
                onClick = onProfileClick,
                modifier = Modifier
                    .blockDpadEdges(right = true, up = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> {
                                runCatching { exitFocus.requestFocus() }
                                true
                            }
                            Key.DirectionDown -> {
                                runCatching { tabFocuses.getOrNull(activeIdx)?.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MediaHubColors.Border)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .padding(horizontal = TvDimens.ScreenPaddingH)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                        onNavigateDown()
                        true
                    } else {
                        false
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MainTabs.forEachIndexed { index, tab ->
                ShellTabPill(
                    spec = tab,
                    active = tab.id == activeTab,
                    activeFill = MediaHubColors.Elevated,
                    focusRequester = tabFocuses.getOrNull(index),
                    onClick = { onTabSelected(tab.id) },
                    modifier = Modifier
                        .blockDpadEdges(left = index == 0, right = index == MainTabs.lastIndex)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                runCatching { profileFocus.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MediaHubColors.Border)
        )
    }
}

@Composable
private fun BottomCinemaDockBar(
    activeTab: String,
    profile: ProfileDto?,
    tabFocuses: List<FocusRequester>,
    profileFocus: FocusRequester,
    onTabSelected: (String) -> Unit,
    onProfileClick: () -> Unit,
    onNavigateUp: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val exitFocus = remember { FocusRequester() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(74.dp)
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.35f to MediaHubColors.Background.copy(alpha = 0.88f),
                    1f to MediaHubColors.Background
                )
            )
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                    onNavigateUp()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(TvDimens.RadiusPill))
                .background(MediaHubColors.Surface)
                .border(1.dp, MediaHubColors.BorderStrong, RoundedCornerShape(TvDimens.RadiusPill))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MediaHubColors.Accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .width(1.dp)
                    .height(18.dp)
                    .background(MediaHubColors.Border)
            )

            MainTabs.forEachIndexed { index, tab ->
                ShellTabPill(
                    spec = tab,
                    active = tab.id == activeTab,
                    focusRequester = tabFocuses.getOrNull(index),
                    onClick = { onTabSelected(tab.id) },
                    modifier = Modifier
                        .blockDpadEdges(left = index == 0, down = true)
                        .then(
                            if (index == MainTabs.lastIndex) {
                                Modifier.onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                                        runCatching { exitFocus.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                )
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .width(1.dp)
                    .height(18.dp)
                    .background(MediaHubColors.Border)
            )

            ShellExitPill(
                onClick = onExit,
                focusRequester = exitFocus,
                modifier = Modifier
                    .blockDpadEdges(down = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> {
                                runCatching { tabFocuses.lastOrNull()?.requestFocus() }
                                true
                            }
                            Key.DirectionRight -> {
                                runCatching { profileFocus.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
            )

            ShellProfileChip(
                profile = profile,
                focusRequester = profileFocus,
                onClick = onProfileClick,
                modifier = Modifier
                    .blockDpadEdges(right = true, down = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                            runCatching { exitFocus.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
            )
        }
    }
}

@Composable
private fun ShellTabPill(
    spec: TabSpec,
    active: Boolean,
    modifier: Modifier = Modifier,
    activeFill: Color = MediaHubColors.Elevated,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.RadiusPill)

    val fill by animateColorAsState(
        targetValue = when {
            focused -> MediaHubColors.FocusFill
            active -> activeFill
            else -> Color.Transparent
        },
        animationSpec = tween(Motion.FastMs),
        label = "shellTabFill"
    )
    val fg by animateColorAsState(
        targetValue = when {
            focused -> MediaHubColors.Background
            active -> MediaHubColors.TextPrimary
            else -> MediaHubColors.TextMuted
        },
        animationSpec = tween(Motion.FastMs),
        label = "shellTabFg"
    )
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            focused -> 1.06f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 760f),
        label = "shellTabScale"
    )

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(fill)
            .then(
                if (active && !focused) {
                    Modifier.border(1.dp, MediaHubColors.Border, shape)
                } else {
                    Modifier
                }
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onPressChanged = { pressed = it },
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = spec.icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = spec.label,
            color = fg,
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium
            )
        )
    }
}

@Composable
private fun ShellExitPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.RadiusPill)
    val fill by animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface,
        animationSpec = tween(Motion.FastMs),
        label = "shellExitFill"
    )
    val fg by animateColorAsState(
        targetValue = if (focused) MediaHubColors.Background else MediaHubColors.TextMuted,
        animationSpec = tween(Motion.FastMs),
        label = "shellExitFg"
    )
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            focused -> 1.06f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 760f),
        label = "shellExitScale"
    )

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(fill)
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusFill else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onPressChanged = { pressed = it },
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.PowerSettingsNew,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = "Exit",
            color = fg,
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
        )
    }
}

@Composable
private fun ShellProfileChip(
    profile: ProfileDto?,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.RadiusPill)
    val fill by animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface,
        animationSpec = tween(Motion.FastMs),
        label = "shellProfileFill"
    )
    val fg by animateColorAsState(
        targetValue = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
        animationSpec = tween(Motion.FastMs),
        label = "shellProfileFg"
    )
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            focused -> 1.06f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 760f),
        label = "shellProfileScale"
    )

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(fill)
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusFill else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onPressChanged = { pressed = it },
                onClick = onClick
            )
            .padding(start = 4.dp, end = 12.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .border(
                    1.dp,
                    if (focused) MediaHubColors.Background.copy(alpha = 0.25f) else MediaHubColors.BorderStrong,
                    CircleShape
                )
        ) {
            AvatarBadge(
                name = profile?.name ?: "?",
                colorHex = profile?.avatarColor ?: "#E50914",
                size = 22,
                icon = profile?.avatarIcon
            )
        }
        Text(
            text = profile?.name ?: "Sign in",
            color = fg,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RailTabItem(
    spec: TabSpec,
    active: Boolean,
    expanded: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    val fill by animateColorAsState(
        targetValue = when {
            focused -> MediaHubColors.FocusFill
            active -> MediaHubColors.Elevated
            else -> Color.Transparent
        },
        animationSpec = tween(Motion.FastMs),
        label = "railFill"
    )
    val fg by animateColorAsState(
        targetValue = when {
            focused -> MediaHubColors.Background
            active -> MediaHubColors.TextPrimary
            else -> MediaHubColors.TextMuted
        },
        animationSpec = tween(Motion.FastMs),
        label = "railFg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(fill)
            .then(
                if (active && !focused) {
                    Modifier.border(1.dp, MediaHubColors.BorderStrong, shape)
                } else {
                    Modifier
                }
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center
    ) {
        Icon(
            imageVector = spec.icon,
            contentDescription = spec.label,
            tint = fg,
            modifier = Modifier.size(18.dp)
        )
        AnimatedVisibility(visible = expanded) {
            Text(
                text = spec.label,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium
                )
            )
        }
    }
}

@Composable
private fun RailProfileItem(
    profile: ProfileDto?,
    expanded: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    val fill by animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusFill else MediaHubColors.Elevated,
        animationSpec = tween(Motion.FastMs),
        label = "railProfileFill"
    )
    val fg by animateColorAsState(
        targetValue = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
        animationSpec = tween(Motion.FastMs),
        label = "railProfileFg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, if (focused) MediaHubColors.FocusFill else MediaHubColors.Border, shape)
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = if (expanded) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.spacedBy(10.dp) else Arrangement.Center
    ) {
        AvatarBadge(
            name = profile?.name ?: "?",
            colorHex = profile?.avatarColor ?: "#E50914",
            size = 24,
            icon = profile?.avatarIcon
        )
        AnimatedVisibility(visible = expanded) {
            Text(
                text = profile?.name ?: "Sign in",
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

@Composable
private fun RailExitItem(
    expanded: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    val fill by animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusFill else Color.Transparent,
        animationSpec = tween(Motion.FastMs),
        label = "railExitFill"
    )
    val fg by animateColorAsState(
        targetValue = if (focused) MediaHubColors.Background else MediaHubColors.TextMuted,
        animationSpec = tween(Motion.FastMs),
        label = "railExitFg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, if (focused) MediaHubColors.FocusFill else MediaHubColors.Border, shape)
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.PowerSettingsNew,
            contentDescription = "Exit",
            tint = fg,
            modifier = Modifier.size(17.dp)
        )
        AnimatedVisibility(visible = expanded) {
            Text(
                text = "Exit",
                color = fg,
                maxLines = 1,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
            )
        }
    }
}
