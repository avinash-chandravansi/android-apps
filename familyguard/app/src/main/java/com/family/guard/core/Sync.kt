package com.family.guard.core

import android.content.Context
import androidx.work.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Reads the control page. Keeps the last good answer when the phone is offline or the page is broken. */
object Sync {
    /** @return null on success, or a short reason. Blocking: call off the main thread. */
    fun now(ctx: Context): String? {
        val store = Store(ctx); val url = store.controlUrl
        if (url.isBlank()) return "No control page set"
        return try {
            // GitHub Pages caches for about 10 minutes; a changing query string asks for a fresh copy.
            val u = URL(url + (if ('?' in url) "&" else "?") + "t=" + System.currentTimeMillis() / 60000)
            require(u.protocol == "https") { "The page address must start with https://" }
            val c = (u.openConnection() as HttpURLConnection).apply { connectTimeout = 10000; readTimeout = 10000; setRequestProperty("Cache-Control", "no-cache") }
            try {
                if (c.responseCode !in 200..299) error("The page answered ${c.responseCode}")
                val text = c.inputStream.bufferedReader().use { it.readText().take(200_000) }
                val r = ControlPage.parse(text, store.deviceName)
                if (r.mode == null && r.startMin == null) error("No MODE: or HOURS: line found on the page")
                store.saveRemote(r, System.currentTimeMillis()); null
            } finally { c.disconnect() }
        } catch (e: Exception) { (e.message ?: e.javaClass.simpleName).also(store::saveRemoteError) }
    }

    class Worker(ctx: Context, p: WorkerParameters) : androidx.work.Worker(ctx, p) {
        override fun doWork(): Result {
            val c = applicationContext
            if (Store(c).controlUrl.isNotBlank()) now(c)
            if (Store(c).reportRepo.isNotBlank()) Report.send(c, com.family.guard.ui.blockingOn(c), com.family.guard.ui.uninstallLockOn(c))
            return Result.success()
        }
    }

    /** Every 15 minutes (the shortest Android allows), when online. */
    fun schedule(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<Worker>(15, TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())

    /** One extra check soon, e.g. when a blocked app is opened and the last answer is a few minutes old. */
    fun soon(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("sync-now", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<Worker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
}
