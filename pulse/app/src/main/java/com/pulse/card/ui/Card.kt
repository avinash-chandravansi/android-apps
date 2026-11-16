package com.pulse.card.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulse.card.data.Tone
import com.pulse.card.feed.Art
import com.pulse.card.feed.Slide
import kotlinx.coroutines.delay

/** Compose twin of widget_pulse.xml + slide.xml, cycling like the ViewFlipper does. */
@Composable
fun PulseCard(slides: List<Slide>, tone: Tone, intervalSec: Int, modifier: Modifier = Modifier, height: Dp = 180.dp, startAt: Int = 0, animate: Boolean = true) {
    var index by remember(slides.size) { mutableIntStateOf(startAt.coerceAtMost((slides.size - 1).coerceAtLeast(0))) }
    if (animate) LaunchedEffect(slides.size, intervalSec) { while (slides.size > 1) { delay(intervalSec * 1000L); index = (index + 1) % slides.size } }
    val bg = colorResource(tone.bg); val tile = colorResource(tone.tile)
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(bg, tile)))) {
        if (slides.isEmpty()) return@Box
        AnimatedContent(index.coerceIn(0, slides.lastIndex), transitionSpec = {
            (slideInVertically(tween(450)) { it / 6 } + fadeIn(tween(450))) togetherWith (slideOutVertically(tween(300)) { -it / 10 } + fadeOut(tween(300)))
        }, label = "slide") { i -> SlideView(slides[i], i, slides.size, tone) }
    }
}

@Composable
private fun SlideView(s: Slide, i: Int, n: Int, t: Tone) {
    val ctx = LocalContext.current
    val fg = colorResource(t.fg); val fgVar = colorResource(t.fgVar); val accent = colorResource(t.accent)
    val hero = remember(s, t) { Art.hero(ctx, s, t, 192).asImageBitmap() }
    val appIcon = remember(s.pkg) { Art.appIcon(ctx, s.pkg, 48)?.asImageBitmap() }
    Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (appIcon != null) Image(appIcon, null, Modifier.size(16.dp))
            else androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(s.icon), null, Modifier.size(16.dp), tint = accent)
            Text(s.eyebrow.uppercase(), Modifier.weight(1f).padding(start = 8.dp), color = fgVar, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.time, color = fgVar, fontSize = 12.sp)
        }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Image(hero, null, Modifier.size(64.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(s.title, color = fg, fontSize = 21.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.text, Modifier.padding(top = 4.dp), color = fgVar, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dots(i, n, accent, fgVar.copy(alpha = 0.35f)), Modifier.weight(1f), fontSize = 10.sp, letterSpacing = 1.sp)
            if (s.badge != null) Text(s.badge, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 3.dp),
                color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private fun dots(i: Int, n: Int, on: Color, off: Color): AnnotatedString = buildAnnotatedString {
    if (n <= 1) return@buildAnnotatedString
    repeat(n) { k -> withStyle(SpanStyle(color = if (k == i) on else off)) { append(if (k == i) "━━━" else "━") }; if (k < n - 1) append("  ") }
}
