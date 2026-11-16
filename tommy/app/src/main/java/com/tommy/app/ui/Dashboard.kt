package com.tommy.app.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tommy.app.data.AlertEntity
import com.tommy.app.service.TommyListenerService
import java.text.SimpleDateFormat
import java.util.*

fun listenerEnabled(c: Context): Boolean =
    Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners")
        ?.contains(c.packageName + "/" + TommyListenerService::class.java.name) == true

@Composable
fun TCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier = modifier, color = Card, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Outline),
) { Column(Modifier.padding(16.dp), content = content) }

@Composable
fun SectionLabel(t: String) = Text(
    t.uppercase(), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold,
    letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 8.dp),
)

@Composable
fun DashboardScreen(vm: MainViewModel, openAlerts: () -> Unit) {
    val ctx = LocalContext.current
    val s by vm.stats.collectAsStateWithLifecycle()
    val top by vm.topApps.collectAsStateWithLifecycle()
    val latest by vm.latest.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val hour by vm.busiestHour.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var active by remember { mutableStateOf(listenerEnabled(ctx)) }
    LaunchedEffect(Unit) { active = listenerEnabled(ctx) }

    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 24.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Tommy", fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val on = active && !settings.paused
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (on) Green else Red))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (!active) "NEEDS NOTIFICATION ACCESS" else if (settings.paused) "PAUSED" else "ON-DEVICE · ${settings.engine.name}",
                    color = if (on) Green else Red, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                )
            }
        }
        if (!active) item {
            TCard(Modifier.fillMaxWidth()) {
                Text("Tommy can't see notifications yet.", fontWeight = FontWeight.Bold)
                Text("Grant notification access so alerts can be classified.", color = Muted)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { ctx.startActivity(android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                    Text("Open settings")
                }
            }
        }
        item { SectionLabel("Overview") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("${s.total}", "Captured", Color.White, Modifier.weight(1f))
                StatCard("${s.passed}", "Let through", Red, Modifier.weight(1f))
                StatCard("${s.muted}", "Muted", Green, Modifier.weight(1f))
            }
        }
        item {
            val pct = if (s.total == 0) 0 else s.muted * 100 / s.total
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("$pct%", "Noise removed", Green, Modifier.weight(1f))
                StatCard(hour?.let { fmtHour(it) } ?: "–", "Busiest hour", Color.White, Modifier.weight(1f))
            }
        }
        item {
            TCard(Modifier.fillMaxWidth()) {
                Text("7-DAY TREND", color = Green, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.5.sp)
                Text("Let through (red) vs muted (green)", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                TrendChart(trend.map { it.first }, trend.map { it.second })
            }
        }
        item { SectionLabel("Top apps by alert volume") }
        item {
            TCard(Modifier.fillMaxWidth()) {
                if (top.isEmpty()) Text("Nothing captured yet.", color = Muted)
                val max = (top.maxOfOrNull { it.n } ?: 1).toFloat()
                top.forEach {
                    Row { Text(it.appName, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${it.n} alerts", color = Muted, fontSize = 13.sp) }
                    LinearProgressIndicator(
                        progress = { it.n / max }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp).clip(CircleShape),
                        color = Green, trackColor = Outline,
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Latest signals")
                TextButton(onClick = openAlerts) { Text("See all", color = Green) }
            }
        }
        items(latest, key = { it.id }) { SignalRow(it) }
    }
}

private fun fmtHour(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}"

@Composable
private fun StatCard(value: String, label: String, color: Color, modifier: Modifier) = TCard(modifier) {
    Text(value, color = color, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    Text(label.uppercase(), color = Muted, fontSize = 11.sp, letterSpacing = 1.sp)
}

@Composable
private fun SignalRow(a: AlertEntity) = TCard(Modifier.fillMaxWidth()) {
    Row {
        Text(a.appName, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(a.time)), color = Muted, fontSize = 12.sp)
    }
    Text(a.title.ifBlank { a.text }, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(6.dp))
    PriorityChip(a)
}

@Composable
fun PriorityChip(a: AlertEntity) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(a.priority.color()))
    Spacer(Modifier.width(6.dp))
    Text(a.priority.label.uppercase(), color = a.priority.color(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    if (!a.passed) Text("  ·  MUTED", color = Muted, fontSize = 12.sp, letterSpacing = 1.sp)
}

@Composable
private fun TrendChart(passed: List<Int>, muted: List<Int>) {
    val max = maxOf(1, passed.max(), muted.max()).toFloat()
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        fun line(v: List<Int>, c: Color) {
            val step = size.width / (v.size - 1).coerceAtLeast(1)
            val pts = v.mapIndexed { i, y -> Offset(i * step, size.height - (y / max) * (size.height - 8.dp.toPx()) - 4.dp.toPx()) }
            pts.zipWithNext().forEach { (a, b) -> drawLine(c, a, b, 4.dp.toPx(), StrokeCap.Round) }
        }
        line(muted, Green); line(passed, Red)
    }
}
