package local.mediahub.watchtower

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.ui.AppRoot
import local.mediahub.watchtower.ui.theme.WatchtowerTheme
import local.mediahub.watchtower.work.Notifications
import local.mediahub.watchtower.work.OpsWatchService

/** Deep links are surfaced to the composable tree through this holder. */
object DeepLinks {
    private val _uri = MutableStateFlow<Uri?>(null)
    val uri: StateFlow<Uri?> = _uri
    fun push(uri: Uri?) { if (uri != null) _uri.value = uri }
    fun consume() { _uri.value = null }
}

class MainActivity : FragmentActivity() {
    private val requestNotifications = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or denied — the user can change it later in Settings */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Graph.init(applicationContext)
        // Android 13+ denies notifications until the app asks, so the agent's
        // update channel would post into the void. Ask once, on launch.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifications.canPost(this)) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Bring the 30-second beacon up now, not only after the next reboot: it
        // is the fast path for agent updates while the app is backgrounded.
        lifecycleScope.launch {
            if (Graph.prefs.opsWatch.first()) OpsWatchService.start(this@MainActivity)
        }
        DeepLinks.push(intent?.data)
        setContent {
            WatchtowerTheme { AppRoot() }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLinks.push(intent.data)
    }

    override fun onResume() {
        super.onResume()
        lastBackgroundAt = 0L
    }

    override fun onPause() {
        super.onPause()
        lastBackgroundAt = System.currentTimeMillis()
    }

    companion object {
        @Volatile var lastBackgroundAt: Long = 0L
    }
}
