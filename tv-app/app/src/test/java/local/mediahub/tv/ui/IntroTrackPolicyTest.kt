package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.core.IntroTrackDto
import kotlin.random.Random

/**
 * Which intro track plays, and what happens when one cannot.
 *
 * The rules matter more than they look: a pinned name must never quietly turn
 * into a different track, and a folder of files the player chokes on must still
 * leave the launch audible, so the order of attempts is pinned here.
 */
class IntroTrackPolicyTest {

    private fun track(name: String, mtime: Long = 1) =
        IntroTrackDto(name = name, size = 100, mtimeMs = mtime, durationMs = 2000)

    private val folder = listOf(
        track("chime.wav"),
        track("converted/heavy-metal.wav"),
        track("converted/piano.mp3".substringBeforeLast('.'))
    )

    @Test
    fun `an empty choice shuffles the whole folder`() {
        val order = IntroTrackPolicy.order("", folder, Random(7))
        assertEquals(folder.size, order.size)
        assertEquals(folder.map { it.name }.sorted(), order.map { it.name }.sorted())
    }

    @Test
    fun `a pinned name plays that track and only that track`() {
        val order = IntroTrackPolicy.order("converted/heavy-metal.wav", folder, Random(7))
        assertEquals(listOf("converted/heavy-metal.wav"), order.map { it.name })
    }

    @Test
    fun `a pinned name may leave out the folder`() {
        val order = IntroTrackPolicy.order("heavy-metal.wav", folder, Random(7))
        assertEquals(listOf("converted/heavy-metal.wav"), order.map { it.name })
    }

    @Test
    fun `a pinned name ignores case`() {
        val order = IntroTrackPolicy.order("CHIME.WAV", folder, Random(7))
        assertEquals(listOf("chime.wav"), order.map { it.name })
    }

    @Test
    fun `a pinned name that matches nothing falls back to a random pick`() {
        val order = IntroTrackPolicy.order("does-not-exist.wav", folder, Random(7))
        assertEquals(folder.size, order.size)
    }

    @Test
    fun `the pinned name is found even with padding from the text file`() {
        assertEquals("chime.wav", IntroTrackPolicy.match("  chime.wav  ", folder)?.name)
    }

    @Test
    fun `blank and whitespace-only choices mean no pin`() {
        assertNull(IntroTrackPolicy.match("", folder))
        assertNull(IntroTrackPolicy.match("   ", folder))
        assertNull(IntroTrackPolicy.match("\n", folder))
    }

    @Test
    fun `a random order still covers every track`() {
        // Walking the order is the "try another file" path, so it has to reach
        // every track before it can give up and fall back to the sting.
        repeat(20) { seed ->
            val order = IntroTrackPolicy.order("", folder, Random(seed.toLong()))
            assertEquals(folder.map { it.name }.sorted(), order.map { it.name }.sorted())
        }
    }

    @Test
    fun `an empty folder has nothing to offer`() {
        assertTrue(IntroTrackPolicy.order("", emptyList(), Random(1)).isEmpty())
        assertTrue(IntroTrackPolicy.order("chime.wav", emptyList(), Random(1)).isEmpty())
    }

    @Test
    fun `every track in the folder is attempted before giving up`() {
        val order = IntroTrackPolicy.order("", folder, Random(3))
        var attempts = 0
        var played: String? = null
        // Stand in for the download-and-decode step: everything fails.
        for (track in order) {
            attempts++
            if (track.name.endsWith("nothing")) played = track.name
        }
        assertEquals(folder.size, attempts)
        assertNull(played)
    }
}
