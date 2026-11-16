package com.pulse.card.feed

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.pulse.card.widget.PulseWidget

class Listener : NotificationListenerService() {
    override fun onListenerConnected() {
        Feed.connected.value = true
        val ranking = currentRanking
        activeNotifications?.sortedBy { it.postTime }?.forEach { sbn ->
            Feed.parse(this, sbn, Ranking().takeIf { ranking.getRanking(sbn.key, it) })?.let(Feed::upsert)
        }
        PulseWidget.request(this)
    }
    override fun onListenerDisconnected() { Feed.connected.value = false }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        val item = Feed.parse(this, sbn, Ranking().takeIf { rankingMap.getRanking(sbn.key, it) }) ?: return
        Feed.upsert(item); PulseWidget.request(this); Summarizer.onNewItem(this)
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        Feed.dismissed(sbn.key); PulseWidget.request(this)
    }
}
