package com.signal.widgets.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.work.*
import com.signal.widgets.App
import com.signal.widgets.R
import com.signal.widgets.data.Signal
import com.signal.widgets.data.WidgetConfig
import com.signal.widgets.render.Renderer
import com.signal.widgets.render.Signals
import com.signal.widgets.ui.MainActivity
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit

class SignalWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) { ids.forEach { update(c, mgr, it) }; Refresh.schedule(c) }
    override fun onAppWidgetOptionsChanged(c: Context, mgr: AppWidgetManager, id: Int, opts: Bundle) = update(c, mgr, id)
    override fun onDeleted(c: Context, ids: IntArray) { runBlocking { (c.applicationContext as App).store.unbind(ids) } }
    override fun onDisabled(c: Context) { WorkManager.getInstance(c).cancelUniqueWork("refresh") }

    override fun onReceive(c: Context, intent: Intent) {
        super.onReceive(c, intent)
        when (intent.action) {
            ACTION_PINNED -> {
                // Pin flow finished: bind the new widget id to the design we asked for.
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1); val design = intent.getStringExtra("design")
                if (id > 0 && design != null) { runBlocking { (c.applicationContext as App).store.bind(id, design) }; update(c, AppWidgetManager.getInstance(c), id) }
            }
            Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_DATE_CHANGED,
            "android.app.action.NEXT_ALARM_CLOCK_CHANGED", "android.net.conn.CONNECTIVITY_CHANGE" -> updateAll(c)
        }
    }

    companion object {
        const val ACTION_PINNED = "com.signal.widgets.PINNED"

        fun updateAll(c: Context) {
            val mgr = AppWidgetManager.getInstance(c)
            mgr.getAppWidgetIds(android.content.ComponentName(c, SignalWidget::class.java)).forEach { update(c, mgr, it) }
        }

        fun update(c: Context, mgr: AppWidgetManager, id: Int) {
            val cfg = (c.applicationContext as App).store.configForBlocking(id)
            val rv = RemoteViews(c.packageName, R.layout.widget)
            val dm = c.resources.displayMetrics
            val opts = mgr.getAppWidgetOptions(id)
            val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 250
            val hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 120
            val wPx = (wDp * dm.density).toInt().coerceAtMost(1600); val hPx = (hDp * dm.density).toInt().coerceAtMost(1600)

            if (cfg == null) {
                val r = Renderer.render(c, WidgetConfig(name = "", items = listOf(com.signal.widgets.data.SignalItem(Signal.NOTE, showLabel = false, showIcon = false, param = "Tap to set up")), layout = com.signal.widgets.data.Layout.HERO), wPx, hPx, dm.density, mapOf(0 to com.signal.widgets.render.Reading("Tap to set up", "Signal Widgets")))
                rv.setImageViewBitmap(R.id.canvas, r.bitmap); rv.setViewVisibility(R.id.clock, View.GONE)
            } else {
                val readings = cfg.items.mapIndexed { i, it -> i to Signals.read(c, it) }.toMap()
                val r = Renderer.render(c, cfg, wPx, hPx, dm.density, readings)
                rv.setImageViewBitmap(R.id.canvas, r.bitmap)
                val slot = r.clockSlot
                if (slot != null) {
                    rv.setViewVisibility(R.id.clock, View.VISIBLE)
                    val hero = cfg.layout == com.signal.widgets.data.Layout.HERO && cfg.items.firstOrNull()?.signal == Signal.CLOCK
                    rv.setTextViewTextSize(R.id.clock, TypedValue.COMPLEX_UNIT_SP, (if (hero) 34f else 19f) * cfg.scale / 100f)
                    rv.setTextColor(R.id.clock, if (hero) cfg.text else cfg.accent)
                    rv.setViewPadding(R.id.clock, (slot.left / dm.density).toInt().dpPx(dm.density), (slot.top / dm.density).toInt().dpPx(dm.density) - (4 * dm.density).toInt(), 0, 0)
                } else rv.setViewVisibility(R.id.clock, View.GONE)
            }
            val open = Intent(c, MainActivity::class.java).putExtra("widgetId", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            rv.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            mgr.updateAppWidget(id, rv)
        }
        private fun Int.dpPx(d: Float) = (this * d).toInt()
    }
}

/** Periodic refresh for battery/storage/calendar etc. (clock is live via TextClock). */
class Refresh(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result { SignalWidget.updateAll(applicationContext); return Result.success() }
    companion object {
        fun schedule(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Refresh>(15, TimeUnit.MINUTES).build())
    }
}
