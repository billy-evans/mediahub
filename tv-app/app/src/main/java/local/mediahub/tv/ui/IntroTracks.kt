package local.mediahub.tv.ui

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import local.mediahub.tv.core.IntroManifestEntryDto
import local.mediahub.tv.core.IntroTrackDto
import local.mediahub.tv.intro.IntroCatalogue
import local.mediahub.tv.intro.IntroPlaylist
import local.mediahub.tv.intro.IntroSpec
import local.mediahub.tv.data.MediaHubApi
import java.io.File
import kotlin.random.Random

/**
 * Which intro track to play, and in what order to try them.
 *
 * Pure, so the rules can be checked without a device. The name in `choice.txt`
 * wins when it matches something in the folder; anything else picks at random
 * and walks the rest of the folder, so one file the player cannot decode does
 * not leave the launch silent.
 */
object IntroTrackPolicy {

    /**
     * The tracks to try, best first.
     *
     * A pinned name is tried on its own — if you asked for one file you get that
     * file or the built-in sting, never a substitute. Otherwise the picks are
     * shuffled, so a failure steps through every track before giving up.
     */
    fun order(pick: String, tracks: List<IntroTrackDto>, random: Random): List<IntroTrackDto> {
        val pinned = match(pick, tracks)
        if (pinned != null) return listOf(pinned)
        return tracks.shuffled(random)
    }

    /**
     * Finds the named track. Accepts either the stored name ("converted/x.wav")
     * or just the file name ("x.wav"), because nobody wants to type a folder.
     */
    fun match(pick: String, tracks: List<IntroTrackDto>): IntroTrackDto? {
        val wanted = pick.trim()
        if (wanted.isEmpty()) return null
        return tracks.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
            ?: tracks.firstOrNull {
                it.name.substringAfterLast('/').equals(wanted, ignoreCase = true)
            }
    }
}

/**
 * Fetches, caches and hands back the intro track for this launch.
 *
 * The server only ever lists already-treated WAVs, so anything it names can be
 * played. A file is cached under a name that includes the server's timestamp, so
 * replacing a track with a new file of the same name simply produces a new cache
 * entry rather than playing the old audio.
 */
object IntroTracks {

    /** A track that is on disk and ready to play, plus the visuals to pair it with. */
    data class Playable(
        val file: File,
        val durationMs: Int,
        val name: String,
        /** Set by a playlist row that names visuals; null means "use the app's choice". */
        val spec: IntroSpec? = null,
        val volume: Float = -1f,
        val entry: IntroManifestEntryDto? = null,
        val note: String = "",
        /** Loudness per 20 ms, 0..100, when the server supplied it. */
        val envelope: List<Int> = emptyList()
    )

    private const val DIR = "intro-tracks"
    private const val PREFS = "intro-tracks"
    private const val KEY_LAST = "last_played"

    fun cacheDir(context: Context): File = File(context.cacheDir, DIR)

    /**
     * The name of the track the last launch actually played.
     *
     * Settings shows it next to the list, so "which one did it play?" has an
     * answer on the device rather than only in logcat.
     */
    fun rememberLastPlayed(context: Context, name: String) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_LAST, name).apply()
        }
    }

    fun lastPlayed(context: Context): String =
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LAST, "").orEmpty()
        }.getOrDefault("")

    /** Number of tracks currently sitting in the cache. */
    fun cachedCount(context: Context): Int =
        cacheDir(context).listFiles()?.count { it.isFile } ?: 0

    /** Forgets everything downloaded, so the next launch fetches fresh copies. */
    fun forget(context: Context) {
        runCatching { cacheDir(context).deleteRecursively() }
    }

    /**
     * The track for this launch, or null to mean "fall back to the sting".
     *
     * Null covers every way this can come up short: the folder is unreachable,
     * it is empty, or every track in it failed to download.
     */
    /**
     * [fallbackSpec] is what a playlist row's visuals fall back to when the row
     * does not name one — i.e. the style picked in Settings. Passing the
     * catalogue default here instead would silently ignore that choice, which is
     * exactly what the editor's "(app choice)" option promises not to do.
     */
    suspend fun resolve(
        context: Context,
        hub: MediaHubApi,
        fallbackSpec: IntroSpec = IntroCatalogue.default,
        random: Random = Random.Default
    ): Playable? = withContext(Dispatchers.IO) {
        // The intro can be on screen before the session has finished loading, so
        // make sure the address and cookie are in place first.
        runCatching { hub.prepare() }

        val listing = runCatching { hub.introTracks() }.getOrNull()
            ?: run { android.util.Log.i("IntroTracks", "no listing"); return@withContext null }
        android.util.Log.i("IntroTracks", "${listing.tracks.size} track(s) on the server, pick='${listing.pick}'")
        if (listing.tracks.isEmpty()) return@withContext null

        val dir = cacheDir(context).apply { mkdirs() }

        // Drop anything the folder no longer offers, so a renamed or deleted
        // track cannot leave a stale copy behind to be played.
        val wanted = listing.tracks.map { cacheName(it) }.toSet()
        dir.listFiles()?.forEach { if (it.name !in wanted) it.delete() }

        // A playlist row wins when one is usable: it decides the odds and the
        // visuals. With no usable rows — no playlist, everything disabled, every
        // file missing — the folder rotates as it always has.
        val playlist = listing.manifest
        val playlistChoice = IntroPlaylist.choose(
            playlist?.entries.orEmpty(),
            listing.tracks,
            random
        )
        val order = when {
            playlistChoice != null -> listOf(playlistChoice.track)
            // A playlist exists but nothing in it can play: rotate the folder.
            // An empty playlist is a deliberate "shuffle everything", so the
            // legacy choice.txt pin is not consulted here.
            playlist != null -> listing.tracks.shuffled(random)
            // No playlist at all (an older server): keep the original rules.
            else -> IntroTrackPolicy.order(listing.pick, listing.tracks, random)
        }

        for (track in order) {
            val target = File(dir, cacheName(track))
            val cached = target.isFile && target.length() == track.size
            if (!cached) {
                target.delete()
                val downloaded = runCatching { hub.downloadIntroTrack(track.name, target) }
                if (downloaded.isFailure || target.length() != track.size) {
                    target.delete()
                    continue
                }
            }
            val chosenEntry = playlistChoice?.entry
            val spec = chosenEntry?.let { IntroPlaylist.specFor(it, fallbackSpec) }
            val volume = chosenEntry?.let { IntroPlaylist.volumeFor(it, spec!!) } ?: -1f
            android.util.Log.i(
                "IntroTracks",
                "playing ${track.name}" +
                    (chosenEntry?.let { " via playlist '${it.id}'" } ?: " (folder rotation)")
            )
            rememberLastPlayed(context, track.name)
            return@withContext Playable(
                file = target,
                durationMs = track.durationMs,
                name = track.name,
                spec = spec,
                volume = volume,
                entry = chosenEntry,
                note = chosenEntry?.note.orEmpty(),
                envelope = track.envelope
            )
        }
        null
    }

    /** Stable, filesystem-safe cache name that changes when the track does. */
    private fun cacheName(track: IntroTrackDto): String {
        val base = track.name.replace('/', '_').replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "$base.${track.mtimeMs}.wav"
    }
}
