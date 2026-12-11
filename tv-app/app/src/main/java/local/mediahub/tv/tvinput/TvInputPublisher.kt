package local.mediahub.tv.tvinput

import android.content.ComponentName
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.net.Uri
import android.util.Log
import local.mediahub.tv.R

/**
 * One entry in a MediaHub shelf, as the Live tab needs it.
 */
data class TvProgram(
    val title: String,
    val description: String,
    val artworkUrl: String,
    val link: String
)

/**
 * One channel in the Live tab, filled with the shelf's titles.
 */
data class TvShelf(
    val slug: String,
    val name: String,
    val programs: List<TvProgram>
)

/**
 * Publishes MediaHub's shelves as a TV input: one channel per shelf, each
 * filled with the titles it contains.
 *
 * Android's Live tab is a time-based grid, so a catalogue is presented as a
 * sequence of half-hour "programmes" starting now. That is how video-on-demand
 * apps appear there — the times are a presentation detail, not real schedules,
 * and every programme opens the same deep link the launcher rows use.
 *
 * Publishing is idempotent: channels are matched by display name and rewritten
 * in place, and their programmes are replaced wholesale, so repeated syncs do
 * not pile up duplicates.
 */
object TvInputPublisher {

    private const val TAG = "MhTvInput"
    private const val PROGRAMME_MINUTES = 30L

    fun inputId(context: Context): String = TvContract.buildInputId(
        ComponentName(context, MediaHubTvInputService::class.java)
    )

    /**
     * Replaces every channel this input owns with [shelves]. An empty shelf is
     * skipped rather than published as an empty row.
     */
    fun publish(context: Context, shelves: List<TvShelf>) {
        val resolver = context.contentResolver
        val inputId = inputId(context)

        for (shelf in shelves) {
            val programs = shelf.programs.filter { it.title.isNotBlank() && it.link.isNotBlank() }
            if (programs.isEmpty()) {
                deleteChannel(resolver, inputId, shelf.name)
                continue
            }

            val channelId = upsertChannel(context, inputId, shelf)
            if (channelId < 0) {
                Log.w(TAG, "no channel id for ${shelf.name}")
                continue
            }
            val added = replacePrograms(context, channelId, programs)
            Log.i(TAG, "published ${shelf.name}: channel=$channelId programs=$added/${programs.size}")
        }
    }

    private fun upsertChannel(context: Context, inputId: String, shelf: TvShelf): Long {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(TvContract.Channels.COLUMN_INPUT_ID, inputId)
            put(TvContract.Channels.COLUMN_TYPE, TvContract.Channels.TYPE_OTHER)
            put(TvContract.Channels.COLUMN_DISPLAY_NUMBER, shelf.slug)
            put(TvContract.Channels.COLUMN_DISPLAY_NAME, shelf.name)
            put(TvContract.Channels.COLUMN_DESCRIPTION, "From your MediaHub library")
            put(TvContract.Channels.COLUMN_APP_LINK_INTENT_URI, intentUri(context, "mediahub://home"))
            put(TvContract.Channels.COLUMN_INTERNAL_PROVIDER_DATA, shelf.slug)
        }

        val existing = findChannel(resolver, inputId, shelf.name)
        return runCatching {
            if (existing != null) {
                resolver.update(
                    ContentUris.withAppendedId(TvContract.Channels.CONTENT_URI, existing),
                    values,
                    null,
                    null
                )
                existing
            } else {
                resolver.insert(TvContract.Channels.CONTENT_URI, values)?.lastPathSegment?.toLongOrNull()
                    ?: -1L
            }
        }.onFailure { Log.w(TAG, "channel publish failed for ${shelf.name}", it) }
            .getOrDefault(-1L)
    }

    /**
     * The TV provider only permits a selection on `COLUMN_INPUT_ID`, so the
     * shelf name is matched in code rather than in SQL.
     */
    private fun findChannel(
        resolver: android.content.ContentResolver,
        inputId: String,
        name: String
    ): Long? {
        val projection = arrayOf(
            TvContract.Channels._ID,
            TvContract.Channels.COLUMN_DISPLAY_NAME,
            TvContract.Channels.COLUMN_INPUT_ID
        )
        // The provider rejects any selection here, even on the input id, so the
        // whole list is read and matched in code. It is scoped to this app's
        // own input by the provider itself.
        resolver.query(
            TvContract.Channels.CONTENT_URI,
            projection,
            null,
            null,
            null
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(TvContract.Channels._ID)
            val nameIndex = cursor.getColumnIndex(TvContract.Channels.COLUMN_DISPLAY_NAME)
            val inputIndex = cursor.getColumnIndex(TvContract.Channels.COLUMN_INPUT_ID)
            while (cursor.moveToNext()) {
                val rowInput = if (inputIndex >= 0) cursor.getString(inputIndex) else null
                if (rowInput != null && rowInput != inputId) continue
                if (cursor.getString(nameIndex) == name) return cursor.getLong(idIndex)
            }
        }
        return null
    }

    private fun deleteChannel(
        resolver: android.content.ContentResolver,
        inputId: String,
        name: String
    ) {
        val id = findChannel(resolver, inputId, name) ?: return
        runCatching {
            resolver.delete(
                ContentUris.withAppendedId(TvContract.Channels.CONTENT_URI, id),
                null,
                null
            )
        }
    }

    private fun replacePrograms(context: Context, channelId: Long, programs: List<TvProgram>): Int {
        val resolver = context.contentResolver
        runCatching {
            resolver.delete(
                TvContract.buildProgramsUriForChannel(channelId),
                null,
                null
            )
        }

        // Every programme gets a half-hour slot starting now, so the Live tab
        // shows the shelf as a run of titles rather than an empty guide.
        var written = 0
        var start = System.currentTimeMillis()
        for (program in programs) {
            val end = start + PROGRAMME_MINUTES * 60_000L
            val values = ContentValues().apply {
                put(TvContract.Programs.COLUMN_CHANNEL_ID, channelId)
                put(TvContract.Programs.COLUMN_TITLE, program.title)
                put(TvContract.Programs.COLUMN_SHORT_DESCRIPTION, program.description.take(240))
                put(TvContract.Programs.COLUMN_START_TIME_UTC_MILLIS, start)
                put(TvContract.Programs.COLUMN_END_TIME_UTC_MILLIS, end)
                put(TvContract.Programs.COLUMN_INTERNAL_PROVIDER_ID, program.link)
                if (program.artworkUrl.isNotBlank()) {
                    put(TvContract.Programs.COLUMN_POSTER_ART_URI, program.artworkUrl)
                    put(TvContract.Programs.COLUMN_THUMBNAIL_URI, program.artworkUrl)
                }
            }
            val inserted = runCatching { resolver.insert(TvContract.Programs.CONTENT_URI, values) }
                .onFailure { Log.w(TAG, "programme publish failed", it) }
                .getOrNull()
            if (inserted != null) written++
            start = end
        }
        return written
    }

    private fun intentUri(context: Context, link: String): String =
        Intent(Intent.ACTION_VIEW, Uri.parse(link))
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .toUri(Intent.URI_INTENT_SCHEME)

    /** Removes everything this input published, e.g. on sign-out. */
    fun clear(context: Context) {
        val resolver = context.contentResolver
        runCatching {
            resolver.delete(TvContract.Channels.CONTENT_URI, null, null)
        }.onFailure { Log.w(TAG, "clear failed", it) }
    }

    /** Drawable used by the input's logo where the system asks for one. */
    fun logoResource(): Int = R.drawable.app_banner
}
