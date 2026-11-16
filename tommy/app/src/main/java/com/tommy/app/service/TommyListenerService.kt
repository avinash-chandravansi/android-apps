package com.tommy.app.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.tommy.app.TommyApp
import com.tommy.app.classify.ActionExtractor
import com.tommy.app.classify.Incoming
import com.tommy.app.data.AlertEntity
import kotlinx.coroutines.*

class TommyListenerService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app get() = application as TommyApp

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val key = sbn.key; val pkg = sbn.packageName; val category = n.category
        val rank = Ranking().also { currentRanking.getRanking(key, it) }
        val inc = Incoming(pkg, appLabel(pkg), title, text, category, rank.importance, rank.isConversation, rank.channel?.id.orEmpty())

        scope.launch {
            val s = app.settings.current()
            if (s.paused) return@launch
            val d = app.pipeline.classify(inc)
            if (!d.passed) cancelNotification(key)
            val now = System.currentTimeMillis()
            val id = app.db.dao().insert(AlertEntity(
                pkg = pkg, appName = inc.appName, title = title, text = text, time = now,
                priority = d.priority, source = d.source, reason = d.reason, passed = d.passed,
            ))
            if (s.extractActions) ActionExtractor.extract(id, inc, now).forEach { a ->
                if (a.payload.isEmpty() || app.db.actions().dup(a.type, a.payload, now - 6 * 3600_000L) == 0) app.db.actions().insert(a)
            }
        }
    }

    override fun onListenerConnected() {
        scope.launch {
            app.db.dao().prune(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
            val s = app.settings.current()
            DigestWorker.schedule(this@TommyListenerService, s.digestHours, s.digestEnabled)
        }
    }

    private fun appLabel(pkg: String) = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrElse { pkg }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
