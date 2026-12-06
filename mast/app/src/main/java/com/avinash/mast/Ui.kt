package com.avinash.mast

import android.view.HapticFeedbackConstants
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@Composable fun MastTheme(content: @Composable () -> Unit) = SignalTheme(content)

private val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = C.Dim)
private fun mbps(x: Double) = when { x < 0 -> "—"; x < 1 -> String.format(Locale.US, "%.0f kbps", x * 1000); x < 10 -> String.format(Locale.US, "%.1f Mbps", x); else -> String.format(Locale.US, "%.0f Mbps", x) }
private fun rsrpColor(r: Int?): Color = if (r == null) C.Faint else { val t = ((r + 120) / 35f).coerceIn(0f, 1f); if (t < 0.5f) lerp(C.Poor, C.Fair, t * 2) else lerp(C.Fair, C.Accent, (t - 0.5f) * 2) }
private fun bandName(b: Int) = Bands.name("LTE", b)
private fun android.view.View.tick() = performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
private fun android.view.View.confirm() = performHapticFeedback(HapticFeedbackConstants.CONFIRM)
private fun android.view.View.reject() = performHapticFeedback(HapticFeedbackConstants.REJECT)

private enum class Tab(val label: String) { Live("Live"), Sweep("Sweep"), Places("Places") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MastApp(st: MastState) {
    var tab by rememberSaveable { mutableStateOf(Tab.Live) }
    var advanced by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    val view = LocalView.current
    Box(Modifier.fillMaxSize().background(C.Bg)) {
        Scaffold(containerColor = C.Bg, topBar = { TopBar(st, onRestore = { confirmRestore = true }, onAdvanced = { advanced = true }) },
            bottomBar = {
                NavigationBar(containerColor = C.Bg, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(selected = tab == t, onClick = { view.tick(); tab = t },
                            icon = { Icon(when (t) { Tab.Live -> Glyphs.Signal; Tab.Sweep -> Glyphs.Bolt; Tab.Places -> Glyphs.Place }, t.label) }, label = { Text(t.label, style = T.Label) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = C.Accent, selectedTextColor = C.Accent, unselectedIconColor = C.Faint, unselectedTextColor = C.Faint, indicatorColor = Color.Transparent))
                    }
                }
            }) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                Crossfade(tab, animationSpec = tween(200), label = "tab") { t ->
                    when (t) { Tab.Live -> LiveScreen(st); Tab.Sweep -> SweepScreen(st); Tab.Places -> PlacesScreen(st) }
                }
                // change in progress: four-dot stepper
                AnimatedVisibility(st.applying != null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                    st.applying?.let { ApplyCard(it, st.step) }
                }
                // result toast
                st.toast?.let { (msg, ok) ->
                    LaunchedEffect(msg) { if (ok) view.confirm() else view.reject(); kotlinx.coroutines.delay(4000); st.toast = null }
                    Row(Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.SurfaceHigh).border(1.dp, if (ok) C.Accent.copy(alpha = 0.5f) else C.Poor.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).clickable { st.toast = null }.padding(16.dp)) {
                        Text(msg, style = T.Body, color = C.Text)
                    }
                }
            }
        }
    }
    if (confirmRestore) AlertDialog(onDismissRequest = { confirmRestore = false }, containerColor = C.SurfaceHigh,
        title = { Text("Restore everything?", style = T.Title) }, text = { Text("Releases any cell lock and turns all of the tablet's bands back on. Mobile data drops for a few seconds.", style = T.Body) },
        confirmButton = { TextButton(onClick = { confirmRestore = false; st.restoreAll() }) { Text("Restore", color = C.Accent) } },
        dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Cancel", color = C.Dim) } })
    if (advanced) ModalBottomSheet(onDismissRequest = { advanced = false }, containerColor = C.Surface) { AdvancedSheet(st) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopBar(st: MastState, onRestore: () -> Unit, onAdvanced: () -> Unit) {
    val link by st.session.link.collectAsState()
    val r = st.radio
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mast", style = T.Headline, color = C.Text)
                Spacer(Modifier.width(10.dp))
                val dot = when (link) { Link.Up -> C.Accent; Link.Connecting -> C.Fair; else -> C.Poor }
                val pulse by rememberInfiniteTransition(label = "l").animateFloat(0.4f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "la")
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot.copy(alpha = if (link == Link.Connecting) pulse else 1f)))
            }
            Text(if (!r.sim) "No SIM" else listOfNotNull(r.operator.ifBlank { null }, r.plmn.takeIf { it.length >= 5 }?.let { it.substring(0, 3) + " " + it.substring(3) }, if (r.roaming) "national roaming" else null, if (!r.inService) "no service" else null).joinToString(" · "),
                style = T.Caption, color = if (r.inService) C.Dim else C.Fair, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        StatePill(if (st.applying != null) "SWITCHING" else st.stateLabel, st.applying != null)
        Box(Modifier.size(48.dp).clip(CircleShape).combinedClickable(onClick = onRestore, onLongClick = onAdvanced), contentAlignment = Alignment.Center) {
            Icon(Glyphs.Restore, "Restore everything (long-press: advanced)", tint = if (st.lock != null || st.pinned) C.Text else C.Faint)
        }
    }
}

