package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import local.mediahub.tv.core.SharedQueueItemDto

class UpNextPolicyTest {

    private val queuedMovie = SharedQueueItemDto(
        id = "q-movie-1",
        tmdbId = 603,
        mediaType = "movie",
        title = "The Matrix"
    )

    private val queuedShow = SharedQueueItemDto(
        id = "q-tv-1",
        tmdbId = 1396,
        mediaType = "tv",
        title = "Breaking Bad",
        season = 2,
        episode = 5
    )

    @Test
    fun `nextEpisode beats shared queue`() {
        val target = UpNextPolicy.resolve(
            nextEpisode = 1 to 3,
            sharedQueue = listOf(queuedMovie),
            currentTmdbId = 1396
        )

        assertEquals(UpNextTarget.NextEpisode(1, 3), target)
    }

    @Test
    fun `self item in shared queue is skipped`() {
        val target = UpNextPolicy.resolve(
            nextEpisode = null,
            sharedQueue = listOf(queuedMovie),
            currentTmdbId = 603
        )

        assertNull(target)
    }

    @Test
    fun `empty shared queue hides overlay`() {
        val target = UpNextPolicy.resolve(
            nextEpisode = null,
            sharedQueue = emptyList(),
            currentTmdbId = 603
        )

        assertNull(target)
    }

    @Test
    fun `valid queued item is surfaced when nextEpisode is null`() {
        val target = UpNextPolicy.resolve(
            nextEpisode = null,
            sharedQueue = listOf(queuedMovie, queuedShow),
            currentTmdbId = 999
        )

        assertEquals(UpNextTarget.SharedQueue(queuedMovie), target)
    }

    @Test
    fun `malformed queued item is ignored`() {
        val blankId = queuedMovie.copy(id = "  ")
        val blankTitle = queuedMovie.copy(title = "")
        val invalidTmdb = queuedMovie.copy(tmdbId = 0)

        assertNull(UpNextPolicy.resolve(null, listOf(blankId), 999))
        assertNull(UpNextPolicy.resolve(null, listOf(blankTitle), 999))
        assertNull(UpNextPolicy.resolve(null, listOf(invalidTmdb), 999))
    }

    @Test
    fun `quickPlaySeasonEpisode normalises movie and tv items`() {
        assertEquals(0 to 0, UpNextPolicy.quickPlaySeasonEpisode(queuedMovie))
        assertEquals(2 to 5, UpNextPolicy.quickPlaySeasonEpisode(queuedShow))
        assertEquals(1 to 1, UpNextPolicy.quickPlaySeasonEpisode(queuedShow.copy(season = null, episode = null)))
    }
}
