package com.pulse.card.tommy.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.card.agent.Agent
import com.pulse.card.agent.AgentPolicy
import com.pulse.card.agent.AiMode
import com.pulse.card.tommy.data.AlertEntity
import com.pulse.card.tommy.data.Priority
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(vm: MainViewModel, openAgent: () -> Unit, openActions: () -> Unit) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val week by vm.week.collectAsStateWithLifecycle()
    val top by vm.topApps.collectAsStateWithLifecycle()
    val latest by vm.latest.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val hours by vm.perHour.collectAsStateWithLifecycle()
    val pending by vm.pendingActions.collectAsStateWithLifecycle()
    val agent by Agent.prefs.collectAsStateWithLifecycle()
    val policy by AgentPolicy.version.collectAsStateWithLifecycle()
    val aiV by AiMode.version.collectAsStateWithLifecycle()
    val active = remember { listenerEnabled(ctx) }
    val flashes = remember(policy, today.total) { AgentPolicy.recentFlashes(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis).size }
    HomeContent(active, s.paused, today, week, top, latest, trend, hours, pending, agent, remember(policy) { AgentPolicy.rules.size }, flashes,
        { on -> vm.update { it.copy(paused = !on) } }, openAgent, openActions, vm::relabel,
        aiOff = remember(aiV) { AiMode.off }, aiBySaver = remember(aiV) { AiMode.offBySaver }, setAiOff = { AiMode.set(ctx.applicationContext, it) })
}

