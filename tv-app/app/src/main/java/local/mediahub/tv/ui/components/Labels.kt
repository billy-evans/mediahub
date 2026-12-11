package local.mediahub.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.core.LabelConfigDto
import local.mediahub.tv.core.MediaItemDto
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The small colour-coded labels used for format facts, release state, rank and
 * personal state.
 *
 * Each kind keeps its own hue, always at a slightly translucent fill so it sits
 * on artwork without becoming another hard pill. The palette is shared by the
 * poster corner, the title page and the player.
 */
object MediaLabelColors {
    val Download = Color(0xFFE50914)
    val Uhd = Color(0xFF3B82F6)
    val Hd = Color(0xFF64748B)
    val Hdr = Color(0xFFA855F7)
    val DolbyVision = Color(0xFF6366F1)
    val Surround = Color(0xFF14B8A6)
    val Subtitles = Color(0xFF94A3B8)
    val Codec = Color(0xFF22C55E)
    val Remux = Color(0xFFF59E0B)
    val Watched = Color(0xFF10B981)

    // Cover labels. One hue each, so two labels side by side never read as the
    // same kind of fact.
    val Upcoming = Color(0xFF2563EB)     // blue
    val InCinemas = Color(0xFFD97706)    // amber
    val New = Color(0xFF059669)          // green
    val TopTen = Color(0xFFDB2777)       // rose
    val InList = Color(0xFF7C3AED)       // violet
}

/**
 * The label document, provided once at the top of the app so every cover, the
 * title page and the player all read the same one.
 */
val LocalLabelConfig = compositionLocalOf { LabelConfigDto() }

@Composable
fun MediaLabel(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    // 1 is the poster size. The player's format badges pass something under 1
    // so a technical fact never competes with the title it belongs to.
    scale: Float = 1f
) {
    val metrics = currentDesignMetrics()
    val clean = (scale * metrics.safeChipScale).coerceAtLeast(0.1f)
    val textFactor = (clean * metrics.safeTextScale).coerceAtLeast(0.1f)
    Text(
        text = text,
        color = Color.White,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = (0.6f * clean).sp,
            fontSize = (11f * textFactor).sp,
            lineHeight = (14f * textFactor).sp
        ),
        modifier = modifier
            .clip(RoundedCornerShape((4f * clean).dp))
            // 0.84 rather than solid: the artwork still reads through the label.
            .background(color.copy(alpha = 0.84f))
            .padding(horizontal = (6f * clean).dp, vertical = (2f * clean).dp)
    )
}

/**
 * Which screen a cover is being drawn on.
 *
 * A label that is true of every title on a page says nothing, so each screen
 * hides the ones it would repeat: IN MY LIST on My List, OFFLINE on Downloads.
 */
enum class CoverPage { Home, Search, Browse, MyList, Downloads, Title, Player }

/** The label editor's name for the same place. */
private fun CoverPage.placeKey(): String = when (this) {
    CoverPage.Home -> "Home"
    CoverPage.Search -> "Search"
    CoverPage.Browse -> "Browse"
    CoverPage.MyList -> "My List"
    CoverPage.Downloads -> "Downloads"
    CoverPage.Title -> "Title page"
    CoverPage.Player -> "Player"
}

/** Which corner of the artwork the labels sit in. */
enum class CoverAlignment { TopStart, TopEnd, BottomStart, BottomEnd }

/**
 * A label, already resolved against the hub's settings: the words as they will
 * be shown, the colour, and every measurement the chip needs. Resolving here
 * rather than in the chip means the editor's preview and the TV cannot drift.
 */
data class CoverLabel(
    val key: String,
    val text: String,
    val color: Color,
    val sizeSp: Float,
    val radiusDp: Float,
    val paddingXDp: Float,
    val paddingYDp: Float,
    val opacity: Float,
    val letterSpacingSp: Float,
    val shadow: Boolean,
    val alignment: CoverAlignment = CoverAlignment.TopStart
)

@Composable
fun MediaLabel(
    label: CoverLabel,
    modifier: Modifier = Modifier
) {
    val shadowStyle = if (label.shadow) {
        Shadow(color = Color(0xCC000000), offset = Offset(0f, 1.5f), blurRadius = 4f)
    } else {
        null
    }
    Text(
        text = label.text,
        color = Color.White,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            fontSize = label.sizeSp.sp,
            // labelSmall carries a 16 sp line height, which made a 10 sp chip
            // 20 dp tall while the editor drew 16 px. Pinning the line box to
            // 1.2 x the font makes the editor and the TV agree.
            lineHeight = (label.sizeSp * 1.2f).sp,
            letterSpacing = label.letterSpacingSp.sp,
            shadow = shadowStyle
        ),
        modifier = modifier
            .clip(RoundedCornerShape(label.radiusDp.dp))
            .background(label.color.copy(alpha = label.opacity.coerceIn(0.2f, 1f)))
            .padding(
                horizontal = label.paddingXDp.dp,
                vertical = label.paddingYDp.dp
            )
    )
}

/**
 * The labels a cover carries, resolved against the hub's settings.
 *
 * The rules are: only labels whose type is enabled, whose place is enabled and
 * ticked for this label, ordered exactly as the editor has them; a label true
 * of every card on a page is hidden there (unless the editor says otherwise);
 * and TOP 10 is only ever passed a rank by the ranked row itself.
 */
