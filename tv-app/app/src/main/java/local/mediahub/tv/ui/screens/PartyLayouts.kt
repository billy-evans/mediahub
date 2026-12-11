package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.upToNavBar
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

@Composable
internal fun PartyAdaptiveBody(
    layoutId: String,
    code: String,
    busy: Boolean,
    error: String?,
    joinEnabled: Boolean,
    focusTick: Int,
    onAppendDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onJoin: () -> Unit,
    onNavigateUp: () -> Unit
) {
    val metrics = LocalTvDesignConfig.current.metricsFor("partyLayout")
    when (layoutId) {
        "party-centered-card" -> PartyCenteredCardLayout(
            code = code,
            busy = busy,
            error = error,
            joinEnabled = joinEnabled,
            metrics = metrics,
            focusTick = focusTick,
            onAppendDigit = onAppendDigit,
            onBackspace = onBackspace,
            onClear = onClear,
            onJoin = onJoin,
            onNavigateUp = onNavigateUp
        )
        "party-horizontal-dock" -> PartyHorizontalDockLayout(
            code = code,
            busy = busy,
            error = error,
            joinEnabled = joinEnabled,
            metrics = metrics,
            focusTick = focusTick,
            onAppendDigit = onAppendDigit,
            onBackspace = onBackspace,
            onClear = onClear,
            onJoin = onJoin,
            onNavigateUp = onNavigateUp
        )
        "party-split-wide" -> PartySplitWideLayout(
            code = code,
            busy = busy,
            error = error,
            joinEnabled = joinEnabled,
            metrics = metrics,
            focusTick = focusTick,
            onAppendDigit = onAppendDigit,
            onBackspace = onBackspace,
            onClear = onClear,
            onJoin = onJoin,
            onNavigateUp = onNavigateUp
        )
    }
}

/* ----------------------------------------------------------- 1. Centered Cinema Pass Card */

