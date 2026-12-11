package local.mediahub.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import local.mediahub.tv.core.AppContainer

/**
 * One Coil loader for the whole app.
 *
 * Crossfade is off deliberately: a fading tile is an extra composited layer per
 * image, and a grid scrolling past thirty of them pays for every one of them.
 * The rest of the interface already swaps artwork with a hard cut (the billboard
 * keeps the last picture underneath instead), so this matches it and costs less.
 */
class MediaHubApp : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .crossfade(false)
            // Title logos from TMDB are SVGs; without this decoder they would
            // fail and every title would fall back to its text name.
            .components { add(SvgDecoder.Factory()) }
            .build()


    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
