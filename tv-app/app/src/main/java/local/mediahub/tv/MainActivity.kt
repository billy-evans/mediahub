package local.mediahub.tv

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import local.mediahub.tv.home.HomeFeedWorker
import local.mediahub.tv.home.HomeIntegration
import local.mediahub.tv.ui.AppRoot
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.theme.MediaHubTheme

class MainActivity : ComponentActivity() {

    /** Set by an inbound `mediahub://` link or a voice search; consumed by the UI. */
    private val deepLink = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // A TV is always watching: never dim while browsing or playing.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        deepLink.value = linkFromIntent(intent)

        // Keep the Google TV home rows fresh, even while the app is closed.
        HomeFeedWorker.schedule(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { HomeIntegration.syncNow(this@MainActivity) }
        }

        setContent {
            MediaHubTheme {
                val vm: AppViewModel = viewModel()
                androidx.compose.runtime.DisposableEffect(vm) {
                    vm.onRestartRequested = {
                        local.mediahub.tv.core.AppRestarter.restart(this@MainActivity)
                    }
                    vm.onDpadKeyRequested = { keyName ->
                        val keyCode = when (keyName.lowercase().trim()) {
                            "up" -> KeyEvent.KEYCODE_DPAD_UP
                            "down" -> KeyEvent.KEYCODE_DPAD_DOWN
                            "left" -> KeyEvent.KEYCODE_DPAD_LEFT
                            "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
                            "center", "ok", "select" -> KeyEvent.KEYCODE_DPAD_CENTER
                            "back" -> KeyEvent.KEYCODE_BACK
                            "menu" -> KeyEvent.KEYCODE_MENU
                            else -> 0
                        }
                        if (keyCode != 0) {
                            window.decorView.post {
                                runCatching {
                                    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                                    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
                                }
                            }
                        }
                    }
                    onDispose {
                        vm.onRestartRequested = null
                        vm.onDpadKeyRequested = null
                    }
                }
                // Every cover reads its label look from here, so the hub's
                // label editor reaches all of them without a rebuild.
                androidx.compose.runtime.CompositionLocalProvider(
                    local.mediahub.tv.ui.components.LocalLabelConfig provides vm.labelConfig,
                    local.mediahub.tv.ui.components.LocalTvDesignConfig provides vm.designConfig
                ) {
                    AppRoot(
                        vm = vm,
                        deepLink = deepLink.value,
                        onDeepLinkConsumed = { deepLink.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        linkFromIntent(intent)?.let { link ->
            // Clearing first, then setting on the next dispatch, so the SAME
            // link twice in a row still counts as a new instruction: a state
            // write of an equal value does not recompose, and the second press
            // of a Watch Next card would otherwise do nothing.
            deepLink.value = null
            window.decorView.post { deepLink.value = link }
        }
    }

    /**
     * Turns launcher, Assistant and voice-search intents into one URL shape the
     * app already understands.
     */
    private fun linkFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        val action = intent.action
        // Holding the assistant role means the remote's mic button launches
        // this activity. It opens Search on the listening panel at once; the
        // words keep arriving through the system recogniser, not through a
        // private listening system of our own.
        if (action == Intent.ACTION_ASSIST || action == "android.intent.action.VOICE_ASSIST") {
            return "mediahub://search?voice=1"
        }
        if (action == Intent.ACTION_SEARCH ||
            action == "com.google.android.gms.actions.SEARCH_ACTION"
        ) {
            val query = intent.getStringExtra(SearchManager.QUERY)
            return if (query.isNullOrBlank()) "mediahub://search" else "mediahub://search?q=" + Uri.encode(query)
        }
        // "Play Dune on MediaHub" is a play request, not a browse request: the
        // app resolves the best match and starts it.
        if (action == "android.media.action.MEDIA_PLAY_FROM_SEARCH") {
            val query = intent.getStringExtra(SearchManager.QUERY)
            return if (query.isNullOrBlank()) "mediahub://search" else "mediahub://play?q=" + Uri.encode(query)
        }
        if (action == Intent.ACTION_VIEW) return intent.dataString
        return null
    }
}
