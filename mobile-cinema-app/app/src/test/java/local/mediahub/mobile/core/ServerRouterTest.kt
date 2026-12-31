package local.mediahub.mobile.core

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ServerRouterTest {

    private lateinit var primaryServer: MockWebServer
    private lateinit var fallbackServer: MockWebServer

    @Before
    fun setUp() {
        primaryServer = MockWebServer().apply { start() }
        fallbackServer = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        primaryServer.shutdown()
        fallbackServer.shutdown()
    }

    @Test
    fun `resolveBestRoute prefers healthy primary over fallback`() = runTest {
        primaryServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"dbOk":true}"""))

        val pUrl = primaryServer.url("/").toString().trimEnd('/')
        val fUrl = fallbackServer.url("/").toString().trimEnd('/')
        val resolved = ServerRouter.resolveBestRoute(pUrl, fUrl)

        assertNotNull(resolved)
        assertEquals(pUrl, resolved!!.activeUrl)
        assertEquals("Primary", resolved.routeName)
        assertNotNull(resolved.rttMs)
        assertEquals(0, fallbackServer.requestCount)
    }

    @Test
    fun `resolveBestRoute fails over to fallback when primary is unreachable`() = runTest {
        fallbackServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val fUrl = fallbackServer.url("/").toString().trimEnd('/')
        val resolved = ServerRouter.resolveBestRoute("http://127.0.0.1:1", fUrl)

        assertNotNull(resolved)
        assertEquals(fUrl, resolved!!.activeUrl)
        assertEquals("Fallback", resolved.routeName)
        assertNotNull(resolved.rttMs)
    }

    @Test
    fun `probeServer falls back to updates manifest on 404 health`() = runTest {
        primaryServer.enqueue(MockResponse().setResponseCode(404))
        primaryServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val res = ServerRouter.probeServer(primaryServer.url("/").toString().trimEnd('/'))

        assertTrue(res.online)
        assertEquals("/health", primaryServer.takeRequest().path)
        assertEquals("/api/updates/manifest", primaryServer.takeRequest().path)
    }

    @Test
    fun `blank urls return null route and not configured`() = runTest {
        assertNull(ServerRouter.resolveBestRoute("", "  "))
        val probe = ServerRouter.probeServer("")
        assertFalse(probe.online)
        assertEquals("Not configured", probe.detail)
    }
}
