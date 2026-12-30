package local.mediahub.watchtower.data

import kotlinx.coroutines.test.runTest
import okhttp3.CookieJar
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TvQueueApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: ApiClient
    private lateinit var repo: WatchtowerRepository

    private class FakeCookies : SessionCookies {
        override fun cookieJar(): CookieJar = CookieJar.NO_COOKIES
        override fun hasSession(): Boolean = true
        override fun clearCookies() {}
    }

    private class FakeCache : ReadCache {
        override suspend fun put(key: String, payloadJson: String) {}
        override suspend fun get(key: String): Pair<String, Long>? = null
    }

    private class FakeDiag : DiagnosticSink {
        override fun record(method: String, path: String, status: Int, code: String?, message: String): Diagnostics.Entry =
            Diagnostics.Entry("d-q", System.currentTimeMillis(), method, path, status, code, message)
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = ApiClient(FakeCookies()).apply {
            baseUrl = server.url("/").toString().trimEnd('/')
        }
        repo = WatchtowerRepository(api, FakeCache(), FakeDiag())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `getTvQueue parses movie and tv items with badge labels`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "queue": [
                    {"id":"q-1","tmdbId":1396,"mediaType":"tv","title":"Breaking Bad","season":1,"episode":2},
                    {"id":"q-2","tmdbId":603,"mediaType":"movie","title":"The Matrix"},
                    {"id":"q-3","tmdbId":1399,"mediaType":"tv","title":"Game of Thrones"}
                  ]
                }
                """.trimIndent()
            )
        )

        val items = api.getTvQueue()
        val req = server.takeRequest()

        assertEquals("GET", req.method)
        assertEquals("/api/tv/control/queue", req.path)
        assertEquals(3, items.size)
        assertEquals("S01E02", items[0].badgeLabel())
        assertEquals("Movie", items[1].badgeLabel())
        assertEquals("TV", items[2].badgeLabel())
    }

    @Test
    fun `removeTvQueueItem sends DELETE with encoded id`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"ok":true,"removedId":"q-1","queue":[]}""")
        )

        val remaining = api.removeTvQueueItem("q-1")
        val req = server.takeRequest()

        assertEquals("DELETE", req.method)
        assertEquals("/api/tv/control/queue/q-1", req.path)
        assertTrue(remaining.isEmpty())
    }

    @Test
    fun `clearTvQueue sends DELETE to queue root`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"ok":true,"queue":[]}""")
        )

        val remaining = api.clearTvQueue()
        val req = server.takeRequest()

        assertEquals("DELETE", req.method)
        assertEquals("/api/tv/control/queue", req.path)
        assertTrue(remaining.isEmpty())
    }

    @Test
    fun `playNextQueued posts playNextQueued command to selected device`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"ok":true,"delivered":1}""")
        )

        val res = repo.playNextQueued("tv-living-room")
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        assertEquals("POST", req.method)
        assertEquals("/api/tv/control/devices/tv-living-room/command", req.path)
        assertEquals("""{"command":"playNextQueued"}""", req.body.readUtf8())
    }

    @Test
    fun `playNextQueued surfaces server error when queue is empty`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody("""{"error":"Shared Up-Next Queue is empty"}""")
        )

        val res = repo.playNextQueued("tv-living-room")

        assertTrue(res is NetResult.Err)
        val err = res as NetResult.Err
        assertEquals(400, err.status)
        assertEquals("Shared Up-Next Queue is empty", err.message)
    }
}
