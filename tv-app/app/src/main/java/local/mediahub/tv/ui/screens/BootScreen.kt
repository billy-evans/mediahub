package local.mediahub.tv.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.theme.MediaHubColors

@Composable
fun BootScreen(
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    onDemoMode: (() -> Unit)? = null
) {
    // A failed boot is the only thing on screen; unless its Try again button
    // holds the remote, the D-pad does nothing at all.
    val retryFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val demoFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    if (error != null) {
        local.mediahub.tv.ui.components.RequestFocusOnAppear(retryFocus, key = error)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0x22E50914), MediaHubColors.Background),
                    radius = 900f
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MediaHubColors.Accent,
                modifier = Modifier.size(46.dp)
            )
            Text(
                text = "MEDIAHUB",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = 6.sp
                )
            )
            Spacer(Modifier.height(22.dp))

            if (error == null) {
                Spinner()
            } else {
                Text(
                    text = error,
                    modifier = Modifier.widthIn(max = 460.dp),
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val count = if (onDemoMode != null) 2 else 1
                    TvButton(
                        text = "Try again",
                        style = TvButtonStyle.Primary,
                        focusRequester = retryFocus,
                        modifier = Modifier
                            .strictRowEdges(0, count, blockUp = true, blockDown = true)
                            .then(
                                if (onDemoMode != null) {
                                    Modifier.focusProperties { right = demoFocus }
                                } else {
                                    Modifier
                                }
                            ),
                        onClick = { onRetry?.invoke() }
                    )
                    if (onDemoMode != null) {
                        TvButton(
                            text = "Try Demo Mode",
                            icon = Icons.Rounded.PlayArrow,
                            style = TvButtonStyle.Secondary,
                            focusRequester = demoFocus,
                            modifier = Modifier
                                .strictRowEdges(1, count, blockUp = true, blockDown = true)
                                .focusProperties { left = retryFocus },
                            onClick = onDemoMode
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Spinner() {
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "angle"
    )
    Box(
        modifier = Modifier
            .size(34.dp)
            .rotate(angle)
            .clip(CircleShape)
            .background(MediaHubColors.Accent)
            .background(Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MediaHubColors.Background)
                .then(Modifier.size(26.dp))
                .align(Alignment.Center)
        )
    }
}
