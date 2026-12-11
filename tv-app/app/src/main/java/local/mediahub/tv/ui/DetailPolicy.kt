package local.mediahub.tv.ui

import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.ProgressResolveDto
import local.mediahub.tv.core.SeasonDto
import local.mediahub.tv.ui.screens.formatTime

/**
 * Resolved primary playback action for a title page: which season/episode to
 * start, whether a mid-playback resume exists, and how much time remains.
 */
data class DetailPlayTarget(
    val season: Int,
    val episode: Int,
    val canResume: Boolean,
    val resumeSec: Double,
    val durationSec: Double,
    val progressFraction: Float,
    val remainingMinutes: Int,
    val isNextEpisode: Boolean
)

/**
 * Picks the true Play / Resume target for the Detail hero button.
 *
 * Fixes three common problems on a series title page:
 * - Opening a show from Browse/Search/Suggested passes `season = 1, episode = 1`
 *   (or `0`), even if the viewer actually stopped mid-way through S2 E4.
 * - Finishing S1 E3 (`>= 95%`) should offer `Play Next S1 E4` (or `S2 E1`), not
 *   re-start S1 E3 or advertise an empty `S0 E0`.
 * - For films, mirrors [ResumePolicy] so the button never advertises a resume
 *   position the player itself will discard.
 */
fun resolveDetailPlayTarget(
    mediaType: String,
    routeSeason: Int,
    routeEpisode: Int,
    seasons: List<SeasonDto>,
    resolvedProgress: ProgressResolveDto?,
    episodeProgress: Map<Pair<Int, Int>, ProgressDto>
): DetailPlayTarget {
    if (mediaType != "tv") {
        val cur = resolvedProgress?.currentTimeSec ?: 0.0
        val dur = resolvedProgress?.totalDurationSec ?: 0.0
        val canResume = ResumePolicy.canResume((cur * 1000).toLong(), (dur * 1000).toLong())
        val fraction = if (dur > 0.0) (cur / dur).toFloat().coerceIn(0f, 1f) else 0f
        val leftMin = if (canResume && dur > cur) {
            ((dur - cur) / 60.0).toInt().coerceAtLeast(1)
        } else 0
        return DetailPlayTarget(
            season = 0,
            episode = 0,
            canResume = canResume,
            resumeSec = if (canResume) cur else 0.0,
            durationSec = dur,
            progressFraction = if (canResume) fraction else 0f,
            remainingMinutes = leftMin,
            isNextEpisode = false
        )
    }

    val realSeasons = seasons
        .filter { it.seasonNumber > 0 }
        .sortedBy { it.seasonNumber }

    fun nextEpisodeAfter(season: Int, episode: Int): Pair<Int, Int>? {
        val currentSeason = realSeasons.firstOrNull { it.seasonNumber == season }
        if (currentSeason != null && currentSeason.episodeCount > 0 && episode < currentSeason.episodeCount) {
            return season to (episode + 1)
        }
        val nextSeason = realSeasons.firstOrNull { it.seasonNumber > season }
        if (nextSeason != null) {
            return nextSeason.seasonNumber to 1
        }
        if (currentSeason == null && episode > 0) {
            // Seasons list didn't include counts or metadata yet: still avoid invalid 0.
            return season to (episode + 1)
        }
        return null
    }

    // Explicit episode from e.g. Continue Watching ("S2 E4") with active progress
    if (routeSeason > 0 && routeEpisode > 0 && resolvedProgress != null) {
        val matchesRoute = resolvedProgress.seasonNumber == routeSeason &&
            resolvedProgress.episodeNumber == routeEpisode
        val cur = resolvedProgress.currentTimeSec
        val dur = resolvedProgress.totalDurationSec
        val frac = if (dur > 0.0) (cur / dur).toFloat().coerceIn(0f, 1f) else 0f
        if (matchesRoute &&
            ResumePolicy.canResume((cur * 1000).toLong(), (dur * 1000).toLong()) &&
            frac < 0.95f
        ) {
            val leftMin = if (dur > cur) ((dur - cur) / 60.0).toInt().coerceAtLeast(1) else 0
            return DetailPlayTarget(
                season = routeSeason,
                episode = routeEpisode,
                canResume = true,
                resumeSec = cur,
                durationSec = dur,
                progressFraction = frac,
                remainingMinutes = leftMin,
                isNextEpisode = false
            )
        }
    }

    // Scan episode progress ordered most-recently-updated first, then highest S/E
    val latest = episodeProgress.values
        .filter { it.seasonNumber > 0 && it.episodeNumber > 0 }
        .sortedWith(
            compareByDescending<ProgressDto> { it.updatedAt }
                .thenByDescending { it.seasonNumber }
                .thenByDescending { it.episodeNumber }
        )
        .firstOrNull()

    if (latest != null) {
        val cur = latest.currentTimeSec
        val dur = latest.totalDurationSec
        val frac = if (dur > 0.0) (cur / dur).toFloat().coerceIn(0f, 1f) else 0f
        val watched = dur > 0.0 && frac >= 0.95f
        if (watched) {
            val next = nextEpisodeAfter(latest.seasonNumber, latest.episodeNumber)
            if (next != null) {
                return DetailPlayTarget(
                    season = next.first,
                    episode = next.second,
                    canResume = false,
                    resumeSec = 0.0,
                    durationSec = 0.0,
                    progressFraction = 0f,
                    remainingMinutes = 0,
                    isNextEpisode = true
                )
            }
        } else if (ResumePolicy.canResume((cur * 1000).toLong(), (dur * 1000).toLong())) {
            val leftMin = if (dur > cur) ((dur - cur) / 60.0).toInt().coerceAtLeast(1) else 0
            return DetailPlayTarget(
                season = latest.seasonNumber,
                episode = latest.episodeNumber,
                canResume = true,
                resumeSec = cur,
                durationSec = dur,
                progressFraction = frac,
                remainingMinutes = leftMin,
                isNextEpisode = false
            )
        }
    }

    // Fallback when resolvedProgress came back with valid series S/E (e.g. without map entry)
    if (resolvedProgress != null && resolvedProgress.seasonNumber > 0 && resolvedProgress.episodeNumber > 0) {
        val cur = resolvedProgress.currentTimeSec
        val dur = resolvedProgress.totalDurationSec
        val frac = if (dur > 0.0) (cur / dur).toFloat().coerceIn(0f, 1f) else 0f
        val canResume = frac < 0.95f &&
            ResumePolicy.canResume((cur * 1000).toLong(), (dur * 1000).toLong())
        if (canResume) {
            val leftMin = if (dur > cur) ((dur - cur) / 60.0).toInt().coerceAtLeast(1) else 0
            return DetailPlayTarget(
                season = resolvedProgress.seasonNumber,
                episode = resolvedProgress.episodeNumber,
                canResume = true,
                resumeSec = cur,
                durationSec = dur,
                progressFraction = frac,
                remainingMinutes = leftMin,
                isNextEpisode = false
            )
        }
    }

    val firstSeason = realSeasons.firstOrNull()?.seasonNumber
        ?: routeSeason.takeIf { it > 0 }
        ?: 1
    val firstEp = if (routeSeason == firstSeason && routeEpisode > 0) routeEpisode else 1
    return DetailPlayTarget(
        season = firstSeason,
        episode = firstEp,
        canResume = false,
        resumeSec = 0.0,
        durationSec = 0.0,
        progressFraction = 0f,
        remainingMinutes = 0,
        isNextEpisode = false
    )
}

