package com.avinash.bandpilot

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.log10

private enum class Tab(val label: String) { Signal("Signal"), Bands("Bands"), History("History") }

@Composable
fun SignalApp(st: SignalState, scope: CoroutineScope) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.Signal) }
    // Live cell readout, every 2 s while the app is in front (and not while bands are being switched).
    val life = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { if (st.flow == SignalState.Flow.None || st.flow is SignalState.Flow.Result) st.cell = withContext(Dispatchers.IO) { Cell.read(ctx) }; delay(2000) }
        }
    }
    Box(Modifier.fillMaxSize().background(C.Bg)) {
        Scaffold(containerColor = C.Bg, bottomBar = { BottomBar(tab) { tab = it } }) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                Crossfade(tab, animationSpec = tween(220), label = "tab") { t ->
                    when (t) {
                        Tab.Signal -> SignalScreen(st, scope) { tab = Tab.Bands }
                        Tab.Bands -> BandsScreen(st)
                        Tab.History -> HistoryScreen(st)
                    }
                }
            }
        }
        AnimatedVisibility(st.flow != SignalState.Flow.None, enter = slideInVertically(tween(320, easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f))) { it } + fadeIn(), exit = slideOutVertically(tween(260)) { it } + fadeOut()) {
            FlowScreen(st, scope) { tab = Tab.Signal }
        }
    }
}

@Composable
private fun BottomBar(tab: Tab, pick: (Tab) -> Unit) {
    val view = LocalView.current
    NavigationBar(containerColor = C.Bg, tonalElevation = 0.dp) {
        Tab.entries.forEach { t ->
            val icon = when (t) { Tab.Signal -> Glyphs.Speed; Tab.Bands -> Glyphs.Tune; Tab.History -> Glyphs.History }
            NavigationBarItem(selected = tab == t, onClick = { view.tick(); pick(t) }, icon = { Icon(icon, t.label) }, label = { Text(t.label, style = T.Label) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = C.Accent, selectedTextColor = C.Accent, unselectedIconColor = C.Faint, unselectedTextColor = C.Faint, indicatorColor = Color.Transparent))
        }
    }
}

// ============================================================== Signal
@Composable
private fun SignalScreen(st: SignalState, scope: CoroutineScope, openBands: () -> Unit) {
    val view = LocalView.current
    val c = st.cell
    // After a test the download figure stays in the ring for 3 s, then the ring goes back to signal.
    var showResult by remember { mutableStateOf(false) }
    LaunchedEffect(st.lastShownAt) { if (st.lastShownAt > 0) { showResult = true; delay(3000); showResult = false } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tommy Signal", style = T.Headline, color = C.Text, modifier = Modifier.weight(1f))
            Text("Airtel · SIM 1", style = T.Label, color = C.Dim)
        }
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { HeroRing(st, showResult) }
        Spacer(Modifier.height(20.dp))
        val r = st.last
        Row(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(20.dp)).background(C.Surface)) {
            ResultCell("Down", r?.downMbps ?: -1.0, Modifier.weight(1f)); Divider()
            ResultCell("Up", r?.upMbps ?: -1.0, Modifier.weight(1f)); Divider()
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (r != null && r.pingMs >= 0) String.format(Locale.US, "%.0f ms", r.pingMs) else "—", style = T.Title, color = C.Text)
                Text(if (r != null && r.jitterMs >= 0) String.format(Locale.US, "ping · jitter %.0f", r.jitterMs) else "ping", style = T.Caption, color = C.Faint)
            }
        }
        Spacer(Modifier.height(16.dp))
        val enabled = st.flow == SignalState.Flow.None
        if (!st.testing) Button(onClick = { view.confirm(); st.runTest(scope) }, enabled = enabled, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = C.OnAccent)) { Text("Test mobile data", style = T.Title) }
        else OutlinedButton(onClick = { SpeedTest.stop = true }, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), border = BorderStroke(1.dp, C.Outline)) { Text("Stop", style = T.Title, color = C.Text) }
        Text("Uses mobile data even on Wi-Fi · ${bytesText(st.dataBytes)} this month", style = T.Caption, color = C.Faint, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        SignalCard(c)
        if (st.appliedLte.isNotEmpty() || st.appliedNr.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Surface).clickable { openBands() }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Off: " + (st.appliedLte.sorted().map { "B$it" } + st.appliedNr.sorted().map { "n$it" }).joinToString(", "), style = T.Body, color = C.Dim, modifier = Modifier.weight(1f))
                Text("Manage", style = T.Label, color = C.Accent)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable private fun Divider() = Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 16.dp).background(C.Outline))

