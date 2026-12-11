package local.mediahub.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

enum class TvButtonStyle { Primary, Secondary, Ghost, Danger, Blue }

@Composable
fun TvButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: TvButtonStyle = TvButtonStyle.Secondary,
    enabled: Boolean = true,
    // An external requester, so a screen can land the remote on this button by
    // name (the Home hero's Resume is the top rung of that page's ladder).
    // It has to travel through here: tvClickable installs its own requester
    // and would overwrite one put on the Modifier.
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            focused -> 1.04f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.66f, stiffness = 700f),
        label = "btnScale"
    )

    val shape = RoundedCornerShape(TvDimens.Radius)
    val baseColor = when (style) {
        TvButtonStyle.Primary -> MediaHubColors.Accent
        TvButtonStyle.Blue -> MediaHubColors.LocalBlue
        TvButtonStyle.Danger -> MediaHubColors.Danger.copy(alpha = 0.18f)
        TvButtonStyle.Secondary -> Color(0x1FFFFFFF)
        TvButtonStyle.Ghost -> Color.Transparent
    }
    val contentColor = when {
        !enabled -> MediaHubColors.TextDim
        focused -> Color(0xFF07080C)
        style == TvButtonStyle.Danger -> Color(0xFFFECACA)
        style == TvButtonStyle.Ghost -> MediaHubColors.TextMuted
        else -> MediaHubColors.TextPrimary
    }

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                // The focus lift: a soft white glow rather than a hard drop
                // shadow, so it reads on the dark page.
                shadowElevation = if (focused) 18f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(
                when {
                    !enabled && style != TvButtonStyle.Ghost -> baseColor.copy(alpha = 0.28f)
                    focused -> MediaHubColors.FocusFill
                    else -> baseColor
                }
            )
            .then(
                if (style == TvButtonStyle.Ghost && !focused)
                    Modifier.border(1.dp, MediaHubColors.Border, shape)
                else Modifier
            )
            .tvClickable(
                enabled = enabled,
                onFocusChanged = { focused = it },
                onPressChanged = { pressed = it },
                focusRequester = focusRequester,
                onClick = onClick
            )
            // A fixed minimum height so a button with an icon and one without
            // are the same size side by side (the Surprise dialog's two).
            .heightIn(min = 42.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        )
    }
}

@Composable
fun TvChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leading: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.RadiusPill)
    val chipScale by animateFloatAsState(
        targetValue = if (focused) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 700f),
        label = "chipScale"
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = chipScale
                scaleY = chipScale
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(
                when {
                    focused -> MediaHubColors.FocusFill
                    selected -> MediaHubColors.Accent.copy(alpha = 0.18f)
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                when {
                    focused -> MediaHubColors.FocusFill
                    selected -> MediaHubColors.Accent.copy(alpha = 0.55f)
                    else -> MediaHubColors.Border
                },
                shape
            )
            .tvClickable(focusRequester = focusRequester, onFocusChanged = { focused = it }, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leading != null) {
            Icon(
                imageVector = leading,
                contentDescription = null,
                tint = if (focused) Color(0xFF07080C) else MediaHubColors.TextMuted,
                modifier = Modifier.scale(0.7f)
            )
        }
        Text(
            text = text,
            color = if (focused) Color(0xFF07080C) else if (selected) Color(0xFFFECACA) else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
        )
    }
}

@Composable
fun TvTag(text: String, color: Color = Color(0x1AFFFFFF), textColor: Color = MediaHubColors.TextPrimary) {
    Text(
        text = text,
        color = textColor,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

/**
 * The bordered certificate Netflix puts next to the year ("TV-MA", "15", "R").
 * Drawn as an outline rather than a fill so it never competes with the accent
 * pills beside it.
 */
@Composable
fun TvMaturityTag(text: String) {
    Text(
        text = text,
        color = MediaHubColors.TextPrimary.copy(alpha = 0.82f),
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .border(1.dp, Color(0x5CFFFFFF), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun AvatarBadge(name: String, colorHex: String, size: Int = 28, icon: String? = null) {
    val color = runCatching { Color(android.graphics.Color.parseColor(colorHex)) }
        .getOrDefault(MediaHubColors.Accent)
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.5.dp, Color(0x3DFFFFFF), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = profileGlyph(icon) ?: name.take(1).uppercase(),
            color = Color.White,
            fontSize = (size * 0.42f).sp,
            fontWeight = FontWeight.Black
        )
    }
}

fun profileGlyph(icon: String?): String? = when (icon) {
    "popcorn" -> "🍿"
    "film" -> "🎬"
    "tv" -> "📺"
    "star" -> "⭐"
    "rocket" -> "🚀"
    "heart" -> "❤️"
    "ghost" -> "👻"
    "gamepad" -> "🎮"
    "music" -> "🎵"
    "cat" -> "🐱"
    "smile" -> "😄"
    "crown" -> "👑"
    "bolt" -> "⚡"
    "moon" -> "🌙"
    "planet" -> "🪐"
    "sports" -> "⚽"
    else -> null
}

/** Every avatar the server accepts, in the order the web app shows them. */
val ProfileIcons: List<String> = listOf(
    "popcorn", "film", "tv", "star", "rocket", "heart", "ghost", "gamepad",
    "music", "cat", "smile", "crown", "bolt", "moon", "planet", "sports"
)

val ProfileColors: List<String> = listOf(
    "#e50914", "#3b82f6", "#8b5cf6", "#10b981", "#f59e0b",
    "#ec4899", "#06b6d4", "#f97316", "#64748b"
)
