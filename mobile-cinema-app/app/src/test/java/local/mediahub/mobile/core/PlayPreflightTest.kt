package local.mediahub.mobile.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Play Store pre-flight static assertions:
 * 1. Main AndroidManifest must NEVER declare REQUEST_INSTALL_PACKAGES or FileProvider.
 * 2. Main and playStore source trees must contain ZERO policy-trigger strings.
 */
class PlayPreflightTest {

    private val bannedTerms = listOf(
        "tor" + "rent",
        "mag" + "net",
        "seed" + "er",
        "lee" + "ch",
        "qb" + "it",
        "pir" + "at",
        "index" + "er",
        "jack" + "ett",
        "prow" + "larr"
    )

    @Test
    fun `main manifest has zero REQUEST_INSTALL_PACKAGES or FileProvider`() {
        val manifest = File("src/main/AndroidManifest.xml")
        assertTrue("Expected src/main/AndroidManifest.xml to exist", manifest.exists())
        val content = manifest.readText()
        assertFalse(content.contains("REQUEST_INSTALL_PACKAGES"))
        assertFalse(content.contains("FileProvider"))
    }

    @Test
    fun `main and playStore source files contain zero policy-trigger terms`() {
        val roots = listOf(File("src/main"), File("src/playStore"))
        roots.filter { it.exists() }.forEach { root ->
            root.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
                .forEach { file ->
                    val lower = file.readText().lowercase()
                    bannedTerms.forEach { term ->
                        assertFalse(
                            "Found disallowed term '$term' in ${file.path}",
                            lower.contains(term)
                        )
                    }
                }
        }
    }
}
