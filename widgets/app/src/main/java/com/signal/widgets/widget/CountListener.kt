package com.signal.widgets.widget

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow

/** Counts active, clearable notifications for the Notifications signal. -1 = no access. */
class CountListener : NotificationListenerService() {
    companion object { val count = MutableStateFlow(-1) }
    private fun recount() {
        count.value = activeNotifications?.count { it.isClearable && it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 } ?: -1
        SignalWidget.updateAll(this)
    }
    override fun onListenerConnected() = recount()
    override fun onListenerDisconnected() { count.value = -1 }
    override fun onNotificationPosted(sbn: StatusBarNotification) = recount()
    override fun onNotificationRemoved(sbn: StatusBarNotification) = recount()
}
