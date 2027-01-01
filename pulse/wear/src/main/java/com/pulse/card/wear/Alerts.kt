package com.pulse.card.wear

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** "Snooze": an urgent slide stops pinning/blinking and stops re-alerting for a while. */
object Snooze {
    const val FOR_MS = 30 * 60_000L
    private val until = HashMap<String, Long>()
    private var loaded = false
    /** Bumps whenever something is snoozed so UIs recompose. */
    val version = MutableStateFlow(0)

    @Synchronized private fun load(c: Context) {
        if (loaded) return; loaded = true
        c.getSharedPreferences("snooze", Context.MODE_PRIVATE).all.forEach { (k, v) -> (v as? Long)?.let { until[k] = it } }
    }
    @Synchronized fun isSnoozed(c: Context, id: String): Boolean { load(c); return (until[id] ?: 0L) > System.currentTimeMillis() }
    @Synchronized fun set(c: Context, id: String, till: Long = System.currentTimeMillis() + FOR_MS) {
        load(c); until[id] = till
        c.getSharedPreferences("snooze", Context.MODE_PRIVATE).edit().apply {
            val now = System.currentTimeMillis(); until.entries.removeAll { it.value < now }; clear(); until.forEach { (k, v) -> putLong(k, v) }
        }.apply()
        version.value++
        Cards.refreshAll(c)
        // When the snooze ends, bring the urgent item back (face + a fresh alert).
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, till + 1_000,
            PendingIntent.getBroadcast(c, 8, Intent(c, ReminderReceiver::class.java).putExtra("n", -1), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
}

/**
 * Urgent alerts on the wrist: wake the screen and buzz when Gemini rates something urgent, then remind a few times
 * (every [REMIND_MS], up to [MAX_REMINDS]) until you open it, mark it seen or snooze it.
 */
object Alerts {
    const val REMIND_MS = 5 * 60_000L
    /** At most one full-screen popup (and buzz) every 10 minutes... */
    const val POPUP_GAP_MS = 10 * 60_000L
    /** ...and the same app at most once every 30 minutes. */
    const val APP_GAP_MS = 30 * 60_000L
    /** No repeat buzzes: one strong alert per urgent item (snooze is in the detail view). Repeats were most of the watch buzzing. */
    const val MAX_REMINDS = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun onSlides(c: Context, slides: List<WSlide>) {
        val prefs = c.getSharedPreferences("alerts", Context.MODE_PRIVATE)
        val alerted = prefs.getStringSet("alerted", emptySet()).orEmpty()
        val urgent = slides.filter { it.urgent && !Snooze.isSnoozed(c, it.id) }
        val fresh = urgent.filter { it.id !in alerted }
        if (fresh.isNotEmpty()) {
            prefs.edit().putStringSet("alerted", (alerted + fresh.map { it.id }).toList().takeLast(60).toSet()).apply()
            // Anti-spam: one popup + buzz per 10 minutes, and never the same app twice within 30 minutes. Anything held back still shows on the face.
            val now = System.currentTimeMillis()
            val pick = fresh.firstOrNull { now - prefs.getLong("app:${it.pkg}", 0L) >= APP_GAP_MS }
            if (pick != null && now - prefs.getLong("lastPopup", 0L) >= POPUP_GAP_MS) {
                prefs.edit().putLong("lastPopup", now).putLong("app:${pick.pkg}", now).apply()
                fire(c); schedule(c, 1)
                UrgentPopup.show(c, pick)
            } else android.util.Log.i("TommyWear", "urgent held quietly (cooldown): ${fresh.size} item(s)")
        }
        if (urgent.isEmpty()) cancel(c)
    }

    /** Wake the display briefly and give a firm double buzz. */
    fun fire(c: Context) {
        runCatching {
            @Suppress("DEPRECATION")
            c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "tommy:urgent").acquire(10_000)
        }
        // Three firm buzzes and a long one: impossible to mistake for a normal notification.
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300, 150, 300, 150, 600), intArrayOf(0, 255, 0, 255, 0, 255, 0, 255), -1)
        // USAGE_ALARM: this watch refuses vibration with the notification usage (status IGNORED_APP_OPS), and a critical alert is alarm-like anyway.
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)?.vibrate(effect, attrs)
    }

    private fun pending(c: Context, n: Int) = PendingIntent.getBroadcast(c, 7, Intent(c, ReminderReceiver::class.java).putExtra("n", n), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun schedule(c: Context, n: Int) {
        if (n > MAX_REMINDS) return
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + REMIND_MS, pending(c, n))
    }
    fun cancel(c: Context) { c.getSystemService(AlarmManager::class.java).cancel(pending(c, 0)) }

    fun onReminder(c: Context, n: Int) {
        scope.launch {
            Store.refresh(c)
            val live = Store.state.value.slides.filter { it.urgent && !Snooze.isSnoozed(c, it.id) }
            Cards.refreshAll(c)
            if (live.isNotEmpty()) { fire(c); schedule(c, if (n < 0) 1 else n + 1) }   // n < 0: a snooze just ended
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { Alerts.onReminder(c.applicationContext, i.getIntExtra("n", 1)) }
}