@Composable
private fun StatePill(text: String, busy: Boolean) {
    val shimmer by rememberInfiniteTransition(label = "s").animateFloat(0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "sa")
    val auto = text == "AUTO"
    AnimatedContent(text, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) }, label = "pill") { t ->
        Text(t, style = T.Overline, color = if (auto) C.Dim else C.OnAccent, maxLines = 1,
            modifier = Modifier.alpha(if (busy) shimmer else 1f).clip(CircleShape).background(if (auto) C.SurfaceHigh else if (busy) C.Fair else C.Accent).padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun ApplyCard(change: Change, step: Step) {
    Column(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.SurfaceHigh).border(1.dp, C.Outline, RoundedCornerShape(20.dp)).padding(18.dp)) {
        Text(change.label, style = T.Title, color = C.Text)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf(Step.Write to "Write", Step.Readback to "Read back", Step.Register to "Register", Step.Validate to "Internet").forEachIndexed { i, (s, label) ->
                val done = step.ordinal > s.ordinal; val now = step == s
                val pulse by rememberInfiniteTransition(label = "d$i").animateFloat(0.3f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "dp$i")
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(when { done -> C.Accent; now -> C.Accent.copy(alpha = pulse); else -> C.Outline }))
                    Spacer(Modifier.height(6.dp))
                    Text(label, style = T.Caption, color = if (done || now) C.Text else C.Faint)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Restarting the mobile radio (Wi-Fi stays on). If it doesn't work, it undoes itself.", style = T.Caption, color = C.Faint)
    }
}

// =================================================================== Live
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveScreen(st: MastState) {
    var sheetFor by remember { mutableStateOf<CellRow?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        st.linkError?.let { e -> item { Text(e, style = T.Body, color = C.Fair, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Surface).padding(16.dp)) } }
        item { ServingCard(st) }
        item { Text("CELLS NEARBY", style = T.Overline, color = C.Dim, modifier = Modifier.padding(top = 6.dp, start = 4.dp)) }
        item { CellHeader() }
        if (st.cells.isEmpty()) item { Text(if (!st.radio.sim) "Insert a SIM to see cells." else "Scanning…", style = T.Body, color = C.Faint, modifier = Modifier.padding(8.dp)) }
        items(st.cells, key = { it.key }) { c -> CellRowView(c, st.lock, Modifier.animateItem()) { sheetFor = c } }
        item { Text("BANDS ON THE MODEM", style = T.Overline, color = C.Dim, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) }
        item { MaskRail(st) }
    }
    sheetFor?.let { c -> ModalBottomSheet(onDismissRequest = { sheetFor = null }, containerColor = C.Surface) { CellSheet(st, c) { sheetFor = null } } }
}

