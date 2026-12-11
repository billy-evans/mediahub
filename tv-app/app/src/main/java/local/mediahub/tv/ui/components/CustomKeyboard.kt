package local.mediahub.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.ui.theme.MediaHubColors

/**
 * The television's own search keyboard.
 *
 * A QWERTY laid out like a real keyboard: a number strip, three letter rows with
 * the short rows centred, then a Space row and an action row. A TV remote has no
 * letters and the set's system IME is phone-shaped and cannot be driven by the
 * D-pad, so every key here is focusable: arrows move, OK types. Voice hands the
 * query to the TV's speech recogniser when it has one.
 */
@Composable
fun CustomKeyboard(
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onMic: () -> Unit,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val first = remember { FocusRequester() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MediaHubColors.Surface)
            .padding(horizontal = 40.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        KeyRow("1234567890", onKey, first)
        KeyRow("QWERTYUIOP", onKey)
        KeyRow("ASDFGHJKL", onKey)
        KeyRow("ZXCVBNM", onKey)

        // Space is the widest key and sits in the middle, with Clear on its left
        // and Delete on its right, as on a real keyboard.
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KeyCap(label = "Clear", width = 112.dp, onClick = onClear)
            KeyCap(label = "Space", width = 300.dp, onClick = { onKey(" ") })
            KeyCap(
                label = "Delete",
                width = 112.dp,
                icon = Icons.AutoMirrored.Rounded.Backspace,
                onClick = onBackspace
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KeyCap(
                label = "Voice",
                width = 132.dp,
                icon = Icons.Rounded.Mic,
                onClick = onMic
            )
            KeyCap(
                label = "Search",
                width = 148.dp,
                primary = true,
                onClick = onSearch
            )
            KeyCap(label = "Cancel", width = 132.dp, onClick = onCancel)
        }
    }
    RequestFocusOnAppear(first)
}

@Composable
private fun KeyRow(keys: String, onKey: (String) -> Unit, first: FocusRequester? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEachIndexed { index, char ->
            KeyCap(
                label = char.toString(),
                width = 56.dp,
                focusRequester = if (index == 0) first else null,
                onClick = { onKey(char.lowercaseChar().toString()) }
            )
        }
    }
}

@Composable
private fun KeyCap(
    label: String,
    width: Dp,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(9.dp)
    Row(
        modifier = modifier
            .width(width)
            .height(46.dp)
            .clip(shape)
            .background(
                when {
                    focused -> MediaHubColors.FocusFill
                    primary -> MediaHubColors.Accent
                    else -> MediaHubColors.Elevated
                }
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val fg = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Text(
                text = label,
                color = fg,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}