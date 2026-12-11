package local.mediahub.watchtower.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val WatchtowerColors = darkColorScheme(
    primary = WtAccent,
    onPrimary = Color.White,
    secondary = WtInfo,
    onSecondary = Color.White,
    tertiary = WtAi,
    background = WtBackground,
    onBackground = WtText,
    surface = WtSurface,
    onSurface = WtText,
    surfaceVariant = WtElevated,
    onSurfaceVariant = WtTextMuted,
    outline = WtBorder,
    error = WtDanger,
    onError = Color.White
)

@Composable
fun WatchtowerTheme(content: @Composable () -> Unit) {
    // Dark-only product: the theme does not change with the system setting, and
    // there is no light variant to break.
    @Suppress("UNUSED_EXPRESSION") isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = WatchtowerColors,
        typography = WtTypography,
        content = content
    )
}