@Composable
private fun ServingCard(st: MastState) {
    val s = st.serving
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(C.Surface).padding(20.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("SERVING", style = T.Overline, color = C.Dim)
                AnimatedContent(s?.band?.takeIf { it > 0 }?.let { "B$it" } ?: "—", transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }, label = "band") {
                    Text(it, style = T.Display.copy(fontSize = 56.sp), color = C.Text)
                }
                Text(s?.let { listOfNotNull(bandName(it.band).ifBlank { null }, "EARFCN ${it.earfcn}", if (it.pci >= 0) "PCI ${it.pci}" else null, it.tac?.let { t -> "TAC $t" }, it.bwMhz?.let { b -> "$b MHz" }).joinToString(" · ") } ?: if (st.radio.sim) "Searching for service" else "No SIM",
                    style = Mono)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("RSRP", style = T.Overline, color = C.Dim)
                AnimatedContent(s?.rsrp?.toString() ?: "—", transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) }, label = "rsrp") {
                    Text(it, style = T.Display.copy(fontSize = 40.sp), color = rsrpColor(s?.rsrp))
                }
                Text("dBm", style = T.Caption, color = C.Faint)
            }
        }
        Spacer(Modifier.height(10.dp))
        Spark(st.rsrpHistory, Modifier.fillMaxWidth().height(44.dp))
        Spacer(Modifier.height(10.dp))
        Row {
            Stat("RSRQ", s?.rsrq?.let { "$it dB" } ?: "—", Modifier.weight(1f))
            Stat("SINR", s?.snr?.let { "$it dB" } ?: "—", Modifier.weight(1f))
            Stat("DATA", if (st.radio.dataUp) st.radio.tech.ifBlank { "on" } else "off", Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        // inline test: a thin live trace, no ring
        AnimatedVisibility(st.testing || st.lastTest != null) {
            Column {
                Trace(st.trace, Modifier.fillMaxWidth().height(56.dp))
                Spacer(Modifier.height(6.dp))
                val r = st.lastTest
                Text(if (st.testing) "${st.testPhase} · ${mbps(st.trace.lastOrNull()?.toDouble() ?: -1.0)}" else r?.let { "↓ ${mbps(it.downMbps)}   ↑ ${mbps(it.upMbps)}   ${if (it.pingMs >= 0) String.format(Locale.US, "%.0f ms", it.pingMs) else ""}" } ?: "",
                    style = T.Label, color = C.Text)
                Spacer(Modifier.height(10.dp))
            }
        }
        val view = LocalView.current
        Button(onClick = { view.confirm(); if (st.testing) SpeedTest.stop = true else st.test() }, enabled = st.radio.sim && (st.testing || !st.busy),
            modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (st.testing) C.SurfaceHigh else C.Accent, contentColor = if (st.testing) C.Text else C.OnAccent)) {
            Text(if (st.testing) "Stop" else "Test speed", style = T.Label)
        }
    }
}

@Composable private fun Stat(label: String, v: String, m: Modifier) = Column(m) { Text(label, style = T.Overline, color = C.Faint); Text(v, style = T.Label, color = C.Text) }

