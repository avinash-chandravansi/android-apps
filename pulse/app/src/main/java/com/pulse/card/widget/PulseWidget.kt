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
import android.content.res.ColorStateList
import android.os.Build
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
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { request(c); Refresh.schedule(c) }   // new or periodic: only redraws if content changed
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: android.os.Bundle) { lastSig.remove(id); request(c) }
    override fun onEnabled(c: Context) { Refresh.schedule(c) }
    override fun onDisabled(c: Context) { WorkManager.getInstance(c).cancelUniqueWork("pulse") }
    override fun onReceive(c: Context, i: Intent) {
        super.onReceive(c, i)
        if (i.action == "android.app.action.NEXT_ALARM_CLOCK_CHANGED" || i.action == Intent.ACTION_TIME_CHANGED) request(c)
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())
        /** What each widget currently shows, so unchanged content is never re-sent (that would reset the slideshow). */
        private val lastSig = java.util.concurrent.ConcurrentHashMap<Int, Int>()
        /** Which of the two identical root layouts each widget is on (see [views]). */
        private val useB = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()

        fun signature(s: com.pulse.card.data.Settings, slides: List<Slide>, aspect: Float, dark: Boolean): Int =
            listOf(s.look, s.intervalSec, s.transition, aspect, dark, slides.map {
                listOf(it.id, it.title, it.text, it.badge, it.time, it.eyebrow, it.colorPkg, it.ai, it.urgent, it.avatar?.generationId)
            }).hashCode()
        private val worker = Executors.newSingleThreadExecutor()
        private var pending: Runnable? = null

        /** Coalesces bursts (e.g. 5 messages arriving at once) into one redraw. */
        fun request(c: Context) {
            val ctx = c.applicationContext
            pending?.let(main::removeCallbacks)
            pending = Runnable { worker.execute { runCatching { render(ctx) } } }.also { main.postDelayed(it, 400) }
        }

        fun render(c: Context) {
            Feed.prune()
            val s = (c as App).prefs.now()
            val slides = Slides.build(c, s)
            com.pulse.card.wear.WatchSync.pushSlides(c, Slides.watch(c))      // the watch app shows the same slides
            val mgr = AppWidgetManager.getInstance(c)
            val ids = mgr.getAppWidgetIds(ComponentName(c, PulseWidget::class.java)); if (ids.isEmpty()) return
            // Each widget gets the border timer drawn for its own shape.
            ids.forEach { id ->
                val o = mgr.getAppWidgetOptions(id)
                val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH); val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                val aspect = if (w > 0 && h > 0) w / h.toFloat() else 2.2f
                val sig = signature(s, slides, aspect, AppColors.dark(c))
                if (lastSig[id] == sig) return@forEach          // nothing visible changed: leave the running slideshow alone
                lastSig[id] = sig
                // Swap to the other (identical) root layout so the launcher builds a fresh slideshow:
                // its flip timer and the first border line then start at the same moment.
                val alt = !(useB[id] ?: false); useB[id] = alt
                mgr.updateAppWidget(id, views(c, s, slides, aspect, alt))
            }
        }

        private val ASPECTS = listOf(1.7f, 2.2f, 2.7f, 3.2f)
        private fun res(c: Context, type: String, name: String) = c.resources.getIdentifier(name, type, c.packageName)

        fun views(c: Context, s: com.pulse.card.data.Settings, slides: List<Slide>, aspect: Float = 2.2f, alt: Boolean = false): RemoteViews {
            val dark = AppColors.dark(c)
            val a = ASPECTS.minBy { kotlin.math.abs(it - aspect) }.toString().replace(".", "")
            val sec = com.pulse.card.data.INTERVALS.minBy { kotlin.math.abs(it - s.intervalSec) }
            val layout = res(c, "layout", "slide_a${a}_s$sec"); val track = res(c, "drawable", "ring_track_a$a")
            val root = RemoteViews(c.packageName, if (alt) res(c, "layout", c.resources.getResourceEntryName(s.transition.layout) + "_b") else s.transition.layout)
            root.setInt(R.id.flipper, "setFlipInterval", sec * 1000)
            slides.forEachIndexed { i, sl ->
                val sc = AppColors.scheme(AppColors.seed(c, sl.colorPkg), s.look, dark)
                root.addView(R.id.flipper, slideView(c, sl, i, slides.size, sc, layout, track, timer = slides.size > 1))
            }
            return root
        }

        private fun slideView(c: Context, s: Slide, i: Int, n: Int, sc: Scheme, layout: Int, track: Int, timer: Boolean): RemoteViews {
            val v = RemoteViews(c.packageName, layout)
            // Card: fill + app-coloured glow + outline (outline is the whole look in OLED mode).
            v.setInt(R.id.bg_fill, "setColorFilter", sc.fill)
            if (sc.showGlow) v.setInt(R.id.bg_glow, "setColorFilter", sc.glow) else v.setViewVisibility(R.id.bg_glow, View.GONE)
            // Urgent (Gemini): the card breathes in the app's colour. A looping animated vector in a ProgressBar, so no app wake-ups.
            if (s.urgent) {
                if (Build.VERSION.SDK_INT >= 31) {
                    v.setViewVisibility(R.id.pulse, View.VISIBLE)
                    v.setColorStateList(R.id.pulse, "setIndeterminateTintList", ColorStateList.valueOf(sc.accent))
                } else v.setInt(R.id.bg_fill, "setColorFilter", ColorUtils.blendARGB(sc.fill, sc.accent, 0.22f))   // no animation before Android 12: static tint
            }
            // Border timer: faint track + bright line in the app's colour that runs around once per slide.
            v.setImageViewResource(R.id.bg_stroke, track)
            if (Build.VERSION.SDK_INT >= 31 && timer) {
                v.setInt(R.id.bg_stroke, "setColorFilter", sc.track)
                v.setColorStateList(R.id.ring, "setIndeterminateTintList", ColorStateList.valueOf(sc.stroke))
            } else {   // one slide (nothing to count down to) or older Android: solid outline
                v.setInt(R.id.bg_stroke, "setColorFilter", sc.stroke); v.setViewVisibility(R.id.ring, View.GONE)
            }

            v.setTextViewText(R.id.app, s.eyebrow.uppercase()); v.setTextColor(R.id.app, sc.accent)
            v.setTextViewText(R.id.time, s.time); v.setTextColor(R.id.time, sc.fgVar)
            if (s.ai) { v.setViewVisibility(R.id.spark, View.VISIBLE); v.setInt(R.id.spark, "setColorFilter", sc.accent) }
            v.setImageViewBitmap(R.id.avatar, Art.hero(c, s, sc, 192))
            v.setTextViewText(R.id.title, s.title); v.setTextColor(R.id.title, sc.fg)
            v.setTextViewText(R.id.text, s.text); v.setTextColor(R.id.text, sc.fgVar)
            v.setTextViewText(R.id.dots, Art.dots(i, n, sc.accent, ColorUtils.setAlphaComponent(sc.fgVar, 80)))
            if (s.badge != null) { v.setTextViewText(R.id.badge, s.badge); v.setTextColor(R.id.badge, sc.fg); v.setInt(R.id.badge_bg, "setColorFilter", sc.chip) }
            else v.setViewVisibility(R.id.badge_box, View.GONE)

            // Tap → OpenActivity: takes the slide off the card, then opens the notification's own target.
            val open = Intent(c, com.pulse.card.ui.OpenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("id", s.id).putExtra("target", s.intent).putExtra("fallback", s.fallback)
            v.setOnClickPendingIntent(R.id.slide, PendingIntent.getActivity(c, s.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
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