@Composable
private fun PartyCenteredCardLayout(
    code: String,
    busy: Boolean,
    error: String?,
    joinEnabled: Boolean,
    metrics: TvDesignMetricsDto,
    focusTick: Int,
    onAppendDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onJoin: () -> Unit,
    onNavigateUp: () -> Unit
) {
    val firstKey = remember { FocusRequester() }
    val backspaceFocus = remember { FocusRequester() }

    RequestFocusOnAppear(firstKey, key = "party-centered")
    LaunchedEffect(focusTick) {
        if (focusTick > 0) {
            kotlinx.coroutines.delay(40)
            runCatching { firstKey.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = metrics.safeScreenPaddingH.dp, vertical = 72.dp),
        contentAlignment = Alignment.Center
    ) {
        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier.widthIn(max = 640.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 30.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Group,
                        contentDescription = null,
                        tint = MediaHubColors.Accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Cinema Pass · Join Watch Party",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                PartyCodeSlots(
                    code = code,
                    slotWidth = 52.dp,
                    slotHeight = 58.dp,
                    fontSizeSp = 26f
                )

                if (!error.isNullOrBlank()) {
                    Text(
                        text = error,
                        color = MediaHubColors.Danger,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                PartyKeypadGrid(
                    firstKey = firstKey,
                    backspaceFocus = backspaceFocus,
                    joinEnabled = joinEnabled,
                    keyWidth = 84.dp,
                    keyHeight = 46.dp,
                    onAppendDigit = onAppendDigit,
                    onBackspace = onBackspace,
                    onClear = onClear,
                    onNavigateUp = onNavigateUp
                )

                TvButton(
                    text = if (busy) "Joining…" else "Join party",
                    icon = Icons.Rounded.Group,
                    style = TvButtonStyle.Primary,
                    enabled = joinEnabled,
                    modifier = Modifier
                        .blockDpadEdges(left = true, right = true, down = true)
                        .focusProperties { up = backspaceFocus },
                    onClick = onJoin
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PartyCompactStepPill("1 · Play title")
                    PartyCompactStepPill("2 · Menu → Watch Party")
                    PartyCompactStepPill("3 · Syncs automatically", accent = true)
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 2. Horizontal Dock */

@Composable
private fun PartyHorizontalDockLayout(
    code: String,
    busy: Boolean,
    error: String?,
    joinEnabled: Boolean,
    metrics: TvDesignMetricsDto,
    focusTick: Int,
    onAppendDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onJoin: () -> Unit,
    onNavigateUp: () -> Unit
) {
    val firstKey = remember { FocusRequester() }
    val joinFocus = remember { FocusRequester() }
    val lastKeyFocus = remember { FocusRequester() }

    RequestFocusOnAppear(firstKey, key = "party-dock")
    LaunchedEffect(focusTick) {
        if (focusTick > 0) {
            kotlinx.coroutines.delay(40)
            runCatching { firstKey.requestFocus() }
        }
    }

    val padH = metrics.safeScreenPaddingH.dp
    val dockKeys = remember {
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "delete", "clear")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = padH, end = padH, top = 76.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Join a Watch Party",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (!error.isNullOrBlank()) error else "Enter the 6-digit code shown on the host TV.",
                        color = if (!error.isNullOrBlank()) MediaHubColors.Danger else MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                PartyCodeSlots(
                    code = code,
                    slotWidth = 46.dp,
                    slotHeight = 54.dp,
                    fontSizeSp = 24f
                )

                TvButton(
                    text = if (busy) "Joining…" else "Join party",
                    icon = Icons.Rounded.Group,
                    style = TvButtonStyle.Primary,
                    enabled = joinEnabled,
                    focusRequester = joinFocus,
                    modifier = Modifier
                        .blockDpadEdges(left = true, right = true, down = true)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                runCatching { lastKeyFocus.requestFocus() }
                                true
                            } else false
                        },
                    onClick = onJoin
                )
            }
        }

        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .upToNavBar(onNavigateUp)
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                dockKeys.forEachIndexed { idx, key ->
                    val isDelete = key == "delete"
                    val isClear = key == "clear"
                    val fr = when (idx) {
                        0 -> firstKey
                        dockKeys.lastIndex -> lastKeyFocus
                        else -> null
                    }
                    DockKeypadButton(
                        label = key,
                        isIcon = isDelete,
                        focusRequester = fr,
                        modifier = Modifier
                            .weight(if (isDelete || isClear) 1.35f else 1f)
                            .strictRowEdges(idx, dockKeys.size, blockDown = !joinEnabled)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && joinEnabled) {
                                    runCatching { joinFocus.requestFocus() }
                                    true
                                } else false
                            },
                        onClick = {
                            when (key) {
                                "delete" -> onBackspace()
                                "clear" -> onClear()
                                else -> onAppendDigit(key)
                            }
                        }
                    )
                }
            }
        }

        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    PartyStepRow("1", "Play any film or episode from MediaHub.")
                }
                Box(modifier = Modifier.weight(1f)) {
                    PartyStepRow("2", "Open player Menu → Watch Party.")
                }
                Box(modifier = Modifier.weight(1f)) {
                    PartyStepRow("3", "Play, pause and seek stay synced for everyone.")
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 3. Split Wide */

@Composable
private fun PartySplitWideLayout(
    code: String,
    busy: Boolean,
    error: String?,
    joinEnabled: Boolean,
    metrics: TvDesignMetricsDto,
    focusTick: Int,
    onAppendDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onJoin: () -> Unit,
    onNavigateUp: () -> Unit
) {
    val firstKey = remember { FocusRequester() }
    val backspaceFocus = remember { FocusRequester() }
    val joinFocus = remember { FocusRequester() }

    RequestFocusOnAppear(firstKey, key = "party-split")
    LaunchedEffect(focusTick) {
        if (focusTick > 0) {
            kotlinx.coroutines.delay(40)
            runCatching { firstKey.requestFocus() }
        }
    }

    val padH = metrics.safeScreenPaddingH.dp

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = padH, end = padH, top = 74.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Join a Watch Party",
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Enter the 6-digit code shown on the host TV after PARTY-.",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )

                PartyCodeSlots(
                    code = code,
                    slotWidth = 54.dp,
                    slotHeight = 62.dp,
                    fontSizeSp = 28f
                )

                Text(
                    text = error.orEmpty(),
                    color = MediaHubColors.Danger,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.height(18.dp)
                )

                TvButton(
                    text = if (busy) "Joining…" else "Join party",
                    icon = Icons.Rounded.Group,
                    style = TvButtonStyle.Primary,
                    enabled = joinEnabled,
                    focusRequester = joinFocus,
                    modifier = Modifier
                        .blockDpadEdges(left = true, down = true)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionUp -> { onNavigateUp(); true }
                                Key.DirectionRight -> {
                                    runCatching { firstKey.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        },
                    onClick = onJoin
                )

                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PartyStepRow("1", "Play any film or episode from MediaHub.")
                    PartyStepRow("2", "Press Down for player controls → Menu → Watch Party.")
                    PartyStepRow("3", "Play, pause & seek sync automatically for everyone.")
                }
            }
        }

        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .width(380.dp)
                .fillMaxHeight()
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                PartyKeypadGrid(
                    firstKey = firstKey,
                    backspaceFocus = backspaceFocus,
                    joinEnabled = joinEnabled,
                    keyWidth = 96.dp,
                    keyHeight = 64.dp,
                    leftJoinFocus = joinFocus,
                    onAppendDigit = onAppendDigit,
                    onBackspace = onBackspace,
                    onClear = onClear,
                    onNavigateUp = onNavigateUp
                )
            }
        }
    }
}

