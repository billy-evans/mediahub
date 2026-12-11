package local.mediahub.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

data class PickerOption(val value: String, val label: String, val detail: String = "")

@Composable
fun TvDialogShell(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    // A dialog used to appear as a hard cut. Fading the scrim while the panel
    // rises a few pixels makes it read as something that came *from* the page
    // rather than a new window, and gives the eye a moment to find the buttons.
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(Motion.StandardMs, easing = Motion.EaseOut))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        val progress = appear.value
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MediaHubColors.Scrim.copy(alpha = MediaHubColors.Scrim.alpha * progress)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.graphicsLayer {
                    alpha = progress
                    val scale = 0.93f + 0.07f * progress
                    scaleX = scale
                    scaleY = scale
                    translationY = (1f - progress) * 18.dp.toPx()
                    shadowElevation = 28f * progress
                    ambientShadowColor = Color.Black
                    spotShadowColor = Color.Black
                }
            ) {
                content()
            }
        }
    }
}

@Composable
fun TvPickerDialog(
    title: String,
    options: List<PickerOption>,
    selected: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    focusValue: String? = selected
) {
    val firstRequester = remember { FocusRequester() }
    val focusIndex = options.indexOfFirst { it.value == focusValue }.takeIf { it >= 0 } ?: 0
    val maxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.8f).dp
    val scrollState = rememberScrollState()
    val scrollController = rememberTvVerticalScrollController(scrollState)
    TvDialogShell(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 620.dp)
                .heightIn(max = maxHeight)
                .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, shadow = 24f)
                .padding(horizontal = 26.dp, vertical = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(MediaHubColors.Accent)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvVerticalScrollViewport(scrollController)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                options.forEachIndexed { index, option ->
                    PickerRow(
                        option = option,
                        selected = option.value == selected,
                        focusRequester = if (index == focusIndex) firstRequester else null,
                        modifier = Modifier
                            .tvVerticalScrollItem(
                                controller = scrollController,
                                isTopItem = index == 0,
                                isBottomItem = index == options.lastIndex
                            )
                            .blockDpadEdges(
                                left = true,
                                right = true,
                                up = index == 0,
                                down = index == options.lastIndex
                            ),
                        onClick = {
                            onSelect(option.value)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
    RequestFocusOnAppear(firstRequester)
}

/**
 * A picker where several options can be on at once — used for genres, where
 * "Action or Comedy" is a more useful question than "Action or Comedy".
 * Selecting toggles and leaves the sheet open; Done closes it.
 */
@Composable
fun TvMultiPickerDialog(
    title: String,
    options: List<PickerOption>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstRequester = remember { FocusRequester() }
    val maxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.82f).dp
    TvDialogShell(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 520.dp, max = 720.dp)
                .heightIn(max = maxHeight)
                .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, shadow = 24f)
                .padding(horizontal = 26.dp, vertical = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(MediaHubColors.Accent)
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(Modifier.weight(1f))
                CountPill(
                    text = if (selected.isEmpty()) "Any" else "${selected.size} selected",
                    accent = selected.isNotEmpty()
                )
            }
            Spacer(Modifier.height(14.dp))

            // Three columns so the whole set fits without scrolling — the Done
            // button must never be the thing that fell off the bottom.
            val chunked = options.chunked(3)
            chunked.forEachIndexed { rowIndex, rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowOptions.forEachIndexed { colIndex, option ->
                        MultiTile(
                            label = option.label,
                            selected = option.value in selected,
                            focusRequester = if (rowIndex == 0 && colIndex == 0) firstRequester else null,
                            modifier = Modifier
                                .weight(1f)
                                .blockDpadEdges(
                                    left = colIndex == 0,
                                    right = colIndex == rowOptions.lastIndex,
                                    up = rowIndex == 0
                                ),
                            onClick = { onToggle(option.value) }
                        )
                    }
                    repeat(3 - rowOptions.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvButton(
                    text = "Clear",
                    style = TvButtonStyle.Secondary,
                    modifier = Modifier
                        .weight(1f)
                        .strictRowEdges(0, 2, blockDown = true),
                    onClick = onClear
                )
                TvButton(
                    text = "Done",
                    style = TvButtonStyle.Primary,
                    modifier = Modifier
                        .weight(1f)
                        .strictRowEdges(1, 2, blockDown = true),
                    onClick = onDismiss
                )
            }
        }
    }
    RequestFocusOnAppear(firstRequester)
}

