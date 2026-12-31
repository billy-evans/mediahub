package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.BuildConfig
import java.io.File

class TvPlayPreflightTest {

    @Test
    fun mainManifestHasNoRequestInstallPackagesAndKeepsFileProvider() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        )
        val manifest = candidates.firstOrNull { it.exists() }
        assertNotNull("Could not locate main AndroidManifest.xml", manifest)
        val xml = manifest!!.readText()
        assertFalse(
            "Main AndroidManifest.xml must NOT declare REQUEST_INSTALL_PACKAGES (keep in src/direct only)",
            xml.contains("REQUEST_INSTALL_PACKAGES")
        )
        assertTrue(
            "Main AndroidManifest.xml must retain FileProvider for TV Home Channel logos",
            xml.contains("androidx.core.content.FileProvider")
        )
    }

    @Test
    fun directManifestDeclaresRequestInstallPackages() {
        val candidates = listOf(
            File("src/direct/AndroidManifest.xml"),
            File("app/src/direct/AndroidManifest.xml")
        )
        val manifest = candidates.firstOrNull { it.exists() }
        assertNotNull("Could not locate direct AndroidManifest.xml", manifest)
        val xml = manifest!!.readText()
        assertTrue(
            "Direct AndroidManifest.xml must declare REQUEST_INSTALL_PACKAGES for sideload OTA",
            xml.contains("android.permission.REQUEST_INSTALL_PACKAGES")
        )
    }

    @Test
    fun platformUpdaterMatchesDistributionFlavor() {
        if (BuildConfig.IS_PLAY_STORE) {
            assertFalse("playStore flavor must disable self-update", TvPlatformUpdater.isSelfUpdateSupported)
        } else {
            assertTrue("direct flavor must enable self-update", TvPlatformUpdater.isSelfUpdateSupported)
        }
    }

    @Test
    fun demoCatalogContainsValidOpenSourceMovies() {
        assertTrue("Demo catalog must contain at least 3 open-source films", TvDemoCatalog.titles.size >= 3)
        TvDemoCatalog.titles.forEach { demo ->
            assertTrue("Demo IDs must be negative to avoid TMDB collisions", demo.id < 0)
            assertTrue("Demo title must not be blank", demo.title.isNotBlank())
            assertTrue("Demo stream must be HTTPS MP4", demo.streamUrl.startsWith("https://") && demo.streamUrl.endsWith(".mp4"))
            assertEquals(demo.streamUrl, TvDemoCatalog.streamUrlFor(demo.id))
        }
        val rows = TvDemoCatalog.buildDemoRows()
        assertEquals(1, rows.size)
        assertEquals(TvDemoCatalog.titles.size, rows.first().items.size)
    }
}
