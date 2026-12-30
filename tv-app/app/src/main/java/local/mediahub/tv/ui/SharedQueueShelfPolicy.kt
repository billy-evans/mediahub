package local.mediahub.tv.ui

import local.mediahub.tv.core.SharedQueueItemDto
import java.util.Locale

data class SharedQueueShelfEntry(
    val item: SharedQueueItemDto,
    val badge: String,
    val title: String
)

/**
 * Pure mapping and empty-state visibility logic for the Shared TV Queue shelf
 * shown at the top of My List.
 */
object SharedQueueShelfPolicy {

    fun visibleItems(raw: List<SharedQueueItemDto>): List<SharedQueueItemDto> =
        raw.filter { it.id.isNotBlank() && it.title.isNotBlank() && it.tmdbId > 0 }

    fun shouldShowShelf(raw: List<SharedQueueItemDto>): Boolean =
        visibleItems(raw).isNotEmpty()

    fun badgeLabel(item: SharedQueueItemDto): String =
        if (item.mediaType.equals("tv", ignoreCase = true)) {
            val s = item.season ?: 0
            val e = item.episode ?: 0
            if (s > 0 && e > 0) "S%02dE%02d".format(Locale.US, s, e) else "TV"
        } else {
            "Movie"
        }

    fun toShelfEntries(raw: List<SharedQueueItemDto>): List<SharedQueueShelfEntry> =
        visibleItems(raw).map { item ->
            SharedQueueShelfEntry(
                item = item,
                badge = badgeLabel(item),
                title = item.title.trim()
            )
        }
}
