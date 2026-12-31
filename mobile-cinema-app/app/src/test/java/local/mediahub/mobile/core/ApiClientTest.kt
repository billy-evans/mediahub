package local.mediahub.mobile.core

import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var api: ApiClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = ApiClient(settings = null).apply {
            val base = server.url("/").toString().trimEnd('/')
            primaryUrl = base
            activeUrl = base
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `cookie jar is strictly host-scoped and never leaks to external hosts`() {
        api.sessionCookie = "secret-session-token"
        val allowed = api.cookieJar.loadForRequest(server.url("/api/auth/me"))
        val external = api.cookieJar.loadForRequest("https://image.tmdb.org/t/p/w500/abc.jpg".toHttpUrl())

        assertEquals(1, allowed.size)
        assertEquals("mh_session", allowed[0].name)
        assertEquals("secret-session-token", allowed[0].value)
        assertTrue(external.isEmpty())
    }

    @Test
    fun `login captures session cookie and discoveryRows + searchSmart decode cleanly`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Set-Cookie", "mh_session=tok123; Path=/; HttpOnly")
                .setBody("""{"ok":true}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"authenticated":true,"user":{"id":1,"username":"tester","isAdmin":true}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"rows":[{"id":"trending","title":"Trending","items":[{"id":603,"media_type":"movie","title":"The Matrix","release_date":"1999-03-31"}]}]}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"results":[{"id":1396,"media_type":"tv","name":"Breaking Bad","first_air_date":"2008-01-20"}]}""")
        )

        val me = api.login("tester", "pass")
        assertTrue(me.authenticated)
        assertEquals("tok123", api.sessionCookie)

        val rows = api.discoveryRows()
        assertEquals(1, rows.size)
        assertEquals("The Matrix", rows[0].items[0].resolvedTitle)

        val search = api.searchSmart("breaking")
        assertEquals(1, search.size)
        assertEquals("Breaking Bad", search[0].resolvedTitle)
        assertEquals("tv", search[0].resolvedMediaType)
    }

    @Test
    fun `streamUrl builds direct and quality-capped transcode urls`() {
        val direct = api.streamUrl("abc123", isLocal = true, quality = "orig")
        assertTrue(direct.endsWith("/api/stream/local/abc123"))

        val capped = api.streamUrl("abc123", isLocal = true, quality = "720", season = 1, episode = 2, startSec = 120.0)
        assertTrue(capped.endsWith("/api/stream/transcode/abc123?quality=720&season=1&episode=2&start=120"))
    }

    @Test
    fun `UpdateVersionPolicy compares mobileCinema versionCode cleanly`() {
        val newer = UpdateChannelInfo(available = true, versionCode = 3, versionName = "2.1.0", downloadPath = "/api/updates/download/mobile-cinema")
        val same = newer.copy(versionCode = 2)
        val unavailable = newer.copy(available = false)

        assertTrue(UpdateVersionPolicy.isNewer(newer, 2))
        assertFalse(UpdateVersionPolicy.isNewer(same, 2))
        assertFalse(UpdateVersionPolicy.isNewer(unavailable, 2))
    }
}
