package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.core.GenreDto
import local.mediahub.tv.core.MediaDetailsDto
import local.mediahub.tv.core.MediaItemDto

/**
 * The hover card is filled from two sources: the thin discovery row and the
 * detail endpoint. The rules that matter are "never lose data the row already
 * had" and "fill every gap the row left behind", because a card that flickers
 * to a blank synopsis is worse than one that never had it.
 */
class HoverDetailsTest {

    @Test
    fun `home genres are available before hover details arrive`() {
        val item = MediaItemDto(mediaType = "tv", genreIds = listOf(-1, 10759, 18, 16))
        assertEquals(listOf("Action & Adventure", "Drama"), item.homeGenreNames())
    }

    @Test
    fun `home genres prefer supplied names and ignore blanks and duplicates`() {
        val item = MediaItemDto(
            genreIds = listOf(28),
            genres = listOf(GenreDto(name = ""), GenreDto(name = "Drama"), GenreDto(name = "Drama"))
        )
        assertEquals(listOf("Drama"), item.homeGenreNames())
        assertEquals(emptyList<String>(), MediaItemDto().homeGenreNames())
    }

    private val thin = MediaItemDto(
        id = 176,
        tmdbId = 176,
        mediaType = "movie",
        title = "Saw",
        posterPath = "/poster.jpg",
        releaseDate = "2004-10-29"
    )

    private val details = MediaDetailsDto(
        id = 176,
        title = "Saw (details)",
        overview = "Two men wake up chained in a bathroom.",
        posterPath = "/detail-poster.jpg",
        backdropPath = "/backdrop.jpg",
        releaseDate = "2004-10-29",
        runtime = 103,
        genres = listOf(GenreDto(27, "Horror"), GenreDto(53, "Thriller")),
        voteAverage = 7.4,
        voteCount = 4100,
        numberOfSeasons = 0,
        numberOfEpisodes = 0,
        status = "Released"
    )

    @Test
    fun `a thin row item gains the detail fields`() {
        val merged = thin.withDetails(details)

        assertEquals("Two men wake up chained in a bathroom.", merged.overview)
        assertEquals(listOf("Horror", "Thriller"), merged.genres.map { it.name })
        assertEquals(103, merged.runtime)
        assertEquals(7.4, merged.voteAverage, 0.001)
        assertEquals(4100, merged.voteCount)
        assertEquals("/backdrop.jpg", merged.backdropPath)
    }

    @Test
    fun `row values win over the detail copy`() {
        val merged = thin.withDetails(details)

        // The row's own title and artwork are what the user just looked at; a
        // stale or localised detail title must not replace them.
        assertEquals("Saw", merged.title)
        assertEquals("/poster.jpg", merged.posterPath)
        assertEquals("2004-10-29", merged.releaseDate)
    }

    @Test
    fun `a rich row item is left untouched`() {
        val rich = thin.copy(
            overview = "Already here.",
            genres = listOf(GenreDto(1, "Drama")),
            runtime = 95,
            voteAverage = 8.1,
            backdropPath = "/row-backdrop.jpg"
        )

        val merged = rich.withDetails(details)

        assertEquals("Already here.", merged.overview)
        assertEquals(listOf("Drama"), merged.genres.map { it.name })
        assertEquals(95, merged.runtime)
        assertEquals(8.1, merged.voteAverage, 0.001)
        assertEquals("/row-backdrop.jpg", merged.backdropPath)
        assertEquals("Saw", merged.title)
    }

    @Test
    fun `the certificate is taken from the title endpoint`() {
        val merged = thin.withDetails(details, rated = "R")
        assertEquals("R", merged.contentRating)
    }

    @Test
    fun `a certificate the row already had is not overwritten`() {
        val merged = thin.copy(contentRating = "15").withDetails(details, rated = "R")
        assertEquals("15", merged.contentRating)
    }

    @Test
    fun `a series gains season and episode counts`() {
        val series = MediaItemDto(tmdbId = 9, mediaType = "tv", name = "Dark")
        val merged = series.withDetails(
            MediaDetailsDto(
                name = "Dark",
                numberOfSeasons = 3,
                numberOfEpisodes = 26,
                episodeRunTime = listOf(55)
            )
        )

        assertEquals(3, merged.numberOfSeasons)
        assertEquals(26, merged.numberOfEpisodes)
        // Films use runtime, series use the per-episode runtime as a fallback.
        assertEquals(55, merged.runtime)
        assertEquals("Dark", merged.resolvedTitle)
    }

    @Test
    fun `missing backdrop stays null`() {
        val merged = thin.withDetails(MediaDetailsDto(overview = "x"))
        assertNull(merged.backdropPath)
    }

    @Test
    fun `a bare row item has nothing to show`() {
        assertFalse(thin.hasHoverDetails())
        assertTrue(thin.withDetails(details, rated = "R").hasHoverDetails())
    }

    @Test
    fun `a rich row item still needs the certificate`() {
        // The discovery rows carry synopsis, genres and a score, but never a
        // certificate or a season count, so one fetch is still wanted.
        val rich = thin.copy(
            overview = "Present.",
            genres = listOf(GenreDto(1, "Drama")),
            runtime = 95
        )
        assertFalse(rich.hasHoverDetails())
    }

    @Test
    fun `a fully populated item needs no fetch`() {
        assertTrue(
            thin.copy(
                overview = "Present.",
                genres = listOf(GenreDto(1, "Drama")),
                runtime = 95,
                contentRating = "R"
            ).hasHoverDetails()
        )
    }

    @Test
    fun `an episode in progress shows the season and episode`() {
        val episode = thin.copy(
            mediaType = "tv",
            seasonNumber = 2,
            episodeNumber = 4,
            numberOfSeasons = 5,
            runtime = 47
        )
        assertEquals("S2:E4", hoverLength(episode))
    }

    @Test
    fun `a series without an episode shows its season count`() {
        val series = thin.copy(mediaType = "tv", numberOfSeasons = 5)
        assertEquals("5 Seasons", hoverLength(series))
    }

    @Test
    fun `a film shows its runtime`() {
        assertEquals("1h 43m", hoverLength(thin.copy(runtime = 103)))
        assertEquals("47m", hoverLength(thin.copy(runtime = 47)))
        assertEquals("2h", hoverLength(thin.copy(runtime = 120)))
    }

    @Test
    fun `a title with no length shows nothing`() {
        assertNull(hoverLength(thin))
    }

    @Test
    fun `minutes left is rounded up and never zero`() {
        assertEquals("5m left", minutesLeft(thin.copy(totalDurationSec = 300.0, currentTimeSec = 0.0)))
        assertEquals("1m left", minutesLeft(thin.copy(totalDurationSec = 10.0, currentTimeSec = 9.5)))
    }
}
