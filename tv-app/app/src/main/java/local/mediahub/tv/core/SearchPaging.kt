package local.mediahub.tv.core

/**
 * One page of search results, ready to replace the list on screen.
 */
data class SearchPage(val items: List<MediaItemDto>, val hasMore: Boolean)

/**
 * Appends a page to the results already shown.
 *
 * A title can match both the title search and the cast search on the server, so
 * the same film may arrive again on a later page; only entries that are not
 * already on screen are kept. A page that adds nothing is treated as the end of
 * the results even when the server still claims more, because paging again
 * would simply return the same page forever.
 *
 * Pure function: unit-tested in `SearchPagingTest`.
 */
fun mergeSearchPage(
    existing: List<MediaItemDto>,
    incoming: List<MediaItemDto>,
    serverHasMore: Boolean
): SearchPage {
    val fresh = incoming.filter { candidate ->
        existing.none { it.id == candidate.id && it.mediaType == candidate.mediaType }
    }
    return SearchPage(
        items = existing + fresh,
        hasMore = serverHasMore && fresh.isNotEmpty()
    )
}