@Composable
private fun ResultCell(label: String, mbps: Double, mod: Modifier) {
    Column(mod.fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        val (n, u) = speedParts(mbps)
        Row(verticalAlignment = Alignment.Bottom) { Text(n, style = T.Title, color = C.Text); if (u.isNotEmpty()) Text(" $u", style = T.Caption, color = C.Dim, modifier = Modifier.padding(bottom = 3.dp)) }
        Text(label, style = T.Caption, color = C.Faint)
    }
}

private fun quality(rsrp: Int) = when { rsrp == Int.MAX_VALUE -> "" ; rsrp >= -90 -> "Good"; rsrp >= -105 -> "Fair"; else -> "Poor" }
private fun qColor(rsrp: Int) = when { rsrp == Int.MAX_VALUE -> C.Faint; rsrp >= -90 -> C.Good; rsrp >= -105 -> C.Fair; else -> C.Poor }

/** The hero: signal strength when idle, live throughput while testing (log scale 0.1 to 1000 Mbps). */
@Composable
private fun HeroRing(st: SignalState, showResult: Boolean) {
    val c = st.cell
    val noSignal = c.rat == "-"
    val testingNow = st.testing || st.flow == SignalState.Flow.Testing
    val mode = when { testingNow -> 1; showResult -> 2; else -> 0 }
    val sigFrac = if (c.rsrp == Int.MAX_VALUE) 0f else ((c.rsrp + 120) / 40f).coerceIn(0.03f, 1f)
    fun logFrac(m: Double) = if (m <= 0.1) 0.02f else (log10(m / 0.1) / 4.0).toFloat().coerceIn(0.02f, 1f)
    val target = when (mode) { 1 -> logFrac(st.live); 2 -> logFrac(st.last?.downMbps ?: 0.0); else -> sigFrac }
    val frac by animateFloatAsState(target, spring(dampingRatio = 0.8f, stiffness = 120f), label = "arc")
    val colorTarget = when (mode) { 0 -> if (noSignal) C.Faint else qColor(c.rsrp); else -> C.Accent }
    val color by animateColorAsState(colorTarget, tween(400), label = "col")
    val glow by rememberInfiniteTransition(label = "glow").animateFloat(0.25f, 0.5f, infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "g")
    Box(Modifier.size(264.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 14.dp.toPx(); val inset = sw / 2 + 12.dp.toPx()
            val tl = Offset(inset, inset); val sz = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(Color(0xFF141A17), 135f, 270f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            if (!noSignal || mode != 0) {
                drawArc(color.copy(alpha = glow * 0.5f), 135f, 270f * frac, false, tl, sz, style = Stroke(sw + 16.dp.toPx(), cap = StrokeCap.Round))
                drawArc(color, 135f, 270f * frac, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
        Crossfade(mode, animationSpec = tween(400), label = "centre") { m ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when (m) {
                    1 -> {
                        val (n, u) = speedParts(if (st.live > 0) st.live else -1.0)
                        Text(st.phase.ifEmpty { "Connecting" }, style = T.Overline, color = C.Accent)
                        Text(if (st.live > 0) n else "…", style = T.Display, color = C.Text)
                        Text(u.ifEmpty { " " }, style = T.Label, color = C.Dim)
                    }
                    2 -> {
                        val (n, u) = speedParts(st.last?.downMbps ?: -1.0)
                        Text("DOWNLOAD", style = T.Overline, color = C.Accent); Text(n, style = T.Display, color = C.Text); Text(u, style = T.Label, color = C.Dim)
                    }
                    else -> if (noSignal) { Text("No mobile signal", style = T.Title, color = C.Dim) } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(if (c.rat == "NR") "5G" else "4G", C.tech(c.rat), filled = true)
                            if (c.nrState.isNotEmpty()) { Spacer(Modifier.width(6.dp)); Pill(if (c.nrState == "5G NSA") "5G NSA" else "5G nearby", C.G5, filled = c.nrState == "5G NSA") }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(if (c.band > 0) (if (c.rat == "NR") "n" else "B") + c.band else "?", style = T.Display, color = C.Text)
                        Text(Bands.name(c.rat, c.band).ifEmpty { " " } + if (c.nrBand > 0 && c.nrState == "5G NSA") " · n${c.nrBand}" else "", style = T.Label, color = C.Dim)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, color: Color, filled: Boolean) {
    Text(text, style = T.Caption, color = if (filled) C.OnAccent else color, modifier = Modifier.clip(CircleShape)
        .then(if (filled) Modifier.background(color) else Modifier.border(1.dp, color, CircleShape)).padding(horizontal = 10.dp, vertical = 3.dp))
}

@Composable
private fun SignalCard(c: Cell) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.Surface).padding(16.dp)) {
        Text("SIGNAL", style = T.Overline, color = C.Dim)
        Spacer(Modifier.height(12.dp))
        Meter("Strength", if (c.rsrp == Int.MAX_VALUE) null else c.rsrp, -120, -80, "dBm", quality(c.rsrp), qColor(c.rsrp))
        Meter("Quality", if (c.rsrq == Int.MAX_VALUE) null else c.rsrq, -20, -3, "dB", "", if (c.rsrq >= -12) C.Good else if (c.rsrq >= -16) C.Fair else C.Poor)
        Meter("Noise (SNR)", if (c.snr == Int.MAX_VALUE) null else c.snr, -10, 25, "dB", "", if (c.snr >= 10) C.Good else if (c.snr >= 0) C.Fair else C.Poor)
        Text((if (c.channel > 0) (if (c.rat == "NR") "NR-ARFCN " else "EARFCN ") + c.channel else "") + (if (c.bwKhz > 0 && c.bwKhz != Int.MAX_VALUE) " · ${c.bwKhz / 1000} MHz wide" else ""), style = T.Caption, color = C.Faint, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Meter(label: String, v: Int?, lo: Int, hi: Int, unit: String, word: String, color: Color) {
    val f by animateFloatAsState(if (v == null) 0f else ((v - lo).toFloat() / (hi - lo)).coerceIn(0.02f, 1f), tween(500), label = "m")
    Column(Modifier.padding(bottom = 12.dp)) {
        Row { Text(label, style = T.Label, color = C.Dim, modifier = Modifier.weight(1f)); Text(if (v == null) "—" else "$v $unit" + if (word.isNotEmpty()) " · $word" else "", style = T.Label, color = C.Text) }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(C.SurfaceHigh)) { Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(color)) }
    }
}

// ============================================================== Bands
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandsScreen(st: SignalState) {
    val ctx = LocalContext.current; val view = LocalView.current
    var saving by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(16.dp))
            Text("Bands", style = T.Headline, color = C.Text)
            Text("Switch off slow bands. The phone moves to the others.", style = T.Body, color = C.Dim)
            Spacer(Modifier.height(20.dp))
            Text("PROFILES", style = T.Overline, color = C.Dim)
            Spacer(Modifier.height(10.dp))
            val current = st.offLte to st.offNr
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(st.profiles.entries.toList(), key = { it.key }) { (name, p) ->
                    val active = (p.first - 8) == current.first && p.second == current.second
                    ProfileCard(name, if (p.first.isEmpty() && p.second.isEmpty()) "Every band" else "Off " + (p.first.filter { it != 8 }.map { "B$it" } + p.second.map { "n$it" }).joinToString(" "), active,
                        onClick = { view.tick(); st.choose(p) }, onLong = if (name in setOf("All on", "Fast", "Coverage", "No B1")) null else ({ st.deleteProfile(name) }))
                }
                item { ProfileCard("+ Save current", "As a new profile", false, onClick = { saving = true }, onLong = null) }
            }
            Spacer(Modifier.height(24.dp))
            BandGroup("4G", "LTE", st.lteBands, st.offLte, if (st.cell.rat == "LTE") st.cell.band else -1, C.G4, st)
            Spacer(Modifier.height(20.dp))
            BandGroup("5G", "NR", st.nrBands, st.offNr, if (st.cell.nrBand > 0) st.cell.nrBand else if (st.cell.rat == "NR") st.cell.band else -1, C.G5, st)
            Spacer(Modifier.height(14.dp))
            Text("B8 (900 MHz) always stays on, so calls and coverage keep working. Every change drops mobile data for a few seconds.", style = T.Caption, color = C.Faint)
            Spacer(Modifier.height(110.dp))
        }
        // Sticky apply bar
        val changes = st.pendingChanges
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp)) {
            if (changes > 0) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(C.SurfaceHigh).border(1.dp, C.Outline, RoundedCornerShape(28.dp)).padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$changes change${if (changes == 1) "" else "s"}", style = T.Body, color = C.Text, modifier = Modifier.weight(1f))
                Button(onClick = { view.confirm(); st.flow = SignalState.Flow.Preflight }, shape = RoundedCornerShape(24.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = C.OnAccent), modifier = Modifier.height(48.dp)) { Text("Apply & test", style = T.Label) }
            } else if (st.appliedLte.isNotEmpty() || st.appliedNr.isNotEmpty()) TextButton(onClick = { st.choose(emptySet<Int>() to emptySet<Int>()); st.flow = SignalState.Flow.Preflight }, modifier = Modifier.align(Alignment.Center)) { Text("All bands on", style = T.Label, color = C.Dim) }
        }
    }
    if (saving) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { saving = false }, containerColor = C.SurfaceHigh, title = { Text("Save profile", style = T.Title) },
            text = { OutlinedTextField(name, { name = it.take(18) }, singleLine = true, placeholder = { Text("e.g. Office") }) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { st.saveProfile(name.trim()); saving = false }) { Text("Save", color = C.Accent) } },
            dismissButton = { TextButton(onClick = { saving = false }) { Text("Cancel", color = C.Dim) } })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProfileCard(name: String, sub: String, active: Boolean, onClick: () -> Unit, onLong: (() -> Unit)?) {
    val glow by animateColorAsState(if (active) C.Accent else C.Outline, tween(200), label = "pc")
    Column(Modifier.size(132.dp, 88.dp).clip(RoundedCornerShape(20.dp)).background(if (active) C.Accent.copy(alpha = 0.10f) else C.Surface)
        .border(if (active) 1.5.dp else 1.dp, glow, RoundedCornerShape(20.dp)).combinedClickable(onClick = onClick, onLongClick = onLong).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Text(name, style = T.Title, color = if (active) C.Accent else C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, style = T.Caption, color = C.Dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BandGroup(title: String, tab: String, bands: List<Int>, off: Set<Int>, serving: Int, tech: Color, st: SignalState) {
    val view = LocalView.current
    val pulse by rememberInfiniteTransition(label = "p").animateFloat(0.4f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pa")
    Text(title, style = T.Overline, color = tech)
    Spacer(Modifier.height(10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        bands.forEach { b ->
            val isOff = b in off; val locked = tab == "LTE" && b == 8; val here = b == serving
            var pressed by remember { mutableStateOf(false) }
            val sc by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "s")
            Box(Modifier.scale(sc).size(64.dp, 48.dp).clip(RoundedCornerShape(14.dp))
                .background(when { here && !isOff -> tech.copy(alpha = 0.16f); isOff -> Color.Transparent; else -> C.Surface })
                .border(1.dp, if (here) tech else if (isOff) C.Outline else tech.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                .clickable {
                    if (locked) { view.reject(); android.widget.Toast.makeText(view.context, "B8 stays on for calls and coverage.", android.widget.Toast.LENGTH_SHORT).show(); return@clickable }
                    view.tick(); pressed = true; st.setOff(tab, if (isOff) off - b else off + b); pressed = false
                }, contentAlignment = Alignment.Center) {
                Text((if (tab == "LTE") "B" else "n") + b, style = T.Label, color = if (isOff) C.Faint else C.Text, textDecoration = if (isOff) TextDecoration.LineThrough else null)
                if (here) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(6.dp).clip(CircleShape).background(tech.copy(alpha = pulse)))
                if (locked) Icon(Icons.Filled.Lock, null, tint = C.Faint, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(10.dp))
            }
        }
    }
}

// ============================================================== Apply flow (full screen)
@Composable
private fun FlowScreen(st: SignalState, scope: CoroutineScope, home: () -> Unit) {
    val ctx = LocalContext.current; val view = LocalView.current
    Box(Modifier.fillMaxSize().background(C.Bg).padding(24.dp).systemBarsPadding(), contentAlignment = Alignment.Center) {
        when (val f = st.flow) {
            SignalState.Flow.Preflight -> Column(horizontalAlignment = Alignment.Start) {
                Text("Switching bands", style = T.Headline, color = C.Text)
                Spacer(Modifier.height(8.dp))
                Text(st.profileLabel(), style = T.Title, color = C.Accent)
                Spacer(Modifier.height(24.dp))
                listOf("Motorola's band menu opens behind a cover for about 20 s.", "Don't touch the screen.", "Mobile data drops briefly.", "The assistant switches itself off afterwards, then a speed test runs.")
                    .forEach { Row(Modifier.padding(vertical = 6.dp)) { Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(C.Accent)); Spacer(Modifier.width(12.dp)); Text(it, style = T.Body, color = C.Dim) } }
                Spacer(Modifier.height(32.dp))
                Button(onClick = { view.confirm(); st.startApply(ctx) }, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = C.OnAccent)) { Text("Start", style = T.Title) }
                TextButton(onClick = { st.flow = SignalState.Flow.None }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", style = T.Label, color = C.Dim) }
            }
            SignalState.Flow.Applying -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Waiting("Switching bands", "Opening Motorola's band menu…")
                Spacer(Modifier.height(32.dp))
                TextButton(onClick = { st.cancelApply(ctx) }) { Text("Cancel", style = T.Label, color = C.Dim) }
            }
            is SignalState.Flow.Settling -> Waiting("Network settling", "${f.left} s", progress = 1f - f.left / 12f)
            SignalState.Flow.Testing -> Column(horizontalAlignment = Alignment.CenterHorizontally) { HeroRing(st, false); Spacer(Modifier.height(16.dp)); Text("Testing the new band", style = T.Body, color = C.Dim) }
            is SignalState.Flow.Result -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(f.label, style = T.Label, color = C.Accent)
                Spacer(Modifier.height(10.dp))
                val (n, u) = speedParts(f.now)
                Row(verticalAlignment = Alignment.Bottom) { Text(n, style = T.Display, color = C.Text); Text(" $u", style = T.Title, color = C.Dim, modifier = Modifier.padding(bottom = 14.dp)) }
                Text("on ${f.band}", style = T.Body, color = C.Dim)
                if (f.was > 0) {
                    val better = f.now >= f.was
                    Spacer(Modifier.height(10.dp))
                    Text("was ${speedText(f.was)}  ·  ${if (better) "+" else "−"}${String.format(Locale.US, "%.0f", kotlin.math.abs(f.now - f.was) / f.was * 100)}%", style = T.Label, color = if (better) C.Good else C.Poor)
                }
                Spacer(Modifier.height(32.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { view.tick(); st.undo(ctx) }, modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(28.dp), border = BorderStroke(1.dp, C.Outline)) { Text("Undo", style = T.Title, color = C.Text) }
                    Button(onClick = { view.confirm(); st.flow = SignalState.Flow.None; home() }, modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = C.OnAccent)) { Text("Keep", style = T.Title) }
                }
            }
            is SignalState.Flow.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LaunchedEffect(Unit) { view.reject() }
                Icon(Icons.Filled.Warning, null, tint = C.Fair, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(12.dp))
                Text(f.why, style = T.Body, color = C.Text, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                Button(onClick = { st.flow = SignalState.Flow.Preflight }, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = C.OnAccent)) { Text("Try again", style = T.Title) }
                TextButton(onClick = { st.choose(emptySet<Int>() to emptySet<Int>()); st.flow = SignalState.Flow.Preflight }) { Text("All bands on", color = C.Dim) }
                TextButton(onClick = { st.flow = SignalState.Flow.None }) { Text("Close", color = C.Faint) }
            }
            SignalState.Flow.None -> {}
        }
    }
}

