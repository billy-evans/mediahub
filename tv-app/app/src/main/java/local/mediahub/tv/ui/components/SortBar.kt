package local.mediahub.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp

/** How a saved or downloaded list is ordered. */
enum class SortOrder(val label: String) {
    RecentlyAdded("Recently added"),
    Title("A-Z"),
    Release("Release date"),
    Largest("Largest"),
    HighestRes("4K first")
}

/**
 * The sort control shared by My List and Downloads.
 *
 * One row of chips, so the two pages cannot drift apart. The first chip can be
 * given a requester: Up from the poster grid lands there rather than skipping
 * straight to the nav bar.
 */
@Composable
fun SortBar(
    selected: SortOrder,
    onSelect: (SortOrder) -> Unit,
    modifier: Modifier = Modifier,
    firstFocus: FocusRequester? = null,
    options: List<SortOrder> = listOf(SortOrder.RecentlyAdded, SortOrder.Title, SortOrder.Release)
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEachIndexed { index, order ->
            TvChip(
                text = order.label,
                selected = order == selected,
                // TvChip installs its own requester inside tvClickable, so the
                // requester has to go through its parameter; a Modifier one is
                // overwritten and requestFocus() lands nowhere.
                focusRequester = if (index == 0) firstFocus else null,
                modifier = Modifier.strictRowEdges(index = index, count = options.size),
                onClick = { onSelect(order) }
            )
        }
    }
}

/** The order a list of saved titles should be shown in. */
fun List<local.mediahub.tv.core.MediaItemDto>.sortedFor(order: SortOrder):
    List<local.mediahub.tv.core.MediaItemDto> = when (order) {
    SortOrder.RecentlyAdded -> sortedByDescending { it.addedAt.orEmpty() }
    SortOrder.Title -> sortedWith(
        compareBy(String.CASE_INSENSITIVE_ORDER) { it.resolvedTitle }
    )
    SortOrder.Release -> sortedByDescending {
        it.releaseDate.ifBlank { it.firstAirDate }
    }
    SortOrder.Largest -> sortedByDescending {
        val meta = it.downloadMeta
        meta?.totalSizeBytes?.takeIf { sz -> sz > 0L } ?: meta?.fileSizeBytes ?: 0L
    }
    SortOrder.HighestRes -> sortedWith(
        compareByDescending<local.mediahub.tv.core.MediaItemDto> {
            it.downloadMeta?.specs?.height ?: 0
        }.thenByDescending {
            it.downloadMeta?.totalSizeBytes ?: it.downloadMeta?.fileSizeBytes ?: 0L
        }
    )
}