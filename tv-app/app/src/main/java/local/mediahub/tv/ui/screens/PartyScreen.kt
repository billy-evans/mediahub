package local.mediahub.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.Route
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvVerticalScrollController
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvVerticalScrollItem
import local.mediahub.tv.ui.components.tvVerticalScrollViewport
import local.mediahub.tv.ui.components.upToNavBar
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

internal const val PARTY_CODE_LENGTH = 6

/**
 * The keypad's keys, in the order they are drawn: a phone-style 3x3 with the
 * zero beneath it. Party codes are six digits now, so every key here is one
 * digit and there is nothing a remote cannot reach.
 */
internal val DIGIT_ROWS = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9")
)

/**
 * Join a Watch Party by typing the six-character code shown by the host.
 *
 * A grid keypad exists because a TV remote has no keyboard: every key is one
 * D-pad step and the whole code is six presses.
 */
@Composable
fun PartyScreen(vm: AppViewModel, focusTick: Int = 0, onNavigateUp: () -> Unit = {}) {
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val firstKey = remember { FocusRequester() }
    val backspaceFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scrollController = rememberTvVerticalScrollController(scrollState)
    val joinEnabled = !busy && code.length == PARTY_CODE_LENGTH
    val layoutId = LocalTvDesignConfig.current.partyLayout

    if (layoutId == "party-classic" || layoutId.isBlank()) {
        RequestFocusOnAppear(firstKey)
    }

    // Down from the top bar lands on the keypad's first key.
    LaunchedEffect(focusTick) {
        if (focusTick > 0 && (layoutId == "party-classic" || layoutId.isBlank())) {
            kotlinx.coroutines.delay(40)
            runCatching { firstKey.requestFocus() }
        }
    }

    fun join() {
        if (busy) return
        if (code.length < PARTY_CODE_LENGTH) {
            error = "Enter all $PARTY_CODE_LENGTH characters of the code."
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                val room = vm.hub.party("PARTY-$code")
                if (room.infoHash.isBlank()) {
                    error = "The host has not picked something to watch yet."
                    return@launch
                }
                vm.push(
                    Route.Player(
                        mediaType = room.mediaType,
                        tmdbId = room.tmdbId,
                        title = room.title.ifBlank { "Watch Party" },
                        season = room.season.takeIf { it > 0 } ?: 1,
                        episode = room.episode.takeIf { it > 0 } ?: 1,
                        infoHash = room.infoHash,
                        isLocal = room.isLocal,
                        resumeSec = room.currentTimeSec,
                        partyId = "PARTY-$code",
                        partyHost = false
                    )
                )
                code = ""
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not join that party"
            } finally {
                busy = false
            }
        }
    }

    ScreenAtmosphere {
    if (layoutId != "party-classic" && layoutId.isNotBlank()) {
        PartyAdaptiveBody(
            layoutId = layoutId,
            code = code,
            busy = busy,
            error = error,
            joinEnabled = joinEnabled,
            focusTick = focusTick,
            onAppendDigit = { digit ->
                if (code.length < PARTY_CODE_LENGTH) {
                    code += digit
                    error = null
                }
            },
            onBackspace = { code = code.dropLast(1) },
            onClear = { code = "" },
            onJoin = { join() },
            onNavigateUp = onNavigateUp
        )
    } else {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = TvDimens.ScreenPaddingH, end = TvDimens.ScreenPaddingH, top = 72.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp)
    ) {
        // Scrollable so the Join button can never be clipped on a short screen.
        Column(
            modifier = Modifier
                .width(520.dp)
                .tvVerticalScrollViewport(scrollController)
                .verticalScroll(scrollState)
        ) {
            Text(
                text = "Join a Watch Party",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineLarge
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Enter the six digits your friend is showing, after PARTY-.",
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(18.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "PARTY-",
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.width(6.dp))
                repeat(PARTY_CODE_LENGTH) { index ->
                    val char = code.getOrNull(index)
                    val active = index == code.length
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(width = 42.dp, height = 50.dp)
                            .graphicsLayer {
                                shadowElevation = if (active) 12f else 0f
                                ambientShadowColor = MediaHubColors.Accent
                                spotShadowColor = MediaHubColors.Accent
                                this.shape = RoundedCornerShape(TvDimens.Radius)
                            }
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
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = error.orEmpty(),
                color = Color(0xFFFECACA),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.height(16.dp)
            )
            Spacer(Modifier.height(8.dp))

            // Phone keypad: 1-9 in a 3x3, then a row with Delete, 0 and Clear.
            Column(
                // Only row 0 climbs to the nav bar; lower rows move Up inside the keypad.
                modifier = Modifier.focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DIGIT_ROWS.forEachIndexed { rowIndex, rowKeys ->
                    Row(
                        modifier = if (rowIndex == 0) Modifier.upToNavBar(onNavigateUp) else Modifier,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowKeys.forEachIndexed { keyIndex, key ->
                            KeypadKey(
                                label = key,
                                focusRequester = if (rowIndex == 0 && keyIndex == 0) firstKey else null,
                                modifier = Modifier
                                    .tvVerticalScrollItem(scrollController, isTopItem = rowIndex == 0)
                                    .blockDpadEdges(left = keyIndex == 0, right = keyIndex == rowKeys.lastIndex),
                                onClick = {
                                    if (code.length < PARTY_CODE_LENGTH) {
                                        code += key
                                        error = null
                                    }
                                }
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
                        width = 1,
                        icon = true,
                        focusRequester = backspaceFocus,
                        modifier = Modifier
                            .tvVerticalScrollItem(scrollController, isBottomItem = !joinEnabled)
                            .blockDpadEdges(left = true, down = !joinEnabled),
                        onClick = { code = code.dropLast(1) }
                    )
                    KeypadKey(
                        label = "0",
                        width = 1,
                        modifier = Modifier
                            .tvVerticalScrollItem(scrollController, isBottomItem = !joinEnabled)
                            .blockDpadEdges(down = !joinEnabled),
                        onClick = {
                            if (code.length < PARTY_CODE_LENGTH) {
                                code += "0"
                                error = null
                            }
                        }
                    )
                    KeypadKey(
                        label = "clear",
                        width = 1,
                        modifier = Modifier
                            .tvVerticalScrollItem(scrollController, isBottomItem = !joinEnabled)
                            .blockDpadEdges(right = true, down = !joinEnabled),
                        onClick = { code = "" }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = if (busy) "Joining…" else "Join party",
                    icon = Icons.Rounded.Group,
                    style = TvButtonStyle.Primary,
                    enabled = joinEnabled,
                    // Up must return to the keypad; without this the search
                    // jumps clean over it to the tab bar.
                    modifier = Modifier
                        .tvVerticalScrollItem(scrollController, isBottomItem = true)
                        .blockDpadEdges(left = true, right = true, down = true)
                        .focusProperties { up = backspaceFocus },
                    onClick = { join() }
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Spacer(Modifier.height(16.dp))
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(28.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MediaHubColors.Accent.copy(alpha = 0.18f))
                                .border(1.dp, MediaHubColors.Accent.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Group,
                                contentDescription = null,
                                tint = MediaHubColors.Accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "Hosting your own?",
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.headlineMedium
                        )
                    }

                    Spacer(Modifier.height(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PartyStepRow("1", "Play any film or episode from MediaHub.")
                        PartyStepRow("2", "Press Down for player controls and open Menu → Watch Party.")
                        PartyStepRow("3", "Friends join via phone QR code or this 6-digit code on TV.")
                    }

                    Spacer(Modifier.height(22.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(TvDimens.Radius))
                            .background(MediaHubColors.Accent.copy(alpha = 0.10f))
                            .border(1.dp, MediaHubColors.Accent.copy(alpha = 0.35f), RoundedCornerShape(TvDimens.Radius))
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "AUTOMATIC SYNC",
                            color = Color(0xFFFCA5A5),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.9.sp
                            )
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Play, pause and seek stay in step for everyone. Only the host can change the title.",
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 15.sp)
                        )
                    }
                }
            }
        }
    }
    }
    }
}

@Composable
internal fun PartyStepRow(step: String, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MediaHubColors.Elevated)
                .border(1.dp, MediaHubColors.Border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = step,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
        Text(
            text = text,
            color = MediaHubColors.TextMuted,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
internal fun KeypadKey(
    label: String,
    modifier: Modifier = Modifier,
    width: Int = 1,
    keyWidth: Dp = (68 * width).dp,
    keyHeight: Dp = 46.dp,
    icon: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 700f),
        label = "keyScale"
    )
    val shape = RoundedCornerShape(TvDimens.Radius)
    val isDigit = label.length == 1
    Box(
        modifier = modifier
            .size(width = keyWidth, height = keyHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Elevated)
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusFill else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (icon) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                contentDescription = "Delete",
                tint = if (focused) Color(0xFF07080C) else MediaHubColors.TextMuted
            )
        } else {
            Text(
                text = label,
                color = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    // A word on a key needs to fit the key.
                    fontSize = if (isDigit) 24.sp else 14.sp
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
