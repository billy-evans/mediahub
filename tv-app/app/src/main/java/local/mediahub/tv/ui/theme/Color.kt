package local.mediahub.tv.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Original MediaHub TV colour palette.
 *
 * STRICT RULE: Do NOT alter these colour tokens or introduce new background/surface
 * tints anywhere in the app. Every screen must strictly use these exact colours.
 */
object MediaHubColors {
    val Background = Color(0xFF07080C)
    val Surface = Color(0xFF0F1219)
    val Elevated = Color(0xFF171C28)
    val ElevatedHigh = Color(0xFF1F2534)

    val Accent = Color(0xFFE50914)
    val AccentHover = Color(0xFFFF1420)
    val LocalBlue = Color(0xFF3B82F6)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextMuted = Color(0xFF94A3B8)
    val TextDim = Color(0xFF64748B)

    val Border = Color(0x17FFFFFF)
    val BorderStrong = Color(0x3DFFFFFF)
    val Scrim = Color(0xD9040508)

    val Success = Color(0xFF10B981)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)

    val FocusRing = Color(0xFFF8FAFC)
    val FocusFill = Color(0xFFFFFFFF)
}
