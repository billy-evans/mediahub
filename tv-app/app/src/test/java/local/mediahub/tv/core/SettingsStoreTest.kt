package local.mediahub.tv.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The server address is typed on a TV remote, so it arrives in every shape a
 * person can produce: with a scheme, without one, with a port, with a stray
 * trailing slash. Normalising it badly locks the user out of their own hub.
 */
class SettingsStoreTest {

    @Test
    fun `blank falls back to the built-in default`() {
        assertEquals(BuildConfigDefault, SettingsStore.normaliseServerUrl("   "))
    }

    @Test
    fun `a bare host gains a scheme`() {
        assertEquals("http://192.168.1.100:3000", SettingsStore.normaliseServerUrl("192.168.1.100:3000"))
    }

    @Test
    fun `an existing scheme is preserved`() {
        assertEquals("https://hub.example.com", SettingsStore.normaliseServerUrl("https://hub.example.com"))
    }

    @Test
    fun `trailing slashes are removed`() {
        assertEquals("http://192.168.1.100:3000", SettingsStore.normaliseServerUrl("http://192.168.1.100:3000/"))
    }

    @Test
    fun `surrounding whitespace is ignored`() {
        assertEquals("http://tv.local", SettingsStore.normaliseServerUrl("  tv.local  "))
    }

    private companion object {
        val BuildConfigDefault = local.mediahub.tv.BuildConfig.DEFAULT_SERVER_URL
    }
}