@Composable
private fun MultiTile(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    Row(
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
                    selected -> MediaHubColors.Accent.copy(alpha = 0.14f)
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusFill
                else if (selected) MediaHubColors.Accent.copy(alpha = 0.6f)
                else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = if (focused) Color(0xFF07080C) else MediaHubColors.Accent
            )
        }
    }
}

@Composable
private fun PickerRow(
    option: PickerOption,
    selected: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    Row(
        modifier = modifier
            .fillMaxWidth()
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
                    selected -> MediaHubColors.Accent.copy(alpha = 0.14f)
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusFill
                else if (selected) MediaHubColors.Accent.copy(alpha = 0.5f)
                else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                color = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (option.detail.isNotEmpty()) {
                Text(
                    text = option.detail,
                    color = if (focused) Color(0xFF475569) else MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MediaHubColors.Accent
            )
        }
    }
}

@Composable
fun TvConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "Confirm",
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val confirmRequester = remember { FocusRequester() }
    TvDialogShell(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 400.dp, max = 560.dp)
                .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, highlighted = destructive, shadow = 24f)
                .padding(horizontal = 26.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(if (destructive) MediaHubColors.Danger else MediaHubColors.Accent)
            )
            Text(
                text = title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = message,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium
            )
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvButton(
                    text = confirmLabel,
                    focusRequester = confirmRequester,
                    style = if (destructive) TvButtonStyle.Danger else TvButtonStyle.Primary,
                    modifier = Modifier.strictRowEdges(0, 2, blockUp = true, blockDown = true),
                    onClick = {
                        onConfirm()
                        onDismiss()
                    }
                )
                TvButton(
                    text = dismissLabel,
                    style = TvButtonStyle.Secondary,
                    modifier = Modifier.strictRowEdges(1, 2, blockUp = true, blockDown = true),
                    onClick = onDismiss
                )
            }
        }
    }
    RequestFocusOnAppear(confirmRequester, key = title)
}

@Composable
fun TvActionMenu(
    title: String,
    actions: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit,
    // Which row takes the remote when the menu opens. An exit prompt points
    // this at "Cancel": the destructive choice should never be one stray OK
    // press away the moment the dialog appears.
    initialFocusIndex: Int = 0
) {
    val initialRequester = remember { FocusRequester() }
    val focusIndex = initialFocusIndex.coerceIn(0, (actions.size - 1).coerceAtLeast(0))
    TvDialogShell(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 340.dp, max = 460.dp)
                .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, shadow = 24f)
                .padding(horizontal = 22.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(MediaHubColors.Accent)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = title,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.padding(top = 2.dp))
            actions.forEachIndexed { index, (label, action) ->
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(TvDimens.Radius)
                Text(
                    text = label,
                    color = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .blockDpadEdges(
                            left = true,
                            right = true,
                            up = index == 0,
                            down = index == actions.lastIndex
                        )
                        .graphicsLayer {
                            shadowElevation = if (focused) 12f else 0f
                            ambientShadowColor = Color.White
                            spotShadowColor = Color.White
                            this.shape = shape
                        }
                        .clip(shape)
                        .background(if (focused) MediaHubColors.FocusFill else Color.Transparent)
                        .border(
                            1.dp,
                            if (focused) MediaHubColors.FocusFill else Color.Transparent,
                            shape
                        )
                        .tvClickable(
                            focusRequester = if (index == focusIndex) initialRequester else null,
                            onFocusChanged = { focused = it },
                            onClick = {
                                onDismiss()
                                action()
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
    RequestFocusOnAppear(initialRequester, key = title to actions.size)
}