/** Formats the primary Play / Resume button text consistently for hero and compact header. */
fun formatDetailPlayLabel(target: DetailPlayTarget, mediaType: String, resolving: Boolean): String {
    if (resolving) return "Finding a source…"
    return when {
        mediaType != "tv" && target.canResume ->
            if (target.remainingMinutes > 0) "Resume · ${target.remainingMinutes}m left"
            else "Resume ${formatTime(target.resumeSec)}"
        mediaType != "tv" -> "Play"
        target.canResume ->
            if (target.remainingMinutes > 0) "Resume S${target.season} E${target.episode} · ${target.remainingMinutes}m left"
            else "Resume S${target.season} E${target.episode}"
        target.isNextEpisode -> "Play Next S${target.season} E${target.episode}"
        else -> "Play S${target.season} E${target.episode}"
    }
}

/** Sorts collection installments chronologically ascending, leaving undated installments at the end. */
fun sortCollectionChronologically(parts: List<MediaItemDto>): List<MediaItemDto> =
    parts.sortedWith(
        compareBy<MediaItemDto> {
            val date = it.releaseDate.ifBlank { it.firstAirDate }
            date.ifBlank { "9999-99-99" }
        }.thenBy { it.resolvedTitle.lowercase() }
    )

/** Extracts up to 3 compact technical badges from a downloaded/local release name. */
fun extractLocalFormatBadges(torrentName: String): List<String> {
    if (torrentName.isBlank()) return emptyList()
    val text = torrentName.lowercase()
    val out = mutableListOf<String>()
    if (text.contains("2160") || text.contains("4k")) out += "4K"
    val isDv = text.contains("dolby vision") || text.contains("dovi") ||
        text.contains(".dv.") || text.contains(" dv ") ||
        text.contains("dvh1") || text.contains("dvhe")
    if (isDv) {
        out += "DV"
    } else if (text.contains("hdr") || text.contains("hlg")) {
        out += "HDR"
    }
    if (text.contains("atmos")) out += "Atmos"
    if (out.size < 3 && text.contains("remux")) out += "REMUX"
    return out.take(3)
}
