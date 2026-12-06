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
        runCatching { c.getSharedPreferences("snooze", Context.MODE_PRIVATE).all }.getOrNull()?.forEach { (k, v) -> (v as? Long)?.let { until[k] = it } }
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
 * Cards from the agent. Each new card is felt once, in the vibration the agent chose for it; a card marked "wake" also lights the screen
 * with a full-page popup. Nothing repeats: the card then waits on the watch face until you open, dismiss or snooze it, or it lapses.
 */
object Alerts {
    const val REMIND_MS = 5 * 60_000L
    /** Two popups never stack: at most one full-screen popup a minute (a second card in that minute still buzzes and shows on the face). */
    const val POPUP_GAP_MS = 60_000L
    const val MAX_REMINDS = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Vibration patterns the agent can pick from: off/on timings in ms. */
    private val PATTERNS = mapOf(
        "tap" to longArrayOf(0, 120),
        "double" to longArrayOf(0, 170, 130, 170),
        "triple" to longArrayOf(0, 300, 150, 300, 150, 300, 150, 600),
        "long" to longArrayOf(0, 900),
        "heartbeat" to longArrayOf(0, 90, 110, 90, 520, 90, 110, 90),
        "alarm" to longArrayOf(0, 420, 130, 420, 130, 420, 130, 420, 130, 950),
    )

    fun onSlides(c: Context, slides: List<WSlide>) {
        val prefs = c.getSharedPreferences("alerts", Context.MODE_PRIVATE)
        val alerted = prefs.getStringSet("alerted", emptySet()).orEmpty()
        val fresh = slides.filter { it.live && it.id !in alerted && !Snooze.isSnoozed(c, it.id) }
        if (fresh.isEmpty()) return
        prefs.edit().putStringSet("alerted", (alerted + fresh.map { it.id }).toList().takeLast(60).toSet()).apply()
        // Several at once: feel the strongest one, show the popup for the newest that asked to wake the screen.
        val strongest = fresh.maxByOrNull { PATTERNS[it.vibe.ifBlank { if (it.wake) "triple" else "none" }]?.sum() ?: 0L }!!
        val wake = fresh.firstOrNull { it.wake }
        fire(c, strongest.vibe.ifBlank { if (strongest.wake) "triple" else "none" }, wake != null)
        val now = System.currentTimeMillis()
        if (wake != null && now - prefs.getLong("lastPopup", 0L) >= POPUP_GAP_MS) {
            prefs.edit().putLong("lastPopup", now).apply()
            UrgentPopup.show(c, wake)
        }
        android.util.Log.i("TommyWear", "new card(s): ${fresh.size}, vibration=${strongest.vibe}, wake=${wake != null}")
    }

    /** Buzz in the chosen pattern; [wake] also lights the display briefly. */
    fun fire(c: Context, vibe: String = "triple", wake: Boolean = true) {
        if (wake) runCatching {
            @Suppress("DEPRECATION")
            c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "tommy:urgent").acquire(10_000)
        }
        val pattern = PATTERNS[vibe] ?: return        // "none": a silent card
        val amp = IntArray(pattern.size) { i -> if (i % 2 == 0) 0 else if (vibe == "heartbeat" || vibe == "tap") 170 else 255 }
        // USAGE_ALARM: this watch refuses vibration with the notification usage (status IGNORED_APP_OPS).
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(pattern, amp, -1), attrs)
    }

    private fun pending(c: Context, n: Int) = PendingIntent.getBroadcast(c, 7, Intent(c, ReminderReceiver::class.java).putExtra("n", n), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun schedule(c: Context, n: Int) {
        if (n > MAX_REMINDS) return
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + REMIND_MS, pending(c, n))
    }
    fun cancel(c: Context) { c.getSystemService(AlarmManager::class.java).cancel(pending(c, 0)) }

    /** A snooze just ended: the card is back, felt once more in its own pattern. */
    fun onReminder(c: Context, n: Int) {
        scope.launch {
            Store.refresh(c)
            val back = Store.state.value.slides.firstOrNull { it.live && it.wake && !Snooze.isSnoozed(c, it.id) }
            Cards.refreshAll(c)
            if (back != null && n < 0) fire(c, back.vibe.ifBlank { "double" }, true)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { Alerts.onReminder(c.applicationContext, i.getIntExtra("n", 1)) }
}
