package com.pulse.card.tommy.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.pulse.card.tommy.data.AlertEntity
import com.pulse.card.ui.MainActivity

object Notifier {
    private const val CH_DIGEST = "digest"
    private const val CH_SNOOZE = "snooze"

    fun ensureChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_DIGEST, "Digest", NotificationManager.IMPORTANCE_LOW).apply { description = "Summary of muted alerts" })
        nm.createNotificationChannel(NotificationChannel(CH_SNOOZE, "Snoozed alerts", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun open(c: Context, tab: String) = PendingIntent.getActivity(
        c, tab.hashCode(), Intent(c, MainActivity::class.java).putExtra("tab", tab).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun digest(c: Context, count: Int, summary: String, apps: List<String>) {
        ensureChannels(c)
        val n = NotificationCompat.Builder(c, CH_DIGEST)
            .setSmallIcon(com.pulse.card.R.drawable.ic_stat_tommy)
            .setContentTitle("$count alerts muted since your last digest")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary + "\n\nFrom: " + apps.joinToString(", ")))
            .setContentIntent(open(c, "inbox")).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java).notify(1, n)
    }

    fun snoozed(c: Context, a: AlertEntity) {
        ensureChannels(c)
        val n = NotificationCompat.Builder(c, CH_SNOOZE)
            .setSmallIcon(com.pulse.card.R.drawable.ic_stat_tommy)
            .setContentTitle("${a.appName}: ${a.title}".take(60))
            .setContentText(a.text).setStyle(NotificationCompat.BigTextStyle().bigText(a.text))
            .setContentIntent(open(c, "inbox")).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java).notify((1000 + a.id % 100000).toInt(), n)
    }
}