@Composable
private fun Spark(v: List<Int>, m: Modifier) {
    Canvas(m) {
        if (v.size < 2) return@Canvas
        val lo = (v.min() - 3).toFloat(); val hi = (v.max() + 3).toFloat()
        val p = Path(); v.forEachIndexed { i, x -> val px = size.width * i / 59f; val py = size.height * (1 - (x - lo) / (hi - lo)); if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }
        drawPath(p, rsrpColor(v.last()), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun Trace(v: List<Float>, m: Modifier) {
    Canvas(m.clip(RoundedCornerShape(12.dp)).background(C.SurfaceHigh)) {
        if (v.size < 2) return@Canvas
        val hi = (v.max() * 1.15f).coerceAtLeast(1f)
        val p = Path(); v.forEachIndexed { i, x -> val px = size.width * i / (v.size - 1).coerceAtLeast(1); val py = size.height * (1 - x / hi); if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }
        drawPath(p, C.Accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun CellHeader() = Row(Modifier.padding(horizontal = 12.dp)) {
    Text("BAND", style = T.Overline, color = C.Faint, modifier = Modifier.width(64.dp))
    Text("EARFCN", style = T.Overline, color = C.Faint, modifier = Modifier.width(72.dp))
    Text("PCI", style = T.Overline, color = C.Faint, modifier = Modifier.width(48.dp))
    Text("RSRP", style = T.Overline, color = C.Faint, modifier = Modifier.weight(1f))
    Text("RSRQ", style = T.Overline, color = C.Faint, modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
}

@Composable
private fun CellRowView(c: CellRow, lock: Lock?, m: Modifier, onTap: () -> Unit) {
    val locked = lock != null && lock.earfcn == c.earfcn && lock.pci == c.pci
    val f by animateFloatAsState(c.rsrp?.let { ((it + 125) / 50f).coerceIn(0.04f, 1f) } ?: 0f, tween(400), label = "bar")
    val col by animateColorAsState(rsrpColor(c.rsrp), tween(400), label = "col")
    Row(m.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(if (c.serving) C.Accent.copy(alpha = 0.08f) else C.Surface).clickable(onClick = onTap), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (c.serving) C.Accent else Color.Transparent))
        Spacer(Modifier.width(9.dp))
        Box(Modifier.width(64.dp)) {
            Text(if (c.band > 0) "B${c.band}" else "?", style = T.Label, color = C.Text, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(C.G4.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 3.dp))
        }
        Text("${c.earfcn}", style = Mono.copy(color = C.Text), modifier = Modifier.width(72.dp))
        Text(if (c.pci >= 0) "${c.pci}" else "—", style = Mono.copy(color = C.Text), modifier = Modifier.width(48.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(C.SurfaceHigh)) { Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(col)) }
            Text(c.rsrp?.toString() ?: "—", style = Mono.copy(color = C.Text), modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
        }
        Text(c.rsrq?.toString() ?: "—", style = Mono, modifier = Modifier.width(48.dp).padding(end = 12.dp), textAlign = TextAlign.End)
        if (locked) Text("🔒", modifier = Modifier.padding(end = 8.dp))
    }
}

@Composable
private fun CellSheet(st: MastState, c: CellRow, close: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        Text(if (c.band > 0) "B${c.band} · ${bandName(c.band)}" else "Cell", style = T.Headline, color = C.Text)
        Text("EARFCN ${c.earfcn} · PCI ${c.pci} · ${c.rsrp ?: "—"} dBm${if (c.serving) " · serving now" else ""}", style = Mono)
        Spacer(Modifier.height(18.dp))
        val canBand = c.band > 0 && c.band in st.baseline
        SheetAction("Pin band B${c.band}", "Use only this band. The tablet picks the best cell on it.", canBand && !st.busy) { close(); st.apply(Change.Bands(setOf(c.band))) }
        SheetAction("Lock this cell", "Stay on exactly this cell (EARFCN ${c.earfcn}, PCI ${c.pci}). Released on reboot.", c.pci in 0..511 && !st.busy) { close(); st.apply(Change.LockCell(Lock(c.earfcn, c.pci))) }
        if (st.lock != null) SheetAction("Release cell lock", "Back to normal cell selection.", !st.busy) { close(); st.apply(Change.Unlock) }
    }
}

@Composable
private fun SheetAction(title: String, sub: String, enabled: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(C.SurfaceHigh).clickable(enabled = enabled, onClick = onClick).alpha(if (enabled) 1f else 0.4f).padding(16.dp)) {
        Text(title, style = T.Title, color = C.Text); Text(sub, style = T.Caption, color = C.Dim)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaskRail(st: MastState) {
    val on = st.mask?.bands ?: st.baseline
    var sel by remember(on) { mutableStateOf(on) }
    val view = LocalView.current
    val seenNow = st.cells.map { it.band }.toSet()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.Surface).padding(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            st.baseline.sorted().forEach { b ->
                val isOn = b in sel; val seen = b in seenNow
                Box(Modifier.size(58.dp, 40.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (isOn && seen) C.G4.copy(alpha = 0.22f) else Color.Transparent)
                    .border(1.dp, if (isOn) C.G4.copy(alpha = if (seen) 0.9f else 0.5f) else C.Outline, RoundedCornerShape(12.dp))
                    .clickable { if (isOn && sel.size == 1) view.reject() else { view.tick(); sel = if (isOn) sel - b else sel + b } }, contentAlignment = Alignment.Center) {
                    Text("B$b", style = T.Label, color = if (isOn) C.Text else C.Faint)
                    if (seen) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(5.dp).clip(CircleShape).background(C.Accent))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Filled = seen nearby now · dot = in the cell list", style = T.Caption, color = C.Faint, modifier = Modifier.weight(1f))
            AnimatedVisibility(sel != on) {
                Row {
                    TextButton(onClick = { sel = on }) { Text("Reset", color = C.Dim) }
                    Button(onClick = { view.confirm(); st.apply(Change.Bands(sel)) }, enabled = !st.busy, shape = RoundedCornerShape(20.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = C.OnAccent)) { Text("Apply", style = T.Label) }
                }
            }
        }
    }
}

// =================================================================== Sweep
@Composable
private fun SweepScreen(st: MastState) {
    var deep by rememberSaveable { mutableStateOf(false) }
    val cands = remember(deep, st.baseline, st.seenBands.keys) { st.candidates(deep) }
    var picked by remember(cands) { mutableStateOf(cands.toSet()) }
    val view = LocalView.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Find fastest", style = T.Headline, color = C.Text)
            Text("Tries each band on its own, speed-tests it, then keeps the winner only if it beats auto by 15% or more.", style = T.Body, color = C.Dim)
        }
        if (!st.sweeping && st.sweepResult == null) {
            item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Surface).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Deep sweep", style = T.Title, color = C.Text); Text("Try all ${st.baseline.size} bands, not just the likely ones", style = T.Caption, color = C.Dim) }
                    Switch(deep, { deep = it }, colors = SwitchDefaults.colors(checkedTrackColor = C.Accent, checkedThumbColor = C.OnAccent))
                }
            }
            item {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cands.forEach { b ->
                        val on = b in picked
                        FilterChip(on, { view.tick(); picked = if (on) picked - b else picked + b }, label = { Text("B$b", style = T.Label) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = C.G4.copy(alpha = 0.22f), selectedLabelColor = C.Text, labelColor = C.Dim))
                    }
                }
            }
            item {
                val n = picked.size + 1
                Text("About ${(n * 35 + 59) / 60} min and up to ${n * 30} MB of mobile data. Bands with no 4G here are skipped quickly. Wi-Fi stays on.", style = T.Caption, color = C.Faint)
                Spacer(Modifier.height(10.dp))
                Button(onClick = { view.confirm(); st.sweep(cands.filter { it in picked }) }, enabled = st.radio.sim && st.radio.inService && !st.busy && picked.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = C.OnAccent)) { Text("Start sweep", style = T.Title) }
                if (!st.radio.sim) Text("Needs a SIM.", style = T.Caption, color = C.Fair, modifier = Modifier.padding(top = 6.dp))
            }
        }
        st.sweepResult?.let { (w, msg) ->
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (w != null) C.Accent.copy(alpha = 0.10f) else C.Surface).border(1.dp, if (w != null) C.Accent.copy(alpha = 0.5f) else C.Outline, RoundedCornerShape(24.dp)).padding(20.dp)) {
                    Text(if (w != null) "WINNER" else "RESULT", style = T.Overline, color = if (w != null) C.Accent else C.Dim)
                    Text(w?.label ?: "Auto", style = T.Display.copy(fontSize = 48.sp), color = C.Text)
                    if (w != null) {
                        val auto = st.sweepRows.firstOrNull()?.down ?: -1.0
                        Text("↓ ${mbps(w.down)}  ↑ ${mbps(w.up)}" + if (auto > 0) "  ·  +${String.format(Locale.US, "%.0f", (w.down / auto - 1) * 100)}% vs auto" else "", style = T.Label, color = C.Text)
                    }
                    Text(msg, style = T.Body, color = C.Dim, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (w != null) OutlinedButton(onClick = { st.restoreAll("Back to auto") }, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, C.Outline)) { Text("Undo", color = C.Text) }
                        Button(onClick = { st.sweepResult = null; st.sweepRows = emptyList() }, shape = RoundedCornerShape(24.dp), colors = ButtonDefaults.buttonColors(containerColor = C.SurfaceHigh, contentColor = C.Text)) { Text("New sweep") }
                    }
                    Text("Saved to this place.", style = T.Caption, color = C.Faint, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        if (st.sweeping && st.sweepRows.isEmpty()) item {
            Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = C.Accent, strokeWidth = 3.dp, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(12.dp)); Text("Reading the modem…", style = T.Body, color = C.Dim)
            }
        }
        if (st.sweepRows.isNotEmpty()) {
            item { Text(if (st.sweeping) "RUNNING" else "LEADERBOARD", style = T.Overline, color = C.Dim, modifier = Modifier.padding(top = 6.dp)) }
            val best = st.sweepRows.maxOfOrNull { it.score } ?: 0.0
            val ordered = if (st.sweeping) st.sweepRows else st.sweepRows.sortedByDescending { it.score }
            items(ordered, key = { it.label }) { r -> SweepRowView(r, best, Modifier.animateItem()) }
            if (st.sweeping) item {
                OutlinedButton(onClick = { st.sweeper.cancel = true; SpeedTest.stop = true }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, C.Outline)) { Text("Cancel and restore", color = C.Text) }
            }
        }
    }
}

