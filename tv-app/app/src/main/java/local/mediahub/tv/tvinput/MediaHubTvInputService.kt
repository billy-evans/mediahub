package local.mediahub.tv.tvinput

import android.content.Context
import android.media.tv.TvInputService
import android.util.Log
import local.mediahub.tv.home.HomeIntegration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The TV input itself.
 *
 * MediaHub is a catalogue, not a tuner, so there is no live stream to hand a
 * session: the value of the input is its channels and their programmes, which
 * the system reads straight from the TV provider. Returning no session is the
 * documented "this input has nothing to play directly" answer; every programme
 * opens the app through its own deep link.
 */
class MediaHubTvInputService : TvInputService() {

    override fun onCreateSession(inputId: String): Session? {
        Log.i("MhTvInput", "session requested for $inputId — catalogue input, none needed")
        return null
    }
}

/**
 * Runs when the system (or the Live tab's "set up" flow) asks MediaHub to
 * install its programmes. It refreshes the catalogue and then closes, so the
 * viewer is never left looking at a setup screen.
 */
class MediaHubTvInputSetupActivity : android.app.Activity() {

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val appContext: Context = applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { HomeIntegration.syncNow(appContext) }
            runOnUiThread { finish() }
        }
    }
}
