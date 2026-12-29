package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun parseServerManifestExtractsTvChannelAndChecksum() {
        val raw = """
            {
              "ok": true,
              "channels": {
                "tv": {
                  "available": true,
                  "versionName": "1.5.0",
                  "buildCode": 155,
                  "notes": "1-Click OTA Update",
                  "sha256": "ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789",
                  "sizeBytes": 50000000,
                  "downloadPath": "/api/updates/download/tv"
                }
              }
            }
        """.trimIndent()
        val info = AppUpdater.parseServerManifest(raw, "https://direct.mediahub.example/")
        assertNotNull(info)
        assertEquals("1.5.0", info!!.versionName)
        assertEquals(155, info.buildCode)
        assertEquals("https://direct.mediahub.example/api/updates/download/tv", info.downloadUrl)
        assertEquals("abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789", info.sha256)
        assertTrue(AppUpdater.isNewer(info, 150))
        assertFalse(AppUpdater.isNewer(info, 155))
    }

    @Test
    fun parseServerManifestReturnsNullWhenUnavailable() {
        val raw = """{"ok":true,"channels":{"tv":{"available":false,"buildCode":0}}}"""
        assertNull(AppUpdater.parseServerManifest(raw, "https://example.com"))
    }

    @Test
    fun parseGitHubReleaseFindsTvApkAssetAndBuildNumber() {
        val raw = """
            {
              "tag_name": "v1.5.0",
              "body": "### Native Android TV App (Build 152)\n- Added 1-click OTA updates",
              "assets": [
                { "name": "mediahub-tv-v1.5.0.apk", "size": 49000000, "browser_download_url": "https://github.com/org/repo/releases/download/v1.5.0/mediahub-tv-v1.5.0.apk" }
              ]
            }
        """.trimIndent()
        val info = AppUpdater.parseGitHubRelease(raw)
        assertNotNull(info)
        assertEquals("1.5.0", info!!.versionName)
        assertEquals(152, info.buildCode)
        assertEquals("github", info.source)
    }

    @Test
    fun sha256HexMatchesKnownVector() {
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            AppUpdater.sha256Hex("hello".toByteArray())
        )
    }
}
