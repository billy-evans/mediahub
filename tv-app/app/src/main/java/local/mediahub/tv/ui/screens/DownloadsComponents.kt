package local.mediahub.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.core.DownloadAudioTrackDto
import local.mediahub.tv.core.DownloadEpisodeFileDto
import local.mediahub.tv.core.DownloadMetaDto
import local.mediahub.tv.core.DownloadSubtitleTrackDto
import local.mediahub.tv.core.DownloadTechSpecsDto
import local.mediahub.tv.core.DriveTelemetryDto
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvDialogShell
import local.mediahub.tv.ui.components.TvLazyRowController
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.currentDesignMetrics
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens
import java.util.Locale
import kotlin.math.roundToInt

/* ----------------------------------------------------------- Formatting Helpers */

internal fun formatStorageBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    return when {
        bytes >= 1_000_000_000_000L -> String.format(Locale.US, "%.1f TB", bytes / 1_000_000_000_000.0)
        bytes >= 100_000_000_000L -> String.format(Locale.US, "%.0f GB", bytes / 1_000_000_000.0)
        bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
        bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
        else -> "${(bytes / 1000L).coerceAtLeast(1L)} KB"
    }
}

internal fun formatBitrate(bps: Long): String {
    if (bps <= 0L) return ""
    return if (bps >= 1_000_000L) {
        String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
    } else {
        "${(bps / 1000L).coerceAtLeast(1L)} kbps"
    }
}

internal fun formatDurationCompact(seconds: Double): String {
    val totalSec = seconds.roundToInt()
    if (totalSec <= 0) return ""
    val hours = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    return when {
        hours > 0 && mins > 0 -> "${hours}h ${mins}m"
        hours > 0 -> "${hours}h"
        mins > 0 -> "${mins}m"
        else -> "${totalSec}s"
    }
}

internal fun formatEpisodeCode(season: Int, episode: Int): String =
    String.format(Locale.US, "S%02dE%02d", season.coerceAtLeast(0), episode.coerceAtLeast(0))

internal fun itemInfoHash(item: MediaItemDto): String =
    item.downloadMeta?.infoHash?.ifBlank { item.lastInfoHash.orEmpty() }
        ?: item.lastInfoHash.orEmpty()

internal fun itemDisplaySizeBytes(item: MediaItemDto): Long {
    val meta = item.downloadMeta ?: return 0L
    return meta.fileSizeBytes.takeIf { it > 0L } ?: meta.totalSizeBytes
}

internal fun totalDownloadsFootprintBytes(items: List<MediaItemDto>): Long =
    items.sumOf { item ->
        val meta = item.downloadMeta ?: return@sumOf 0L
        meta.totalSizeBytes.takeIf { it > 0L } ?: meta.fileSizeBytes
    }

internal fun resolvedResolutionText(specs: DownloadTechSpecsDto?): String {
    if (specs == null) return ""
    val dims = if (specs.width > 0 && specs.height > 0) "${specs.width}×${specs.height}" else ""
    val label = specs.resolutionLabel.ifBlank {
        when {
            specs.height >= 2000 || specs.width >= 3800 -> "4K UHD"
            specs.height >= 1400 -> "1440p"
            specs.height >= 1000 || specs.width >= 1900 -> "1080p"
            specs.height >= 700 || specs.width >= 1200 -> "720p"
            specs.height > 0 -> "SD"
            else -> ""
        }
    }
    return listOf(dims, label).filter { it.isNotBlank() }.joinToString(" · ")
}

internal fun shortResolutionTag(specs: DownloadTechSpecsDto?): String {
    if (specs == null) return ""
    return specs.resolutionLabel.ifBlank {
        when {
            specs.height >= 2000 || specs.width >= 3800 -> "4K UHD"
            specs.height >= 1400 -> "1440p"
            specs.height >= 1000 || specs.width >= 1900 -> "1080p"
            specs.height >= 700 || specs.width >= 1200 -> "720p"
            specs.height > 0 -> "SD"
            else -> ""
        }
    }
}

