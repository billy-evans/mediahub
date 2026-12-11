package local.mediahub.tv.core

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import local.mediahub.tv.MainActivity

/**
 * Clean, reliable Android TV in-app process restart.
 *
 * Waits briefly on the main looper so an in-flight toast or acknowledgment
 * flushes before relaunching the root task and exiting the current process.
 */
object AppRestarter {

    fun restart(activity: Activity) {
        val launchIntent = activity.packageManager.getLaunchIntentForPackage(activity.packageName)
            ?: Intent(activity, MainActivity::class.java)
        val component = launchIntent.component
            ?: Intent(activity, MainActivity::class.java).component
        val restartIntent = Intent.makeRestartActivityTask(component)
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                activity.startActivity(restartIntent)
                activity.finishAffinity()
            }
            Runtime.getRuntime().exit(0)
        }, 150L)
    }
}
