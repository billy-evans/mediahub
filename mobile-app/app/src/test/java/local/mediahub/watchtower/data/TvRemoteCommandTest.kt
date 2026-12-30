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

class TvRemoteCommandTest {

    private lateinit var server: MockWebServer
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
            Diagnostics.Entry("d-cmd", System.currentTimeMillis(), method, path, status, code, message)
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val api = ApiClient(FakeCookies()).apply {
            baseUrl = server.url("/").toString().trimEnd('/')
        }
        repo = WatchtowerRepository(api, FakeCache(), FakeDiag())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `dpadPayload sanitises allowed keys and posts to device command route`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val payload = TvRemoteCommands.dpadPayload("back")
        val res = repo.sendTvControlCommand("tv-living", payload)
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        assertEquals("POST", req.method)
        assertEquals("/api/tv/control/devices/tv-living/command", req.path)
        assertEquals("""{"command":"dpad","key":"back"}""", req.body.readUtf8())
        assertEquals("""{"command":"dpad","key":"center"}""", TvRemoteCommands.dpadPayload("unknown"))
    }

    @Test
    fun `transport and volume commands produce server-compatible payloads`() = runTest {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}""")) }

        assertTrue(repo.sendTvControlCommand("tv-living", TvRemoteCommands.togglePlayPausePayload()) is NetResult.Ok)
        assertEquals("""{"command":"toggle"}""", server.takeRequest().body.readUtf8())

        val down = TvRemoteCommands.stepVolume(50, -10)
        assertEquals(40, down)
        assertTrue(repo.sendTvControlCommand("tv-living", TvRemoteCommands.setVolumePayload(down)) is NetResult.Ok)
        assertEquals("""{"command":"setVolume","volume":40}""", server.takeRequest().body.readUtf8())

        assertTrue(repo.sendTvControlCommand("tv-living", TvRemoteCommands.mutePayload(true)) is NetResult.Ok)
        assertEquals("""{"command":"mute","muted":true}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun `stepVolume and setVolumePayload clamp to 0-100`() {
        assertEquals(0, TvRemoteCommands.stepVolume(5, -10))
        assertEquals(100, TvRemoteCommands.stepVolume(95, 10))
        assertEquals("""{"command":"setVolume","volume":0}""", TvRemoteCommands.setVolumePayload(-20))
        assertEquals("""{"command":"setVolume","volume":100}""", TvRemoteCommands.setVolumePayload(150))
    }
}