private fun formatChannels(channels: Int, layout: String): String {
    val clean = layout.trim()
    if (clean.isNotEmpty() && !clean.equals("unknown", ignoreCase = true)) {
        return when {
            clean.contains("7.1") -> "7.1"
            clean.contains("5.1") -> "5.1"
            clean.contains("stereo", ignoreCase = true) -> "2.0"
            clean.contains("mono", ignoreCase = true) -> "1.0"
            else -> clean
        }
    }
    return when (channels) {
        8 -> "7.1"
        6 -> "5.1"
        2 -> "2.0"
        1 -> "1.0"
        else -> if (channels > 0) "${channels}ch" else ""
    }
}

internal fun formatAudioTrackSummary(track: DownloadAudioTrackDto): String {
    val codec = buildString {
        append(track.codec.ifBlank { "Audio" })
        if (track.isAtmos && !track.codec.contains("Atmos", ignoreCase = true)) {
            append(" Atmos")
        }
    }
    val ch = formatChannels(track.channels, track.channelLayout)
    val lang = track.language.trim().uppercase(Locale.US).takeIf { it.isNotEmpty() && it != "UND" }
    val base = listOf(codec, ch).filter { it.isNotBlank() }.joinToString(" ")
    val withLang = if (lang != null) "$base ($lang)" else base
    val title = track.title.trim().takeIf {
        it.isNotEmpty() &&
            !it.equals(track.language, ignoreCase = true) &&
            !it.equals(codec, ignoreCase = true)
    }
    val bitrate = if (track.bitrateBps > 0L) formatBitrate(track.bitrateBps) else ""
    return buildString {
        append(withLang)
        if (title != null) append(" · $title")
        if (bitrate.isNotEmpty()) append(" · $bitrate")
        if (track.isDefault) append(" · Default")
    }
}

internal fun formatSubtitleTrackSummary(track: DownloadSubtitleTrackDto): String {
    val lang = track.language.trim().uppercase(Locale.US).ifBlank { "UND" }
    val codec = track.codec.trim().uppercase(Locale.US).ifBlank { "SUB" }
    val sourceKind = if (track.isExternal) "External $codec" else codec
    val parts = mutableListOf(lang, sourceKind)
    if (track.isForced) parts += "Forced"
    val label = track.title.trim().takeIf {
        it.isNotEmpty() && !it.equals(track.language, ignoreCase = true)
    }
    if (label != null) parts += label
    return parts.joinToString(" · ")
}

internal fun formatShortDate(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return ""
    return clean.take(10)
}

/* ----------------------------------------------------------- Unused Storage Bars */

/**
 * Displays per-drive capacity where bar fill represents % UNUSED (free) space remaining.
 * Colour-coded strictly with MediaHubColors:
 * - Success (>= 35% free)
 * - Warning (15%..34% free)
 * - Danger (< 15% free or offline)
 */
