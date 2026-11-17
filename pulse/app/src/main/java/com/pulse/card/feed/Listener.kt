package com.pulse.card.feed

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.pulse.card.App
import com.pulse.card.tommy.classify.ActionExtractor
import com.pulse.card.tommy.classify.Incoming
import com.pulse.card.tommy.data.AlertEntity
import com.pulse.card.tommy.service.DigestWorker
import com.pulse.card.widget.PulseWidget
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/**
 * The one notification listener. Every notification feeds two things:
 *  - Tommy triage: classify, mute below your threshold, keep in the inbox, pull out actions.
 *  - Pulse widget feed: what the slideshow card shows.
 */
class Listener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app get() = application as App

    /** Notifications Tommy itself removed from the shade (muted): not a user dismissal. */
    private val mutedByTommy = ConcurrentHashMap.newKeySet<String>()

    override fun onListenerConnected() {
        Feed.connected.value = true
        val ranking = currentRanking
        activeNotifications?.sortedBy { it.postTime }?.forEach { sbn ->
            Feed.parse(this, sbn, Ranking().takeIf { ranking.getRanking(sbn.key, it) })?.let(Feed::upsert)
        }
        PulseWidget.request(this)
        scope.launch {
            app.db.dao().prune(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
            val s = app.settings.current()
            DigestWorker.schedule(this@Listener, s.digestHours, s.digestEnabled)
        }
    }
    override fun onListenerDisconnected() { Feed.connected.value = false }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        val ranking = Ranking().takeIf { rankingMap.getRanking(sbn.key, it) }
        Feed.parse(this, sbn, ranking)?.let { Feed.upsert(it); PulseWidget.request(this); Summarizer.onNewItem(this) }
        triage(sbn, ranking)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (mutedByTommy.remove(sbn.key)) return      // Tommy muted it; the feed already knows
        Feed.dismissed(sbn.key); PulseWidget.request(this)
    }

    /** Tommy: classify, maybe mute, store in the inbox, extract actions. */
    private fun triage(sbn: StatusBarNotification, rank: Ranking?) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val key = sbn.key; val pkg = sbn.packageName
        val inc = Incoming(pkg, Feed.appLabel(this, pkg), title, text, n.category,
            rank?.importance ?: -1, android.os.Build.VERSION.SDK_INT >= 30 && rank?.isConversation == true, rank?.channel?.id.orEmpty())

        scope.launch {
            val s = app.settings.current()
            if (s.paused) return@launch
            val d = app.pipeline.classify(inc)
            if (!d.passed) {
                mutedByTommy.add(key); Feed.markMuted(key); PulseWidget.request(this@Listener)
                cancelNotification(key)
            }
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

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
