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

    @Test
    fun `searchSmart encodes query param and resolves movie and tv items`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "source": "local_warehouse",
                  "results": [
                    {"id":603,"media_type":"movie","title":"The Matrix","release_date":"1999-03-31"},
                    {"id":1396,"media_type":"tv","name":"Breaking Bad","first_air_date":"2008-01-20"},
                    {"id":0,"media_type":"movie","title":""}
                  ]
                }
                """.trimIndent()
            )
        )

        val res = repo.searchSmart("the matrix", limit = 20)
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        val items = (res as NetResult.Ok).value
        assertEquals("GET", req.method)
        assertEquals("/api/search/smart?query=the+matrix&limit=20", req.path)
        assertEquals(2, items.size)
        assertEquals("The Matrix", items[0].resolvedTitle)
        assertEquals("movie", items[0].resolvedMediaType)
        assertEquals("1999", items[0].year)
        assertEquals("Breaking Bad", items[1].resolvedTitle)
        assertEquals("tv", items[1].resolvedMediaType)
        assertEquals("2008", items[1].year)
    }

    @Test
    fun `addTvQueueItem posts expected payload and returns updated queue`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"ok":true,"queue":[{"id":"q-9","tmdbId":1396,"mediaType":"tv","title":"Breaking Bad","season":1,"episode":1}]}"""
            )
        )

        val res = repo.addTvQueueItem("tv", 1396, "Breaking Bad", season = 1, episode = 1)
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        val queue = (res as NetResult.Ok).value
        assertEquals("POST", req.method)
        assertEquals("/api/tv/control/queue", req.path)
        assertEquals("""{"mediaType":"tv","tmdbId":1396,"title":"Breaking Bad","season":1,"episode":1}""", req.body.readUtf8())
        assertEquals(1, queue.size)
        assertEquals("S01E01", queue[0].badgeLabel())
    }

    @Test
    fun `castToTv posts play command with media fields to selected device`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"ok":true,"delivered":1}""")
        )

        val res = repo.castToTv("tv-living-room", "movie", 603, "The Matrix")
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        assertEquals("POST", req.method)
        assertEquals("/api/tv/control/devices/tv-living-room/command", req.path)
        assertEquals("""{"command":"play","mediaType":"movie","tmdbId":603,"title":"The Matrix"}""", req.body.readUtf8())
    }
}
