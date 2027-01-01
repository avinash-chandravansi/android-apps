package com.pulse.card.feed

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.pulse.card.App
import com.pulse.card.data.AiEngine
import com.pulse.card.widget.PulseWidget
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Gemini API triage on the free tier: new notifications are collected and sent as ONE request, at most
 * once per [com.pulse.card.data.Settings.aiIntervalMin]. After a quiet spell the first notification is
 * processed within a few seconds. Each answer carries the card line, the next action and a priority
 * (urgent / normal / low); low ones are hidden from the card, urgent ones pulse.
 */
object CloudBatch {
    private const val MAX_ITEMS = 10
    private const val FIRST_WAIT_MS = 3_000L
    /** Notifications Tommy already flags as urgent skip the usual interval; this is the shortest gap between two Gemini calls then. */
    private const val FAST_GAP_MS = 10_000L
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val tries = ConcurrentHashMap<String, Int>()
    private var lastRun = 0L
    private var queued = false
    private var pendingRun: Runnable? = null

    /** Something new arrived (or is waiting): make sure a pass is scheduled. [fast]: it looks urgent, do not wait out the interval. */
    fun kick(c: Context, fast: Boolean = false) {
        val ctx = c.applicationContext
        synchronized(this) {
            if (queued && !fast) return
            pendingRun?.let(main::removeCallbacks)
            queued = true
            val gap = if (fast) FAST_GAP_MS else (ctx as App).prefs.now().aiIntervalMin * 60_000L
            val wait = (lastRun + gap - System.currentTimeMillis()).coerceAtLeast(FIRST_WAIT_MS)
            val r = Runnable { io.execute { run(ctx) } }
            pendingRun = r
            main.postDelayed(r, wait)
        }
    }

    private fun todo(c: Context): List<FeedItem> {
        val s = (c as App).prefs.now()
        return Ai.pending(Slides.candidates(s).take(MAX_ITEMS * 2), s).take(MAX_ITEMS)
    }

    private fun run(c: Context) {
        synchronized(this) { queued = false; pendingRun = null }     // anything arriving during this pass schedules the next one
        val s = (c as App).prefs.now()
        if (s.engine != AiEngine.CLOUD || !s.aiReady) return
        val items = todo(c); if (items.isEmpty()) return
        synchronized(this) { lastRun = System.currentTimeMillis() }
        try {
            val got = Ai.rewriteBatch(items, s)
            items.forEachIndexed { n, item ->
                val r = got[n]
                if (r != null) { Ai.store(item, s, r); if (r.priority == Ai.URGENT) com.pulse.card.alert.UrgentAlert.onUrgent(c, item) }
                else if ((tries.merge(item.key, 1, Int::plus) ?: 1) >= 2) Ai.store(item, s, Ai.Result(item.text.take(120), null))   // give up on this one
            }
            PulseWidget.request(c)
        } catch (e: Throwable) { Ai.fail(e.message) }
        if (todo(c).isNotEmpty()) kick(c)
    }
}
