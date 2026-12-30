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

class StorageCleanupApiTest {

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
            Diagnostics.Entry("d-cleanup", System.currentTimeMillis(), method, path, status, code, message)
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
    fun `unpinnedDownloads strictly excludes permanent items and sorts oldest first`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "items": [
                    {
                      "title": "Pinned Classic",
                      "addedAt": "2026-01-01T00:00:00Z",
                      "downloadMeta": {
                        "infoHash": "hash-pinned",
                        "isPermanent": true,
                        "totalSizeBytes": 15000000000
                      }
                    },
                    {
                      "title": "Newer Unpinned",
                      "addedAt": "2026-12-20T00:00:00Z",
                      "downloadMeta": {
                        "infoHash": "hash-new",
                        "isPermanent": false,
                        "totalSizeBytes": 4000000000
                      }
                    },
                    {
                      "title": "Older Unpinned",
                      "addedAt": "2026-11-10T00:00:00Z",
                      "downloadMeta": {
                        "infoHash": "hash-old",
                        "isPermanent": false,
                        "totalSizeBytes": 8000000000
                      }
                    },
                    {
                      "title": "No Meta Item",
                      "addedAt": "2026-02-01T00:00:00Z"
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val res = repo.unpinnedDownloads()
        val req = server.takeRequest()

        assertEquals("GET", req.method)
        assertEquals("/api/downloads", req.path)
        assertTrue(res is NetResult.Ok)
        val candidates = (res as NetResult.Ok).value
        assertEquals(2, candidates.size)
        assertTrue(candidates.none { it.infoHash == "hash-pinned" })
        assertEquals("hash-old", candidates[0].infoHash)
        assertEquals("Older Unpinned", candidates[0].title)
        assertEquals(8_000_000_000L, candidates[0].sizeBytes)
        assertEquals("hash-new", candidates[1].infoHash)
    }

    @Test
    fun `deleteDownload sends DELETE with URL-encoded infoHash`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val res = repo.deleteDownload("abc/123 def")
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        assertEquals("DELETE", req.method)
        assertEquals("/api/downloads/abc%2F123+def", req.path)
    }

    @Test
    fun `deleteDownload surfaces server error cleanly`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"Cannot delete permanent item"}"""))

        val res = repo.deleteDownload("hash-pinned")

        assertTrue(res is NetResult.Err)
        val err = res as NetResult.Err
        assertEquals(403, err.status)
        assertEquals("Cannot delete permanent item", err.message)
    }
}
