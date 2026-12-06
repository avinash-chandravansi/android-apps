package com.pulse.card.feed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.work.*
import com.pulse.card.App
import com.pulse.card.data.AiEngine
import com.pulse.card.widget.PulseWidget
import java.util.concurrent.TimeUnit

/**
 * On-device summaries are generated only while the screen is off; the Gemini API runs instantly. Screen off → wait a little → load the model
 * once → summarise what's new → unload. Screen on → stop immediately.
 */
object Summarizer {
    private const val WORK = "summarize"

    fun watchScreen(app: Context) {
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) }
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == Intent.ACTION_SCREEN_OFF) schedule(c, delaySec = 20) else cancel(c)
            }
        }, f, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** New notification: the Gemini API batches it (see [CloudBatch]); the on-device model waits for screen-off. */
    fun onNewItem(c: Context) {
        val s = (c.applicationContext as App).prefs.now()
        if (s.engine == AiEngine.CLOUD && s.aiReady) CloudBatch.kick(c)
        else if (!c.getSystemService(PowerManager::class.java).isInteractive) schedule(c, delaySec = 20)
    }

    fun schedule(c: Context, delaySec: Long) {
        val s = (c.applicationContext as App).prefs.now()
        if (!s.aiReady || com.pulse.card.agent.AiMode.off) return
        if (s.engine == AiEngine.CLOUD) { CloudBatch.kick(c); return }
        val constraints = Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresCharging(s.chargingOnly)
            .setRequiredNetworkType(if (s.engine == AiEngine.CLOUD) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED).build()
        WorkManager.getInstance(c).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<Worker>().setInitialDelay(delaySec, TimeUnit.SECONDS).setConstraints(constraints).build())
    }

    fun cancel(c: Context) = WorkManager.getInstance(c).cancelUniqueWork(WORK)

    class Worker(ctx: Context, p: WorkerParameters) : androidx.work.Worker(ctx, p) {
        override fun doWork(): Result {
            val c = applicationContext
            if (c.getSystemService(PowerManager::class.java).isInteractive) return Result.success()   // screen came back on
            val s = (c as App).prefs.now()
            if (!s.aiReady || com.pulse.card.agent.AiMode.off) return Result.success()
            var local: LocalLlm? = null
            try {
                // Keep going while new things arrive, up to a small cap per batch.
                repeat(3) {
                    val todo = Ai.pending(Slides.candidates(s).take(8), s)
                    if (todo.isEmpty() || isStopped) return@repeat
                    if (s.engine == AiEngine.LOCAL && local == null) local = LocalLlm.open(c, s.localModelPath)
                    for (item in todo) {
                        if (isStopped) break
                        runCatching { Ai.rewrite(item, s, local) }
                            .onSuccess { r -> if (r != null) { Ai.store(item, s, r); PulseWidget.request(c) } }
                            .onFailure { Ai.fail(it.message) }
                    }
                }
            } catch (e: Throwable) { Ai.fail(e.message) }
            finally { local?.close() }
            return Result.success()
        }
    }
}
