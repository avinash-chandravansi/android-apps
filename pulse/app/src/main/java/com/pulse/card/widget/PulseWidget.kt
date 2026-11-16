package com.pulse.card.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import androidx.work.*
import com.pulse.card.App
import com.pulse.card.R
import com.pulse.card.feed.Art
import com.pulse.card.feed.Feed
import com.pulse.card.feed.Slide
import com.pulse.card.feed.Slides
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * One card, many slides. The launcher's ViewFlipper does the 5-second cycling itself, so the app
 * is only woken when the content actually changes (new notification, alarm, refresh).
 */
class PulseWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { request(c); Refresh.schedule(c) }
    override fun onEnabled(c: Context) { Refresh.schedule(c) }
    override fun onDisabled(c: Context) { WorkManager.getInstance(c).cancelUniqueWork("pulse") }
    override fun onReceive(c: Context, i: Intent) {
        super.onReceive(c, i)
        if (i.action == "android.app.action.NEXT_ALARM_CLOCK_CHANGED" || i.action == Intent.ACTION_TIME_CHANGED) request(c)
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())
        private val worker = Executors.newSingleThreadExecutor()
        private var pending: Runnable? = null

        /** Coalesces bursts (e.g. 5 messages arriving at once) into one redraw. */
        fun request(c: Context) {
            val ctx = c.applicationContext
            pending?.let(main::removeCallbacks)
            pending = Runnable { worker.execute { runCatching { render(ctx) } } }.also { main.postDelayed(it, 400) }
        }

        fun render(c: Context) {
            val mgr = AppWidgetManager.getInstance(c)
            val ids = mgr.getAppWidgetIds(ComponentName(c, PulseWidget::class.java)); if (ids.isEmpty()) return
            Feed.prune()
            val s = (c as App).prefs.now()
            mgr.updateAppWidget(ids, views(c, s, Slides.build(c, s)))
        }

        fun views(c: Context, s: com.pulse.card.data.Settings, slides: List<Slide>): RemoteViews {
            val t = s.tone
            val fg = c.getColor(t.fg); val fgVar = c.getColor(t.fgVar); val accent = c.getColor(t.accent)
            val off = ColorUtils.setAlphaComponent(fgVar, 90)

            val root = RemoteViews(c.packageName, R.layout.widget_pulse)
            root.setInt(R.id.root, "setBackgroundResource", t.card)
            root.setInt(R.id.flipper, "setFlipInterval", s.intervalSec * 1000)
            root.removeAllViews(R.id.flipper)
            slides.forEachIndexed { i, sl -> root.addView(R.id.flipper, slideView(c, sl, i, slides.size, t, fg, fgVar, accent, off)) }
            return root
        }

        private fun slideView(c: Context, s: Slide, i: Int, n: Int, t: com.pulse.card.data.Tone, fg: Int, fgVar: Int, accent: Int, off: Int): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.slide)
            val appIcon = Art.appIcon(c, s.pkg, 48)
            if (appIcon != null) v.setImageViewBitmap(R.id.app_icon, appIcon)
            else { v.setImageViewResource(R.id.app_icon, s.icon); v.setInt(R.id.app_icon, "setColorFilter", accent) }
            v.setTextViewText(R.id.app, s.eyebrow.uppercase()); v.setTextColor(R.id.app, fgVar)
            v.setTextViewText(R.id.time, s.time); v.setTextColor(R.id.time, fgVar)
            v.setImageViewBitmap(R.id.avatar, Art.hero(c, s, t, 192))
            v.setTextViewText(R.id.title, s.title); v.setTextColor(R.id.title, fg)
            v.setTextViewText(R.id.text, s.text); v.setTextColor(R.id.text, fgVar)
            v.setTextViewText(R.id.dots, Art.dots(i, n, accent, off))
            if (s.badge != null) { v.setTextViewText(R.id.badge, s.badge); v.setTextColor(R.id.badge, fg) }
            else v.setViewVisibility(R.id.badge, android.view.View.GONE)
            val pi = s.intent ?: (s.fallback ?: c.packageManager.getLaunchIntentForPackage(c.packageName))?.let {
                PendingIntent.getActivity(c, (s.kind + s.title).hashCode(), it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            if (pi != null) v.setOnClickPendingIntent(R.id.slide, pi)
            return v
        }
    }
}

/** Keeps greeting / "rings in" / event times fresh. */
class Refresh(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result { PulseWidget.render(applicationContext); return Result.success() }
    companion object {
        fun schedule(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("pulse", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Refresh>(15, TimeUnit.MINUTES).build())
    }
}
