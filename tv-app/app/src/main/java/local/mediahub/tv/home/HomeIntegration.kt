package local.mediahub.tv.home

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import local.mediahub.tv.MediaHubApp
import local.mediahub.tv.R
import local.mediahub.tv.core.MediaHubJson
import local.mediahub.tv.tvinput.TvInputPublisher
import local.mediahub.tv.tvinput.TvProgram
import local.mediahub.tv.tvinput.TvShelf

/**
 * Puts the user's MediaHub library on the Google TV home screen.
 *
 * Two things are published, both from the gateway's `/tv-api/feed`:
 *  - Watch Next cards for anything part-watched, so "resume" works from the
 *    launcher without opening the app;
 *  - "Recommended For You" and "Trending Now" rows.
 *
 * The same feed the WebView build used feeds this, so both apps can never
 * disagree about what is trending.
 */
object HomeIntegration {

    private const val TAG = "MhHome"
    private const val PREFS = "mediahub_tv_channels"
    private val lock = Any()

    suspend fun syncNow(context: Context) {
        val app = context.applicationContext as? MediaHubApp ?: return
        val api = app.container.api
        api.initialise()
        if (!api.hasSession()) return

        val payload = runCatching { api.getRaw("/tv-api/feed", timeoutSeconds = 25) }.getOrNull() ?: return
        val feed = runCatching { MediaHubJson.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return

        synchronized(lock) {
            runCatching {
                syncWatchNext(app, feed.array("continueWatching"))
                syncChannel(app, "for-you", "Recommended For You", feed.array("forYou"), isDefault = true)
                syncChannel(app, "trending", "Trending Now", feed.array("trending"), isDefault = false)
                syncChannel(app, "my-list", "My List", feed.array("myList"), isDefault = false)
                syncChannel(app, "new-releases", "New on MediaHub", feed.array("newReleases"), isDefault = false)
                syncChannel(app, "top-rated", "Top Rated", feed.array("topRated"), isDefault = false)
                publishTvInput(app, feed)
                syncShortcuts(app, feed.array("continueWatching"), feed.array("trending"))
                Log.i(TAG, "home sync complete: ${debugInfo(app)}")
            }.onFailure { Log.w(TAG, "home sync failed", it) }
        }
    }

    /** What this app currently has published; useful in `adb logcat` after a sync. */
    private fun debugInfo(ctx: Context): String {
        var watchNext = 0
        ctx.contentResolver.query(
            TvContractCompat.WatchNextPrograms.CONTENT_URI,
            WatchNextProgram.PROJECTION, null, null, null
        )?.use { watchNext = it.count }

        val channels = StringBuilder()
        ctx.contentResolver.query(
            TvContractCompat.Channels.CONTENT_URI,
            arrayOf(TvContractCompat.Channels._ID, TvContractCompat.Channels.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                var programs = 0
                ctx.contentResolver.query(
                    TvContractCompat.buildPreviewProgramsUriForChannel(id),
                    arrayOf(TvContractCompat.PreviewPrograms._ID), null, null, null
                )?.use { programs = it.count }
                channels.append(cursor.getString(1)).append('=').append(programs).append(' ')
            }
        }
        return "watchNext=$watchNext channels[$channels]"
    }

    // ---------------------------------------------------------------- Watch Next

    private fun syncWatchNext(ctx: Context, items: List<JsonObject>) {
        val resolver = ctx.contentResolver
        val existing = LinkedHashMap<String, Long>()
        resolver.query(
            TvContractCompat.WatchNextPrograms.CONTENT_URI,
            WatchNextProgram.PROJECTION, null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val program = WatchNextProgram.fromCursor(cursor)
                val key = program.internalProviderId
                if (!key.isNullOrEmpty()) existing[key] = program.id
            }
        }

        val keep = HashSet<String>()
        items.forEach { item ->
            val key = item.str("key")
            if (key.isEmpty()) return@forEach
            keep += key
            val isTv = item.str("mediaType") == "tv"

            val builder = WatchNextProgram.Builder()
                .setType(
                    if (isTv) TvContractCompat.PreviewPrograms.TYPE_TV_EPISODE
                    else TvContractCompat.PreviewPrograms.TYPE_MOVIE
                )
                .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                .setLastEngagementTimeUtcMillis(
                    item.long("lastEngagementMs").takeIf { it > 0 } ?: System.currentTimeMillis()
                )
                .setTitle(item.str("title"))
                .setDescription(item.str("description"))
                .setInternalProviderId(key)
                .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3)
                .setLastPlaybackPositionMillis(item.long("positionMs").toInt())
                .setDurationMillis(item.long("durationMs").toInt())
                .setIntent(deepLink(ctx, item.str("link")))

            item.str("posterUrl").takeIf { it.isNotEmpty() }?.let { builder.setPosterArtUri(Uri.parse(it)) }
            item.str("backdropUrl").takeIf { it.isNotEmpty() }?.let {
                builder.setThumbnailUri(Uri.parse(it))
                builder.setThumbnailAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
            }
            // Apps that appear on the launcher's Continue watching row all carry
            // a channel logo; without one the launcher has nothing to draw on
            // the card and skips it.
            logoUri(ctx)?.let { builder.setLogoUri(it) }
            if (isTv) {
                builder.setSeasonNumber(item.long("season").toInt())
                builder.setEpisodeNumber(item.long("episode").toInt())
                item.str("episodeTitle").takeIf { it.isNotEmpty() }?.let { builder.setEpisodeTitle(it) }
            }

            val values = builder.build().toContentValues()
            val id = existing[key]
            if (id != null) {
                resolver.update(TvContractCompat.buildWatchNextProgramUri(id), values, null, null)
            } else {
                runCatching { resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, values) }
                    .onFailure { Log.w(TAG, "watch next insert failed", it) }
            }
        }

        existing.forEach { (key, id) ->
            if (key !in keep) {
                runCatching { resolver.delete(TvContractCompat.buildWatchNextProgramUri(id), null, null) }
            }
        }
    }

    // ---------------------------------------------------------------- TV input

    /**
     * Fills the Live tab's channels: one per shelf, each holding that shelf's
     * titles as programmes. Wrapped in runCatching because a device without a
     * TV provider (a phone, an emulator) will reject the writes.
     */
    private fun publishTvInput(ctx: Context, feed: JsonObject) {
        val shelves = listOf(
            TvShelf("continue-watching", "Continue Watching", feed.array("continueWatching").asPrograms()),
            TvShelf("for-you", "Recommended For You", feed.array("forYou").asPrograms()),
            TvShelf("trending", "Trending Now", feed.array("trending").asPrograms()),
            TvShelf("my-list", "My List", feed.array("myList").asPrograms()),
            TvShelf("new", "New on MediaHub", feed.array("newReleases").asPrograms()),
            TvShelf("top", "Top Rated", feed.array("topRated").asPrograms())
        )
        runCatching { TvInputPublisher.publish(ctx, shelves) }
            .onFailure { Log.w(TAG, "tv input publish failed", it) }
    }

    private fun List<JsonObject>.asPrograms(): List<TvProgram> = mapNotNull { item ->
        val title = item.str("title")
        val link = item.str("link")
        if (title.isEmpty() || link.isEmpty()) {
            null
        } else {
            TvProgram(
                title = title,
                description = item.str("description"),
                artworkUrl = item.str("backdropUrl").ifEmpty { item.str("posterUrl") },
                link = link
            )
        }
    }

    // ---------------------------------------------------------------- shortcuts

    /**
     * Launcher shortcuts: long-pressing the app icon offers Search, My List and
     * the first few part-watched titles. Some Google TV launchers do not
     * surface third-party Watch Next cards, but dynamic shortcuts work on every
     * launcher.
     */
    private fun syncShortcuts(
        ctx: Context,
        continueWatching: List<JsonObject>,
        trending: List<JsonObject>
    ) {
        val shortcuts = mutableListOf<ShortcutInfoCompat>()

        fun add(id: String, short: String, long: String, link: String) {
            shortcuts += ShortcutInfoCompat.Builder(ctx, id)
                .setShortLabel(short.take(40))
                .setLongLabel(long.take(80))
                .setIcon(IconCompat.createWithResource(ctx, R.drawable.app_banner))
                .setIntent(deepLink(ctx, link))
                .build()
        }

        add("search", "Search", "Search MediaHub", "mediahub://search")
        add("my-list", "My List", "Open My List", "mediahub://list")

        continueWatching.take(3).forEachIndexed { index, item ->
            val title = item.str("title")
            val link = item.str("link")
            if (title.isNotEmpty() && link.isNotEmpty()) {
                add("resume-$index", "Resume ${title.take(22)}", "Resume $title", link)
            }
        }
        if (shortcuts.size < 5) {
            trending.take(5 - shortcuts.size).forEachIndexed { index, item ->
                val title = item.str("title")
                val link = item.str("link")
                if (title.isNotEmpty() && link.isNotEmpty()) {
                    add("trend-$index", title.take(22), "View $title", link)
                }
            }
        }

        runCatching { ShortcutManagerCompat.setDynamicShortcuts(ctx, shortcuts) }
            .onFailure { Log.w(TAG, "shortcut sync failed", it) }
    }

    // ------------------------------------------------------------ Channels

    /**
     * A content:// URI for the app banner, which the TV provider can read
     * through our FileProvider. Generated once and cached.
     */
    private fun logoUri(ctx: Context): Uri? = runCatching {
        val file = java.io.File(ctx.cacheDir, "mediahub_channel_logo.png")
        if (!file.exists() || file.length() == 0L) {
            java.io.FileOutputStream(file).use { out ->
                logoBitmap(ctx).compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
        androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
    }.getOrNull()

    private fun logoBitmap(ctx: Context): Bitmap {
        val drawable = ctx.resources.getDrawable(R.drawable.app_banner, ctx.theme)
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, 256, 256)
        drawable.draw(canvas)
        return bitmap
    }

    private fun syncChannel(
        ctx: Context,
        key: String,
        name: String,
        items: List<JsonObject>,
        isDefault: Boolean
    ) {
        val helper = PreviewChannelHelper(ctx)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var channelId = prefs.getLong("channel_$key", -1L)

        if (items.isEmpty() && channelId == -1L) return

        val channel = PreviewChannel.Builder()
            .setDisplayName(name)
            .setDescription("From your MediaHub library")
            .setAppLinkIntent(deepLink(ctx, "mediahub://home"))
            .setLogo(logoBitmap(ctx))
            .build()

        if (channelId == -1L) {
            channelId = runCatching {
                if (isDefault) helper.publishDefaultChannel(channel) else helper.publishChannel(channel)
            }.getOrElse {
                Log.w(TAG, "publish channel $key failed", it)
                -1L
            }
            if (channelId == -1L) return
            prefs.edit().putLong("channel_$key", channelId).apply()
        } else {
            runCatching { helper.updatePreviewChannel(channelId, channel) }
        }

        val resolver = ctx.contentResolver
        val programsUri = TvContractCompat.buildPreviewProgramsUriForChannel(channelId)
        resolver.query(programsUri, arrayOf(TvContractCompat.PreviewPrograms._ID), null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val programId = cursor.getLong(0)
                runCatching {
                    resolver.delete(
                        ContentUris.withAppendedId(TvContractCompat.PreviewPrograms.CONTENT_URI, programId),
                        null, null
                    )
                }
            }
        }

        items.forEachIndexed { index, item ->
            val isTv = item.str("mediaType") == "tv"
            val builder = PreviewProgram.Builder()
                .setChannelId(channelId)
                .setType(
                    if (isTv) TvContractCompat.PreviewPrograms.TYPE_TV_SERIES
                    else TvContractCompat.PreviewPrograms.TYPE_MOVIE
                )
                .setTitle(item.str("title"))
                .setDescription(item.str("description"))
                .setInternalProviderId(item.str("key"))
                .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3)
                .setWeight(1000 - index)
                .setIntent(deepLink(ctx, item.str("link")))
            item.str("posterUrl").takeIf { it.isNotEmpty() }?.let { builder.setPosterArtUri(Uri.parse(it)) }
            item.str("backdropUrl").takeIf { it.isNotEmpty() }?.let {
                builder.setThumbnailUri(Uri.parse(it))
                builder.setThumbnailAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
            }
            runCatching { helper.publishPreviewProgram(builder.build()) }
                .onFailure { Log.w(TAG, "publish program failed", it) }
        }
    }

    private fun deepLink(ctx: Context, uri: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            .setPackage(ctx.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    // ---------------------------------------------------------------- helpers

    private fun JsonObject.array(key: String): List<JsonObject> =
        (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    private fun JsonObject.str(key: String): String = this[key].content()

    private fun JsonObject.long(key: String): Long = this[key].content().toLongOrNull() ?: 0L

    private fun JsonElement?.content(): String = when (this) {
        null, is JsonNull -> ""
        is JsonPrimitive -> content
        else -> ""
    }
}
