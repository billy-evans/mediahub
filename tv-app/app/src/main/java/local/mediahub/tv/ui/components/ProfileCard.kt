package local.mediahub.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import local.mediahub.tv.core.ProfileDto
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * A single profile tile: avatar, name and, when known, the account it belongs
 * to. Shared by the "Who's watching?" gate and the welcome-back boot screen so
 * both look and behave the same.
 *
 * [onLongClick] is optional: the gate uses it to open the editor, the welcome
 * screen leaves it out.
 */
@Composable
fun ProfileCard(
    profile: ProfileDto,
    selected: Boolean,
    modifier: Modifier = Modifier,
    width: Dp = 120.dp,
    avatarSize: Int = 46,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 700f),
        label = "profileCardScale"
    )
    val shape = RoundedCornerShape(TvDimens.RadiusLarge)
    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shadowElevation = if (focused) 18f else 8f
                ambientShadowColor = if (focused) Color.White else Color.Black
                spotShadowColor = if (focused) Color.White else Color.Black
                this.shape = shape
            }
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
            .border(
                width = if (focused || selected) 2.dp else 1.dp,
                color = when {
                    focused -> MediaHubColors.FocusFill
                    selected -> MediaHubColors.Accent
                    else -> MediaHubColors.Border
                },
                shape = shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AvatarBadge(
            name = profile.name,
            colorHex = profile.avatarColor,
            size = avatarSize,
            icon = profile.avatarIcon
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = profile.name,
            color = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (profile.accountUsername.isNotBlank()) {
            Text(
                text = profile.accountUsername,
                color = if (focused) Color(0xFF475569) else MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
