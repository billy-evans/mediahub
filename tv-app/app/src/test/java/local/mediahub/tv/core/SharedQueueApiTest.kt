package local.mediahub.tv.core

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SharedQueueApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: ApiClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = ApiClient(settings = null)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `addSharedQueueItem posts movie payload and returns updated queue`() = runTest {
        api.setBaseUrl(server.url("/").toString())
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"ok":true,"queue":[{"id":"q-1","tmdbId":603,"mediaType":"movie","title":"The Matrix"}]}"""
            )
        )

        val queue = api.addSharedQueueItem("movie", 603, "The Matrix")
        val req = server.takeRequest()

        assertEquals("POST", req.method)
        assertEquals("/api/tv/control/queue", req.path)
        assertEquals("""{"mediaType":"movie","tmdbId":603,"title":"The Matrix"}""", req.body.readUtf8())
        assertEquals(1, queue.size)
        assertEquals("q-1", queue[0].id)
        assertEquals("The Matrix", queue[0].title)
    }

    @Test
    fun `addSharedQueueItem posts tv payload with season and episode`() = runTest {
        api.setBaseUrl(server.url("/").toString())
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"ok":true,"queue":[{"id":"q-2","tmdbId":1396,"mediaType":"tv","title":"Breaking Bad","season":1,"episode":2}]}"""
            )
        )

        val queue = api.addSharedQueueItem("tv", 1396, "Breaking Bad", season = 1, episode = 2)
        val req = server.takeRequest()

        assertEquals("POST", req.method)
        assertEquals("/api/tv/control/queue", req.path)
        assertEquals("""{"mediaType":"tv","tmdbId":1396,"title":"Breaking Bad","season":1,"episode":2}""", req.body.readUtf8())
        assertEquals(1, queue.size)
        assertEquals(1, queue[0].season)
        assertEquals(2, queue[0].episode)
    }

    @Test
    fun `addSharedQueueItem surfaces 403 ApiException for non-admin sessions`() = runTest {
        api.setBaseUrl(server.url("/").toString())
        server.enqueue(
            MockResponse().setResponseCode(403).setBody("""{"error":"Admin access required"}""")
        )

        try {
            api.addSharedQueueItem("movie", 603, "The Matrix")
            fail("Expected ApiException")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
        }
    }

    @Test
    fun `getSharedQueue and consumeSharedQueueItem hit expected routes`() = runTest {
        api.setBaseUrl(server.url("/").toString())
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"queue":[{"id":"q-1","tmdbId":603,"mediaType":"movie","title":"The Matrix"}]}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"ok":true,"consumed":true}""")
        )

        val queue = api.getSharedQueue()
        val getReq = server.takeRequest()
        assertEquals("GET", getReq.method)
        assertEquals("/api/tv/control/queue", getReq.path)
        assertEquals(1, queue.size)

        val consumed = api.consumeSharedQueueItem("q-1")
        val consumeReq = server.takeRequest()
        assertTrue(consumed)
        assertEquals("POST", consumeReq.method)
        assertEquals("/api/tv/control/queue/consume", consumeReq.path)
        assertEquals("""{"id":"q-1"}""", consumeReq.body.readUtf8())
    }
}
