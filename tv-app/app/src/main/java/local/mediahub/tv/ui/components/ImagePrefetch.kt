package local.mediahub.tv.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import java.util.Collections

/**
 * URL+size pairs already asked for. Coil dedupes the actual work, but a focus
 * move should not enqueue the same request again and again as the remote runs
 * along a row.
 *
 * The size is part of the key on purpose: Coil caches a bitmap per decode size,
 * and one still is legitimately wanted at two sizes — the shelf tile (640x360)
 * and the full-screen billboard (1920x1080). Keying on the URL alone meant the
 * first of those silently blocked the second, so the billboard decoded cold
 * even though the still was "warm".
 */
private val prefetched = Collections.synchronizedSet(mutableSetOf<String>())

/** Clears the in-memory record of prefetched URLs so cleared caches re-fetch cleanly. */
fun clearArtworkPrefetchCache() {
    prefetched.clear()
}

/**
 * Warms Coil's memory (and disk) cache for [url] before it is needed.
 *
 * A row card only shows its landscape still once it is focused, so without this
 * that still starts downloading exactly at the moment the viewer lands on the
 * card and the poster is replaced a beat later. Warming it while the card is
 * merely on screen means the focused card finds the image already decoded and
 * swaps instantly.
 */
fun Context.prefetchArtwork(
    url: String?,
    width: Int = StillTargetWidth,
    height: Int = StillTargetHeight,
    // The decode scale is part of Coil's cache key, so it must match how the
    // image is drawn: a card crops (FILL) but the hero title logo is drawn with
    // ContentScale.Fit (FIT). A scale mismatch is a cache miss, which meant the
    // prefetched logo was thrown away and re-decoded on the frame it appeared.
    scale: Scale = Scale.FILL
) {
    val target = url ?: return
    if (target.isBlank() || !prefetched.add("$target@${width}x$height@${scale.name}")) return
    val request = ImageRequest.Builder(this)
        .data(target)
        // Without an explicit size Coil decodes the stored file at its own
        // resolution: an `original` backdrop is up to 3840 x 2160, which is
        // 33 MB as a bitmap and would push the memory cache out on its own.
        // Decoding to the size it is actually drawn at costs nothing visible.
        .size(width, height)
        .scale(scale)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .build()
    imageLoader.enqueue(request)
}

/**
 * The shelf's wide tile: 300 dp at density 320, with headroom so a small
 * density change does not force a re-decode.
 */
const val StillTargetWidth = 640
const val StillTargetHeight = 360

/**
 * The Home billboard's own decoded size.
 *
 * This is deliberately the same TMDB size the shelf card's landscape still
 * uses (`ArtworkSize.backdrop` -> w1280) and decoded a step below the 1920px
 * surface. The card already downloads w1280 for the whole visible row, so the
 * billboard's bytes are on disk wherever the card is warm, and a 1280x720
 * decode is half the cost of 1920x1080. That is what makes the hero swap as
 * instantly as the card does.
 */
const val BackdropTargetWidth = 1280
const val BackdropTargetHeight = 720

/**
 * The title page's hero, decoded at the surface it fills.
 *
 * The title page is read up close — the billboard is seen across the room under
 * a shelf — so it keeps a full 1920x1080 decode. It is a different surface and
 * a different TMDB size (w1920) from the billboard, so it is warmed separately
 * by [AppViewModel.warmArtwork]; the point of the constant is that the prefetch
 * and the draw cannot drift apart.
 */
const val HeroTargetWidth = 1920
const val HeroTargetHeight = 1080

/**
 * The title page's wordmark box, in pixels, for a given [density].
 *
 * The hero logo is drawn 78 dp tall (up to 560 dp wide) — bigger than the Home
 * billboard's 46 dp slot — so it is a different Coil cache entry from the
 * Home logo and is warmed at this box with the same [Scale.FIT] the page draws
 * with.
 */
fun detailLogoDrawSize(density: Float): Pair<Int, Int> =
    (560f * density).toInt().coerceAtLeast(1) to
        (78f * density).toInt().coerceAtLeast(1)

/**
 * An image request decoded at an explicit size, so the draw shares Coil's cache
 * entry with the prefetch that warmed it.
 *
 * This is the whole rule in one function: wherever the app warms an image, it
 * draws it with the same request — same size, same scale. A layout-sized
 * request (no explicit size) resolves to the composable's constraints, which is
 * a different key from every prefetch by construction; that mismatch is what
 * made warmed artwork decode cold again on arrival, twice in this app's history.
 *
 * Pass [width] and [height] together or not at all.
 */
