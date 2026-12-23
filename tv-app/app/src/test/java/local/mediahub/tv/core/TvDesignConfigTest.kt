package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.ui.components.SortOrder
import local.mediahub.tv.ui.components.sortedFor

class TvDesignConfigTest {

    @Test
    fun unconstrainedMetricsPreserveLargeValues() {
        val m = TvDesignMetricsDto(
            buttonScale = 3.25f,
            buttonPaddingH = 72f,
            buttonPaddingV = 36f,
            chipScale = 2.5f,
            cardScale = 2.8f,
            cardGap = 64f,
            cardCornerRadius = 48f,
            textScale = 2.4f,
            previewPanelRatio = 0.65f,
            sectionSpacing = 96f,
            screenPaddingH = 120f,
            headerHeightScale = 2.2f,
            gridColumns = 7
        )
        assertEquals(3.25f, m.safeButtonScale, 0.001f)
        assertEquals(72f, m.safeButtonPaddingH, 0.001f)
        assertEquals(36f, m.safeButtonPaddingV, 0.001f)
        assertEquals(2.5f, m.safeChipScale, 0.001f)
        assertEquals(2.8f, m.safeCardScale, 0.001f)
        assertEquals(64f, m.safeCardGap, 0.001f)
        assertEquals(48f, m.safeCardCornerRadius, 0.001f)
        assertEquals(2.4f, m.safeTextScale, 0.001f)
        assertEquals(0.65f, m.safePreviewPanelRatio, 0.001f)
        assertEquals(96f, m.safeSectionSpacing, 0.001f)
        assertEquals(120f, m.safeScreenPaddingH, 0.001f)
        assertEquals(2.2f, m.safeHeaderHeightScale, 0.001f)
        assertEquals(7, m.safeGridColumns)
    }

    @Test
    fun invalidAndNanMetricsFallbackSafelyWithoutCrashing() {
        val m = TvDesignMetricsDto(
            buttonScale = Float.NaN,
            buttonPaddingH = -10f,
            buttonPaddingV = Float.POSITIVE_INFINITY,
            chipScale = 0f,
            cardScale = -2f,
            cardGap = Float.NaN,
            cardCornerRadius = -5f,
            textScale = 0.01f,
            previewPanelRatio = Float.NaN,
            sectionSpacing = -1f,
            screenPaddingH = Float.NEGATIVE_INFINITY,
            headerHeightScale = -4f,
            gridColumns = -3
        )
        assertEquals(1.0f, m.safeButtonScale, 0.001f)
        assertEquals(18f, m.safeButtonPaddingH, 0.001f)
        assertEquals(10f, m.safeButtonPaddingV, 0.001f)
        assertEquals(1.0f, m.safeChipScale, 0.001f)
        assertEquals(1.0f, m.safeCardScale, 0.001f)
        assertEquals(14f, m.safeCardGap, 0.001f)
        assertEquals(10f, m.safeCardCornerRadius, 0.001f)
        assertEquals(1.0f, m.safeTextScale, 0.001f)
        assertEquals(0.42f, m.safePreviewPanelRatio, 0.001f)
        assertEquals(16f, m.safeSectionSpacing, 0.001f)
        assertEquals(40f, m.safeScreenPaddingH, 0.001f)
        assertEquals(1.0f, m.safeHeaderHeightScale, 0.001f)
        assertEquals(0, m.safeGridColumns)
    }

    @Test
    fun previewPanelRatioCoercesExtremeEndsToPreventZeroWidthSplit() {
        assertEquals(0.18f, TvDesignMetricsDto(previewPanelRatio = 0.01f).safePreviewPanelRatio, 0.001f)
        assertEquals(0.78f, TvDesignMetricsDto(previewPanelRatio = 0.99f).safePreviewPanelRatio, 0.001f)
    }

    @Test
    fun metricsForReturnsPerScreenOverrideWhenPresentAndGlobalOtherwise() {
        val global = TvDesignMetricsDto(buttonScale = 1.15f, cardGap = 20f)
        val searchOverride = TvDesignMetricsDto(buttonScale = 1.8f, previewPanelRatio = 0.55f)
        val cfg = TvDesignConfigDto(
            metrics = global,
            screenMetrics = mapOf("searchLayout" to searchOverride)
        )
        assertEquals(1.8f, cfg.metricsFor("searchLayout").safeButtonScale, 0.001f)
        assertEquals(0.55f, cfg.metricsFor("searchLayout").safePreviewPanelRatio, 0.001f)
        assertEquals(1.15f, cfg.metricsFor("homeLayout").safeButtonScale, 0.001f)
        assertEquals(20f, cfg.metricsFor("downloadsLayout").safeCardGap, 0.001f)
    }

    @Test
    fun tvDesignConfigDeserializesUnknownKeysGracefully() {
        val raw = """
            {
              "version": 2,
              "homeLayout": "cinema-shelf",
              "searchLayout": "search-full-dossier",
              "futureExperimentalLayout": "some-future-value",
              "metrics": { "buttonScale": 1.6, "gridColumns": 5 },
              "screenMetrics": {
                "downloadsLayout": { "cardScale": 1.4, "cardCornerRadius": 16 }
              }
            }
        """.trimIndent()
        val parsed = MediaHubJson.decodeFromString<TvDesignConfigDto>(raw)
        assertEquals("cinema-shelf", parsed.homeLayout)
        assertEquals("search-full-dossier", parsed.searchLayout)
        assertEquals(1.6f, parsed.metrics.safeButtonScale, 0.001f)
        assertEquals(5, parsed.metrics.safeGridColumns)
        assertEquals(1.4f, parsed.metricsFor("downloadsLayout").safeCardScale, 0.001f)
        assertEquals(16f, parsed.metricsFor("downloadsLayout").safeCardCornerRadius, 0.001f)
        assertTrue(parsed.downloadsLayout.isNotBlank())
    }

    @Test
    fun sortOrderLargestAndHighestResRankDownloadsAccurately() {
        val small4k = MediaItemDto(
            id = 1,
            title = "Small 4K",
            downloadMeta = DownloadMetaDto(
                totalSizeBytes = 8_000_000_000L,
                specs = DownloadTechSpecsDto(width = 3840, height = 2160)
            )
        )
        val huge1080 = MediaItemDto(
            id = 2,
            title = "Huge 1080p",
            downloadMeta = DownloadMetaDto(
                totalSizeBytes = 25_000_000_000L,
                specs = DownloadTechSpecsDto(width = 1920, height = 1080)
            )
        )
        val bySize = listOf(small4k, huge1080).sortedFor(SortOrder.Largest)
        assertEquals(2, bySize.first().id)

        val byRes = listOf(huge1080, small4k).sortedFor(SortOrder.HighestRes)
        assertEquals(1, byRes.first().id)
    }
}
