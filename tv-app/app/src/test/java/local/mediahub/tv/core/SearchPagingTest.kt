package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search paging is the difference between "there is more" and "we are looping".
 * These cases are the ones that produced duplicates or an endless spinner when
 * the logic lived inline in the screen.
 */
class SearchPagingTest {

    private fun item(id: Int, type: String = "movie", title: String = "Title $id") =
        MediaItemDto(id = id, mediaType = type, title = title, name = title)

    @Test
    fun `a page of new titles is appended`() {
        val existing = listOf(item(1), item(2))
        val page = mergeSearchPage(existing, listOf(item(3), item(4)), serverHasMore = true)

        assertEquals(listOf(1, 2, 3, 4), page.items.map { it.id })
        assertTrue(page.hasMore)
    }

    @Test
    fun `titles already on screen are not duplicated`() {
        val existing = listOf(item(1), item(2))
        val page = mergeSearchPage(existing, listOf(item(2), item(3)), serverHasMore = true)

        assertEquals(listOf(1, 2, 3), page.items.map { it.id })
        assertTrue(page.hasMore)
    }

    @Test
    fun `a film and a series with the same id are different titles`() {
        val existing = listOf(item(7, "movie"))
        val page = mergeSearchPage(existing, listOf(item(7, "tv")), serverHasMore = true)

        assertEquals(2, page.items.size)
        assertTrue(page.hasMore)
    }

    @Test
    fun `a page that adds nothing ends paging`() {
        val existing = listOf(item(1), item(2))
        val page = mergeSearchPage(existing, listOf(item(1), item(2)), serverHasMore = true)

        assertEquals(listOf(1, 2), page.items.map { it.id })
        assertFalse("a page with no new titles must stop paging", page.hasMore)
    }

    @Test
    fun `the server saying there is no more wins`() {
        val page = mergeSearchPage(emptyList(), listOf(item(1)), serverHasMore = false)
        assertEquals(1, page.items.size)
        assertFalse(page.hasMore)
    }

    @Test
    fun `an empty page adds nothing and stops`() {
        val existing = listOf(item(1))
        val page = mergeSearchPage(existing, emptyList(), serverHasMore = true)
        assertEquals(listOf(1), page.items.map { it.id })
        assertFalse(page.hasMore)
    }
}
