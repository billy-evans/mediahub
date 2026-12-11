package local.mediahub.tv.intro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The catalogue is what makes "the current intro stays the backup" true.
 * These tests pin the backup's identity and the fallback rules, because a
 * launch intro that cannot be drawn or heard is the one failure the app must
 * never have.
 */
class IntroCatalogueTest {

    @Test
    fun `the classic spark is the default and the fallback`() {
        assertEquals(IntroCatalogue.CLASSIC_ID, IntroCatalogue.default.id)
        assertEquals(IntroCatalogue.CLASSIC_ID, IntroCatalogue.byId(null).id)
        assertEquals(IntroCatalogue.CLASSIC_ID, IntroCatalogue.byId("").id)
        assertEquals(IntroCatalogue.CLASSIC_ID, IntroCatalogue.byId("nope").id)
    }

    @Test
    fun `a removed intro falls back instead of failing`() {
        // Simulates a spec deleted from the catalogue while a TV still has its id
        // stored in settings.
        val removed = "an-intro-that-was-deleted"
        assertFalse(IntroCatalogue.contains(removed))
        assertEquals(IntroCatalogue.CLASSIC_ID, IntroCatalogue.byId(removed).id)
    }

    @Test
    fun `ids are unique and every name is usable`() {
        val ids = IntroCatalogue.all.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        IntroCatalogue.all.forEach {
            assertTrue("id must not be blank", it.id.isNotBlank())
            assertTrue("name must not be blank", it.name.isNotBlank())
            assertTrue("description must not be blank", it.description.isNotBlank())
        }
    }

    @Test
    fun `the backup keeps the shipped visuals`() {
        val visuals = IntroCatalogue.Classic.visuals
        assertEquals("#E50914", visuals.accent)
        assertEquals("MEDIAHUB", visuals.wordmark)
        assertTrue("streaks are part of the shipped look", visuals.showStreaks)
        assertTrue("the burst is part of the shipped look", visuals.showBurst)
        assertTrue("rings are part of the shipped look", visuals.showRings)
        assertTrue("the mark must be drawn", visuals.showLogo)
        assertEquals(2, visuals.ringCount)
        assertEquals(16, visuals.streakCount)
        assertEquals(24, visuals.burstRays)
    }

    @Test
    fun `the backup keeps the server tracks with the ding as the fallback`() {
        val audio = IntroCatalogue.Classic.audio
        assertEquals(IntroAudioSource.ServerFolder, audio.source)
        assertEquals(IntroAudioSource.BundledSting, audio.fallback)
    }

    @Test
    fun `every built-in intro has a soundtrack or a deliberate silence`() {
        IntroCatalogue.all.forEach { spec ->
            assertNotNull("${spec.id} needs an audio source", spec.audio.source)
        }
    }

    @Test
    fun `the bundled variants do not depend on the server`() {
        listOf(IntroCatalogue.Clean, IntroCatalogue.Mark).forEach { spec ->
            assertEquals(spec.id, IntroAudioSource.BundledSting, spec.audio.source)
        }
    }

    @Test
    fun `the mark-only variant hides the layers it claims to hide`() {
        val visuals = IntroCatalogue.Mark.visuals
        assertFalse(visuals.showStreaks)
        assertFalse(visuals.showBurst)
        assertFalse(visuals.showRings)
        assertFalse(visuals.hasWordmark)
        assertTrue(visuals.showLogo)
    }
}