@Composable
private fun SweepRowView(r: SweepRow, best: Double, m: Modifier) {
    val active = r.state == RowState.Switching || r.state == RowState.Testing
    val shown = if (r.state == RowState.Testing) r.live else r.down
    val f by animateFloatAsState(if (best > 0 && shown > 0) (shown / maxOf(best, shown)).toFloat().coerceIn(0.03f, 1f) else 0f, tween(300), label = "sw")
    Column(m.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Surface).border(1.dp, if (active) C.Accent.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.label, style = T.Title, color = if (r.state == RowState.Skipped) C.Faint else C.Text, modifier = Modifier.weight(1f))
            Text(when (r.state) { RowState.Waiting -> "waiting"; RowState.Switching -> "switching…"; RowState.Testing -> mbps(r.live); RowState.Done -> "↓ ${mbps(r.down)}  ↑ ${mbps(r.up)}"; RowState.Skipped -> r.note.ifEmpty { "skipped" } },
                style = T.Label, color = if (r.state == RowState.Skipped) C.Faint else C.Text)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(C.SurfaceHigh)) { Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(if (r.band == null) C.Dim else C.Accent)) }
        if (r.state == RowState.Done) Text(listOfNotNull(r.rsrp?.let { "$it dBm" }, r.earfcn?.let { "EARFCN $it" }, r.pci?.takeIf { it >= 0 }?.let { "PCI $it" }, r.note.ifEmpty { null }).joinToString(" · "), style = Mono, modifier = Modifier.padding(top = 6.dp))
    }
}

