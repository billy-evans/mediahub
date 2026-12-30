package local.mediahub.tv.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test
import local.mediahub.tv.core.DownloadMetaDto
import local.mediahub.tv.core.DownloadTechSpecsDto
import local.mediahub.tv.core.MediaItemDto

class DownloadsFilterTest {

    private fun sampleItem(
        id: Int,
        title: String,
        width: Int = 0,
        height: Int = 0,
        resolutionLabel: String = "",
        isPermanent: Boolean = false,
        withMeta: Boolean = true
    ): MediaItemDto = MediaItemDto(
        id = id,
        tmdbId = id,
        title = title,
        downloadMeta = if (withMeta) {
            DownloadMetaDto(
                infoHash = "hash-$id",
                isPermanent = isPermanent,
                specs = if (width > 0 || height > 0 || resolutionLabel.isNotBlank()) {
                    DownloadTechSpecsDto(
                        width = width,
                        height = height,
                        resolutionLabel = resolutionLabel
                    )
                } else {
                    null
                }
            )
        } else {
            null
        }
    )

    private val items = listOf(
        sampleItem(1, "Dune 4K Pinned", width = 3840, height = 2160, isPermanent = true),
        sampleItem(2, "Blade Runner Scope 4K", width = 3840, height = 1600, isPermanent = false),
        sampleItem(3, "Labelled 4K", resolutionLabel = "4K UHD", isPermanent = false),
        sampleItem(4, "Arrival 1080p Pinned", width = 1920, height = 1080, isPermanent = true),
        sampleItem(5, "Interstellar Scope 1080p", width = 1920, height = 800, isPermanent = false),
        sampleItem(6, "Classic 720p", width = 1280, height = 720, isPermanent = false),
        sampleItem(7, "No Meta Title", withMeta = false)
    )

    @Test
    fun `All returns every item unchanged`() {
        val result = items.filteredFor(DownloadsFilter.All)
        assertEquals(items.map { it.id }, result.map { it.id })
    }

    @Test
    fun `Uhd4k matches 2160p, 3840w cinemascope, and 4K-labelled items`() {
        val result = items.filteredFor(DownloadsFilter.Uhd4k)
        assertEquals(listOf(1, 2, 3), result.map { it.id })
    }

    @Test
    fun `Hd1080 matches 1080p and 1920w cinemascope while excluding 4K`() {
        val result = items.filteredFor(DownloadsFilter.Hd1080)
        assertEquals(listOf(4, 5), result.map { it.id })
    }

    @Test
    fun `Pinned returns only permanent downloads`() {
        val result = items.filteredFor(DownloadsFilter.Pinned)
        assertEquals(listOf(1, 4), result.map { it.id })
    }

    @Test
    fun `Unpinned returns non-permanent downloads including items without metadata`() {
        val result = items.filteredFor(DownloadsFilter.Unpinned)
        assertEquals(listOf(2, 3, 5, 6, 7), result.map { it.id })
    }
}
