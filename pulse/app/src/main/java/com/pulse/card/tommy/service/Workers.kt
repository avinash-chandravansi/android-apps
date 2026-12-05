package com.pulse.card.tommy.service

import android.content.Context
import androidx.work.*
import com.pulse.card.App
import java.util.concurrent.TimeUnit

/** Posts one summary notification of everything muted since the last digest. */
class DigestWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        val s = app.settings.current()
        if (!s.digestEnabled) return Result.success()
        val items = app.db.dao().undigested()
        if (items.isEmpty()) return Result.success()
        val lines = items.map { "${it.appName}: ${it.title} – ${it.text.take(80)}" }
        val summary = (if (s.engine == com.pulse.card.tommy.data.Engine.NANO && !com.pulse.card.agent.AiMode.off) app.pipeline.nano.summarise(lines) else null)
            ?: items.groupBy { it.appName }.entries.sortedByDescending { it.value.size }.take(3)
                .joinToString(" · ") { "${it.value.size} from ${it.key}" }
        Notifier.digest(applicationContext, items.size, summary, items.map { it.appName }.distinct().take(6))
        app.db.dao().markDigested(items.map { it.id })
        return Result.success()
    }

    companion object {
        fun schedule(c: Context, hours: Int, enabled: Boolean) {
            val wm = WorkManager.getInstance(c)
            if (!enabled) { wm.cancelUniqueWork("digest"); return }
            wm.enqueueUniquePeriodicWork("digest", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<DigestWorker>(hours.toLong(), TimeUnit.HOURS).build())
        }
    }
}

/** Re-posts snoozed alerts when they are due. */
class SnoozeWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        val dao = app.db.dao()
        dao.dueSnoozes(System.currentTimeMillis()).forEach { Notifier.snoozed(applicationContext, it); dao.snooze(it.id, 0) }
        return Result.success()
    }

    companion object {
        fun scheduleAt(c: Context, atMillis: Long) {
            val delay = (atMillis - System.currentTimeMillis()).coerceAtLeast(0)
            WorkManager.getInstance(c).enqueue(
                OneTimeWorkRequestBuilder<SnoozeWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build())
        }
    }
}
