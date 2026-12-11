package local.mediahub.watchtower.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NlParserTest {

    @Test
    fun `ai status questions`() {
        assertEquals(NlIntent.AI_STATUS, NlParser.classify("What is the AI doing?"))
        assertEquals(NlIntent.AI_STATUS, NlParser.classify("is an ai running"))
        assertEquals(NlIntent.AI_STATUS, NlParser.classify("what's the ai doing"))
    }

    @Test
    fun `agent questions`() {
        assertEquals(NlIntent.AGENTS, NlParser.classify("show agents"))
        assertEquals(NlIntent.AGENTS, NlParser.classify("which model is running"))
    }

    @Test
    fun `downloads controls`() {
        assertEquals(NlIntent.PAUSE_DOWNLOADS, NlParser.classify("pause downloads"))
        assertEquals(NlIntent.RESUME_DOWNLOADS, NlParser.classify("resume downloads"))
        assertEquals(NlIntent.DOWNLOADS_STATUS, NlParser.classify("what is downloading?"))
    }

    @Test
    fun `storage and warehouse`() {
        assertEquals(NlIntent.STORAGE, NlParser.classify("how much space is left?"))
        assertEquals(NlIntent.WAREHOUSE, NlParser.classify("how is the warehouse hydration going?"))
    }

    @Test
    fun `credit and alerts`() {
        assertEquals(NlIntent.CREDIT, NlParser.classify("how much credit is left?"))
        assertEquals(NlIntent.ALERTS, NlParser.classify("is anything broken?"))
    }

    @Test
    fun `services and digest`() {
        assertEquals(NlIntent.SERVICES, NlParser.classify("is the server up?"))
        assertEquals(NlIntent.WHAT_CHANGED, NlParser.classify("what changed today?"))
    }

    @Test
    fun `hydrator pause`() {
        assertEquals(NlIntent.PAUSE_HYDRATOR, NlParser.classify("pause the hydrator"))
    }

    @Test
    fun `unknown input stays unknown`() {
        assertEquals(NlIntent.UNKNOWN, NlParser.classify("make me a sandwich"))
        assertEquals(NlIntent.UNKNOWN, NlParser.classify("   "))
    }

    @Test
    fun `examples are classified`() {
        NlParser.examples().forEach { example ->
            assertEquals("example should classify: $example", false, NlParser.classify(example) == NlIntent.UNKNOWN)
        }
    }
}
