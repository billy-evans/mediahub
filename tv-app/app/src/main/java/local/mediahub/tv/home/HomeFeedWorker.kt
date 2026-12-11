package local.mediahub.tv.home

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit

/**
 * Refreshes the Google TV home rows even while the app is closed, so something
 * watched on a phone still turns up as "continue watching" on the TV.
 */
class HomeFeedWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result {
        runBlocking { runCatching { HomeIntegration.syncNow(applicationContext) } }
        return Result.success()
    }

    companion object {
        private const val NAME = "mediahub-home-feed"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<HomeFeedWorker>(30, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
