package local.mediahub.mobile.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MediaHubDarkScheme = darkColorScheme(
    primary = MediaHubColors.Accent,
    onPrimary = MediaHubColors.TextPrimary,
    secondary = MediaHubColors.LocalBlue,
    onSecondary = MediaHubColors.TextPrimary,
    background = MediaHubColors.Background,
    onBackground = MediaHubColors.TextPrimary,
    surface = MediaHubColors.Surface,
    onSurface = MediaHubColors.TextPrimary,
    surfaceVariant = MediaHubColors.Elevated,
    onSurfaceVariant = MediaHubColors.TextMuted,
    outline = MediaHubColors.BorderStrong,
    error = MediaHubColors.Danger,
    onError = MediaHubColors.TextPrimary
)

@Composable
fun MediaHubMobileTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MediaHubDarkScheme,
        content = content
    )
}
