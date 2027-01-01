package com.pulse.card.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulse.card.R
import com.pulse.card.data.Look
import com.pulse.card.feed.AppColors
import com.pulse.card.feed.Art
import com.pulse.card.feed.Scheme
import com.pulse.card.feed.Slide
import kotlinx.coroutines.delay

/** Compose twin of the widget: same slides, same per-app colours, same cycling. */
@Composable
fun PulseCard(slides: List<Slide>, look: Look, intervalSec: Int, transition: com.pulse.card.data.Transition = com.pulse.card.data.Transition.NONE, modifier: Modifier = Modifier, height: Dp = 180.dp, startAt: Int = 0, animate: Boolean = true, dark: Boolean = isSystemInDarkTheme()) {
    var index by remember(slides.size) { mutableIntStateOf(startAt.coerceAtMost((slides.size - 1).coerceAtLeast(0))) }
    if (animate) LaunchedEffect(slides.size, intervalSec) { while (slides.size > 1) { delay(intervalSec * 1000L); index = (index + 1) % slides.size } }
    val ctx = LocalContext.current
    Box(modifier.fillMaxWidth().height(height)) {
        if (slides.isEmpty()) return@Box
        AnimatedContent(index.coerceIn(0, slides.lastIndex), transitionSpec = {
            when (transition) {
                com.pulse.card.data.Transition.NONE -> androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                com.pulse.card.data.Transition.RISE ->
                    (slideInVertically(tween(450)) { it / 6 } + fadeIn(tween(450))) togetherWith (slideOutVertically(tween(300)) { -it / 10 } + fadeOut(tween(300)))
                com.pulse.card.data.Transition.FADE -> fadeIn(tween(500)) togetherWith fadeOut(tween(300))
            }
        }, label = "slide", modifier = Modifier.clip(RoundedCornerShape(24.dp))) { i ->
            val sl = slides[i]
            val sc = remember(sl.colorPkg, look, dark) { AppColors.scheme(AppColors.seed(ctx, sl.colorPkg), look, dark) }
            Box {
                SlideView(sl, i, slides.size, sc)
                BorderTimer(Color(sc.track), Color(sc.stroke), intervalSec * 1000, animate)
            }
        }
    }
}

@Composable
private fun SlideView(s: Slide, i: Int, n: Int, sc: Scheme) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(24.dp)
    val fg = Color(sc.fg); val fgVar = Color(sc.fgVar); val accent = Color(sc.accent)
    val hero = remember(s, sc) { Art.hero(ctx, s, sc, 192).asImageBitmap() }
    val pulse = if (s.urgent) {
        val a by rememberInfiniteTransition(label = "urgent").animateFloat(0.06f, 0.34f,
            infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
        a
    } else 0f
    Box(Modifier.fillMaxSize().clip(shape).background(Color(sc.fill)).background(accent.copy(alpha = pulse))
        .then(if (sc.showGlow) Modifier.background(Brush.linearGradient(listOf(Color(sc.glow).copy(alpha = 0f), Color(sc.glow).copy(alpha = 0.08f), Color(sc.glow).copy(alpha = 0.55f)))) else Modifier)) {
        Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.eyebrow.uppercase(), Modifier.weight(1f), color = accent, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.ai) Icon(painterResource(R.drawable.ic_spark), "AI summary", Modifier.padding(end = 6.dp).size(12.dp), tint = accent)
                Text(s.time, color = fgVar, fontSize = 11.sp)
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Image(hero, null, Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(s.title, color = fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.text, Modifier.padding(top = 2.dp), color = fgVar, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(dots(i, n, accent, fgVar.copy(alpha = 0.32f)), Modifier.weight(1f), fontSize = 10.sp, letterSpacing = 1.sp)
                if (s.badge != null) Text(s.badge, Modifier.clip(RoundedCornerShape(50)).background(Color(sc.chip)).padding(horizontal = 10.dp, vertical = 3.dp),
                    color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private fun dots(i: Int, n: Int, on: Color, off: Color): AnnotatedString = buildAnnotatedString {
    if (n <= 1) return@buildAnnotatedString
    repeat(n) { k -> withStyle(SpanStyle(color = if (k == i) on else off)) { append(if (k == i) "━━━" else "━") }; if (k < n - 1) append("  ") }
}

/** Faint outline plus a bright line that runs once around the border over [durationMs], from top centre, clockwise. */
@Composable
private fun BorderTimer(track: Color, line: Color, durationMs: Int, animate: Boolean) {
    val p = remember { androidx.compose.animation.core.Animatable(if (animate) 0f else 0.6f) }
    if (animate) LaunchedEffect(Unit) { p.animateTo(1f, tween(durationMs, easing = androidx.compose.animation.core.LinearEasing)) }
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val sw = 2.5.dp.toPx(); val i = sw / 2; val r = 24.dp.toPx() - i
        val rect = androidx.compose.ui.geometry.Rect(i, i, size.width - i, size.height - i)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width / 2, rect.top)
            lineTo(rect.right - r, rect.top); arcTo(androidx.compose.ui.geometry.Rect(rect.right - 2 * r, rect.top, rect.right, rect.top + 2 * r), -90f, 90f, false)
            lineTo(rect.right, rect.bottom - r); arcTo(androidx.compose.ui.geometry.Rect(rect.right - 2 * r, rect.bottom - 2 * r, rect.right, rect.bottom), 0f, 90f, false)
            lineTo(rect.left + r, rect.bottom); arcTo(androidx.compose.ui.geometry.Rect(rect.left, rect.bottom - 2 * r, rect.left + 2 * r, rect.bottom), 90f, 90f, false)
            lineTo(rect.left, rect.top + r); arcTo(androidx.compose.ui.geometry.Rect(rect.left, rect.top, rect.left + 2 * r, rect.top + 2 * r), 180f, 90f, false)
            close()
        }
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawPath(path, track, style = stroke)
        val m = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
        val seg = androidx.compose.ui.graphics.Path(); m.getSegment(0f, m.length * p.value, seg, true)
        drawPath(seg, line, style = stroke)
    }
}
