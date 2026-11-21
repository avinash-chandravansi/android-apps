package com.pulse.card.wear

import android.graphics.BitmapFactory
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs

private sealed interface Page {
    val key: String
    class Slide(val s: WSlide) : Page { override val key = "s:${s.id}" }
    class Action(val a: WAction) : Page { override val key = "a:${a.id}" }
    data object Today : Page { override val key = "today" }
    data object Waiting : Page { override val key = "waiting" }
}

private val Ink = Color(0xFFF2F2F2)
private val Mute = Color(0xFF9AA39F)
private val Mint = Color(0xFF6BE3A6)

/** Tommy on the wrist: what the phone sends, nothing more. Swipe or turn the crown to move; each page has one calm action. */
@Composable
fun WatchApp(state: WState, onSeen: (WSlide) -> Unit, onDone: (WAction) -> Unit, onRetry: () -> Unit, onSnooze: ((WSlide) -> Unit)? = null) {
    val pages = remember(state) {
        buildList<Page> {
            if (!state.synced && state.actions.isEmpty()) add(Page.Waiting)
            else {
                state.slides.forEach { add(Page.Slide(it)) }
                state.actions.forEach { add(Page.Action(it)) }
                if (state.stats != null) add(Page.Today)
                if (isEmpty()) add(Page.Waiting)
            }
        }
    }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var acc by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Box(Modifier.fillMaxSize().background(Color.Black)
        .onRotaryScrollEvent { e ->
            acc += e.verticalScrollPixels
            if (abs(acc) > 90f) {
                val d = if (acc > 0) 1 else -1; acc = 0f
                scope.launch { pager.animateScrollToPage((pager.currentPage + d).coerceIn(0, pages.lastIndex)) }
            }
            true
        }.focusRequester(focus).focusable()) {
        VerticalPager(pager, Modifier.fillMaxSize(), key = { pages[it].key }) { i ->
            when (val p = pages[i]) {
                is Page.Slide -> SlidePage(p.s, onSeen, onSnooze)
                is Page.Action -> ActionPage(p.a, onDone)
                Page.Today -> TodayPage(state.stats!!)
                Page.Waiting -> WaitingPage(onRetry)
            }
        }
        if (pages.size > 1) ScrollArc(pager.currentPage + pager.currentPageOffsetFraction, pages.size, pages.getOrNull(pager.currentPage).let { (it as? Page.Slide)?.s?.accent?.let(::Color) ?: Mint })
    }
}

