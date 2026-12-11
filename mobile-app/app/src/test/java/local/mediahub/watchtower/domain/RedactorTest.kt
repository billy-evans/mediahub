package local.mediahub.watchtower.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {

    @Test
    fun `openrouter key is masked`() {
        val key = "sk-or-v1-abcdefghijklmnopqrstuvwxyz0123456789"
        val out = Redactor.redact("key=$key")
        assertFalse(out.contains(key))
        assertTrue(out.contains("…"))
    }

    @Test
    fun `openai style key is masked`() {
        val key = "sk-abcdefghijklmnopqrstuvwxyz"
        val out = Redactor.redact("Authorization: Bearer $key")
        assertFalse(out.contains(key))
    }

    @Test
    fun `bearer header is masked whole`() {
        val key = "sk-abcdefghijklmnopqrstuvwxyz"
        val out = Redactor.redact("Authorization: Bearer $key")
        assertFalse(out.contains(key))
        assertTrue(out.contains("Bearer ••••"))
    }

    @Test
    fun `github token is masked`() {
        val key = "ghp_abcdefghijklmnopqrstuvwxyz0123456789"
        val out = Redactor.redact("token $key")
        assertFalse(out.contains(key))
    }

    @Test
    fun `discord webhook secret is masked`() {
        val url = "https://discord.com/api/webhooks/123456789012345678/abcdefghijklmnopqrstuvwxyz"
        val out = Redactor.redact(url)
        assertFalse(out.contains("abcdefghijklmnopqrstuvwxyz"))
        assertTrue(out.contains("discord.com/api/webhooks/123456789012345678/"))
    }

    @Test
    fun `password assignment is masked`() {
        val out = Redactor.redact("password=hunter2secret")
        assertFalse(out.contains("hunter2secret"))
        assertTrue(out.contains("password"))
    }

    @Test
    fun `private key block is replaced`() {
        val pem = "-----BEGIN RSA PRIVATE KEY-----\nMIIEowIBAAKCAQEA\n-----END RSA PRIVATE KEY-----"
        val out = Redactor.redact(pem)
        assertFalse(out.contains("MIIEowIBAAKCAQEA"))
        assertTrue(out.contains("REDACTED"))
    }

    @Test
    fun `forty hex characters are masked`() {
        val hash = "a".repeat(40)
        val out = Redactor.redact("infoHash=$hash")
        assertFalse(out.contains(hash))
    }

    @Test
    fun `plain text is untouched`() {
        val text = "The warehouse is 99.6% hydrated and the queue is healthy."
        assertEquals(text, Redactor.redact(text))
    }

    @Test
    fun `null and empty are safe`() {
        assertEquals("", Redactor.redact(null))
        assertEquals("", Redactor.redact(""))
    }

    @Test
    fun `containsSecret detects credentials`() {
        assertTrue(Redactor.containsSecret("sk-or-v1-abcdefghijklmnopqrstuvwxyz"))
        assertFalse(Redactor.containsSecret("nothing to see here"))
        assertFalse(Redactor.containsSecret(null))
    }

    @Test
    fun `mask keeps edges and hides the middle`() {
        val masked = Redactor.mask("sk-or-v1-abcdefghijklmnop")
        assertTrue(masked.startsWith("sk-or-v"))
        assertTrue(masked.endsWith("mnop"))
        assertFalse(masked.contains("abcdefghijkl"))
    }
}
