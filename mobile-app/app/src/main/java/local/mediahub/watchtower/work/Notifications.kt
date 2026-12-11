package local.mediahub.watchtower.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import local.mediahub.watchtower.MainActivity
import local.mediahub.watchtower.R

object Notifications {
    const val CHANNEL_OPS = "ops_watch"
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_DIGEST = "digest"
    const val CHANNEL_UPDATES = "updates"
    const val ID_OPS = 1001
    const val ID_ALERT_BASE = 2000
    const val ID_UPDATE_BASE = 3000

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_OPS, "Ops Watch", NotificationManager.IMPORTANCE_LOW).apply {
                description = "A persistent beacon while an AI agent is working."
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Stalled agents, failed automations, low credit and service problems."
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DIGEST, "Daily digest", NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_UPDATES, "Updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Short progress notes from the AI agent."
            }
        )
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun contentIntent(context: Context, deepLink: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (deepLink != null) data = android.net.Uri.parse(deepLink)
        }
        return PendingIntent.getActivity(
            context, deepLink?.hashCode() ?: 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun opsNotification(context: Context, title: String, body: String): android.app.Notification {
        return NotificationCompat.Builder(context, CHANNEL_OPS)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(contentIntent(context))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    fun alert(context: Context, id: String, title: String, body: String, severity: String): android.app.Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(contentIntent(context, "mediahub://alert/$id"))
        if (severity == "critical") builder.setPriority(NotificationCompat.PRIORITY_HIGH)
        return builder.build()
    }

    /**
     * A short note the agent pushed through the server's notification queue.
     * Informational notes get their own channel; warnings and criticals reuse
     * the alert channel so they can interrupt.
     */
    fun update(
        context: Context,
        id: String,
        title: String,
        body: String,
        severity: String,
        link: String?
    ): android.app.Notification {
        val critical = severity == "critical"
        val channel = if (critical || severity == "warning") CHANNEL_ALERTS else CHANNEL_UPDATES
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(contentIntent(context, link ?: "mediahub://home"))
            .setCategory(if (critical) NotificationCompat.CATEGORY_ERROR else NotificationCompat.CATEGORY_MESSAGE)
        if (critical) builder.setPriority(NotificationCompat.PRIORITY_HIGH)
        return builder.build()
    }

    fun post(context: Context, id: Int, notification: android.app.Notification) {
        if (!canPost(context)) return
        try { NotificationManagerCompat.from(context).notify(id, notification) } catch (_: SecurityException) {}
    }
}
