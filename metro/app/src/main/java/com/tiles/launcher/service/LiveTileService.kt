package com.tiles.launcher.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.tiles.launcher.data.Notif
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-process feed of recent notifications per package, consumed by live tiles. */
object LiveFeed {
    val feed = MutableStateFlow<Map<String, List<Notif>>>(emptyMap())
    val connected = MutableStateFlow(false)

    fun push(n: Notif) = feed.update { m ->
        val list = (listOf(n) + (m[n.pkg] ?: emptyList()).filter { it.title != n.title || it.text != n.text }).take(5)
        m + (n.pkg to list)
    }
    fun clear(pkg: String) = feed.update { it - pkg }
}

class LiveTileService : NotificationListenerService() {
    override fun onListenerConnected() {
        LiveFeed.connected.value = true
        activeNotifications?.forEach { handle(it) }
    }
    override fun onListenerDisconnected() { LiveFeed.connected.value = false }
    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // When the user clears everything for an app from the shade, calm the tile too.
        val stillActive = activeNotifications?.any { it.packageName == sbn.packageName && !it.isOngoing } ?: true
        if (!stillActive) LiveFeed.clear(sbn.packageName)
    }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        LiveFeed.push(Notif(sbn.packageName, title, text, sbn.postTime))
    }
}
