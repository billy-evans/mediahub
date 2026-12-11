package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.core.MediaItemDto
import local.mediahub.tv.core.ProgressDto
import local.mediahub.tv.core.ProgressResolveDto
import local.mediahub.tv.core.SeasonDto

class DetailPolicyTest {

    @Test
    fun `tv title with no progress never returns season 0 or episode 0`() {
        val target = resolveDetailPlayTarget(
            mediaType = "tv",
            routeSeason = 0,
            routeEpisode = 0,
            seasons = listOf(
                SeasonDto(seasonNumber = 0, episodeCount = 2),
                SeasonDto(seasonNumber = 1, episodeCount = 9)
            ),
            resolvedProgress = null,
            episodeProgress = emptyMap()
        )
        assertEquals(1, target.season)
        assertEquals(1, target.episode)
        assertFalse(target.canResume)
        assertEquals("Play S1 E1", formatDetailPlayLabel(target, "tv", resolving = false))
    }

    @Test
    fun `tv title picks most recent in-progress episode even when opened from browse`() {
        val target = resolveDetailPlayTarget(
            mediaType = "tv",
            routeSeason = 1,
            routeEpisode = 1,
            seasons = listOf(
                SeasonDto(seasonNumber = 1, episodeCount = 9),
                SeasonDto(seasonNumber = 2, episodeCount = 9)
            ),
            resolvedProgress = null,
            episodeProgress = mapOf(
                (1 to 1) to ProgressDto(
                    seasonNumber = 1,
                    episodeNumber = 1,
                    currentTimeSec = 2400.0,
                    totalDurationSec = 2400.0,
                    updatedAt = "2026-12-01T10:00:00Z"
                ),
                (2 to 4) to ProgressDto(
                    seasonNumber = 2,
                    episodeNumber = 4,
                    currentTimeSec = 600.0,
                    totalDurationSec = 1800.0,
                    updatedAt = "2026-12-09T20:00:00Z"
                )
            )
        )
        assertEquals(2, target.season)
        assertEquals(4, target.episode)
        assertTrue(target.canResume)
        assertEquals(20, target.remainingMinutes)
        assertEquals(
            "Resume S2 E4 · 20m left",
            formatDetailPlayLabel(target, "tv", resolving = false)
        )
    }

    @Test
    fun `tv title advances to next episode when latest watched is finished`() {
        val target = resolveDetailPlayTarget(
            mediaType = "tv",
            routeSeason = 1,
            routeEpisode = 1,
            seasons = listOf(
                SeasonDto(seasonNumber = 1, episodeCount = 9),
                SeasonDto(seasonNumber = 2, episodeCount = 9)
            ),
            resolvedProgress = null,
            episodeProgress = mapOf(
                (1 to 9) to ProgressDto(
                    seasonNumber = 1,
                    episodeNumber = 9,
                    currentTimeSec = 2350.0,
                    totalDurationSec = 2400.0,
                    updatedAt = "2026-12-10T10:00:00Z"
                )
            )
        )
        assertEquals(2, target.season)
        assertEquals(1, target.episode)
        assertFalse(target.canResume)
        assertTrue(target.isNextEpisode)
        assertEquals("Play Next S2 E1", formatDetailPlayLabel(target, "tv", resolving = false))
    }

    @Test
    fun `movie title obeys resume policy and computes remaining time`() {
        val active = resolveDetailPlayTarget(
            mediaType = "movie",
            routeSeason = 0,
            routeEpisode = 0,
            seasons = emptyList(),
            resolvedProgress = ProgressResolveDto(
                mediaType = "movie",
                currentTimeSec = 1500.0,
                totalDurationSec = 5400.0
            ),
            episodeProgress = emptyMap()
        )
        assertTrue(active.canResume)
        assertEquals(65, active.remainingMinutes)
        assertEquals("Resume · 65m left", formatDetailPlayLabel(active, "movie", resolving = false))

        val staleEnd = resolveDetailPlayTarget(
            mediaType = "movie",
            routeSeason = 0,
            routeEpisode = 0,
            seasons = emptyList(),
            resolvedProgress = ProgressResolveDto(
                mediaType = "movie",
                currentTimeSec = 5398.0,
                totalDurationSec = 5400.0
            ),
            episodeProgress = emptyMap()
        )
        assertFalse(staleEnd.canResume)
        assertEquals("Play", formatDetailPlayLabel(staleEnd, "movie", resolving = false))
    }

    @Test
    fun `collection parts sort chronologically with undated items last`() {
        val sorted = sortCollectionChronologically(
            listOf(
                MediaItemDto(id = 3, title = "Dune: Messiah", releaseDate = ""),
                MediaItemDto(id = 2, title = "Dune: Part Two", releaseDate = "2024-02-27"),
                MediaItemDto(id = 1, title = "Dune", releaseDate = "2021-09-15")
            )
        )
        assertEquals(listOf(1, 2, 3), sorted.map { it.id })
    }

    @Test
    fun `extractLocalFormatBadges caps at three relevant tags`() {
        val badges = extractLocalFormatBadges("Dune.Part.Two.2024.2160p.UHD.BluRay.REMUX.HEVC.DV.TrueHD.7.1.Atmos")
        assertEquals(listOf("4K", "DV", "Atmos"), badges)

        val hdrBadges = extractLocalFormatBadges("Film.1080p.HDR.WEB-DL")
        assertEquals(listOf("HDR"), hdrBadges)
    }
}
