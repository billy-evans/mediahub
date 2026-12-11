package local.mediahub.tv.ui.screens

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import local.mediahub.tv.R
import local.mediahub.tv.intro.IntroAudioSource
import java.io.File

/**
 * Plays the launch sting.
 *
 * An intro spec can point at the server's `intro-tracks` folder, a bundled
 * `res/raw` sound, a file in `assets/intros/`, or no sound at all. Whatever it
 * asks for, an unreadable source falls back to the sting that ships in the APK —
 * an unreachable server, an empty folder, a TV with no audio route, a bad asset
 * and a failed download all mean the same thing: play the sting.
 *
 * Playback stays deliberately tiny and failure-tolerant. Nothing here may stop
 * the intro from showing, so every step is wrapped.
 */
object IntroSound {

    private const val TAG = "IntroSound"
    private const val DEFAULT_VOLUME = 0.9f
    private const val BUNDLED = "res:mediahub_intro"

    private var pool: SoundPool? = null
    private val sampleIds = mutableMapOf<String, Int>()
    private val loading = mutableSetOf<String>()

    /**
     * The clip this launch wants. A download that finishes after the intro has
     * moved on must not start playing, so the listener checks it is still wanted.
     */
    private var wanted: String? = null
    private var wantedVolume = DEFAULT_VOLUME

    /**
     * Plays [source], falling back to the bundled sting when it cannot be read.
     * [serverFile] is what a [IntroAudioSource.ServerFolder] source resolved to.
     */
    fun play(
        context: Context,
        source: IntroAudioSource,
        volume: Float = DEFAULT_VOLUME,
        serverFile: File? = null
    ) {
        if (source == IntroAudioSource.Silent) return
        runCatching {
            val sp = pool ?: build().also { pool = it }
            val key = keyFor(source, serverFile)
            wanted = key
            wantedVolume = volume.coerceIn(0f, 1f)

            sampleIds[key]?.let { id ->
                sp.play(id, wantedVolume, wantedVolume, 1, 0, 1f)
                return
            }
            if (!loading.add(key)) return

            val id = load(context, sp, key)
            if (id == 0) {
                loading.remove(key)
                // A broken source still gets a launch sound.
                if (key != BUNDLED) {
                    play(context, IntroAudioSource.BundledSting, volume)
                }
                return
            }
            sampleIds[key] = id
        }
    }

    /** The cache key and the way to load a given source. */
    private fun keyFor(
        source: IntroAudioSource,
        serverFile: File?
    ): String = when (source) {
        IntroAudioSource.Silent -> BUNDLED
        IntroAudioSource.BundledSting -> BUNDLED
        is IntroAudioSource.Raw -> "raw:${source.name}"
        is IntroAudioSource.Asset -> "asset:${source.path}"
        IntroAudioSource.ServerFolder -> {
            val file = serverFile
            if (file != null && file.isFile && file.length() > 0) file.absolutePath else BUNDLED
        }
    }

    private fun load(context: Context, sp: SoundPool, key: String): Int = when {
        key == BUNDLED -> sp.load(context.applicationContext, R.raw.mediahub_intro, 1)
        key.startsWith("raw:") -> {
            val name = key.removePrefix("raw:")
            val id = context.resources.getIdentifier(name, "raw", context.packageName)
            if (id == 0) 0 else sp.load(context.applicationContext, id, 1)
        }
        key.startsWith("asset:") -> {
            val path = key.removePrefix("asset:")
            runCatching {
                context.assets.openFd(path).use { fd -> sp.load(fd, 1) }
            }.getOrDefault(0)
        }
        else -> sp.load(key, 1)
    }

    private fun build(): SoundPool {
        val sp = SoundPool.Builder()
            .setMaxStreams(1)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .build()
        sp.setOnLoadCompleteListener { p, sid, status ->
            val key = sampleIds.entries.firstOrNull { it.value == sid }?.key ?: return@setOnLoadCompleteListener
            loading.remove(key)
            if (status != 0) {
                sampleIds.remove(key)
                android.util.Log.w(TAG, "intro audio failed to load: $status ($key)")
                return@setOnLoadCompleteListener
            }
            if (wanted == key) p.play(sid, wantedVolume, wantedVolume, 1, 0, 1f)
        }
        return sp
    }
}