@Composable
fun coverLabels(
    item: MediaItemDto,
    page: CoverPage,
    downloaded: Boolean = false,
    rank: Int? = null
): List<CoverLabel> {
    val config = LocalLabelConfig.current
    val place = page.placeKey()
    if (config.placesOn[place] == false) return emptyList()

    val labels = mutableListOf<CoverLabel>()

    for (key in config.labels.keys + config.order) {
        val style = config.labels[key] ?: continue
        if (!style.enabled) continue
        if (style.places[place] != true) continue

        // NEW and TOP 10 are no longer drawn on covers: they sit over the
        // poster art and make the portrait images harder to read (design note,
        // 2026-12-09). The meaning still exists elsewhere — the New Episodes
        // row and the row names.
        if (key == "NEW" || key == "TOP 10") continue

        val applies = when (key) {
            "NEW" -> item.isNew(config)
            "IN CINEMAS" -> item.isInCinemas(config)
            "UPCOMING" -> item.isUpcoming()
            "TOP 10" -> rank != null && rank in 1..config.windows.topTen
            "OFFLINE" -> downloaded
            "IN MY LIST" -> item.inWatchlist
            else -> false
        }
        if (!applies) continue
        if (config.hideOnOwnPage) {
            if (key == "IN MY LIST" && page == CoverPage.MyList) continue
            if (key == "OFFLINE" && page == CoverPage.Downloads) continue
        }

        val baseText = if (config.uppercase) style.text.uppercase() else style.text
        val text = if (key == "TOP 10" && rank != null) {
            "$baseText · #$rank"
        } else {
            baseText
        }
        // A label can carry its own size and corner; zero/blank defer to the
        // global sliders. This is what makes the editor's per-label controls
        // real rather than decorative.
        val corner = style.place.ifBlank { config.place }
        labels += CoverLabel(
            key = key,
            text = text,
            color = parseHex(style.color),
            sizeSp = style.size.takeIf { it > 0f } ?: config.size,
            radiusDp = config.radius,
            paddingXDp = config.paddingX,
            paddingYDp = config.paddingY,
            opacity = config.opacity,
            letterSpacingSp = config.letterSpacing,
            shadow = config.shadow,
            alignment = when (corner) {
                "top-end" -> CoverAlignment.TopEnd
                "bottom-start" -> CoverAlignment.BottomStart
                "bottom-end" -> CoverAlignment.BottomEnd
                else -> CoverAlignment.TopStart
            }
        )
    }

    // The document's order wins when it lists a label this build also has.
    val byKey = labels.associateBy { it.key }
    val ordered = config.order.mapNotNull { byKey[it] } +
        labels.filter { it.key !in config.order }
    return ordered
}

/** "#a855f7" to a Compose colour. Anything odd falls back to a neutral slate. */
fun parseHex(value: String): Color {
    val clean = value.trim().removePrefix("#")
    if (clean.length != 6) return Color(0xFF475569)
    return runCatching { Color(("ff" + clean).toLong(16)) }.getOrDefault(Color(0xFF475569))
}

/**
 * A wrap of labels. They wrap rather than being cut: a label that exists has to
 * be readable, and the stack is small enough that it never buries the artwork.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoverLabelStack(
    labels: List<CoverLabel>,
    config: LabelConfigDto = LocalLabelConfig.current,
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(config.gap.dp)
) {
    if (labels.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(config.gap.dp)
    ) {
        labels.forEach { label ->
            MediaLabel(label = label)
        }
    }
}

/* ------------------------------------------------------------ when things count */

private fun parseDate(text: String?): LocalDate? {
    val clean = text?.take(10) ?: return null
    if (clean.length != 10) return null
    return runCatching { LocalDate.parse(clean) }.getOrNull()
}

private fun daysSince(date: LocalDate?): Long? =
    date?.let { ChronoUnit.DAYS.between(it, LocalDate.now()) }

/** A film or series released within the NEW window, or a series with a recent episode. */
private fun MediaItemDto.isNew(config: LabelConfigDto): Boolean {
    val episodeDays = daysSince(parseDate(lastEpisodeAirDate))
    if (mediaType == "tv" && episodeDays != null && episodeDays in 0..config.windows.episodeDays.toLong()) {
        return true
    }
    val releaseDays = daysSince(parseDate(resolvedDate))
    return releaseDays != null && releaseDays >= 0 && releaseDays <= config.windows.newDays
}

/** A film that is out but still inside the cinema window. */
private fun MediaItemDto.isInCinemas(config: LabelConfigDto): Boolean {
    if (mediaType != "movie") return false
    val releaseDays = daysSince(parseDate(resolvedDate)) ?: return false
    return releaseDays >= 0 && releaseDays <= config.windows.cinemasDays
}

/** Not released yet, by date or by TMDB's own status. */
private fun MediaItemDto.isUpcoming(): Boolean {
    val status = status.lowercase()
    if (status.contains("production") || status.contains("planned") || status.contains("rumor") ||
        status.contains("upcoming") || status.contains("unreleased") || status.contains("cancel")
    ) {
        return true
    }
    val releaseDays = daysSince(parseDate(resolvedDate)) ?: return false
    return releaseDays < 0
}

/**
 * True when a series aired an episode within [days].
 *
 * Kept here, beside the labels, because NEW and the New Episodes row must agree
 * on what counts as recent. Missing or unparseable dates are simply not new.
 */
fun airedWithinDays(date: String?, days: Long): Boolean {
    val daysSince = daysSince(parseDate(date)) ?: return false
    return daysSince in 0..days
}
