package local.mediahub.tv.core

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

class ServerProbeTest {

    private lateinit var server: MockWebServer
    private var baseUrl: String = ""

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        baseUrl = server.url("/").toString().trimEnd('/')
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `200 health returns online with rtt`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"dbOk":true}"""))

        val res = ServerProbe.probeServerHealth(baseUrl)
        val req = server.takeRequest()

        assertEquals("GET", req.method)
        assertEquals("/health", req.path)
        assertTrue(res.online)
        assertNotNull(res.rttMs)
        assertTrue(res.rttMs!! >= 0L)
        assertTrue(res.detail.startsWith("Online · "))
        assertTrue(ServerProbe.formatStatusLine("Primary", res).startsWith("Primary: Online · "))
    }

    @Test
    fun `404 health falls back to 200 updates manifest`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val res = ServerProbe.probeServerHealth(baseUrl)
        val req1 = server.takeRequest()
        val req2 = server.takeRequest()

        assertEquals("/health", req1.path)
        assertEquals("/api/updates/manifest", req2.path)
        assertTrue(res.online)
        assertNotNull(res.rttMs)
        assertTrue(res.detail.startsWith("Online · "))
    }

    @Test
    fun `unreachable server returns offline unreachable`() = runTest {
        val res = ServerProbe.probeServerHealth("http://127.0.0.1:1")

        assertFalse(res.online)
        assertNull(res.rttMs)
        assertEquals("Unreachable", res.detail)
        assertEquals("Fallback: Unreachable", ServerProbe.formatStatusLine("Fallback", res))
    }

    @Test
    fun `blank url returns not configured`() = runTest {
        val res = ServerProbe.probeServerHealth("   ")

        assertFalse(res.online)
        assertNull(res.rttMs)
        assertEquals("Not configured", res.detail)
        assertEquals("Fallback: Not configured", ServerProbe.formatStatusLine("Fallback", res))
    }

    @Test
    fun `500 health returns HTTP 500 without falling back`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        val res = ServerProbe.probeServerHealth(baseUrl)

        assertEquals(1, server.requestCount)
        assertFalse(res.online)
        assertNull(res.rttMs)
        assertEquals("HTTP 500", res.detail)
    }
}
