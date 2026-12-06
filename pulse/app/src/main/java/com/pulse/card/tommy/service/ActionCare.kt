package com.pulse.card.tommy.service

import android.app.ActivityOptions
import android.app.Notification
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import com.pulse.card.App
import com.pulse.card.feed.Listener
import com.pulse.card.tommy.data.ActionEntity
import com.pulse.card.tommy.data.ActionType

/** Keeps the Actions list short and useful: items lapse on their own, and a tap takes you to the place where you deal with them. */
object ActionCare {
    /** Mark lapsed items done (a code after 15 minutes, a meeting after 6 hours, a call or reply after a day...) and forget finished ones after a week. */
    suspend fun tidy(app: App, now: Long = System.currentTimeMillis()) {
        val dao = app.db.actions()
        ActionType.entries.forEach { dao.expire(it, now - (it.lifeHours * 3600_000L).toLong()) }
        dao.dedupeOpen()
        dao.pendingNow().filter { it.type != ActionType.OTP && com.pulse.card.feed.Receipt.looks(it.title, it.detail) }.forEach { dao.setDone(it.id, true) }   // "confirm this payment" is not a to-do
        dao.pruneDone(now - 7L * 86_400_000L)
    }

    /**
     * Open the right place for this item: the exact chat, email or event if its notification is still in the shade; the call log for a
     * missed phone call; otherwise the app it came from. A code is copied instead. Returns what happened, for a toast.
     */
    suspend fun open(c: Context, a: ActionEntity): String {
        val app = c.applicationContext as App
        if (a.type == ActionType.OTP && a.payload.isNotEmpty()) {
            c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("code", a.payload)); return "Code copied"
        }
        val alert = if (a.alertId > 0) app.db.dao().get(a.alertId) else null
        val pkg = alert?.pkg
        // Still in the shade: its own tap target goes straight to the conversation / email / event.
        val live = Listener.instance?.activeNotifications?.firstOrNull { it.packageName == pkg && it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == alert?.title }
        live?.notification?.contentIntent?.let { pi ->
            val opts = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
            if (runCatching { pi.send(c, 0, null, null, null, null, opts) }.isSuccess) return "Opened in ${a.appName}"
        }
        fun start(i: Intent) = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (a.type == ActionType.CALL) {
            // A phone number in the title: ready to dial (you still press call). A saved contact: the call log, where they are on top.
            val number = Regex("\\+?\\d[\\d\\s-]{7,}\\d").find(a.title)?.value?.filter { it.isDigit() || it == '+' }
            val isPhone = pkg == null || pkg.contains("dialer") || pkg.contains("telecom") || pkg.contains("incallui") || a.appName.equals("Phone", true)
            if (isPhone && number != null && start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).setPackage(c.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage))) return "Ready to call"
            // Straight into your Phone app's recent calls (naming the app, so Android does not ask "Open with").
            val dialer = c.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage ?: pkg
            if (isPhone && dialer != null) {
                if (start(Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE).setPackage(dialer))) return "Opened your call log"
                c.packageManager.getLaunchIntentForPackage(dialer)?.let { if (start(it)) return "Opened Phone" }
            }
        }
        if (pkg != null) c.packageManager.getLaunchIntentForPackage(pkg)?.let { if (start(it)) return "Opened ${a.appName}" }
        return if (pkg == null) "Nothing to open for this one" else "${a.appName} is not installed any more"
    }
}