/** Thin arc on the right edge of the round screen: where you are in the list. */
@Composable
private fun ScrollArc(pos: Float, n: Int, accent: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val sw = 3.dp.toPx(); val inset = 4.dp.toPx()
        val tl = Offset(inset, inset); val sz = Size(size.width - 2 * inset, size.height - 2 * inset)
        val span = 56f; val start = -span / 2
        drawArc(accent.copy(alpha = 0.18f), start, span, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        val thumb = (span / n).coerceAtLeast(7f); val t = if (n > 1) (pos / (n - 1)).coerceIn(0f, 1f) else 0f
        drawArc(accent, start + (span - thumb) * t, thumb, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
    }
}

@Composable
private fun Pill(label: String, fill: Color, ink: Color, onClick: (() -> Unit)? = null) {
    BasicText(label, Modifier.clip(RoundedCornerShape(50)).background(fill).then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
        .padding(horizontal = 14.dp, vertical = 6.dp), style = TextStyle(color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
}

@Composable
internal fun SlidePage(s: WSlide, onSeen: (WSlide) -> Unit, onSnooze: ((WSlide) -> Unit)? = null) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    @Suppress("UNUSED_VARIABLE") val snoozeTick by Snooze.version.collectAsState()   // recompose when snoozed
    val urgent = s.urgent && !Snooze.isSnoozed(ctx, s.id)
    val accent = Color(s.accent); val fgVar = Color(s.fgVar); val chip = Color(s.chip)
    val hero = remember(s.hero) { s.hero?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    // Urgent: the whole screen breathes in the app's colour (same idea as the phone widget).
    val breathe by rememberInfiniteTransition(label = "urgent").animateFloat(0.05f, 0.30f,
        infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    Box(Modifier.fillMaxSize()
        .background(if (urgent) Brush.verticalGradient(listOf(accent.copy(alpha = breathe), accent.copy(alpha = breathe)))
                    else Brush.radialGradient(listOf(accent.copy(alpha = 0.16f), Color.Black), center = Offset(300f, 40f), radius = 520f))) {
        // An urgent item shows one more row (Snooze), so tighten up to keep it inside the round screen.
        val tight = urgent && onSnooze != null
        Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = if (tight) 20.dp else 26.dp, bottom = if (tight) 12.dp else 22.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(s.eyebrow.uppercase(), Modifier.weight(1f), style = TextStyle(color = accent, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.ai) BasicText("✦", Modifier.padding(start = 4.dp), style = TextStyle(color = accent, fontSize = 10.sp))
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hero != null) { Image(hero, null, Modifier.size(34.dp)); Spacer(Modifier.width(9.dp)) }
                Column {
                    BasicText(s.title, style = TextStyle(color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s.time.isNotEmpty()) BasicText(s.time, style = TextStyle(color = fgVar, fontSize = 10.sp), maxLines = 1)
                }
            }
            Spacer(Modifier.height(6.dp))
            BasicText(s.text, style = TextStyle(color = fgVar, fontSize = 13.sp, lineHeight = 17.sp), maxLines = if (tight) 2 else 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.badge.isNotEmpty()) BasicText(s.badge, Modifier.clip(RoundedCornerShape(50)).background(chip).padding(horizontal = 9.dp, vertical = 4.dp),
                    style = TextStyle(color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                if (s.kind != "greeting") Pill("✓", Color.White.copy(alpha = 0.14f), Ink) { onSeen(s) }
            }
            if (urgent && onSnooze != null) {
                Spacer(Modifier.height(4.dp))
                Pill("Snooze 30 min", Color.White.copy(alpha = 0.10f), Mute) { onSnooze(s) }
            }
        }
    }
}

private fun typeColor(t: String) = when (t) {
    "OTP" -> Mint; "DELIVERY" -> Color(0xFFFFB45E); "PAYMENT" -> Color(0xFFFF7A7A)
    "MEETING" -> Color(0xFF7AA7FF); "CALL" -> Color(0xFFFF7AB6); else -> Color(0xFFB69CFF)
}
private fun typeLabel(t: String) = when (t) {
    "OTP" -> "Code"; "DELIVERY" -> "Delivery"; "PAYMENT" -> "Payment"; "MEETING" -> "Meeting"; "CALL" -> "Call back"; else -> "Follow up"
}

@Composable
private fun ActionPage(a: WAction, onDone: (WAction) -> Unit) {
    val c = typeColor(a.type)
    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(c.copy(alpha = 0.14f), Color.Black), center = Offset(300f, 40f), radius = 520f))) {
        Column(Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 26.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText("TOMMY · ${typeLabel(a.type).uppercase()}", style = TextStyle(color = c, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp), maxLines = 1)
            Spacer(Modifier.height(8.dp))
            if (a.type == "OTP" && a.payload.isNotEmpty()) {
                // Size the code by its length so every digit fits on the round screen (never clip an OTP).
                val size = when { a.payload.length <= 4 -> 40; a.payload.length == 5 -> 34; a.payload.length == 6 -> 30; a.payload.length == 7 -> 26; else -> 22 }
                BasicText(a.payload, style = TextStyle(color = Ink, fontSize = size.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, textAlign = TextAlign.Center), maxLines = 1, softWrap = false)
            }
            else
                BasicText(a.title, style = TextStyle(color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            BasicText(if (a.type == "OTP") a.app else a.detail, style = TextStyle(color = Mute, fontSize = 12.sp, textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Pill("✓ Done", c.copy(alpha = 0.22f), Ink) { onDone(a) }
        }
    }
}

@Composable
private fun TodayPage(st: WStats) {
    val kept = (st.total - st.muted).coerceAtLeast(0)
    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Mint.copy(alpha = 0.12f), Color.Black), center = Offset(300f, 40f), radius = 520f))) {
        Column(Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText("TOMMY · TODAY", style = TextStyle(color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 9.dp.toPx(); val pad = sw / 2
                    val tl = Offset(pad, pad); val sz = Size(size.width - sw, size.height - sw)
                    drawArc(Color.White.copy(alpha = 0.10f), 0f, 360f, false, tl, sz, style = Stroke(sw))
                    if (st.total > 0) {
                        val keptSweep = 360f * kept / st.total
                        drawArc(Mint, -90f, (keptSweep - 3f).coerceAtLeast(0f), false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
                        drawArc(Color(0xFF55605B), -90f + keptSweep, (360f - keptSweep - 3f).coerceAtLeast(0f), false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText("${st.muted}", style = TextStyle(color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold))
                    BasicText("held back", style = TextStyle(color = Mute, fontSize = 10.sp))
                }
            }
            Spacer(Modifier.height(8.dp))
            BasicText("${st.urgent} urgent · ${st.actions} open", style = TextStyle(color = Mute, fontSize = 12.sp), maxLines = 1)
        }
    }
}

@Composable
private fun WaitingPage(onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText("Tommy", style = TextStyle(color = Mint, fontSize = 18.sp, fontWeight = FontWeight.Medium))
        Spacer(Modifier.height(6.dp))
        BasicText("Waiting for your phone.\nOpen Tommy there and keep Bluetooth on.", style = TextStyle(color = Mute, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 16.sp))
        Spacer(Modifier.height(10.dp))
        Pill("Retry", Mint.copy(alpha = 0.22f), Ink, onRetry)
    }
}
