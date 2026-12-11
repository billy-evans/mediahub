package local.mediahub.tv.intro

import org.junit.Assert.assertEquals
import org.junit.Test
import local.mediahub.tv.core.IntroManifestEntryDto

/**
 * Which sound a launch plays, and which visuals it draws.
 *
 * These two were once tied together, and that is the bug these tests exist for:
 * the server folder was only consulted when the *chosen visual* happened to ask
 * for it. Every visual except the classic one carries its own bundled sting, so
 * choosing any other visual silently ignored the audio picked in the editor and
 * played the sting instead.
 */
class IntroAudioChoiceTest {

    private val row = IntroManifestEntryDto(
        id = "chime-a",
        file = "converted/chime-a.wav",
        visuals = "just-mark"
    )

    @Test
    fun aPlaylistRowDecidesTheSoundEvenWhenTheVisualHasItsOwnSting() {
        val mark = IntroCatalogue.byId("just-mark")
        assertEquals(
            IntroAudioSource.ServerFolder,
            IntroPlaylist.audioSourceFor(row, mark)
        )
    }

    @Test
    fun aPlaylistRowDecidesTheSoundForEveryVisual() {
        IntroCatalogue.all.forEach { spec ->
            assertEquals(
                "row should win for ${spec.id}",
                IntroAudioSource.ServerFolder,
                IntroPlaylist.audioSourceFor(row, spec)
            )
        }
    }

    @Test
    fun withNoRowTheChosenVisualKeepsItsOwnSound() {
        // The classic intro rotates the server folder; the quieter ones keep the
        // bundled sting, exactly as their specs say.
        assertEquals(
            IntroAudioSource.ServerFolder,
            IntroPlaylist.audioSourceFor(null, IntroCatalogue.Classic)
        )
        assertEquals(
            IntroAudioSource.BundledSting,
            IntroPlaylist.audioSourceFor(null, IntroCatalogue.byId("just-mark"))
        )
    }

    @Test
    fun aRowThatNamesNoVisualKeepsTheStylePickedInSettings() {
        val bare = IntroManifestEntryDto(id = "chime-b", file = "converted/chime-b.wav")
        val chosen = IntroCatalogue.byId("clean-rings")

        // The editor calls this "(app choice)": the visuals come from Settings,
        // not from the catalogue's default.
        assertEquals("clean-rings", IntroPlaylist.specFor(bare, chosen).id)
    }

    @Test
    fun aRowThatNamesAVisualStillWins() {
        val chosen = IntroCatalogue.byId("clean-rings")
        assertEquals("just-mark", IntroPlaylist.specFor(row, chosen).id)
    }
}