@androidx.compose.runtime.Composable
fun rememberArtworkRequest(
    url: String?,
    width: Int?,
    height: Int?,
    scale: Scale = Scale.FILL
): ImageRequest? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember(url, width, height, scale) {
        artworkRequest(context, url, width, height, scale)
    }
}

/**
 * An image request decoded at an explicit size, so the draw shares Coil's cache
 * entry with the prefetch that warmed it. Non-composable form for call sites
 * that already cache the request themselves.
 */
fun artworkRequest(
    context: Context,
    url: String?,
    width: Int?,
    height: Int?,
    scale: Scale = Scale.FILL
): ImageRequest? {
    val target = url ?: return null
    val builder = ImageRequest.Builder(context).data(target).crossfade(false)
    if (width != null && height != null) builder.size(width, height).scale(scale)
    return builder.build()
}

/**
 * A poster, at the size of the largest surface one is ever drawn on.
 *
 * A resting tile is 208 px, but the wide hero slot is 600 px and it falls back
 * to the poster when a title has no landscape still. Decoding the prefetch
 * smaller than that would cap what the card can show, whatever the source
 * resolution — so these track the widest case, not the common one.
 */
const val PosterTargetWidth = 640
const val PosterTargetHeight = 960

/** Cast and crew headshots: 104 dp (208 px) wide, 2:3. */
const val PersonTargetWidth = 320
const val PersonTargetHeight = 480

/** The small round face on a credits list row: 44 dp (88 px). */
const val FaceTargetWidth = 176
const val FaceTargetHeight = 176

/** A studio/network logo plate: 56 dp (112 px), drawn FIT. */
const val StudioLogoTarget = 224

/**
 * The hero title logo box, in pixels, for a given [density].
 *
 * A logo is drawn with `ContentScale.Fit` in a 46 dp tall slot up to 470 dp
 * wide. Prefetching and drawing at *this* box with `Scale.FIT` makes both share
 * one Coil cache entry, so the logo is already decoded the frame the hero
 * changes — decoding it at a different size or scale (which is what made it the
 * only slow asset on the home) is what to avoid.
 */
/**
 * Dedicated in-memory LRU cache for decoded Home title wordmarks (`ImageBitmap`).
 *
 * Coil's shared `MemoryCache` is regularly thrashed by large 1920x1080 hero
 * bitmaps (8.3 MB) and 1280x720 billboards (3.7 MB), evicting tiny ~150 KB
 * title logos, and `AsyncImage` still incurs async coroutine + painter dispatch
 * on every row switch. Holding the small decoded wordmarks here (~12 MB cap)
 * lets `HeroBlock` draw them synchronously on Frame 0.
 */
object LogoBitmapCache {
    private const val MaxBytes = 12 * 1024 * 1024
    private val cache = object : LruCache<String, ImageBitmap>(MaxBytes) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width * value.height * 4).coerceAtLeast(1024)
    }
    private val inflight = Collections.synchronizedSet(mutableSetOf<String>())

    fun get(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        return cache.get(url)
    }

    fun putDrawable(url: String?, drawable: Drawable?) {
        if (url.isNullOrBlank() || drawable == null) return
        if (cache.get(url) != null) return
        val bmp = (drawable as? BitmapDrawable)?.bitmap ?: return
        val safe = if (bmp.config == Bitmap.Config.HARDWARE) {
            bmp.copy(Bitmap.Config.ARGB_8888, false) ?: return
        } else {
            bmp
        }
        cache.put(url, safe.asImageBitmap())
    }

    suspend fun prefetch(context: Context, url: String?, width: Int, height: Int) {
        if (url.isNullOrBlank() || cache.get(url) != null) return
        if (!inflight.add(url)) return
        try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(width, height)
                .scale(Scale.FIT)
                .allowHardware(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
            val result = context.imageLoader.execute(request)
            if (result is SuccessResult) {
                putDrawable(url, result.drawable)
            }
        } finally {
            inflight.remove(url)
        }
    }

    fun clear() {
        cache.evictAll()
        inflight.clear()
    }
}

fun logoDrawSize(density: Float): Pair<Int, Int> =
    (470f * density).toInt().coerceAtLeast(1) to (46f * density).toInt().coerceAtLeast(1)