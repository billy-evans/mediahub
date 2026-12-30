package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.core.SharedQueueItemDto

class SharedQueueShelfPolicyTest {

    @Test
    fun `empty queue suppresses shelf`() {
        assertFalse(SharedQueueShelfPolicy.shouldShowShelf(emptyList()))
        assertTrue(SharedQueueShelfPolicy.toShelfEntries(emptyList()).isEmpty())
    }

    @Test
    fun `malformed items are filtered and suppress shelf when none valid`() {
        val invalid = listOf(
            SharedQueueItemDto(id = "", tmdbId = 603, mediaType = "movie", title = "No Id"),
            SharedQueueItemDto(id = "q-1", tmdbId = 0, mediaType = "movie", title = "Zero TMDB"),
            SharedQueueItemDto(id = "q-2", tmdbId = 603, mediaType = "movie", title = "   ")
        )

        assertFalse(SharedQueueShelfPolicy.shouldShowShelf(invalid))
        assertTrue(SharedQueueShelfPolicy.visibleItems(invalid).isEmpty())
    }

    @Test
    fun `valid items map badges and preserve queue order`() {
        val items = listOf(
            SharedQueueItemDto(id = "q-1", tmdbId = 1396, mediaType = "tv", title = "Breaking Bad", season = 1, episode = 2),
            SharedQueueItemDto(id = "q-2", tmdbId = 603, mediaType = "movie", title = "The Matrix"),
            SharedQueueItemDto(id = "q-3", tmdbId = 1399, mediaType = "tv", title = "Game of Thrones")
        )

        assertTrue(SharedQueueShelfPolicy.shouldShowShelf(items))
        val entries = SharedQueueShelfPolicy.toShelfEntries(items)
        assertEquals(3, entries.size)
        assertEquals("S01E02", entries[0].badge)
        assertEquals("Breaking Bad", entries[0].title)
        assertEquals("Movie", entries[1].badge)
        assertEquals("The Matrix", entries[1].title)
        assertEquals("TV", entries[2].badge)
        assertEquals("Game of Thrones", entries[2].title)
    }
}
