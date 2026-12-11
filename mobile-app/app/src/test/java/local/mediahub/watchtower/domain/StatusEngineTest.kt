package local.mediahub.watchtower.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusEngineTest {

    private val now = 1_700_000_000_000L

    @Test
    fun `running tool younger than ten minutes is working`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - 5_000,
            timeBusy = 100, timeIdle = 10,
            outcome = null, runningTool = "bash", lastToolError = false,
            nextAutomationInSec = null, now = now
        )
        assertEquals(AiState.WORKING, v.state)
        assertTrue(v.reason.contains("bash"))
    }

    @Test
    fun `running tool older than ten minutes is stalled`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - (StatusEngine.STALL_TOOL_MS + 1_000),
            timeBusy = 100, timeIdle = 10,
            outcome = null, runningTool = "bash", lastToolError = false,
            nextAutomationInSec = null, now = now
        )
        assertEquals(AiState.STALLED, v.state)
    }

    @Test
    fun `busy session with recent activity is working`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - 20_000,
            timeBusy = 200, timeIdle = 10,
            outcome = null, runningTool = null, lastToolError = false,
            nextAutomationInSec = null, now = now
        )
        assertEquals(AiState.WORKING, v.state)
    }

    @Test
    fun `busy session with no activity for five minutes is stalled`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - (StatusEngine.STALL_MS + 1),
            timeBusy = 200, timeIdle = 10,
            outcome = null, runningTool = null, lastToolError = false,
            nextAutomationInSec = null, now = now
        )
        assertEquals(AiState.STALLED, v.state)
    }

    @Test
    fun `failed outcome within thirty minutes is failed`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - 60_000,
            timeBusy = 10, timeIdle = 200,
            outcome = "failed", runningTool = null, lastToolError = false,
            nextAutomationInSec = null, now = now
        )
        assertEquals(AiState.FAILED, v.state)
    }

    @Test
    fun `old failed outcome is not failed`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - 31 * 60_000,
            timeBusy = 10, timeIdle = 200,
            outcome = "failed", runningTool = null, lastToolError = false,
            nextAutomationInSec = null, now = now
        )
        assertEquals(AiState.IDLE, v.state)
    }

    @Test
    fun `tool error within ten minutes is failed`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - 60_000,
            timeBusy = 10, timeIdle = 200,
            outcome = null, runningTool = null, lastToolError = true,
            nextAutomationInSec = null, now = now
        )
        assertEquals(AiState.FAILED, v.state)
    }

    @Test
    fun `next automation within ten minutes is waiting`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - 60_000,
            timeBusy = 10, timeIdle = 200,
            outcome = null, runningTool = null, lastToolError = false,
            nextAutomationInSec = 300, now = now
        )
        assertEquals(AiState.WAITING, v.state)
    }

    @Test
    fun `idle when nothing is happening`() {
        val v = StatusEngine.derive(
            lastActivityAt = now - 3_600_000,
            timeBusy = 10, timeIdle = 200,
            outcome = null, runningTool = null, lastToolError = false,
            nextAutomationInSec = null, now = now
        )
        assertEquals(AiState.IDLE, v.state)
    }

    @Test
    fun `state labels are human`() {
        assertEquals("Working", AiState.WORKING.label)
        assertEquals("Stalled", AiState.STALLED.label)
        assertEquals(AiState.UNKNOWN, AiState.from("nonsense"))
        assertEquals(AiState.WORKING, AiState.from("WORKING"))
    }

    @Test
    fun `hysteresis needs two ticks before switching`() {
        val h = StateHysteresis(requiredTicks = 2)
        assertEquals(AiState.WORKING, h.settle("s1", AiState.WORKING))
        assertEquals(AiState.WORKING, h.settle("s1", AiState.IDLE))
        assertEquals(AiState.IDLE, h.settle("s1", AiState.IDLE))
    }

    @Test
    fun `hysteresis keeps the settled state while candidate repeats`() {
        val h = StateHysteresis(requiredTicks = 2)
        h.settle("s1", AiState.WORKING)
        assertEquals(AiState.WORKING, h.settle("s1", AiState.IDLE))
        assertEquals(AiState.IDLE, h.settle("s1", AiState.IDLE))
        assertEquals(AiState.IDLE, h.settle("s1", AiState.IDLE))
    }
}
