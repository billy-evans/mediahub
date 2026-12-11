package local.mediahub.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The player's failure copy. The server answers a TV episode it cannot serve
 * with a 404, and that deserves a sentence a viewer understands — not an
 * ExoPlayer error code. A film, a non-404 failure, or a missing code name all
 * keep the generic line.
 */
class StreamErrorCopyTest {

    @Test
    fun `a 404 on a TV episode names the episode as unavailable`() {
        assertEquals(
            "This episode isn't available in any source.",
            streamErrorMessage(404, true, "ERROR_CODE_IO_BAD_HTTP_STATUS")
        )
    }

    @Test
    fun `a 404 on a film stays generic`() {
        assertEquals(
            "This file could not be played. ERROR_CODE_IO_BAD_HTTP_STATUS",
            streamErrorMessage(404, false, "ERROR_CODE_IO_BAD_HTTP_STATUS")
        )
    }

    @Test
    fun `a non-404 failure on a TV episode stays generic`() {
        assertEquals("This file could not be played. X", streamErrorMessage(500, true, "X"))
    }

    @Test
    fun `an unknown status with a code name stays generic`() {
        assertEquals("This file could not be played. Y", streamErrorMessage(null, true, "Y"))
    }

    @Test
    fun `a missing code name drops the suffix`() {
        assertEquals("This file could not be played.", streamErrorMessage(null, true, null))
    }
}
