package com.pulse.card.alert

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.pulse.card.App
import com.pulse.card.R
import com.pulse.card.data.Look
import com.pulse.card.feed.AppColors
import com.pulse.card.feed.FeedItem
import com.pulse.card.feed.Kind
import java.util.concurrent.ConcurrentHashMap

/**
 * Full-screen alert on the lock screen for notifications Gemini rates urgent. It only shows the app, a generic label and the time;
 * everything else appears after you unlock. It is skipped when the phone is unlocked and in use, and when it is in a pocket or hand.
 */
object UrgentAlert {
    private const val TAG = "UrgentAlert"
    private const val CHANNEL = "urgent_lock"
    const val NOTIF_ID = 4242
    private val alerted = ConcurrentHashMap.newKeySet<String>()

    /** What the lock screen may show. Never names or message text. */
    fun label(i: FeedItem) = when (i.kind) {
        Kind.MESSAGE -> if (i.count > 1) "${i.count} messages" else "Message"
        Kind.CALL -> "Missed call"; Kind.EMAIL -> "Email"; Kind.MEDIA -> "Now playing"; Kind.ALERT -> "Alert"
    }

    /** Called (on a background thread) for each notification Gemini just rated urgent. */
    fun onUrgent(c: Context, item: FeedItem) {
        val ctx = c.applicationContext
        // Gemini rated it urgent and the agent has no rule for it: wake the agent so it can decide whether the watch should hear about it.
        if (item.active && System.currentTimeMillis() - item.time < 3 * 60_000L && com.pulse.card.agent.AgentPolicy.match(item.pkg, item.title, item.text) == null && !com.pulse.card.feed.Sensitive.looksLikeCode(item))
            com.pulse.card.agent.Agent.wakeForUrgent(ctx, item.app, item.title)
        if (!(ctx as App).prefs.now().lockAlert) return
        com.pulse.card.agent.AgentPolicy.match(item.pkg, item.title, item.text)?.let { if (it.level != "urgent") { Log.i(TAG, "skip ${item.app}: your agent learned this is not urgent"); return } }
        // Only fresh notifications (not old ones re-read after a restart), and each at most once.
        if (!item.active) { Log.i(TAG, "skip ${item.app}: notification already cleared"); return }
        if (System.currentTimeMillis() - item.time > 3 * 60_000L) { Log.i(TAG, "skip ${item.app}: older than 3 minutes"); return }
        if (!alerted.add(item.key)) return
        val locked = ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked || !ctx.getSystemService(PowerManager::class.java).isInteractive
        if (!locked) { Log.i(TAG, "skip ${item.app}: the phone is unlocked and in use"); return }
        if (!LayingDetector.isLayingDown(ctx)) { Log.i(TAG, "skip ${item.app}: the phone looks to be in a pocket or hand"); return }
        show(ctx, item)
    }

    fun show(ctx: Context, item: FeedItem, say: String? = null) {
        val what = say?.takeIf { it.isNotBlank() } ?: label(item)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Urgent lock-screen alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Full-screen alert on the lock screen when your agent decides something cannot wait. Shows only the app and a short label."
                enableVibration(true); vibrationPattern = longArrayOf(0, 300, 150, 300, 150, 300, 150, 600)
                setSound(null, null); lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            })
        }
        val seed = AppColors.seed(ctx, item.pkg)
        val rgb = AppColors.scheme(seed, Look.OLED, true).accent and 0xFFFFFF
        val full = PendingIntent.getActivity(ctx, 21,
            Intent(ctx, UrgentLockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("key", item.key).putExtra("pkg", item.pkg).putExtra("app", item.app).putExtra("label", what).putExtra("rgb", rgb).putExtra("time", item.time),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val masked = "${item.app} · $what"
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tommy).setContentTitle("Urgent").setContentText(masked)
            .setPriority(NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(full, true).setContentIntent(full).setAutoCancel(true).setVibrate(longArrayOf(0, 300, 150, 300, 150, 300, 150, 600))
            .build()
        val fsOk = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        Log.i(TAG, "alert for ${item.app} ($what); full-screen allowed=$fsOk")
        nm.notify(NOTIF_ID, n)
        // With "Tommy decides what buzzes" on, the system will not vibrate for this notification either, so buzz here.
        if (kotlinx.coroutines.runBlocking { (ctx as App).settings.current().takeOverAlerts }) com.pulse.card.tommy.service.Alerter.alert(ctx, com.pulse.card.tommy.data.Priority.URGENT)
    }

    fun dismiss(ctx: Context) { ctx.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID) }
}
