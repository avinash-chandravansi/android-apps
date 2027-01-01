package com.pulse.card

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.pulse.card.alert.LayingDetector
import com.pulse.card.alert.UrgentAlert
import com.pulse.card.feed.FeedItem
import com.pulse.card.feed.Kind

/** Debug builds only. */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val ctx = c.applicationContext
        Thread {
            when (i.action) {
                // Sender flags of current SMS/RCS notifications (no message text): is it a bot, a saved contact, important?
                "com.pulse.card.DEBUG_SENDERS" -> com.pulse.card.feed.Listener.instance?.activeNotifications?.filter { it.packageName == "com.google.android.apps.messaging" }?.forEach { sbn ->
                    val ex = sbn.notification.extras
                    val msgs = (ex.getParcelableArray(android.app.Notification.EXTRA_MESSAGES) as Array<android.os.Parcelable>?)?.let { android.app.Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }.orEmpty()
                    val p = msgs.lastOrNull()?.senderPerson
                    Log.i("UrgentAlert", "sender title=${ex.getCharSequence(android.app.Notification.EXTRA_TITLE)} bot=${p?.isBot} important=${p?.isImportant} uri=${p?.uri?.substringBefore(":")}:… key=${p?.key != null} messages=${msgs.size}")
                }
                "com.pulse.card.DEBUG_RETRIAGE" -> com.pulse.card.feed.Listener.instance?.retriageShade()
                "com.pulse.card.DEBUG_POCKET_CHECK" -> Log.i("UrgentAlert", "debug pocket check: ${LayingDetector.read(ctx) ?: "no sensor data"}")
                // Remove what shell-posted test notifications left behind: their inbox rows, actions and cached Gemini results.
                "com.pulse.card.DEBUG_CLEAN_TEST" -> kotlinx.coroutines.runBlocking {
                    val app = ctx as App
                    app.db.dao().deleteByPkg("com.android.shell"); app.db.actions().deleteByApp("Shell")
                    com.pulse.card.feed.Ai.removeMatching(listOf("suspicious login", "unauthorized transaction", "account blocked", "server is down", "482913", "private text"))
                    com.pulse.card.feed.Feed.items.value.filter { it.pkg == "com.android.shell" }.forEach { com.pulse.card.feed.Feed.remove(it.key) }
                    com.pulse.card.widget.PulseWidget.request(ctx); com.pulse.card.wear.WatchSync.reset(); com.pulse.card.wear.WatchSync.pushTommy(ctx)
                    // Clear only the notifications the shell posted for testing (nothing from your real apps).
                    com.pulse.card.feed.Listener.instance?.let { l -> l.activeNotifications?.filter { it.packageName == "com.android.shell" }?.forEach { l.cancelNotification(it.key) } }
                    Log.i("UrgentAlert", "test data cleaned")
                }
                "com.pulse.card.DEBUG_LOCK_ALERT" -> UrgentAlert.show(ctx, FeedItem("debug", "com.pulse.card", "Tommy", Kind.MESSAGE, "Test sender", "This private text must not show on the lock screen.", System.currentTimeMillis(), count = 2))
            }
        }.start()
    }
}
