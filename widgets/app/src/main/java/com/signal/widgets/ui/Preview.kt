package com.signal.widgets.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.signal.widgets.data.*
import com.signal.widgets.render.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A soft "wallpaper" so widget previews read like they do on a home screen. */
@Composable
fun Backdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) = Box(
    modifier.clip(RoundedCornerShape(28.dp)).background(
        Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.secondaryContainer))
    ), contentAlignment = Alignment.Center, content = content,
)

/**
 * Compose mirror of the Glance widget. Uses the same plan() and colour resources, so what you
 * see here is what lands on the home screen.
 */
@Composable
fun WidgetPreview(cfg: WidgetConfig, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var readings by remember(cfg.items) { mutableStateOf(cfg.items.map { Signals.read(ctx, it) }) }
    var clock by remember { mutableStateOf("") }
    LaunchedEffect(cfg.items) { readings = withContext(Dispatchers.Default) { cfg.items.map { Signals.read(ctx, it) } } }
    LaunchedEffect(Unit) { while (true) { clock = java.text.SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(ctx)) "H:mm" else "h:mm", java.util.Locale.getDefault()).format(java.util.Date()); delay(5_000) } }
    val p = remember(cfg, width, height) { plan(cfg, width.value, height.value) }
    val t = cfg.tone
    val radius = 24.dp
    Box(modifier.size(width, height).clip(RoundedCornerShape(radius)).background(colorResource(t.bg)).padding(p.padding.dp)) {
        if (readings.size != cfg.items.size || cfg.items.isEmpty()) return@Box
        val cx = Ctx(cfg, readings, clock)
        when (cfg.layout) {
            Layout.HERO -> cx.Hero(p)
            Layout.GRID -> cx.Grid(p)
            Layout.LIST -> cx.ListL(p)
        }
    }
}

private class Ctx(val cfg: WidgetConfig, val rs: List<Reading>, val clock: String) {
    val t = cfg.tone; val s = cfg.textSize.scale

    @Composable fun Ico(i: Int, size: Float) = Icon(painterResource(rs[i].icon ?: cfg.items[i].signal.icon), null, Modifier.size(size.dp), tint = colorResource(t.accent))
    @Composable fun Cap(text: String, sp: Float, color: Int = t.fgVar) = Text(text, color = colorResource(color), fontSize = sp.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    @Composable fun Value(i: Int, sp: Float, hero: Boolean = false, compact: Boolean = false) {
        val v = if (cfg.items[i].signal == Signal.CLOCK) clock else if (compact) rs[i].short ?: rs[i].value else rs[i].value
        Text(v, color = colorResource(t.fg), fontSize = sp.sp, lineHeight = (sp * 1.1f).sp, fontWeight = if (hero) FontWeight.Normal else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    @Composable fun Bar(i: Int) { rs[i].progress?.let {
        LinearProgressIndicator({ it.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(4.dp), color = colorResource(t.accent), trackColor = colorResource(t.tile), strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
    } }
    @Composable fun Cell(i: Int, showLabel: Boolean, showCaption: Boolean, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) { Ico(i, 16 * s); if (showLabel) { Spacer(Modifier.width(6.dp)); Cap(cfg.items[i].signal.label, 12 * s) } }
        Spacer(Modifier.height(2.dp)); Value(i, 18 * s, compact = !showCaption)
        if (showCaption && rs[i].caption.isNotEmpty()) Cap(rs[i].caption, 12 * s)
        if (rs[i].progress != null) { Spacer(Modifier.height(4.dp)); Bar(i) }
    }

    @Composable fun Hero(p: Plan) = Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center) {
            if (p.showLabel) Row(verticalAlignment = Alignment.CenterVertically) { Ico(0, 16 * s); Spacer(Modifier.width(6.dp)); Cap(cfg.items[0].signal.label, 13 * s) }
            Value(0, fitSp(if (cfg.items[0].signal == Signal.CLOCK) "00:00" else rs[0].value, p.heroValueSp, p.innerW), hero = true)
            if (p.showCaption && rs[0].caption.isNotEmpty()) Cap(rs[0].caption, 14 * s)
            if (rs[0].progress != null && p.showCaption) { Spacer(Modifier.height(6.dp)); Bar(0) }
        }
        if (!p.heroOnly) {
            Spacer(Modifier.height(GAP.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                p.visible.drop(1).forEach { i -> Cell(i, false, false, Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(colorResource(t.tile)).padding(horizontal = 10.dp, vertical = 8.dp)) }
            }
        }
    }

    @Composable fun Grid(p: Plan) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(GAP.dp)) {
        p.visible.chunked(p.cols).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                row.forEach { i -> Cell(i, p.showLabel, p.showCaption, Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(colorResource(t.tile)).padding(12.dp)) }
                if (row.size < p.cols) Spacer(Modifier.weight(1f))
            }
        }
    }

    @Composable fun ListL(p: Plan) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(GAP.dp, Alignment.CenterVertically)) {
        p.visible.forEach { i ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size((36 * s).dp).clip(RoundedCornerShape(14.dp)).background(colorResource(t.tile)), Alignment.Center) { Ico(i, 20 * s) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { if (p.showLabel) Cap(cfg.items[i].signal.label, 12 * s); Value(i, 16 * s) }
                if (p.showCaption && rs[i].caption.isNotEmpty()) { Spacer(Modifier.width(8.dp)); Cap(rs[i].caption, 13 * s) }
            }
        }
    }
}