@Composable
private fun Waiting(title: String, sub: String, progress: Float? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
            if (progress == null) CircularProgressIndicator(color = C.Accent, trackColor = C.SurfaceHigh, strokeWidth = 6.dp, modifier = Modifier.fillMaxSize())
            else { val p by animateFloatAsState(progress, tween(900), label = "w"); CircularProgressIndicator(progress = { p }, color = C.Accent, trackColor = C.SurfaceHigh, strokeWidth = 6.dp, modifier = Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = T.Headline, color = C.Text)
        Text(sub, style = T.Body, color = C.Dim)
    }
}

// ============================================================== History
@Composable
private fun HistoryScreen(st: SignalState) {
    val ctx = LocalContext.current
    var report by rememberSaveable { mutableStateOf(false) }
    val history = remember(st.historyVersion) { Store.history(ctx) }
    val stats = remember(st.historyVersion) { Store.stats(ctx) }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("History", style = T.Headline, color = C.Text, modifier = Modifier.weight(1f))
            if (history.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("Clear", style = T.Label, color = C.Faint) }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).background(C.Surface).padding(4.dp)) {
            listOf("Tests" to false, "Band report" to true).forEach { (t, r) ->
                val on = report == r
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(if (on) C.SurfaceHigh else Color.Transparent).clickable { report = r }, contentAlignment = Alignment.Center) {
                    Text(t, style = T.Label, color = if (on) C.Text else C.Dim)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Crossfade(report, animationSpec = tween(220), label = "h") { r ->
            if (!r) {
                if (history.isEmpty()) Empty("No tests yet. Run one from Signal.") else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    val byDay = history.groupBy { SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(it.optLong("t"))) }
                    byDay.forEach { (day, rows) ->
                        item(key = "d$day") { Text(day.uppercase(), style = T.Overline, color = C.Faint, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) }
                        items(rows, key = { it.optLong("t") }) { TestRow(it) }
                    }
                }
            } else {
                if (stats.isEmpty()) Empty("Test a few bands and they'll be ranked here.") else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val max = stats.maxOf { it.best }.coerceAtLeast(1.0)
                    items(stats, key = { it.key }) { s -> ReportRow(s, max, s == stats.first()) }
                }
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = C.SurfaceHigh, title = { Text("Clear history?", style = T.Title) }, text = { Text("This also resets the band report.", style = T.Body) },
        confirmButton = { TextButton(onClick = { Store.clearHistory(ctx); st.historyVersion++; confirm = false }) { Text("Clear", color = C.Poor) } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = C.Dim) } })
}