@Composable
fun UnusedStorageBars(
    drives: List<DriveTelemetryDto>,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    if (drives.isEmpty()) return
    val metrics = currentDesignMetrics("downloadsLayout")
    val cornerRadius = metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp)
    val itemGap = if (compact) (metrics.safeCardGap * 0.4f).dp.coerceAtLeast(3.dp) else (metrics.safeCardGap * 0.6f).dp.coerceAtLeast(5.dp)
    val textScale = metrics.safeTextScale.coerceIn(0.8f, 1.35f)
    CinemaPanel(
        cornerRadius = cornerRadius,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(itemGap)
        ) {
            drives.forEach { drive ->
                val total = drive.totalBytes.coerceAtLeast(1L)
                val online = drive.isOnline
                val freeFraction = if (online) {
                    (drive.freeBytes.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                val freePercent = (freeFraction * 100f).roundToInt().coerceIn(0, 100)
                val barColor = when {
                    !online -> MediaHubColors.Danger
                    freePercent >= 35 -> MediaHubColors.Success
                    freePercent >= 15 -> MediaHubColors.Warning
                    else -> MediaHubColors.Danger
                }
                val driveTitle = drive.label.ifBlank { drive.id }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.width(if (compact) 170.dp else 210.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = if (online) barColor else MediaHubColors.Danger,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = driveTitle,
                                color = if (online) MediaHubColors.TextPrimary else MediaHubColors.TextDim,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = (12f * textScale).sp
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (drive.isDefault) {
                                SpecBadge(
                                    text = "Default",
                                    background = MediaHubColors.ElevatedHigh,
                                    textColor = MediaHubColors.TextMuted
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(if (compact) 7.dp else 9.dp)
                                .clip(RoundedCornerShape(TvDimens.RadiusPill))
                                .background(MediaHubColors.Elevated)
                                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(TvDimens.RadiusPill))
                        ) {
                            if (online && freeFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(freeFraction)
                                        .clip(RoundedCornerShape(TvDimens.RadiusPill))
                                        .background(barColor)
                                )
                            }
                        }

                        Text(
                            text = if (!online) {
                                "Not mounted"
                            } else {
                                "${formatStorageBytes(drive.freeBytes)} free ($freePercent% unused) of ${formatStorageBytes(drive.totalBytes)}"
                            },
                            color = if (online) MediaHubColors.TextPrimary else MediaHubColors.Danger,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                                fontSize = (12f * textScale).sp
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(start = 12.dp)
                                .width(if (compact) 235.dp else 270.dp)
                        )
                    }

                    if (!compact && online) {
                        Text(
                            text = "MediaHub downloads: ${formatStorageBytes(drive.downloadsBytes)}",
                            color = MediaHubColors.TextDim,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(start = 210.dp)
                        )
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- Tech Spec Badges & Sheet */

@Composable
internal fun SpecBadge(
    text: String,
    background: Color = MediaHubColors.ElevatedHigh,
    textColor: Color = MediaHubColors.TextPrimary,
    borderColor: Color = MediaHubColors.Border,
    modifier: Modifier = Modifier
) {
    val metrics = currentDesignMetrics("downloadsLayout")
    val radius = (metrics.safeCardCornerRadius * 0.6f).dp.coerceAtLeast(3.dp)
    val textScale = metrics.safeTextScale.coerceIn(0.8f, 1.35f)
    val shape = RoundedCornerShape(radius)
    Text(
        text = text,
        color = textColor,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
            fontSize = (11f * textScale).sp
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/**
 * Full technical video file dossier displaying primary stream specs, audio tracks,
 * subtitle tracks (embedded & sidecar), and file/torrent metadata.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadTechSpecSheet(
    item: MediaItemDto,
    modifier: Modifier = Modifier,
    activeEpisode: DownloadEpisodeFileDto? = null,
    activeSpecs: DownloadTechSpecsDto? = activeEpisode?.specs ?: item.downloadMeta?.specs,
    loadingSpecs: Boolean = false,
    compact: Boolean = false
) {
    val meta: DownloadMetaDto? = item.downloadMeta
    val specs: DownloadTechSpecsDto? = activeSpecs
    val sizeBytes = activeEpisode?.fileSizeBytes?.takeIf { it > 0L } ?: itemDisplaySizeBytes(item)
    val isRemuxed = activeEpisode?.isRemuxedMp4 ?: (meta?.isRemuxedMp4 == true)
    val fileName = activeEpisode?.fileName?.ifBlank { meta?.fileName.orEmpty() }
        ?: meta?.fileName?.ifBlank { meta.torrentName }
        ?: item.resolvedTitle
    val fullPath = activeEpisode?.fullPath?.ifBlank { meta?.fullPath.orEmpty() }
        ?: meta?.fullPath.orEmpty()

    val metrics = currentDesignMetrics("downloadsLayout")
    val sectionGap = if (compact) (metrics.safeSectionSpacing * 0.45f).dp.coerceAtLeast(5.dp) else (metrics.safeSectionSpacing * 0.65f).dp.coerceAtLeast(7.dp)
    val badgeGap = (metrics.safeCardGap * 0.45f).dp.coerceAtLeast(4.dp)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(sectionGap)
    ) {
        // Primary technical badges row
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(badgeGap),
            verticalArrangement = Arrangement.spacedBy(badgeGap)
        ) {
            val resText = resolvedResolutionText(specs)
            if (resText.isNotBlank()) {
                val isUhd = resText.contains("4K", ignoreCase = true) || (specs?.height ?: 0) >= 2000
                SpecBadge(
                    text = resText,
                    background = if (isUhd) MediaHubColors.LocalBlue.copy(alpha = 0.2f) else MediaHubColors.ElevatedHigh,
                    textColor = if (isUhd) MediaHubColors.LocalBlue else MediaHubColors.TextPrimary,
                    borderColor = if (isUhd) MediaHubColors.LocalBlue.copy(alpha = 0.5f) else MediaHubColors.Border
                )
            }

            val dr = specs?.dynamicRange?.trim().orEmpty()
            if (dr.isNotEmpty()) {
                val isHdr = !dr.equals("SDR", ignoreCase = true)
                SpecBadge(
                    text = dr,
                    background = if (isHdr) MediaHubColors.Warning.copy(alpha = 0.18f) else MediaHubColors.Elevated,
                    textColor = if (isHdr) MediaHubColors.Warning else MediaHubColors.TextMuted,
                    borderColor = if (isHdr) MediaHubColors.Warning.copy(alpha = 0.45f) else MediaHubColors.Border
                )
            }

            val codecParts = buildList {
                specs?.videoCodec?.takeIf { it.isNotBlank() }?.let { add(it) }
                specs?.bitDepth?.takeIf { it > 0 }?.let { add("${it}-bit") }
                specs?.frameRate?.takeIf { it.isNotBlank() }?.let {
                    add(if (it.contains("fps", ignoreCase = true)) it else "$it fps")
                }
            }
            if (codecParts.isNotEmpty()) {
                SpecBadge(
                    text = codecParts.joinToString(" · "),
                    background = MediaHubColors.ElevatedHigh,
                    textColor = MediaHubColors.TextPrimary
                )
            }

            val containerText = buildString {
                val c = specs?.container?.ifBlank {
                    fileName.substringAfterLast('.', "").uppercase(Locale.US)
                }.orEmpty()
                if (c.isNotEmpty()) append(c)
                val statusLabel = when {
                    isRemuxed -> "Remuxed & Ready"
                    !meta?.remuxStatus.isNullOrBlank() && meta?.remuxStatus != "none" ->
                        meta?.remuxStatus?.replaceFirstChar { it.uppercase() }.orEmpty()
                    c.isNotEmpty() -> "Original"
                    else -> ""
                }
                if (statusLabel.isNotEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append(statusLabel)
                }
            }
            if (containerText.isNotBlank()) {
                SpecBadge(
                    text = containerText,
                    background = if (isRemuxed) MediaHubColors.Success.copy(alpha = 0.16f) else MediaHubColors.Elevated,
                    textColor = if (isRemuxed) MediaHubColors.Success else MediaHubColors.TextMuted,
                    borderColor = if (isRemuxed) MediaHubColors.Success.copy(alpha = 0.45f) else MediaHubColors.Border
                )
            }

            val sizeDrive = listOfNotNull(
                sizeBytes.takeIf { it > 0L }?.let { formatStorageBytes(it) },
                meta?.driveLabel?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (sizeDrive.isNotBlank()) {
                SpecBadge(
                    text = sizeDrive,
                    background = MediaHubColors.Elevated,
                    textColor = MediaHubColors.TextPrimary
                )
            }

            val bitrateDur = listOf(
                formatBitrate(specs?.overallBitrateBps ?: 0L),
                formatDurationCompact(specs?.durationSec ?: 0.0)
            ).filter { it.isNotBlank() }.joinToString(" · ")
            if (bitrateDur.isNotBlank()) {
                SpecBadge(
                    text = bitrateDur,
                    background = MediaHubColors.Elevated,
                    textColor = MediaHubColors.TextMuted
                )
            }

            if (meta?.isPermanent == true) {
                SpecBadge(
                    text = "Pinned Permanent",
                    background = MediaHubColors.LocalBlue.copy(alpha = 0.18f),
                    textColor = MediaHubColors.LocalBlue,
                    borderColor = MediaHubColors.LocalBlue.copy(alpha = 0.5f)
                )
            }
        }

        if (loadingSpecs) {
            Text(
                text = "Reading episode ffprobe specs…",
                color = MediaHubColors.LocalBlue,
                style = MaterialTheme.typography.bodySmall
            )
        } else if (specs == null || !specs.probed) {
            Text(
                text = "Detailed codec probe pending — file is ready for direct playback.",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall
            )
        }

        // Audio & Subtitle sections (2-column grid on wide screens when not compact)
        val audioTracks = specs?.audioTracks.orEmpty()
        val subtitleTracks = specs?.subtitleTracks.orEmpty()

        if (audioTracks.isNotEmpty() || subtitleTracks.isNotEmpty()) {
            if (compact) {
                if (audioTracks.isNotEmpty()) {
                    TrackListRow(
                        heading = "Audio",
                        items = audioTracks.map { formatAudioTrackSummary(it) }
                    )
                }
                if (subtitleTracks.isNotEmpty()) {
                    TrackListRow(
                        heading = "Subtitles",
                        items = subtitleTracks.map { formatSubtitleTrackSummary(it) }
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (audioTracks.isNotEmpty()) {
                        TrackBox(
                            heading = "Audio Tracks (${audioTracks.size})",
                            lines = audioTracks.map { formatAudioTrackSummary(it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (subtitleTracks.isNotEmpty()) {
                        TrackBox(
                            heading = "Subtitle Tracks (${subtitleTracks.size})",
                            lines = subtitleTracks.map { formatSubtitleTrackSummary(it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // File & Download Metadata footer
        val footerRadius = (metrics.safeCardCornerRadius * 0.8f).dp.coerceAtLeast(4.dp)
        val textScale = metrics.safeTextScale.coerceIn(0.8f, 1.35f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(footerRadius))
                .background(MediaHubColors.Elevated)
                .border(1.dp, MediaHubColors.Border, RoundedCornerShape(footerRadius))
                .padding(horizontal = 12.dp, vertical = if (compact) 7.dp else 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = fileName,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (12f * textScale).sp
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (fullPath.isNotBlank()) {
                Text(
                    text = fullPath,
                    color = MediaHubColors.TextDim,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp
                    ),
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val footerMeta = buildList {
                if ((meta?.episodeCount ?: 0) > 1) add("${meta?.episodeCount} episodes")
                formatShortDate(meta?.completedAt ?: meta?.addedAt).takeIf { it.isNotEmpty() }
                    ?.let { add("Completed $it") }
                meta?.qbitState?.takeIf { it.isNotBlank() }?.let { add("Torrent: $it") }
                if (meta != null && meta.ratio > 0.0) {
                    add(String.format(Locale.US, "Ratio %.2f", meta.ratio))
                }
                specs?.aspectRatio?.takeIf { it.isNotBlank() }?.let { add("Aspect $it") }
                specs?.videoProfile?.takeIf { it.isNotBlank() }?.let { add("Profile $it") }
            }
            if (footerMeta.isNotEmpty()) {
                Text(
                    text = footerMeta.joinToString(" · "),
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TrackBox(
    heading: String,
    lines: List<String>,
    modifier: Modifier = Modifier
) {
    val metrics = currentDesignMetrics("downloadsLayout")
    val boxRadius = (metrics.safeCardCornerRadius * 0.8f).dp.coerceAtLeast(4.dp)
    val textScale = metrics.safeTextScale.coerceIn(0.8f, 1.35f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(boxRadius))
            .background(MediaHubColors.Elevated)
            .border(1.dp, MediaHubColors.Border, RoundedCornerShape(boxRadius))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = heading,
            color = MediaHubColors.TextMuted,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = (11f * textScale).sp
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        lines.take(5).forEach { line ->
            Text(
                text = "• $line",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = "tnum",
                    fontSize = (11f * textScale).sp
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (lines.size > 5) {
            Text(
                text = "+${lines.size - 5} more",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun TrackListRow(
    heading: String,
    items: List<String>
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$heading:",
            color = MediaHubColors.TextDim,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = items.joinToString("  |  "),
            color = MediaHubColors.TextMuted,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/* ----------------------------------------------------------- Multi-Episode Inline Picker */

/**
 * Horizontal episode chip strip for TV season/series packs (`episodes.size > 1`).
 * Uses [TvLazyRowController] + [tvLazyRowItem] so item 0 and lastIndex align flush
 * with [horizontalContentPadding] without ever using `keepFullyVisibleOnFocus`.
 */
@Composable
fun EpisodePackSection(
    episodes: List<DownloadEpisodeFileDto>,
    selectedEpisode: DownloadEpisodeFileDto?,
    onSelectEpisode: (DownloadEpisodeFileDto) -> Unit,
    onPlayEpisode: (DownloadEpisodeFileDto) -> Unit,
    modifier: Modifier = Modifier,
    rowController: TvLazyRowController = rememberTvLazyRowController(rememberLazyListState()),
    horizontalContentPadding: Dp = 0.dp,
    blockUp: Boolean = false,
    blockDown: Boolean = false,
    onNavigateUp: (() -> Unit)? = null,
    onNavigateDown: (() -> Unit)? = null,
    onNavigateLeftAtStart: (() -> Unit)? = null
) {
    if (episodes.size <= 1) return
    val metrics = currentDesignMetrics("downloadsLayout")
    val chipGap = (metrics.safeCardGap * 0.6f).dp.coerceAtLeast(5.dp)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Episodes in Pack (${episodes.size}) — focus to inspect specs, press OK to play",
            color = MediaHubColors.TextMuted,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = horizontalContentPadding)
        )
        LazyRow(
            state = rowController.listState,
            contentPadding = PaddingValues(horizontal = horizontalContentPadding),
            horizontalArrangement = Arrangement.spacedBy(chipGap),
            modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionUp -> if (onNavigateUp != null) {
                            onNavigateUp()
                            true
                        } else false
                        Key.DirectionDown -> if (onNavigateDown != null) {
                            onNavigateDown()
                            true
                        } else false
                        Key.DirectionLeft -> if (rowController.lastFocusedIndex == 0 && onNavigateLeftAtStart != null) {
                            onNavigateLeftAtStart()
                            true
                        } else false
                        else -> false
                    }
                }
        ) {
            itemsIndexed(
                items = episodes,
                key = { index, ep -> "${ep.season}:${ep.episode}:$index" }
            ) { index, ep ->
                val isSelected = selectedEpisode != null &&
                    selectedEpisode.season == ep.season &&
                    selectedEpisode.episode == ep.episode
                EpisodeChip(
                    episode = ep,
                    selected = isSelected,
                    focusRequester = rowController.requesterFor(index),
                    modifier = Modifier.tvLazyRowItem(
                        controller = rowController,
                        index = index,
                        totalCount = episodes.size,
                        blockUp = blockUp && onNavigateUp == null,
                        blockDown = blockDown && onNavigateDown == null,
                        onFocused = { onSelectEpisode(ep) }
                    ),
                    onClick = {
                        onSelectEpisode(ep)
                        onPlayEpisode(ep)
                    }
                )
            }
        }
    }
}

@Composable
private fun EpisodeChip(
    episode: DownloadEpisodeFileDto,
    selected: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val metrics = currentDesignMetrics("downloadsLayout")
    val shape = RoundedCornerShape(metrics.safeCardCornerRadius.dp.coerceAtLeast(4.dp))
    val textScale = metrics.safeTextScale.coerceIn(0.8f, 1.35f)
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = if (focused) 1.04f else 1f
                scaleY = if (focused) 1.04f else 1f
                this.shape = shape
            }
            .clip(shape)
            .background(
                when {
                    focused -> MediaHubColors.FocusFill
                    selected -> MediaHubColors.LocalBlue.copy(alpha = 0.2f)
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                when {
                    focused -> MediaHubColors.FocusFill
                    selected -> MediaHubColors.LocalBlue.copy(alpha = 0.65f)
                    else -> MediaHubColors.Border
                },
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = formatEpisodeCode(episode.season, episode.episode),
            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
                fontSize = (12f * textScale).sp
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (episode.fileSizeBytes > 0L) {
            Text(
                text = formatStorageBytes(episode.fileSizeBytes),
                color = if (focused) MediaHubColors.ElevatedHigh else MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = "tnum",
                    fontSize = (11f * textScale).sp
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (episode.isRemuxedMp4) {
            Text(
                text = "MP4",
                color = if (focused) MediaHubColors.Background else MediaHubColors.Success,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = (11f * textScale).sp
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/* ----------------------------------------------------------- Action Dock */

/**
 * Clean D-pad-focusable action row:
 * 1. Play (or Play S01E02)
 * 2. Title Page
 * 3. Pin Permanent / Unpin
 * 4. Delete (or Pinned (Admin Only) locked state with helpful message)
 */
@Composable
fun DownloadActionRow(
    item: MediaItemDto,
    modifier: Modifier = Modifier,
    selectedEpisode: DownloadEpisodeFileDto? = null,
    playFocusRequester: FocusRequester = remember { FocusRequester() },
    pinBusy: Boolean = false,
    blockUp: Boolean = false,
    blockDown: Boolean = false,
    onNavigateUp: (() -> Unit)? = null,
    onNavigateDown: (() -> Unit)? = null,
    onNavigateLeftAtStart: (() -> Unit)? = null,
    onPlay: () -> Unit,
    onOpenDetail: () -> Unit,
    onTogglePermanent: () -> Unit,
    onRequestDelete: () -> Unit,
    onBlockedDeleteNotice: () -> Unit = {}
) {
    val meta = item.downloadMeta
    val hasHash = itemInfoHash(item).isNotBlank()
    val isPermanent = meta?.isPermanent == true
    val canDeleteThis = hasHash && (meta == null || ((!isPermanent || meta.canDeletePermanent) && meta.canDelete))
    val playLabel = if (selectedEpisode != null && selectedEpisode.season > 0 && selectedEpisode.episode > 0) {
        "Play ${formatEpisodeCode(selectedEpisode.season, selectedEpisode.episode)}"
    } else {
        "Play"
    }

    fun rowButtonModifier(col: Int): Modifier = Modifier
        .strictRowEdges(
            index = col,
            count = 4,
            blockUp = blockUp && onNavigateUp == null,
            blockDown = blockDown && onNavigateDown == null
        )
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionUp -> if (onNavigateUp != null) {
                    onNavigateUp()
                    true
                } else false
                Key.DirectionDown -> if (onNavigateDown != null) {
                    onNavigateDown()
                    true
                } else false
                Key.DirectionLeft -> if (col == 0 && onNavigateLeftAtStart != null) {
                    onNavigateLeftAtStart()
                    true
                } else false
                else -> false
            }
        }

    val metrics = currentDesignMetrics("downloadsLayout")
    val actionGap = (metrics.safeCardGap * 0.7f).dp.coerceAtLeast(6.dp)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(actionGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvButton(
                text = playLabel,
                icon = Icons.Rounded.PlayArrow,
                style = TvButtonStyle.Primary,
                focusRequester = playFocusRequester,
                modifier = rowButtonModifier(0),
                onClick = onPlay
            )
            TvButton(
                text = "Title Page",
                icon = Icons.Rounded.Info,
                style = TvButtonStyle.Secondary,
                modifier = rowButtonModifier(1),
                onClick = onOpenDetail
            )
            TvButton(
                text = when {
                    pinBusy -> "Updating…"
                    isPermanent -> "Unpin"
                    else -> "Pin Permanent"
                },
                icon = Icons.Rounded.PushPin,
                style = if (isPermanent) TvButtonStyle.Blue else TvButtonStyle.Secondary,
                enabled = !pinBusy,
                modifier = rowButtonModifier(2),
                onClick = onTogglePermanent
            )
            TvButton(
                text = if (isPermanent && meta?.canDeletePermanent != true) "Pinned (Admin Only)" else "Delete",
                icon = if (isPermanent && meta?.canDeletePermanent != true) Icons.Rounded.Lock else Icons.Rounded.DeleteOutline,
                style = if (canDeleteThis) TvButtonStyle.Danger else TvButtonStyle.Ghost,
                modifier = rowButtonModifier(3),
                onClick = {
                    if (canDeleteThis) onRequestDelete() else onBlockedDeleteNotice()
                }
            )
        }

        if (isPermanent && meta?.canDeletePermanent != true) {
            Text(
                text = "This download is Pinned as Permanent — only Admins can delete Permanent downloads.",
                color = MediaHubColors.Warning,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/* ----------------------------------------------------------- Safe Delete Confirmation Dialog */

/**
 * Confirmation modal for deleting a download from qBittorrent and disk.
 * Cancel is focused by default so accidental double-clicks never delete.
 */
@Composable
fun DeleteDownloadConfirmDialog(
    item: MediaItemDto,
    deleting: Boolean,
    onConfirm: (unpinPermanent: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val meta = item.downloadMeta
    val isPermanent = meta?.isPermanent == true
    val canDeletePermanent = meta?.canDeletePermanent == true
    val canDelete = !isPermanent || canDeletePermanent
    val freedBytes = meta?.totalSizeBytes?.takeIf { it > 0L } ?: itemDisplaySizeBytes(item)
    val driveName = meta?.driveLabel?.ifBlank { "Primary Drive" } ?: "Primary Drive"
    val epCount = meta?.episodeCount ?: 1
    val fileSummary = buildString {
        if (epCount > 1) append("$epCount episodes")
        else append("1 file")
        val name = meta?.fileName?.ifBlank { meta.torrentName }.orEmpty()
        if (name.isNotBlank()) append(" · $name")
    }

    val cancelFocus = remember { FocusRequester() }
    BackHandler(enabled = !deleting) { onDismiss() }

    TvDialogShell(onDismiss = { if (!deleting) onDismiss() }) {
        Column(
            modifier = Modifier
                .widthIn(min = 440.dp, max = 600.dp)
                .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, highlighted = true, accentBorder = MediaHubColors.Danger, shadow = 24f)
                .padding(horizontal = 26.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(MediaHubColors.Danger)
            )
            Text(
                text = "Delete Download?",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = item.resolvedTitle,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "This will permanently delete ${formatStorageBytes(freedBytes)} from $driveName, including torrent data and any remuxed MP4.",
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = fileSummary,
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (isPermanent) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MediaHubColors.Warning.copy(alpha = 0.14f))
                        .border(1.dp, MediaHubColors.Warning.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MediaHubColors.Warning,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "This download is Pinned as Permanent.",
                            color = MediaHubColors.Warning,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = if (canDeletePermanent) {
                                "Confirming below will unpin it and delete all files permanently."
                            } else {
                                "Only Admins can remove Permanent downloads."
                            },
                            color = MediaHubColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvButton(
                    text = "Cancel",
                    style = TvButtonStyle.Secondary,
                    focusRequester = cancelFocus,
                    enabled = !deleting,
                    modifier = Modifier
                        .strictRowEdges(
                            index = 0,
                            count = if (canDelete) 2 else 1,
                            blockUp = true,
                            blockDown = true
                        ),
                    onClick = onDismiss
                )
                if (canDelete) {
                    TvButton(
                        text = when {
                            deleting -> "Deleting…"
                            isPermanent -> "Unpin & Delete Permanently"
                            else -> "Delete Permanently"
                        },
                        icon = Icons.Rounded.DeleteOutline,
                        style = TvButtonStyle.Danger,
                        enabled = !deleting,
                        modifier = Modifier
                            .strictRowEdges(
                                index = 1,
                                count = 2,
                                blockUp = true,
                                blockDown = true
                            ),
                        onClick = { onConfirm(isPermanent) }
                    )
                }
            }
        }
    }

    RequestFocusOnAppear(cancelFocus, key = itemInfoHash(item) to isPermanent)
}
