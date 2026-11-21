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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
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

internal val Ink = Color(0xFFF4F4F5)
internal val Mute = Color(0xFF9CA3A0)
internal val Mint = Color(0xFF6BE3A6)

/** Outfit: the same typeface as the phone app. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
internal val Outfit = FontFamily(listOf(400, 500, 600, 700).map { w -> Font(R.font.outfit, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) })
internal fun type(size: Int, color: Color = Ink, weight: Int = 400, spacing: Float = 0f, align: TextAlign = TextAlign.Center, line: Int = 0) =
    TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight(weight), fontFamily = Outfit, letterSpacing = spacing.sp, textAlign = align, lineHeight = if (line > 0) line.sp else TextStyle.Default.lineHeight)

/**
 * Tommy on the wrist. Only your agent puts cards here; when it has nothing for you, the first page is simply today's calm.
 * Swipe or turn the crown to move between cards, follow-ups and today.
 */
@Composable
fun WatchApp(state: WState, onSeen: (WSlide) -> Unit, onDone: (WAction) -> Unit, onRetry: () -> Unit, onSnooze: ((WSlide) -> Unit)? = null) {
    val pages = remember(state) {
        buildList<Page> {
            if (!state.synced && state.actions.isEmpty()) add(Page.Waiting)
            else {
                state.slides.filter { it.live }.forEach { add(Page.Slide(it)) }
                if (state.stats != null) add(Page.Today)
                state.actions.forEach { add(Page.Action(it)) }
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
                Page.Today -> TodayPage(state.stats!!, state.slides.count { it.live })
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
        val span = 44f; val start = -span / 2
        drawArc(Color.White.copy(alpha = 0.12f), start, span, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        val thumb = (span / n).coerceAtLeast(8f); val t = if (n > 1) (pos / (n - 1)).coerceIn(0f, 1f) else 0f
        drawArc(accent, start + (span - thumb) * t, thumb, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
    }
}

@Composable
internal fun Pill(label: String, fill: Color, ink: Color, bold: Boolean = false, small: Boolean = false, onClick: (() -> Unit)? = null) {
    BasicText(label, Modifier.clip(RoundedCornerShape(50)).background(fill).then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
        .padding(horizontal = if (small) 12.dp else 15.dp, vertical = if (small) 4.dp else 6.dp), style = type(if (small) 11 else 13, ink, if (bold) 600 else 500), maxLines = 1)
}

/** The card's picture in a soft glowing ring of its colour: the agent's emoji, or an app icon. */
@Composable
internal fun CardIcon(s: WSlide, size: Int, glow: Float = 0.5f) {
    val accent = Color(s.accent)
    val pic = remember(s.id) { (Icons.get(s.pkg) ?: s.picture)?.asImageBitmap() }
    Box(Modifier.size(size.dp).clip(CircleShape).background(Brush.radialGradient(listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.10f))))
        .border(1.5.dp, accent.copy(alpha = glow), CircleShape), contentAlignment = Alignment.Center) {
        if (pic != null) Image(pic, null, Modifier.size((size * 0.62f).dp))
        else BasicText(s.title.take(1).uppercase(), style = type((size * 0.4f).toInt(), accent, 700))
    }
}

/** One card, opened: the full wording the agent wrote (the watch face only ever shows the icon and the label). */
@Composable
internal fun SlidePage(s: WSlide, onSeen: (WSlide) -> Unit, onSnooze: ((WSlide) -> Unit)? = null) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    @Suppress("UNUSED_VARIABLE") val snoozeTick by Snooze.version.collectAsState()   // recompose when snoozed
    val hot = s.wake && !Snooze.isSnoozed(ctx, s.id)
    val accent = Color(s.accent)
    val breathe by rememberInfiniteTransition(label = "card").animateFloat(0.10f, 0.30f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(accent.copy(alpha = if (hot) breathe else 0.14f), Color.Black, Color.Black)))) {
        // A fine line of the card's colour along the top of the bezel.
        Canvas(Modifier.fillMaxSize()) {
            val sw = 2.5.dp.toPx(); val inset = 3.dp.toPx()
            drawArc(accent.copy(alpha = if (hot) 0.95f else 0.55f), -150f, 120f, false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(sw, cap = StrokeCap.Round))
        }
        // Laid out for a round screen: narrow things (icon, label, buttons) at the top and bottom, the wide text across the middle.
        Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 13.dp, bottom = 13.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CardIcon(s, if (s.buttons.isEmpty()) 30 else 24, if (hot) 0.9f else 0.5f)
            Spacer(Modifier.height(4.dp))
            BasicText(s.label.ifBlank { s.eyebrow }.uppercase() + if (s.time.isNotEmpty()) "  ·  ${s.time}" else "", style = type(9, accent, 600, 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            BasicText(s.title, style = type(16, Ink, 600, -0.2f, line = 19), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(1.dp))
            BasicText(s.text, style = type(13, Color(0xFFD4D4D8), 400, line = 16), maxLines = if (s.buttons.isEmpty()) 3 else 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(7.dp))
            if (s.buttons.isNotEmpty()) {
                // Act from the wrist: each button presses the notification's own action on the phone.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.buttons.take(2).forEachIndexed { i, b -> Pill(b, if (i == 0) accent else accent.copy(alpha = 0.22f), if (i == 0) Color.Black else Ink, bold = true) { Link.act(ctx, s, i) } }
                }
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("✓", Color.White.copy(alpha = 0.13f), Ink, small = true) { onSeen(s) }
                    if (hot && onSnooze != null) Pill("Later", Color.White.copy(alpha = 0.13f), Ink, small = true) { onSnooze(s) }
                }
            } else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.kind != "greeting") Pill(if (hot && onSnooze != null) "✓" else "✓  Got it", accent, Color.Black, bold = true) { onSeen(s) }
                if (hot && onSnooze != null) Pill("Later", Color.White.copy(alpha = 0.13f), Ink) { onSnooze(s) }
            }
        }
    }
}