/* ----------------------------------------------------------- Shared Pieces */

@Composable
private fun PartyCodeSlots(
    code: String,
    slotWidth: Dp,
    slotHeight: Dp,
    fontSizeSp: Float
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "PARTY-",
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(8.dp))
        repeat(PARTY_CODE_LENGTH) { index ->
            val char = code.getOrNull(index)
            val active = index == code.length
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(width = slotWidth, height = slotHeight)
                    .clip(RoundedCornerShape(TvDimens.Radius))
                    .background(if (char != null) MediaHubColors.ElevatedHigh else MediaHubColors.Surface)
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = when {
                            active -> MediaHubColors.Accent
                            char != null -> MediaHubColors.BorderStrong
                            else -> MediaHubColors.Border
                        },
                        shape = RoundedCornerShape(TvDimens.Radius)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = char?.toString().orEmpty(),
                    color = MediaHubColors.TextPrimary,
                    fontSize = fontSizeSp.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun PartyKeypadGrid(
    firstKey: FocusRequester,
    backspaceFocus: FocusRequester,
    joinEnabled: Boolean,
    keyWidth: Dp,
    keyHeight: Dp,
    leftJoinFocus: FocusRequester? = null,
    onAppendDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onNavigateUp: () -> Unit
) {
    Column(
        modifier = Modifier.focusGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DIGIT_ROWS.forEachIndexed { rowIndex, rowKeys ->
            Row(
                modifier = if (rowIndex == 0) Modifier.upToNavBar(onNavigateUp) else Modifier,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowKeys.forEachIndexed { keyIndex, key ->
                    KeypadKey(
                        label = key,
                        keyWidth = keyWidth,
                        keyHeight = keyHeight,
                        focusRequester = if (rowIndex == 0 && keyIndex == 0) firstKey else null,
                        modifier = Modifier
                            .blockDpadEdges(
                                left = keyIndex == 0 && leftJoinFocus == null,
                                right = keyIndex == rowKeys.lastIndex
                            )
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && keyIndex == 0 && leftJoinFocus != null) {
                                    if (joinEnabled) {
                                        runCatching { leftJoinFocus.requestFocus() }
                                        true
                                    } else true
                                } else false
                            },
                        onClick = { onAppendDigit(key) }
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KeypadKey(
                label = "delete",
                keyWidth = keyWidth,
                keyHeight = keyHeight,
                icon = true,
                focusRequester = backspaceFocus,
                modifier = Modifier
                    .blockDpadEdges(left = leftJoinFocus == null, down = !joinEnabled || leftJoinFocus != null)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && leftJoinFocus != null) {
                            if (joinEnabled) {
                                runCatching { leftJoinFocus.requestFocus() }
                                true
                            } else true
                        } else false
                    },
                onClick = onBackspace
            )
            KeypadKey(
                label = "0",
                keyWidth = keyWidth,
                keyHeight = keyHeight,
                modifier = Modifier
                    .blockDpadEdges(down = !joinEnabled || leftJoinFocus != null),
                onClick = { onAppendDigit("0") }
            )
            KeypadKey(
                label = "clear",
                keyWidth = keyWidth,
                keyHeight = keyHeight,
                modifier = Modifier
                    .blockDpadEdges(right = true, down = !joinEnabled || leftJoinFocus != null),
                onClick = onClear
            )
        }
    }
}

@Composable
private fun DockKeypadButton(
    label: String,
    isIcon: Boolean,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    Box(
        modifier = modifier
            .height(54.dp)
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Elevated)
            .border(1.dp, if (focused) MediaHubColors.FocusFill else MediaHubColors.Border, shape)
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isIcon) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                contentDescription = "Delete",
                tint = if (focused) MediaHubColors.Background else MediaHubColors.TextMuted
            )
        } else {
            Text(
                text = label,
                color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = if (label.length == 1) 22.sp else 13.sp
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PartyCompactStepPill(text: String, accent: Boolean = false) {
    Text(
        text = text,
        color = if (accent) MediaHubColors.TextPrimary else MediaHubColors.TextMuted,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(TvDimens.RadiusPill))
            .background(if (accent) MediaHubColors.Accent.copy(alpha = 0.18f) else MediaHubColors.Elevated)
            .border(
                1.dp,
                if (accent) MediaHubColors.Accent.copy(alpha = 0.55f) else MediaHubColors.Border,
                RoundedCornerShape(TvDimens.RadiusPill)
            )
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}
