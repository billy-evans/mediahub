package local.mediahub.watchtower.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import local.mediahub.watchtower.BuildConfig

/**
 * The public fallback must only apply to the production profile: the Funnel URL
 * proxies to production :3000, so using it for a staging profile would silently
 * send staging traffic to production.
 */
class EndpointsTest {

    private val funnel = BuildConfig.FUNNEL_URL

    @Test
    fun `production LAN profile gets the funnel as fallback`() {
        if (funnel.isBlank()) assertNull(fallbackFor("http://192.168.1.100:3000", "production")) else assertEquals(funnel, fallbackFor("http://192.168.1.100:3000", "production"))
    }

    @Test
    fun `staging profile gets no fallback`() {
        assertNull(fallbackFor("http://192.168.1.100:3001", "staging"))
    }

    @Test
    fun `already on the funnel gets no fallback`() {
        assertNull(fallbackFor(funnel, "production"))
        assertNull(fallbackFor("$funnel/", "production"))
    }

    @Test
    fun `trailing slash on the primary is tolerated`() {
        if (funnel.isBlank()) assertNull(fallbackFor("http://192.168.1.100:3000/", "production")) else assertEquals(funnel, fallbackFor("http://192.168.1.100:3000/", "production"))
    }
}
