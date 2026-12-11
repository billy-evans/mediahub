package local.mediahub.tv.intro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import local.mediahub.tv.core.IntroManifestEntryDto
import local.mediahub.tv.core.IntroTrackDto
import kotlin.random.Random

/**
 * The playlist decides what you hear and see on every launch, and it must never
 * leave the app with nothing. These tests pin the fallback chain:
 * playlist row -> folder rotation -> bundled sting.
 */
class IntroPlaylistTest {

    private fun track(name: String) = IntroTrackDto(
        name = name,
        size = 1000,
        mtimeMs = 1,
        durationMs = 2600
    )

    private val tracks = listOf(
        track("converted/chime-a.wav"),
        track("converted/chime-b.wav"),
        track("converted/rise.wav")
    )

    private fun row(file: String, weight: Int = 1, enabled: Boolean = true) =
        IntroManifestEntryDto(file = file, weight = weight, enabled = enabled)

    @Test
    fun `a row matches a full path`() {
        assertNotNull(IntroPlaylist.match("converted/chime-a.wav", tracks))
    }

    @Test
    fun `a row matches a bare filename`() {
        // What a person types in the editor, without the converted/ prefix.
        val match = IntroPlaylist.match("chime-b.wav", tracks)
        assertEquals("converted/chime-b.wav", match?.name)
    }

    @Test
    fun `matching ignores case`() {
        assertEquals("converted/chime-a.wav", IntroPlaylist.match("CHIME-A.WAV", tracks)?.name)
    }

    @Test
    fun `an empty or unknown file matches nothing`() {
        assertNull(IntroPlaylist.match("", tracks))
        assertNull(IntroPlaylist.match("missing.wav", tracks))
    }

    @Test
    fun `rows pointing at missing files are skipped`() {
        val entries = listOf(row("gone.wav"), row("chime-a.wav"))
        val usable = IntroPlaylist.usable(entries, tracks)
        assertEquals(1, usable.size)
        assertEquals("converted/chime-a.wav", usable.first().track.name)
    }

    @Test
    fun `disabled rows and zero weights are skipped`() {
        val entries = listOf(
            row("chime-a.wav", enabled = false),
            row("chime-b.wav", weight = 0),
            row("rise.wav", weight = 3)
        )
        val usable = IntroPlaylist.usable(entries, tracks)
        assertEquals(listOf("converted/rise.wav"), usable.map { it.track.name })
    }

    @Test
    fun `an empty playlist means rotate the folder`() {
        // Null is the signal the caller uses to fall back to folder rotation.
        assertNull(IntroPlaylist.choose(emptyList(), tracks, Random(1)))
    }

    @Test
    fun `a playlist with nothing usable means rotate the folder`() {
        assertNull(IntroPlaylist.choose(listOf(row("gone.wav")), tracks, Random(1)))
    }

    @Test
    fun `a single usable row always wins`() {
        repeat(20) { seed ->
            val choice = IntroPlaylist.choose(listOf(row("rise.wav")), tracks, Random(seed))
            assertEquals("converted/rise.wav", choice?.track?.name)
        }
    }

    @Test
    fun `weights decide how often a row plays`() {
        val entries = listOf(
            row("chime-a.wav", weight = 3),
            row("chime-b.wav", weight = 1)
        )
        var a = 0
        var b = 0
        repeat(400) { seed ->
            when (IntroPlaylist.choose(entries, tracks, Random(seed))?.track?.name) {
                "converted/chime-a.wav" -> a++
                "converted/chime-b.wav" -> b++
            }
        }
        assertEquals(400, a + b)
        assertTrue("weight 3 should beat weight 1 (a=$a b=$b)", a > b * 2)
    }

    @Test
    fun `a row's visuals override the app's choice`() {
        val entry = IntroManifestEntryDto(file = "rise.wav", visuals = "just-mark")
        val spec = IntroPlaylist.specFor(entry, IntroCatalogue.Clean)
        assertEquals(IntroCatalogue.Mark.id, spec.id)
    }

    @Test
    fun `a row without visuals keeps the app's choice`() {
        val entry = IntroManifestEntryDto(file = "rise.wav")
        val spec = IntroPlaylist.specFor(entry, IntroCatalogue.Clean)
        assertEquals(IntroCatalogue.Clean.id, spec.id)
    }

    @Test
    fun `overrides change only what they name`() {
        val entry = IntroManifestEntryDto(
            file = "rise.wav",
            accent = "#4FC3F7",
            ringCount = 5,
            showStreaks = false
        )
        val spec = IntroPlaylist.specFor(entry, IntroCatalogue.Classic)
        assertEquals("#4FC3F7", spec.visuals.accent)
        assertEquals(5, spec.visuals.ringCount)
        assertTrue(!spec.visuals.showStreaks)
        // Everything else stays exactly as the base spec had it.
        assertEquals(IntroCatalogue.Classic.visuals.wordmark, spec.visuals.wordmark)
        assertEquals(IntroCatalogue.Classic.visuals.streakCount, spec.visuals.streakCount)
        assertTrue(spec.visuals.showBurst)
    }

    @Test
    fun `a playlist row can set its own volume`() {
        val entry = IntroManifestEntryDto(file = "rise.wav", volume = 0.4f)
        val spec = IntroCatalogue.Classic
        assertEquals(0.4f, IntroPlaylist.volumeFor(entry, spec), 0.0001f)
    }

    @Test
    fun `an unset volume falls back to the spec`() {
        assertEquals(
            IntroCatalogue.Classic.audio.volume,
            IntroPlaylist.volumeFor(null, IntroCatalogue.Classic),
            0.0001f
        )
    }

    @Test
    fun `artwork and sound-reactive overrides reach the spec`() {
        val entry = IntroManifestEntryDto(
            file = "rise.wav",
            artAsset = "intros/art/nebula.png",
            artOpacity = 0.6f,
            pulseToSound = true,
            backdrop = "#101820",
            highlight = "#FFD166",
            wordmark = "PRIME"
        )
        val spec = IntroPlaylist.specFor(entry, IntroCatalogue.Classic)
        assertEquals("intros/art/nebula.png", spec.visuals.artAsset)
        assertEquals(0.6f, spec.visuals.artOpacity, 0.0001f)
        assertTrue(spec.visuals.pulseToSound)
        assertEquals("#101820", spec.visuals.backdrop)
        assertEquals("#FFD166", spec.visuals.highlight)
        assertEquals("PRIME", spec.visuals.wordmark)
    }

    @Test
    fun `timing overrides reach the spec and leave the rest alone`() {
        val entry = IntroManifestEntryDto(
            file = "rise.wav",
            leadMs = 200,
            tailMs = 300,
            exitMs = 150,
            fullBuildMs = 1800f,
            bundledTrackMs = 2000,
            minTrackMs = 120
        )
        val spec = IntroPlaylist.specFor(entry, IntroCatalogue.Classic)
        assertEquals(200, spec.timing.leadMs)
        assertEquals(300, spec.timing.tailMs)
        assertEquals(150, spec.timing.exitMs)
        assertEquals(1800f, spec.timing.fullBuildMs, 0.0001f)
        assertEquals(2000, spec.timing.bundledTrackMs)
        assertEquals(120, spec.timing.minTrackMs)
    }

    @Test
    fun `unset timing overrides keep the base pacing`() {
        val spec = IntroPlaylist.specFor(
            IntroManifestEntryDto(file = "rise.wav"),
            IntroCatalogue.Classic
        )
        assertEquals(IntroCatalogue.Classic.timing, spec.timing)
    }
}