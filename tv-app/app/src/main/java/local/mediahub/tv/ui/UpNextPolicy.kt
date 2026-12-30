package local.mediahub.tv.ui

import local.mediahub.tv.core.SharedQueueItemDto

sealed class UpNextTarget {
    data class NextEpisode(val season: Int, val episode: Int) : UpNextTarget()
    data class SharedQueue(val item: SharedQueueItemDto) : UpNextTarget()
}

/**
 * Pure priority resolution for the Player's 10-second Up-Next countdown overlay:
 * 1. The next episode of the current TV series always takes priority.
 * 2. Otherwise (movies or series finales), surface the head of the Shared Queue
 *    if it is valid and not the currently playing title.
 * 3. Otherwise return null so the overlay stays hidden.
 */
object UpNextPolicy {

    fun resolve(
        nextEpisode: Pair<Int, Int>?,
        sharedQueue: List<SharedQueueItemDto>,
        currentTmdbId: Int
    ): UpNextTarget? {
        if (nextEpisode != null) {
            return UpNextTarget.NextEpisode(nextEpisode.first, nextEpisode.second)
        }
        val first = sharedQueue.firstOrNull() ?: return null
        if (first.id.isBlank() || first.title.isBlank() || first.tmdbId <= 0) return null
        if (first.tmdbId == currentTmdbId) return null
        return UpNextTarget.SharedQueue(first)
    }

    /** Normalises season/episode arguments for [AppViewModel.quickPlay]. */
    fun quickPlaySeasonEpisode(item: SharedQueueItemDto): Pair<Int, Int> =
        if (item.mediaType.equals("tv", ignoreCase = true)) {
            (item.season ?: 1).coerceAtLeast(1) to (item.episode ?: 1).coerceAtLeast(1)
        } else {
            0 to 0
        }
}