private fun typeColor(t: String) = when (t) {
    "OTP" -> Mint; "DELIVERY" -> Color(0xFFFF9F43); "PAYMENT" -> Color(0xFFFF5A5F)
    "MEETING" -> Color(0xFF60A5FA); "CALL" -> Color(0xFFF472B6); else -> Color(0xFFA78BFA)
}
private fun typeLabel(t: String) = when (t) {
    "OTP" -> "Code"; "DELIVERY" -> "Delivery"; "PAYMENT" -> "Payment"; "MEETING" -> "Meeting"; "CALL" -> "Call back"; else -> "Follow up"
}
private fun typeEmoji(t: String) = when (t) { "OTP" -> "🔑"; "DELIVERY" -> "📦"; "PAYMENT" -> "💸"; "MEETING" -> "🗓️"; "CALL" -> "📞"; else -> "↩️" }

@Composable
private fun ActionPage(a: WAction, onDone: (WAction) -> Unit) {
    val c = typeColor(a.type)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.copy(alpha = 0.13f), Color.Black, Color.Black)))) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(typeEmoji(a.type), style = TextStyle(fontSize = 15.sp))
                Spacer(Modifier.width(6.dp))
                BasicText(typeLabel(a.type).uppercase(), style = type(10, c, 600, 1.1f), maxLines = 1)
            }
            Spacer(Modifier.height(8.dp))
            if (a.type == "OTP" && a.payload.isNotEmpty()) {
                // Size the code by its length so every digit fits on the round screen (never clip an OTP).
                val size = when { a.payload.length <= 4 -> 40; a.payload.length == 5 -> 34; a.payload.length == 6 -> 30; a.payload.length == 7 -> 26; else -> 22 }
                BasicText(a.payload, style = TextStyle(color = Ink, fontSize = size.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, textAlign = TextAlign.Center), maxLines = 1, softWrap = false)
            }
            else BasicText(a.title, style = type(16, Ink, 600, -0.2f, line = 19), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            BasicText(if (a.type == "OTP") a.app else a.detail, style = type(12, Mute, line = 16), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Pill("✓  Done", c.copy(alpha = 0.24f), Ink) { onDone(a) }
        }
    }
}

/** Today, drawn on the bezel: the bright arc is the share of notifications that were kept away from you. */
@Composable
private fun TodayPage(st: WStats, cards: Int) {
    val kept = (st.total - st.muted).coerceAtLeast(0)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 7.dp.toPx(); val inset = 9.dp.toPx()
            val tl = Offset(inset, inset); val sz = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(Color.White.copy(alpha = 0.08f), 0f, 360f, false, tl, sz, style = Stroke(sw))
            if (st.total > 0) {
                val quiet = 360f * st.muted / st.total; val gap = if (kept > 0 && st.muted > 0) 10f else 0f
                if (kept > 0) drawArc(Color(0xFFFFB86B), -90f + quiet + gap, (360f - quiet - 2 * gap).coerceAtLeast(1f), false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
                if (st.muted > 0) {
                    drawArc(Mint.copy(alpha = 0.22f), -90f, (quiet - gap).coerceAtLeast(1f), false, tl, sz, style = Stroke(sw + 7.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(Mint, -90f, (quiet - gap).coerceAtLeast(1f), false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(if (cards == 0) "ALL QUIET" else "TODAY", style = type(10, Mint, 600, 1.6f))
            BasicText("${st.muted}", style = type(46, Ink, 700, -1.5f, line = 48))
            BasicText("kept off your wrist", style = type(12, Mute))
            Spacer(Modifier.height(3.dp))
            BasicText("$kept on your phone", style = type(11, Color(0xFF7C8582)), maxLines = 1)
        }
    }
}

@Composable
private fun WaitingPage(onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText("Tommy", style = type(20, Mint, 600))
        Spacer(Modifier.height(6.dp))
        BasicText("Waiting for your phone.\nOpen Tommy there and keep Bluetooth on.", style = type(12, Mute, line = 16))
        Spacer(Modifier.height(10.dp))
        Pill("Retry", Mint.copy(alpha = 0.22f), Ink, onClick = onRetry)
    }
}
