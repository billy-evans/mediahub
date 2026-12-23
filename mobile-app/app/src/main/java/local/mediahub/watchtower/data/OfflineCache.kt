package local.mediahub.watchtower.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** The cache surface the repository needs; [OfflineCache] is the real one. */
interface ReadCache {
    suspend fun put(key: String, payloadJson: String)
    suspend fun get(key: String): Pair<String, Long>?
}

/**
 * Last-known-good payload cache, so the app shows something useful (with an age)
 * when the server is unreachable. Plain JSON files; a database is not warranted
 * for a handful of read models.
 */
class OfflineCache(context: Context) : ReadCache {

    @Serializable
    private data class Cached(val at: Long, val payload: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File(context.filesDir, "offline").apply { mkdirs() }

    private fun file(key: String) = File(dir, key.replace(Regex("[^a-zA-Z0-9_.-]"), "_") + ".json")

    override suspend fun put(key: String, payloadJson: String) = withContext(Dispatchers.IO) {
        try {
            file(key).writeText(json.encodeToString(Cached.serializer(), Cached(System.currentTimeMillis(), payloadJson)))
        } catch (_: Exception) {}
    }

    /** Returns the payload and its age in ms. */
    override suspend fun get(key: String): Pair<String, Long>? = withContext(Dispatchers.IO) {
        val f = file(key)
        if (!f.exists()) return@withContext null
        try {
            val c = json.decodeFromString(Cached.serializer(), f.readText())
            c.payload to (System.currentTimeMillis() - c.at)
        } catch (_: Exception) { null }
    }
}
