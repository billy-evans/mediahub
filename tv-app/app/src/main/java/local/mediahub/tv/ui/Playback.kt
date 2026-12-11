package local.mediahub.tv.ui

import local.mediahub.tv.core.QbitTorrentDto
import local.mediahub.tv.core.StreamDto
import local.mediahub.tv.data.MediaHubApi

data class PlayableStream(val stream: StreamDto, val isLocal: Boolean)

/**
 * Chooses the stream a Play button should use.
 *
 * Priority is exactly what a TV wants: something already on the server (instant
 * start, no swarm wait), then the healthiest torrent, and among equals the
 * sharpest picture. The panel is 4K and the device streams 4K, so 2160p now
 * outranks 1080p — picking 1080p over an available 4K copy would show the
 * viewer a softer film than the screen can display.
 */
/**
 * How good a release is, in one number. Resolution leads; the source and HDR
 * decide between releases of the same resolution. Shared with the Sources
 * page, so the release it calls the best pick is the release Play chooses.
 */
/**
 * A hard penalty for releases too big to be sensible choices.
 *
 * "Best" is not "biggest": a 64 GB REMUX is the slowest thing to buffer and
 * eats the drive for a film already streaming in 4K. The budget is generous —
 * a 4K WEB-DL or WEBRip comfortably fits — and only the giants lose.
 */
fun sizePenalty(sizeGb: Double): Int = when {
    sizeGb <= 0.0 -> 0
    sizeGb <= 15.0 -> 0
    sizeGb <= 25.0 -> 60
    sizeGb <= 40.0 -> 150
    else -> 400
}

/** Resolution and source tier and HDR, minus the size penalty. */
fun releaseScore(quality: String, releaseTitle: String, sizeGb: Double): Int =
    qualityRank(quality, releaseTitle) - sizePenalty(sizeGb) + sizeBonus(sizeGb)

/**
 * A small reward for using the budget it is allowed.
 *
 * Two 2160p releases, one 3 GB and one 13 GB: the bigger one is the better
 * picture (a 3 GB 4K film is soft in dark scenes), so it should win — but only
 * up to the point the penalty above takes over.
 */
fun sizeBonus(sizeGb: Double): Int =
    (sizeGb * 2.0).coerceAtLeast(0.0).coerceAtMost(30.0).toInt()

fun qualityRank(quality: String, releaseTitle: String): Int {
    val text = (quality + " " + releaseTitle).lowercase()
    var score = when {
        text.contains("2160") || text.contains("4k") -> 500
        text.contains("1080") -> 400
        text.contains("720") -> 300
        text.contains("480") -> 200
        else -> 100
    }
    score += when {
        text.contains("remux") -> 50
        text.contains("bluray") || text.contains("blu-ray") -> 30
        text.contains("web-dl") || text.contains("webdl") -> 20
        text.contains("webrip") || text.contains("web-rip") -> 10
        text.contains("hdts") || text.contains(" cam") || text.contains("camrip") -> -200
        else -> 0
    }
    when {
        text.contains("dolby vision") || text.contains(" dovi") || text.contains(".dv.") ||
            text.contains("dvh1") || text.contains("dvhe") -> score += 5
        text.contains("hdr") || text.contains("hlg") -> score += 3
        else -> {}
    }
    return score
}

class PlaybackResolver(private val hub: MediaHubApi) {

    suspend fun resolve(
        mediaType: String,
        tmdbId: Int,
        season: Int,
        episode: Int,
        live: Boolean = false,
        title: String = ""
    ): PlayableStream? {
        val sources = runCatching { hub.sources(mediaType, tmdbId, season, episode, live, title) }.getOrNull()
        val streams = sources?.streams.orEmpty()
        if (streams.isEmpty()) return null

        val localHashes = runCatching { hub.qbitStatus() }
            .getOrDefault(emptyList())
            .filter { it.isReady() }
            .map { it.hash.lowercase() }
            .toSet()

        val local = streams
            .filter { it.infoHash.lowercase() in localHashes }
            .sortedWith(qualityThenSeeders())
            .firstOrNull()

        if (local != null) return PlayableStream(local, isLocal = true)

        val remote = streams
            .filter { it.seeders > 0 }
            .sortedWith(qualityThenSeeders())
            .firstOrNull()
            ?: streams.sortedWith(qualityThenSeeders()).firstOrNull()

        return remote?.let { PlayableStream(it, isLocal = false) }
    }

    private fun qualityThenSeeders(): Comparator<StreamDto> =
        // The server decides "best" once, with the runtime and the content kind
        // in hand; this follows it. The local score is the safety net for an
        // older server that does not send the flag.
        compareByDescending<StreamDto> { it.best }
            .thenByDescending { releaseScore(it.quality, it.releaseTitle, it.sizeGb) }
            .thenByDescending { it.seeders }
            .thenByDescending { it.sizeGb }


}

fun QbitTorrentDto.isReady(): Boolean =
    progress >= 0.999 || remuxStatus == "ready"

/**
 * Decides where playback should begin.
 *
 * Two rules matter on a TV:
 *  - a saved point within the first few seconds is noise, so start clean;
 *  - saved progress can be stale or corrupt (the web app records a position
 *    even when it never knew the duration). Seeking past the end makes the
 *    player report "finished" on the first frame, which drops the viewer back
 *    to the details screen, so starting over is always the better answer.
 *
 * Kept pure so the behaviour can be tested without a real player.
 */
object ResumePolicy {

    /** Anything this close to zero is not worth resuming. */
    const val MIN_RESUME_MS: Long = 5_000L

    /** A point this close to the end would finish the film immediately. */
    const val END_GUARD_MS: Long = 5_000L

    /** Returns the position to seek to, or 0 to start from the beginning. */
    fun startPositionMs(savedMs: Long, durationMs: Long): Long {
        if (savedMs <= MIN_RESUME_MS) return 0L
        if (durationMs > 0 && savedMs >= durationMs - END_GUARD_MS) return 0L
        return savedMs
    }

    /**
     * True when playback would actually resume rather than restart.
     *
     * The detail screen labels its Play button with this so "Resume 42:10" and
     * the player agree: the button must never advertise a resume the player
     * would silently discard.
     */
    fun canResume(savedMs: Long, durationMs: Long): Boolean =
        startPositionMs(savedMs, durationMs) > 0L
}
