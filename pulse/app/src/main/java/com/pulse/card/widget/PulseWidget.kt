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
import android.view.View
import com.pulse.card.feed.Ai
import com.pulse.card.feed.AppColors
import com.pulse.card.feed.Art
import com.pulse.card.feed.Scheme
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
            // Ask Nemotron for the slides that don't have a rewrite yet; redraw as each arrives.
            if (s.aiReady) Ai.prefetch(Slides.candidates(s).take(8), s) { request(c) }
        }

        fun views(c: Context, s: com.pulse.card.data.Settings, slides: List<Slide>): RemoteViews {
            val dark = AppColors.dark(c)
            val root = RemoteViews(c.packageName, R.layout.widget_pulse)
            root.setInt(R.id.flipper, "setFlipInterval", s.intervalSec * 1000)
            slides.forEachIndexed { i, sl ->
                val sc = AppColors.scheme(AppColors.seed(c, sl.colorPkg), s.look, dark)
                root.addView(R.id.flipper, slideView(c, sl, i, slides.size, sc))
            }
            return root
        }

        private fun slideView(c: Context, s: Slide, i: Int, n: Int, sc: Scheme): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.slide)
            // Card: fill + app-coloured glow + outline (outline is the whole look in OLED mode).
            v.setInt(R.id.bg_fill, "setColorFilter", sc.fill)
            if (sc.showGlow) v.setInt(R.id.bg_glow, "setColorFilter", sc.glow) else v.setViewVisibility(R.id.bg_glow, View.GONE)
            if (sc.strokeWidthStrong) v.setImageViewResource(R.id.bg_stroke, R.drawable.shape_stroke_strong)
            v.setInt(R.id.bg_stroke, "setColorFilter", sc.stroke)

            val appIcon = Art.appIcon(c, s.pkg, 54)
            if (appIcon != null) v.setImageViewBitmap(R.id.app_icon, appIcon)
            else { v.setImageViewResource(R.id.app_icon, s.icon); v.setInt(R.id.app_icon, "setColorFilter", sc.accent) }
            v.setTextViewText(R.id.app, s.eyebrow.uppercase()); v.setTextColor(R.id.app, sc.accent)
            v.setTextViewText(R.id.time, s.time); v.setTextColor(R.id.time, sc.fgVar)
            if (s.ai) { v.setViewVisibility(R.id.spark, View.VISIBLE); v.setInt(R.id.spark, "setColorFilter", sc.accent) }
            v.setImageViewBitmap(R.id.avatar, Art.hero(c, s, sc, 192))
            v.setTextViewText(R.id.title, s.title); v.setTextColor(R.id.title, sc.fg)
            v.setTextViewText(R.id.text, s.text); v.setTextColor(R.id.text, sc.fgVar)
            v.setTextViewText(R.id.dots, Art.dots(i, n, sc.accent, ColorUtils.setAlphaComponent(sc.fgVar, 80)))
            if (s.badge != null) { v.setTextViewText(R.id.badge, s.badge); v.setTextColor(R.id.badge, sc.fg); v.setInt(R.id.badge_bg, "setColorFilter", sc.chip) }
            else v.setViewVisibility(R.id.badge_box, View.GONE)

            // Tap: the notification's own intent (opens the exact chat / order / song), else the app.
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
