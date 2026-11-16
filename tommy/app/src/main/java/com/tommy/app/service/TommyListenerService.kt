package com.tommy.app.service

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.tommy.app.TommyApp
import com.tommy.app.classify.Incoming
import com.tommy.app.data.AlertEntity
import kotlinx.coroutines.*

class TommyListenerService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app get() = application as TommyApp

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        // Skip things the user can't swipe away (media players, foreground services) and group headers.
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val key = sbn.key
        val pkg = sbn.packageName
        val category = n.category
        val rank = Ranking().also { getCurrentRanking().getRanking(key, it) }
        val sysImportance = rank.importance
        val conversation = rank.isConversation
        val channel = rank.channel?.id.orEmpty()
        scope.launch {
            val s = app.settings.current()
            if (s.paused) return@launch
            val label = appLabel(pkg)
            val d = app.pipeline.classify(Incoming(pkg, label, title, text, category, sysImportance, conversation, channel))
            if (!d.passed) cancelNotification(key)
            app.db.dao().insert(
                AlertEntity(
                    pkg = pkg, appName = label, title = title, text = text,
                    time = System.currentTimeMillis(), priority = d.priority,
                    source = d.source, reason = d.reason, passed = d.passed,
                )
            )
        }
    }

    override fun onListenerConnected() {
        scope.launch { app.db.dao().prune(System.currentTimeMillis() - 30L * 24 * 3600 * 1000) }
    }

    private fun appLabel(pkg: String) = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrElse { pkg }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