/** Everything Home shows, as plain values (also drawn by the screenshot tests). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeContent(active: Boolean, paused: Boolean, today: Stats, week: Stats, top: List<com.pulse.card.tommy.data.AppCount>, latest: List<AlertEntity>, trend: List<Pair<Int, Int>>, hours: IntArray,
                pending: Int, agent: com.pulse.card.agent.AgentPrefs, rules: Int, flashes: Int, setActive: (Boolean) -> Unit, openAgent: () -> Unit, openActions: () -> Unit, relabel: (AlertEntity, Priority) -> Unit,
                now: Long = System.currentTimeMillis(), list: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
                aiOff: Boolean = false, aiBySaver: Boolean = false, setAiOff: (Boolean) -> Unit = {}) {
    val ctx = LocalContext.current
    var detail by remember { mutableStateOf<AlertEntity?>(null) }
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val greeting = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Good night" }

    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now)).uppercase(), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.8.sp)
                    StatusChip(active, paused, setActive)
                }
                Text(greeting, fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp, maxLines = 1)
            }
        }
        if (!active) item {
            Panel(Modifier.fillMaxWidth(), tonal = true) {
                Text("Notification access is off", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("Tommy can't sort anything until you grant it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Button({ ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Open settings") }
            }
        }

        // Today: the ring from the watch face, filled by how much Tommy kept away from you.
        item {
            val glow = MaterialTheme.colorScheme.primary
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(1.dp, Brush.linearGradient(listOf(glow.copy(alpha = 0.55f), glow.copy(alpha = 0.06f), glow.copy(alpha = 0.25f))))) {
                Box(Modifier.background(Brush.radialGradient(listOf(glow.copy(alpha = 0.16f), Color.Transparent), center = Offset(140f, 160f), radius = 620f))) {
                    Row(Modifier.padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
                        TodayRing(today.muted, today.passed)
                        Spacer(Modifier.width(22.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Eyebrow("Today")
                            Metric("${today.passed}", "reached you", MaterialTheme.colorScheme.tertiary)
                            Metric("$flashes", if (flashes == 1) "watch alert" else "watch alerts", MaterialTheme.colorScheme.error)
                            Metric("${if (today.total == 0) 0 else today.muted * 100 / today.total}%", "noise cut", MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        // One switch for all of Tommy's AI: off saves battery (travel), on brings everything back as it was.
        item { AiSwitch(aiOff, aiBySaver, setAiOff) }
        if (pending > 0) item {
            LinkRow(Icons.Filled.TaskAlt, "$pending thing${if (pending == 1) "" else "s"} to act on", "Deliveries, payments, meetings and calls to return", openActions)
        }
        if (agent.lastSummary.isNotBlank() || agent.enabled) item {
            Panel(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).clickable(onClick = openAgent)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconDisc(Icons.Filled.SmartToy, MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Your agent", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(when { aiOff -> "Off · AI is switched off to save battery"; !agent.enabled -> "Asleep · schedule is off"; agent.lastRun > 0 -> "Woke ${fmtTime(agent.lastRun)} · every ${if (agent.intervalMin < 60) "${agent.intervalMin} min" else "${agent.intervalMin / 60} h"}"; else -> "Waiting for its first run" },
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (rules > 0) Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
                        Text("$rules learned", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (agent.lastSummary.isNotBlank() && !aiOff) Text(agent.lastSummary, Modifier.padding(top = 12.dp), color = if (agent.lastOk) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f) else MaterialTheme.colorScheme.error,
                    fontSize = 14.sp, lineHeight = 20.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }

        item {
            Panel(Modifier.fillMaxWidth()) {
                Eyebrow("This week")
                Spacer(Modifier.height(16.dp))
                Bars(trend)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth()) {
                    val pct = if (week.total == 0) 0 else week.muted * 100 / week.total
                    val peak = hours.indices.maxByOrNull { hours[it] }?.takeIf { hours[it] > 0 }
                    Figure("$pct%", "noise cut", Modifier.weight(1f))
                    Figure("${week.total}", "notifications", Modifier.weight(1f))
                    Figure(peak?.let { h -> "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "am" else "pm"}" } ?: "–", "busiest hour", Modifier.weight(1f))
                }
            }
        }

        if (top.isNotEmpty()) item {
            Panel(Modifier.fillMaxWidth()) {
                Eyebrow("Loudest apps")
                Spacer(Modifier.height(8.dp))
                val max = (top.maxOfOrNull { it.n } ?: 1).toFloat()
                top.take(6).forEach { a ->
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(a.pkg, a.appName, 38); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(a.appName, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${a.n}", fontWeight = FontWeight.SemiBold); Text("  ·  ${a.muted} quiet", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            Meter(a.n / max, a.muted / a.n.coerceAtLeast(1).toFloat())
                        }
                    }
                }
            }
        }

        if (latest.isNotEmpty()) item {
            Panel(Modifier.fillMaxWidth()) {
                Eyebrow("Recent")
                Spacer(Modifier.height(6.dp))
                latest.forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), modifier = Modifier.padding(start = 50.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { detail = a }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(a.pkg, a.appName, 38); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.title.ifBlank { a.appName }, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (a.passed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                            Text("${a.appName} · ${fmtTime(a.time)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(10.dp))
                        if (a.passed) Dot(a.priority.tint, 9) else Icon(Icons.Filled.NotificationsOff, "Kept quiet", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }

    detail?.let { a ->
        ModalBottomSheet(onDismissRequest = { detail = null }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg, a.appName, 44); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(a.appName, fontWeight = FontWeight.SemiBold, fontSize = 17.sp); Text(fmtTime(a.time), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
                    PriorityPill(a.priority, !a.passed)
                }
                if (a.title.isNotBlank()) Text(a.title, Modifier.padding(top = 16.dp), fontWeight = FontWeight.SemiBold)
                if (a.text.isNotBlank()) Text(a.text, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 8, overflow = TextOverflow.Ellipsis)
                Surface(Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.padding(14.dp)) { Eyebrow("Why · ${a.source.label}"); Text(a.reason, Modifier.padding(top = 4.dp), fontSize = 14.sp) }
                }
                Text("Treat this sender as", Modifier.padding(top = 18.dp, bottom = 4.dp), fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Priority.entries.forEach { p -> FilterChip(a.priority == p, { relabel(a, p); detail = null }, { Text(p.label) }, leadingIcon = { Dot(p.tint) }) }
                }
                Text("Tommy remembers your choice for next time.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
    }
}

/** The ring: how today's notifications split between kept quiet (glowing) and let through. */
@Composable
private fun TodayRing(muted: Int, passed: Int) {
    val total = (muted + passed).coerceAtLeast(1)
    val quiet by animateFloatAsState(muted / total.toFloat(), tween(1100), label = "quiet")
    val count by animateFloatAsState(muted.toFloat(), tween(900), label = "count")
    val glow = MaterialTheme.colorScheme.primary; val through = MaterialTheme.colorScheme.tertiary; val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    Box(Modifier.size(148.dp), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 13.dp.toPx(); val inset = w / 2 + 5.dp.toPx()
            val tl = Offset(inset, inset); val sz = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(w))
            if (muted + passed > 0) {
                val gap = if (passed > 0 && muted > 0) 13f else 0f
                val q = 360f * quiet
                if (passed > 0) drawArc(through.copy(alpha = 0.9f), -90f + q + gap, 360f - q - gap * 2, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                if (muted > 0) {
                    drawArc(glow.copy(alpha = 0.22f), -90f, (q - gap).coerceAtLeast(1f), false, tl, sz, style = Stroke(w + 10.dp.toPx(), cap = StrokeCap.Round))   // soft halo
                    drawArc(glow, -90f, (q - gap).coerceAtLeast(1f), false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${count.toInt()}", fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp, lineHeight = 44.sp)
            Text("kept quiet", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Metric(value: String, label: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(width = 4.dp, height = 30.dp).clip(CircleShape).background(color))
    Spacer(Modifier.width(10.dp))
    Column { Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp); Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 14.sp) }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(value, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp)
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
}

/** Tommy's AI on or off, with what that means right under it. Shared by Home and the Agent tab. */
@Composable
fun AiSwitch(off: Boolean, bySaver: Boolean, setOff: (Boolean) -> Unit) {
    val on = !off
    Panel(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).clickable { setOff(on) }, tonal = off) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconDisc(if (on) Icons.Filled.AutoAwesome else Icons.Filled.BatterySaver, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (on) "AI is on" else "AI is off", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(when { bySaver -> "Paused while Battery Saver is on"; on -> "Claude reads and sorts your notifications"; else -> "Saving battery · learned rules only, nothing waits" },
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Switch(on, { v -> setOff(!v) })
        }
    }
}

@Composable
fun IconDisc(icon: ImageVector, color: Color, size: Int = 42) = Box(Modifier.size(size.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), Alignment.Center) {
    Icon(icon, null, Modifier.size((size * 0.52f).dp), tint = color)
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) = Panel(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).clickable(onClick = onClick)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconDisc(icon, MaterialTheme.colorScheme.tertiary); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp); Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A thin bar: its length is the app's share of the loudest app, the glowing part is what Tommy kept quiet. */
@Composable
private fun Meter(length: Float, quietShare: Float) {
    val glow = MaterialTheme.colorScheme.primary; val through = MaterialTheme.colorScheme.tertiary; val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    Canvas(Modifier.fillMaxWidth().height(5.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = size.width * length.coerceIn(0.04f, 1f)
        drawRoundRect(through.copy(alpha = 0.85f), size = Size(w, size.height), cornerRadius = r)
        if (quietShare > 0f) drawRoundRect(glow, size = Size(w * quietShare, size.height), cornerRadius = r)
    }
}

@Composable
private fun StatusChip(active: Boolean, paused: Boolean, toggle: (Boolean) -> Unit) {
    val (label, color) = when { !active -> "No access" to MaterialTheme.colorScheme.error; paused -> "Paused" to MaterialTheme.colorScheme.onSurfaceVariant; else -> "On watch" to MaterialTheme.colorScheme.primary }
    Surface(shape = CircleShape, color = color.copy(alpha = 0.13f), border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.3f)), modifier = Modifier.clip(CircleShape).clickable(enabled = active) { toggle(paused) }) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(color, 7); Spacer(Modifier.width(7.dp)); Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Seven days, stacked: kept quiet (glowing) under let through. Today stands out; earlier days are dimmer. */
@Composable
private fun Bars(days: List<Pair<Int, Int>>) {
    val glow = MaterialTheme.colorScheme.primary; val through = MaterialTheme.colorScheme.tertiary; val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val base = MaterialTheme.colorScheme.surfaceContainer
    val max = days.maxOf { it.first + it.second }.coerceAtLeast(1).toFloat()
    val grow by animateFloatAsState(1f, tween(900), label = "bars")
    val labels = remember { val c = Calendar.getInstance(); (6 downTo 0).map { d -> c.timeInMillis = System.currentTimeMillis() - d * 86_400_000L; SimpleDateFormat("EEE", Locale.getDefault()).format(c.time).take(1) } }
    Column {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val gap = 14.dp.toPx(); val w = (size.width - gap * 6) / 7; val r = CornerRadius(w / 2.4f)
            days.forEachIndexed { i, (pass, mute) ->
                val x = i * (w + gap); val dim = if (i == days.lastIndex) 0f else 0.55f
                drawRoundRect(track, Offset(x, 0f), Size(w, size.height), r)
                val hm = size.height * mute / max * grow; val hp = size.height * pass / max * grow
                if (hm + hp > 0f) drawRoundRect(androidx.compose.ui.graphics.lerp(through, base, dim), Offset(x, size.height - hm - hp), Size(w, hm + hp), r)
                if (hm > 0f) drawRoundRect(androidx.compose.ui.graphics.lerp(glow, base, dim), Offset(x, size.height - hm), Size(w, hm), r)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) { labels.forEachIndexed { i, l -> Text(l, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 11.sp,
            fontWeight = if (i == labels.lastIndex) FontWeight.Bold else FontWeight.Normal, color = if (i == labels.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) } }
        Spacer(Modifier.height(10.dp))
        Row { Legend(glow, "Kept quiet"); Spacer(Modifier.width(18.dp)); Legend(through, "Reached you") }
    }
}

@Composable private fun Legend(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) { Dot(c); Spacer(Modifier.width(6.dp)); Text(t, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