// =================================================================== Places
@Composable
private fun PlacesScreen(st: MastState) {
    val ctx = st.app
    val here = Places.keyFor(st.serving)
    val places = remember(st.placesVersion) { Places.all(ctx) }
    val sweeps = remember(st.placesVersion) { Places.sweeps(ctx) }
    var renaming by remember { mutableStateOf<Places.Place?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Places", style = T.Headline, color = C.Text)
            Text("Each sweep is remembered for the network area you're in. Come back and apply the winner in one tap.", style = T.Body, color = C.Dim)
        }
        if (places.isEmpty()) item { Text("No places yet. Run a sweep.", style = T.Body, color = C.Faint, modifier = Modifier.padding(top = 30.dp)) }
        items(places, key = { it.key }) { p ->
            val isHere = p.key == here
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.Surface).border(1.dp, if (isHere) C.Accent.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(20.dp)).clickable { renaming = p }.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, style = T.Title, color = C.Text, modifier = Modifier.weight(1f))
                    if (isHere) Text("YOU'RE HERE", style = T.Overline, color = C.Accent)
                }
                Text("Best: ${p.band?.let { "B$it" } ?: "Auto"} · ↓ ${mbps(p.down)}${if (p.band != null && p.auto > 0) " (auto ${mbps(p.auto)})" else ""}", style = T.Body, color = C.Text)
                Text("${SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(p.at))} · ${p.key}", style = Mono)
                if (isHere && p.band != null && st.mask?.bands != setOf(p.band)) {
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { st.apply(Change.Bands(setOf(p.band))) }, enabled = !st.busy, shape = RoundedCornerShape(20.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = C.OnAccent)) { Text("Apply B${p.band}", style = T.Label) }
                }
            }
        }
        if (sweeps.isNotEmpty()) {
            item { Text("SWEEP HISTORY", style = T.Overline, color = C.Dim, modifier = Modifier.padding(top = 10.dp)) }
            items(sweeps, key = { it.optLong("at") }) { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Winner: ${s.optString("winner")}", style = T.Label, color = C.Text)
                        val rows = s.optJSONArray("rows"); val txt = (0 until (rows?.length() ?: 0)).joinToString("  ") { rows!!.getJSONObject(it).let { r -> "${r.optString("l").replace("Now (auto)", "auto")} ${String.format(Locale.US, "%.0f", r.optDouble("d"))}" } }
                        Text(txt, style = Mono, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(s.optLong("at"))), style = T.Caption, color = C.Faint)
                }
            }
        }
    }
    renaming?.let { p ->
        var name by remember { mutableStateOf(p.name) }
        AlertDialog(onDismissRequest = { renaming = null }, containerColor = C.SurfaceHigh, title = { Text("Name this place", style = T.Title) },
            text = { OutlinedTextField(name, { name = it.take(24) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { Places.rename(ctx, p.key, name.trim().ifEmpty { p.name }); st.placesVersion++; renaming = null }) { Text("Save", color = C.Accent) } },
            dismissButton = { TextButton(onClick = { Places.delete(ctx, p.key); st.placesVersion++; renaming = null }) { Text("Forget", color = C.Poor) } })
    }
}