@Composable private fun Empty(t: String) = Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) { Text(t, style = T.Body, color = C.Dim, textAlign = TextAlign.Center) }

@Composable
private fun TestRow(o: JSONObject) {
    val key = o.optString("key", "?"); val tech = if (key.startsWith("n")) C.G5 else C.G4
    Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(key, style = T.Label, color = C.Text, textAlign = TextAlign.Center, modifier = Modifier.width(72.dp).clip(RoundedCornerShape(12.dp)).background(tech.copy(alpha = 0.16f)).border(1.dp, tech.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(vertical = 8.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(speedText(o.optDouble("down", -1.0)), style = T.Title, color = C.Text)
            Text("up ${speedText(o.optDouble("up", -1.0))} · ${String.format(Locale.US, "%.0f ms", o.optDouble("ping"))} · ${Cell.v(o.optInt("rsrp", Int.MAX_VALUE), " dBm")}", style = T.Caption, color = C.Dim, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(o.optLong("t"))), style = T.Label, color = C.Dim)
            Text(o.optString("profile"), style = T.Caption, color = C.Faint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp))
        }
    }
}

@Composable
private fun ReportRow(s: Store.BandStat, max: Double, best: Boolean) {
    val tech = if (s.key.startsWith("n")) C.G5 else C.G4
    val f by animateFloatAsState((s.down / max).toFloat().coerceIn(0.02f, 1f), tween(600), label = "r")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.Surface).border(if (best) 1.dp else 0.dp, if (best) C.Accent.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(20.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.key, style = T.Title, color = C.Text, modifier = Modifier.weight(1f))
            if (best) Text("FASTEST", style = T.Overline, color = C.Accent)
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(C.SurfaceHigh)) { Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(tech.copy(alpha = 0.6f), tech)))) }
        Spacer(Modifier.height(10.dp))
        Text("avg ${speedText(s.down)}  ·  best ${speedText(s.best)}", style = T.Body, color = C.Text)
        Text("${s.n} test${if (s.n == 1) "" else "s"} · up ${speedText(s.up)} · ${String.format(Locale.US, "%.0f ms", s.ping)} · ${Cell.v(if (s.rsrp == 0) Int.MAX_VALUE else s.rsrp, " dBm")}", style = T.Caption, color = C.Dim)
    }
}
