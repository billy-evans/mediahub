package local.mediahub.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Shared brand mark using strictly the original MediaHub accent and text palette.
 */
@Composable
fun MediaHubBrandMark(
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val emblemSize = if (compact) 24.dp else 34.dp
    val corner = if (compact) 6.dp else 9.dp
    val iconSize = if (compact) 15.dp else 21.dp
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(emblemSize)
                .clip(RoundedCornerShape(corner))
                .background(MediaHubColors.Accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
        }
        Text(
            text = "MEDIAHUB",
            color = MediaHubColors.TextPrimary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = if (compact) {
                MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.5.sp,
                    fontSize = 13.sp
                )
            } else {
                MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.2.sp,
                    fontSize = 20.sp
                )
            }
        )
    }
}

/**
 * Full-screen background container using strictly the original #07080C base
 * (with an optional heavily dimmed title backdrop on SourcesScreen).
 */
@Composable
fun ScreenAtmosphere(
    modifier: Modifier = Modifier,
    backdropUrl: String? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
    ) {
        if (backdropUrl != null) {
            AsyncImage(
                model = rememberArtworkRequest(backdropUrl, StillTargetWidth, StillTargetHeight),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.14f }
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to MediaHubColors.Background.copy(alpha = 0.78f),
                            0.55f to MediaHubColors.Background.copy(alpha = 0.92f),
                            1f to MediaHubColors.Background
                        )
                    )
            )
        }

        content()
    }
}

/** Shared card surface using strictly original Surface + Border tokens. */
fun Modifier.cinemaPanel(
    cornerRadius: Dp = TvDimens.RadiusLarge,
    highlighted: Boolean = false,
    accentBorder: Color = MediaHubColors.Accent,
    shadow: Float = 12f
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .graphicsLayer {
            shadowElevation = shadow
            ambientShadowColor = Color.Black
            spotShadowColor = Color.Black
            this.shape = shape
        }
        .clip(shape)
        .background(MediaHubColors.Surface)
        .border(
            width = 1.dp,
            color = if (highlighted) accentBorder.copy(alpha = 0.55f) else MediaHubColors.Border,
            shape = shape
        )
}

/** Shared card container using strictly original Surface + Border tokens. */
@Composable
fun CinemaPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = TvDimens.RadiusLarge,
    highlighted: Boolean = false,
    accentBorder: Color = MediaHubColors.Accent,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.cinemaPanel(
            cornerRadius = cornerRadius,
            highlighted = highlighted,
            accentBorder = accentBorder
        ),
        content = content
    )
}

/** Pill badge for counts and statuses using strictly original Elevated / Accent / Border tokens. */
@Composable
fun CountPill(
    text: String,
    accent: Boolean = false,
    modifier: Modifier = Modifier
) {
    val metrics = currentDesignMetrics()
    val cScale = metrics.safeChipScale
    val tScale = metrics.safeTextScale
    val shape = pillOrCustomShape(metrics.safeCardCornerRadius)
    Text(
        text = text,
        color = if (accent) Color(0xFFFECACA) else MediaHubColors.TextMuted,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
            fontSize = (10f * cScale * tScale).sp,
            lineHeight = (13f * cScale * tScale).sp
        ),
        modifier = modifier
            .clip(shape)
            .background(
                if (accent) MediaHubColors.Accent.copy(alpha = 0.18f)
                else MediaHubColors.Elevated
            )
            .border(
                1.dp,
                if (accent) MediaHubColors.Accent.copy(alpha = 0.55f) else MediaHubColors.Border,
                shape
            )
            .padding(horizontal = (10f * cScale).dp, vertical = (4f * cScale).dp)
    )
}
