package local.mediahub.watchtower

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.work.AlertWorker
import local.mediahub.watchtower.work.Notifications
import local.mediahub.watchtower.work.WidgetUpdater
import java.util.concurrent.TimeUnit

class WatchtowerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        Notifications.ensureChannels(this)
        scheduleWork()
    }

    private fun scheduleWork() {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val alerts = PeriodicWorkRequestBuilder<AlertWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            AlertWorker.NAME, ExistingPeriodicWorkPolicy.KEEP, alerts
        )
        val widget = PeriodicWorkRequestBuilder<WidgetUpdater>(30, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            WidgetUpdater.NAME, ExistingPeriodicWorkPolicy.KEEP, widget
        )
    }
}