// =================================================================== Advanced
@Composable
private fun AdvancedSheet(st: MastState) {
    val scope = rememberCoroutineScope()
    var cmd by remember { mutableStateOf("AT+EPBSE?") }
    var out by remember { mutableStateOf("") }
    var log by remember { mutableStateOf(Log.tail(st.app, 40)) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState())) {
        Text("Advanced", style = T.Headline, color = C.Text)
        Spacer(Modifier.height(10.dp))
        Text("Baseline (original bands): " + st.baseline.sorted().joinToString(" ") { "B$it" }, style = Mono.copy(color = C.Text))
        Text("Modem now: " + (st.mask?.bands?.sorted()?.joinToString(" ") { "B$it" } ?: "?"), style = Mono.copy(color = C.Text))
        Text("Cell lock: " + (st.lock?.let { "EARFCN ${it.earfcn} PCI ${it.pci}" } ?: "off"), style = Mono.copy(color = C.Text))
        Spacer(Modifier.height(16.dp))
        Text("AT CONSOLE (read-only queries)", style = T.Overline, color = C.Dim)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(cmd, { cmd = it.uppercase().trim() }, singleLine = true, modifier = Modifier.weight(1f), textStyle = Mono.copy(color = C.Text))
            TextButton(onClick = {
                val ok = Regex("AT\\+(EPBSE\\?|EPBSE=\\?|EMMCHLCK\\?|EMMCHLCK=\\?|ERAT\\?|ERAT=\\?|ECASW\\?|CESQ|COPS\\?)").matches(cmd)
                if (!ok) out = "Only read-only queries here." else scope.launch { out = st.session.at(cmd); log = Log.tail(st.app, 40) }
            }) { Text("Send", color = C.Accent) }
        }
        if (out.isNotEmpty()) Text(out, style = Mono.copy(color = C.Text), modifier = Modifier.padding(vertical = 6.dp))
        Spacer(Modifier.height(12.dp))
        Text("LOG", style = T.Overline, color = C.Dim)
        Text(log.ifEmpty { "—" }, style = Mono.copy(fontSize = 10.sp))
    }
}

