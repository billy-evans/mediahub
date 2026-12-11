package local.mediahub.tv.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The launcher asks apps to (re)publish their home-screen rows after a reset or
 * a fresh install; this is that hook.
 */
class InitializeProgramsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HomeFeedWorker.schedule(context)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                HomeIntegration.syncNow(context)
            } finally {
                pending.finish()
            }
        }
    }
}
