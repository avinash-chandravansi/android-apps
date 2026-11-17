package com.pulse.card.tommy.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.card.tommy.data.Priority
import java.util.Calendar

@Composable
fun HomeScreen(vm: MainViewModel, openInbox: () -> Unit, openActions: () -> Unit) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val week by vm.week.collectAsStateWithLifecycle()
    val byP by vm.byPriority.collectAsStateWithLifecycle()
    val top by vm.topApps.collectAsStateWithLifecycle()
    val latest by vm.latest.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val hours by vm.perHour.collectAsStateWithLifecycle()
    val pending by vm.pendingActions.collectAsStateWithLifecycle()
    val active = remember { listenerEnabled(ctx) }
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 20.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Tommy", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                }
                StatusChip(active, s.paused) { on -> vm.update { it.copy(paused = !on) } }
            }
        }
        if (!active) item {
            Panel(Modifier.fillMaxWidth(), tonal = true) {
                Text("Notification access is off", fontWeight = FontWeight.Bold)
                Text("Tommy can't sort anything until you grant it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Button({ ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Open settings") }
            }
        }
        item {
            // Today hero
            Panel(Modifier.fillMaxWidth(), tonal = true) {
                Eyebrow("Today")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${today.muted}", fontSize = 48.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text("interruptions avoided", Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                SplitBar(today.passed, today.muted)
                Spacer(Modifier.height(6.dp))
                Row { Legend(MaterialTheme.colorScheme.primary, "${today.passed} rang through"); Spacer(Modifier.width(16.dp)); Legend(MaterialTheme.colorScheme.secondary, "${today.muted} muted") }
            }
        }
        if (pending > 0) item {
            Panel(Modifier.fillMaxWidth().clickable(onClick = openActions)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(10.dp))
                    Text("$pending thing${if (pending == 1) "" else "s"} to act on", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    Icon(Icons.Filled.ChevronRight, null)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val pct = if (week.total == 0) 0 else week.muted * 100 / week.total
                Stat("$pct%", "Noise cut · 7d", Modifier.weight(1f), MaterialTheme.colorScheme.secondary)
                Stat("${week.total}", "Alerts · 7d", Modifier.weight(1f))
                val peak = hours.indices.maxByOrNull { hours[it] }?.takeIf { hours[it] > 0 }
                Stat(peak?.let { h -> "${if (h % 12 == 0) 12 else h % 12}${if (h < 12) "am" else "pm"}" } ?: "–", "Peak hour", Modifier.weight(1f))
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Eyebrow("Last 7 days")
                Spacer(Modifier.height(10.dp))
                Bars(trend)
                Spacer(Modifier.height(8.dp))
                Row { Legend(MaterialTheme.colorScheme.primary, "Rang through"); Spacer(Modifier.width(16.dp)); Legend(MaterialTheme.colorScheme.secondary, "Muted") }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Eyebrow("By priority · 7d")
                Spacer(Modifier.height(8.dp))
                val total = byP.sumOf { it.n }.coerceAtLeast(1)
                Priority.entries.forEach { p ->
                    val n = byP.firstOrNull { it.priority == p }?.n ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                        Dot(p.tint); Spacer(Modifier.width(8.dp))
                        Text(p.label, Modifier.width(90.dp))
                        LinearProgressIndicator({ n / total.toFloat() }, Modifier.weight(1f).height(8.dp).clip(CircleShape), color = p.tint, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                        Spacer(Modifier.width(8.dp)); Text("$n", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth()) {
                Eyebrow("Noisiest apps · 7d")
                Spacer(Modifier.height(8.dp))
                if (top.isEmpty()) Text("Nothing captured yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                val max = (top.maxOfOrNull { it.n } ?: 1).toFloat()
                top.forEach { a ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppAvatar(a.appName, 34); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row { Text(a.appName, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${a.n} · ${a.muted} muted", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
                            LinearProgressIndicator({ a.n / max }, Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp).clip(CircleShape), color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Latest", Modifier.weight(1f)); TextButton(openInbox) { Text("Open inbox") }
            }
        }
        items(latest, key = { it.id }) { a ->
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppAvatar(a.appName, 32); Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.appName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(a.title.ifBlank { a.text }, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End) { PriorityPill(a.priority, !a.passed); Text(fmtTime(a.time), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(active: Boolean, paused: Boolean, toggle: (Boolean) -> Unit) {
    val (label, color) = when { !active -> "NO ACCESS" to MaterialTheme.colorScheme.error; paused -> "PAUSED" to MaterialTheme.colorScheme.onSurfaceVariant; else -> "ACTIVE" to MaterialTheme.colorScheme.secondary }
    Surface(shape = CircleShape, color = color.copy(alpha = 0.14f), modifier = Modifier.clickable(enabled = active) { toggle(paused) }) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(color); Spacer(Modifier.width(6.dp)); Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
    }
}

@Composable private fun Legend(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) { Dot(c); Spacer(Modifier.width(6.dp)); Text(t, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
private fun SplitBar(a: Int, b: Int) {
    val p = MaterialTheme.colorScheme.primary; val s = MaterialTheme.colorScheme.secondary; val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape)) {
        drawRect(track)
        val total = (a + b).coerceAtLeast(1).toFloat()
        drawRect(p, size = Size(size.width * a / total, size.height))
        drawRect(s, topLeft = Offset(size.width * a / total, 0f), size = Size(size.width * b / total, size.height))
    }
}

@Composable
private fun Bars(days: List<Pair<Int, Int>>) {
    val p = MaterialTheme.colorScheme.primary; val s = MaterialTheme.colorScheme.secondary
    val max = days.maxOf { it.first + it.second }.coerceAtLeast(1).toFloat()
    val labels = remember { val c = Calendar.getInstance(); (6 downTo 0).map { d -> c.timeInMillis = System.currentTimeMillis() - d * 86_400_000L; java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()).format(c.time).take(2) } }
    Column {
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val gap = 10.dp.toPx(); val w = (size.width - gap * 6) / 7
            days.forEachIndexed { i, (pass, mute) ->
                val x = i * (w + gap); val hp = size.height * pass / max; val hm = size.height * mute / max
                drawRoundRect(s, Offset(x, size.height - hm), Size(w, hm), androidx.compose.ui.geometry.CornerRadius(6f))
                drawRoundRect(p, Offset(x, size.height - hm - hp), Size(w, hp), androidx.compose.ui.geometry.CornerRadius(6f))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { labels.forEach { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}
