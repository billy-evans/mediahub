package local.mediahub.watchtower.data

import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * The failover must retry only when the primary is *unreachable* — a reachable
 * server that rejects a request (401/403/500) must not silently retarget the
 * app at the public Funnel, or an auth error would leak requests off-LAN.
 */
class ApiClientFailoverTest {

    private class FakeCookies : SessionCookies {
        override fun cookieJar(): CookieJar = CookieJar.NO_COOKIES
        override fun hasSession(): Boolean = true
        override fun clearCookies() {}
    }

    @Test
    fun `an unreachable primary falls over to the fallback and promotes it`() = runBlocking {
        val fb = MockWebServer()
        fb.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        fb.start()
        try {
            val api = ApiClient(FakeCookies())
            api.baseUrl = "http://127.0.0.1:1" // nothing listens here
            api.fallbackUrl = fb.url("/").toString().trimEnd('/')

            assertEquals("""{"ok":true}""", api.raw("GET", "/x", null))
            // The working base is promoted so later calls go straight there.
            assertEquals(fb.url("/").toString().trimEnd('/'), api.baseUrl)
            assertEquals("http://127.0.0.1:1", api.fallbackUrl)
        } finally {
            fb.shutdown()
        }
    }

    @Test
    fun `an HTTP error does not fail over`() = runBlocking {
        val primary = MockWebServer()
        primary.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))
        primary.start()
        val fb = MockWebServer()
        fb.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        fb.start()
        try {
            val api = ApiClient(FakeCookies())
            api.baseUrl = primary.url("/").toString().trimEnd('/')
            api.fallbackUrl = fb.url("/").toString().trimEnd('/')

            try {
                api.raw("GET", "/x", null)
                fail("expected ApiException")
            } catch (e: ApiException) {
                assertEquals(401, e.status)
            }
            assertEquals(0, fb.requestCount) // the fallback was never tried
        } finally {
            primary.shutdown()
            fb.shutdown()
        }
    }

    @Test
    fun `no fallback configured means a single attempt`() = runBlocking {
        val primary = MockWebServer()
        primary.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":1}"""))
        primary.start()
        try {
            val api = ApiClient(FakeCookies())
            api.baseUrl = primary.url("/").toString().trimEnd('/')
            api.fallbackUrl = null
            assertEquals("""{"ok":1}""", api.raw("GET", "/x", null))
            assertEquals(1, primary.requestCount)
        } finally {
            primary.shutdown()
        }
    }
}
