package local.mediahub.watchtower.domain

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The agent-notification poll picks what to show from the server queue. This is
 * the pure half of `work/UpdateNotifier` — the same logic runs from the
 * 15-minute worker, the 30-second Ops Watch loop and the foreground 10-second
 * loop, so a mistake here would show a note twice or swallow it.
 */
class NotificationQueueTest {

    private val base = 1_000L

    private fun note(id: String, at: Long, title: String = "t") =
        PushNotification(id = id, title = title, body = "b", createdAt = at)

    @Test
    fun `fresh keeps only notes newer than the high-water mark`() {
        val items = listOf(note("a", base - 1), note("b", base), note("c", base + 1))
        val fresh = NotificationQueue.fresh(items, since = base)
        assertEquals(listOf("c"), fresh.map { it.id })
    }

    @Test
    fun `fresh sorts oldest first so the newest lands on top`() {
        val items = listOf(note("new", base + 30), note("old", base + 10), note("mid", base + 20))
        val fresh = NotificationQueue.fresh(items, since = base)
        assertEquals(listOf("old", "mid", "new"), fresh.map { it.id })
    }

    @Test
    fun `toShow caps a backlog at the newest few`() {
        val fresh = (1..9).map { note("n$it", base + it) }
        val shown = NotificationQueue.toShow(fresh)
        assertEquals(NotificationQueue.MAX_PER_POLL, shown.size)
        assertEquals(listOf("n5", "n6", "n7", "n8", "n9"), shown.map { it.id })
    }

    @Test
    fun `toShow shows everything when the backlog is small`() {
        val fresh = listOf(note("a", base + 1), note("b", base + 2))
        assertEquals(2, NotificationQueue.toShow(fresh).size)
    }

    @Test
    fun `highWater advances to the newest note`() {
        val items = listOf(note("a", base + 5), note("b", base + 50), note("c", base + 9))
        assertEquals(base + 50, NotificationQueue.highWater(items, since = base))
    }

    @Test
    fun `highWater never moves backwards`() {
        val old = listOf(note("a", base - 100), note("b", base - 1))
        assertEquals(base, NotificationQueue.highWater(old, since = base))
    }

    @Test
    fun `highWater with an empty queue is the old mark`() {
        assertEquals(base, NotificationQueue.highWater(emptyList(), since = base))
    }

    @Test
    fun `idFor is stable and distinct per server id`() {
        val a1 = NotificationQueue.idFor("abc123", base.toInt())
        val a2 = NotificationQueue.idFor("abc123", base.toInt())
        val b = NotificationQueue.idFor("def456", base.toInt())
        assertEquals(a1, a2)
        assertNotEquals(a1, b)
        assertTrue(a1 >= base.toInt())
    }

    @Test
    fun `a server payload deserializes with severity and link`() {
        val json = """
            {"id":"x1","title":"Build 3 is running","body":"short","severity":"warning",
             "link":"mediahub://home","createdAt":1795816197562,"readAt":null}
        """.trimIndent()
        val n = Json { ignoreUnknownKeys = true }.decodeFromString<PushNotification>(json)
        assertEquals("x1", n.id)
        assertEquals("warning", n.severity)
        assertEquals("mediahub://home", n.link)
        assertEquals(1795816197562L, n.createdAt)
    }

    @Test
    fun `a minimal payload defaults to info`() {
        val n = Json { ignoreUnknownKeys = true }
            .decodeFromString<PushNotification>("""{"id":"y","title":"hi"}""")
        assertEquals("info", n.severity)
        assertEquals(0L, n.createdAt)
        assertEquals(null, n.link)
    }
}
