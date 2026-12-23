package local.mediahub.watchtower.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentLinkedDeque

/** The diagnostics surface the repository needs. */
interface DiagnosticSink {
    fun record(method: String, path: String, status: Int, code: String?, message: String): Diagnostics.Entry
}

/**
 * Every failed request is recorded with a short diagnostic id that can be pasted
 * into the Log explorer and resolves to the exact path, status and redacted
 * body. Kept to the last 200 entries.
 */
class Diagnostics(context: Context) : DiagnosticSink {

    @Serializable
    data class Entry(
        val id: String,
        val at: Long,
        val method: String,
        val path: String,
        val status: Int,
        val code: String?,
        val message: String
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(context.filesDir, "diagnostics.json")
    private val ring = ConcurrentLinkedDeque<Entry>()

    init { load() }

    private fun load() {
        try {
            if (file.exists()) {
                val list = json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Entry.serializer()), file.readText())
                ring.addAll(list.takeLast(200))
            }
        } catch (_: Exception) {}
    }

    @Synchronized
    override fun record(method: String, path: String, status: Int, code: String?, message: String): Entry {
        val id = "d-" + Integer.toHexString((System.currentTimeMillis() and 0xFFFFFF).toInt()) +
            "-" + (100..999).random()
        val e = Entry(id, System.currentTimeMillis(), method, path, status, code, local.mediahub.watchtower.domain.Redactor.redact(message))
        ring.addFirst(e)
        while (ring.size > 200) ring.pollLast()
        try { file.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Entry.serializer()), ring.toList())) } catch (_: Exception) {}
        return e
    }

    fun entries(): List<Entry> = ring.toList()

    fun find(id: String): Entry? = ring.firstOrNull { it.id == id }
}
