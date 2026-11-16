package com.signal.widgets.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.*
import com.signal.widgets.App
import com.signal.widgets.R
import com.signal.widgets.data.*
import com.signal.widgets.render.*
import com.signal.widgets.ui.ConfigActivity
import com.signal.widgets.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private val TICK = longPreferencesKey("tick")

class SignalWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val store = (context.applicationContext as App).store
        provideContent {
            // Reading TICK makes every refresh recompose with fresh data.
            currentState<Preferences>()[TICK]
            val cfg = store.configForBlocking(appWidgetId)
            if (cfg == null) SetUp(context, appWidgetId)
            else Body(cfg, cfg.items.map { Signals.read(context, it) }, appWidgetId, context)
        }
    }
}

@Composable
private fun SetUp(c: Context, id: Int) {
    val tone = Tone.PRIMARY
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(ColorProvider(tone.bg)).cornerRadius(R.dimen.w_radius).padding(16.dp)
            .clickable(actionStartActivity(Intent(c, ConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(ImageProvider(R.drawable.ic_sig_widgets), null, GlanceModifier.size(28.dp), colorFilter = ColorFilter.tint(ColorProvider(tone.accent)))
        Text("Tap to choose a design", style = TextStyle(color = ColorProvider(tone.fg), fontSize = 14.sp, fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun Body(cfg: WidgetConfig, readings: List<Reading>, appWidgetId: Int, c: Context) {
    val size = LocalSize.current
    val p = plan(cfg, size.width.value, size.height.value)
    val t = cfg.tone
    val open = actionStartActivity(Intent(c, MainActivity::class.java).putExtra("widgetId", appWidgetId).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    Box(GlanceModifier.fillMaxSize().appWidgetBackground().background(ColorProvider(t.bg)).cornerRadius(R.dimen.w_radius).padding(p.padding.dp).clickable(open)) {
        when (cfg.layout) {
            Layout.HERO -> Hero(cfg, readings, p, c)
            Layout.GRID -> Grid(cfg, readings, p, c)
            Layout.LIST -> ListL(cfg, readings, p, c)
        }
    }
}

// ---------- shared pieces ----------

@Composable
private fun Icon(item: SignalItem, r: Reading, tint: Int, sizeDp: Int) =
    Image(ImageProvider(r.icon ?: item.signal.icon), item.signal.label, GlanceModifier.size(sizeDp.dp), colorFilter = ColorFilter.tint(ColorProvider(tint)))

@Composable
private fun Clock(c: Context, sp: Float, color: Int, hero: Boolean) {
    val rv = RemoteViews(c.packageName, if (hero) R.layout.clock_hero else R.layout.clock_small)
    rv.setTextViewTextSize(R.id.clock, TypedValue.COMPLEX_UNIT_SP, sp)
    if (Build.VERSION.SDK_INT >= 31) rv.setColorStateList(R.id.clock, "setTextColor", color) else rv.setTextColor(R.id.clock, c.getColor(color))
    AndroidRemoteViews(rv)
}

@Composable
private fun Value(item: SignalItem, r: Reading, sp: Float, color: Int, c: Context, hero: Boolean = false, compact: Boolean = false) {
    if (item.signal == Signal.CLOCK) Clock(c, sp, color, hero)
    else Text(if (compact) r.short ?: r.value else r.value, maxLines = 1, style = TextStyle(color = ColorProvider(color), fontSize = sp.sp, fontWeight = if (hero) FontWeight.Normal else FontWeight.Medium))
}

@Composable
private fun Caption(text: String, color: Int, sp: Float) =
    Text(text, maxLines = 1, style = TextStyle(color = ColorProvider(color), fontSize = sp.sp))

@Composable
private fun Progress(r: Reading, t: Tone) {
    r.progress?.let { LinearProgressIndicator(it.coerceIn(0f, 1f), GlanceModifier.fillMaxWidth().height(4.dp), color = ColorProvider(t.accent), backgroundColor = ColorProvider(t.tile)) }
}

/** Compact cell used in HERO's bottom row and in GRID tiles. */
@Composable
private fun Cell(cfg: WidgetConfig, item: SignalItem, r: Reading, c: Context, showLabel: Boolean, showCaption: Boolean, modifier: GlanceModifier) {
    val t = cfg.tone; val s = cfg.textSize.scale
    Column(modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(item, r, t.accent, (16 * s).toInt())
            if (showLabel) { Spacer(GlanceModifier.width(6.dp)); Caption(item.signal.label, t.fgVar, 12f * s) }
        }
        Spacer(GlanceModifier.height(2.dp))
        Value(item, r, 18f * s, t.fg, c, compact = !showCaption)
        if (showCaption && r.caption.isNotEmpty()) Caption(r.caption, t.fgVar, 12f * s)
        if (r.progress != null) { Spacer(GlanceModifier.height(4.dp)); Progress(r, t) }
    }
}

// ---------- layouts ----------

@Composable
private fun Hero(cfg: WidgetConfig, rs: List<Reading>, p: Plan, c: Context) {
    val t = cfg.tone; val s = cfg.textSize.scale; val hero = cfg.items[0]; val hr = rs[0]
    Column(GlanceModifier.fillMaxSize()) {
        Column(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            if (p.showLabel) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(hero, hr, t.accent, (16 * s).toInt()); Spacer(GlanceModifier.width(6.dp)); Caption(hero.signal.label, t.fgVar, 13f * s)
            }
            Value(hero, hr, fitSp(if (hero.signal == Signal.CLOCK) "00:00" else hr.value, p.heroValueSp, p.innerW), t.fg, c, hero = true)
            if (p.showCaption && hr.caption.isNotEmpty()) Caption(hr.caption, t.fgVar, 14f * s)
            if (hr.progress != null && p.showCaption) { Spacer(GlanceModifier.height(6.dp)); Progress(hr, t) }
        }
        if (!p.heroOnly) {
            Spacer(GlanceModifier.height(GAP.dp))
            Row(GlanceModifier.fillMaxWidth()) {
                p.visible.drop(1).forEachIndexed { k, i ->
                    if (k > 0) Spacer(GlanceModifier.width(GAP.dp))
                    Cell(cfg, cfg.items[i], rs[i], c, showLabel = false, showCaption = false,
                        modifier = GlanceModifier.defaultWeight().background(ColorProvider(t.tile)).cornerRadius(R.dimen.w_inner_radius).padding(horizontal = 10.dp, vertical = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun Grid(cfg: WidgetConfig, rs: List<Reading>, p: Plan, c: Context) {
    val t = cfg.tone
    val rows = p.visible.chunked(p.cols)
    Column(GlanceModifier.fillMaxSize()) {
        rows.forEachIndexed { ri, row ->
            if (ri > 0) Spacer(GlanceModifier.height(GAP.dp))
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                row.forEachIndexed { k, i ->
                    if (k > 0) Spacer(GlanceModifier.width(GAP.dp))
                    Cell(cfg, cfg.items[i], rs[i], c, p.showLabel, p.showCaption,
                        GlanceModifier.defaultWeight().fillMaxHeight().background(ColorProvider(t.tile)).cornerRadius(R.dimen.w_inner_radius).padding(12.dp))
                }
                if (row.size < p.cols) { Spacer(GlanceModifier.width(GAP.dp)); Spacer(GlanceModifier.defaultWeight()) }
            }
        }
    }
}

@Composable
private fun ListL(cfg: WidgetConfig, rs: List<Reading>, p: Plan, c: Context) {
    val t = cfg.tone; val s = cfg.textSize.scale
    Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        p.visible.forEachIndexed { k, i ->
            val item = cfg.items[i]; val r = rs[i]
            if (k > 0) Spacer(GlanceModifier.height(GAP.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.size((36 * s).dp).background(ColorProvider(t.tile)).cornerRadius(R.dimen.w_inner_radius), contentAlignment = Alignment.Center) {
                    Icon(item, r, t.accent, (20 * s).toInt())
                }
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    if (p.showLabel) Caption(item.signal.label, t.fgVar, 12f * s)
                    Value(item, r, 16f * s, t.fg, c)
                }
                if (p.showCaption && r.caption.isNotEmpty()) { Spacer(GlanceModifier.width(8.dp)); Caption(r.caption, t.fgVar, 13f * s) }
            }
        }
    }
}

// ---------- receiver + refresh ----------

class SignalWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SignalWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds); Refresh.schedule(context)
    }
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        CoroutineScope(Dispatchers.IO).launch { (context.applicationContext as App).store.unbind(appWidgetIds) }
    }
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PINNED -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1); val design = intent.getStringExtra("design")
                if (id > 0 && design != null) { val pr = goAsync(); CoroutineScope(Dispatchers.IO).launch {
                    (context.applicationContext as App).store.bind(id, design); Widgets.refreshAll(context); pr.finish() } }
            }
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_LOCALE_CHANGED,
            "android.app.action.NEXT_ALARM_CLOCK_CHANGED" -> Widgets.request(context)
        }
    }
    companion object { const val ACTION_PINNED = "com.signal.widgets.PINNED" }
}

object Widgets {
    suspend fun refreshAll(c: Context) {
        val mgr = GlanceAppWidgetManager(c)
        mgr.getGlanceIds(SignalWidget::class.java).forEach { id ->
            updateAppWidgetState(c, id) { it[TICK] = System.currentTimeMillis() }
            SignalWidget().update(c, id)
        }
    }
    fun request(c: Context) { CoroutineScope(Dispatchers.Default).launch { runCatching { refreshAll(c.applicationContext) } } }
}

/** Periodic refresh for battery/storage/calendar (the clock ticks on its own). */
class Refresh(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result { Widgets.refreshAll(applicationContext); return Result.success() }
    companion object {
        fun schedule(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Refresh>(15, TimeUnit.MINUTES).build())
    }
}
