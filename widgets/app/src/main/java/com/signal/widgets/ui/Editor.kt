package com.signal.widgets.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.signal.widgets.data.*

private val Swatches = listOf(0xFF101318, 0xFF1C1D22, 0xFF000000, 0xFFFFFFFF, 0xFFF3F4F8, 0xFF2C3E8F, 0xFF0F4E3A, 0xFF5A2D82, 0xFF8A1C3A, 0xFF8A4B00, 0xFF0B4F6C, 0xFF2E3B2B).map { it.toInt() }
private val Accents = listOf(0xFF5CE2B0, 0xFF9DB4FF, 0xFFFFB86B, 0xFFFF7A7A, 0xFFF472D0, 0xFF1BA1E2, 0xFFA4C400, 0xFFFFFFFF, 0xFF000000, 0xFFE3C800).map { it.toInt() }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(initial: WidgetConfig, saveLabel: String, onSave: (WidgetConfig) -> Unit, onBack: () -> Unit) {
    var cfg by remember { mutableStateOf(initial) }
    val ctx = LocalContext.current
    var paramFor by remember { mutableStateOf<Int?>(null) }
    val calPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun toggle(s: Signal) {
        val has = cfg.items.any { it.signal == s }
        cfg = if (has) cfg.copy(items = cfg.items.filter { it.signal != s }) else cfg.copy(items = cfg.items + SignalItem(s))
        if (!has) when (s) {
            Signal.CALENDAR -> calPerm.launch(Manifest.permission.READ_CALENDAR)
            Signal.NOTIFS -> if (!Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners").orEmpty().contains(ctx.packageName)) ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            Signal.COUNTDOWN, Signal.NOTE -> paramFor = cfg.items.size
            else -> {}
        }
    }

    Scaffold(
        topBar = { TopAppBar({ Text(cfg.name, maxLines = 1) }, navigationIcon = { IconButton(onBack) { Icon(Icons.Filled.ArrowBack, "Back") } },
            actions = { Button({ onSave(cfg) }, Modifier.padding(end = 12.dp), enabled = cfg.items.isNotEmpty()) { Text(saveLabel) } }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                // Live preview, pinned at top. Checkerboard-ish backdrop so transparency is visible.
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        WidgetPreview(cfg, 300, if (cfg.layout == Layout.LIST && cfg.items.size > 3) 220 else 150)
                        Text("Live preview · also updates when you resize the widget on the home screen", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            item {
                OutlinedTextField(cfg.name, { cfg = cfg.copy(name = it) }, Modifier.fillMaxWidth(), label = { Text("Design name") }, singleLine = true)
            }
            item { Section("Signals · ${cfg.items.size} selected") {
                Text("Tap to add or remove. The first one is the hero in Hero layout.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Signal.entries.forEach { s -> val on = cfg.items.any { it.signal == s }
                        FilterChip(on, { toggle(s) }, { Text("${s.icon} ${s.label}") }) }
                }
            } }
            if (cfg.items.isNotEmpty()) item { Section("Order & options") {
                cfg.items.forEachIndexed { i, it ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${it.signal.icon} ${it.signal.label}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        if (it.signal == Signal.COUNTDOWN || it.signal == Signal.NOTE) IconButton({ paramFor = i }) { Icon(Icons.Filled.Edit, "Edit") }
                        IconButton({ cfg = cfg.copy(items = cfg.items.map { x -> if (x == it) x.copy(showLabel = !x.showLabel) else x }) }) { Icon(Icons.Filled.Label, "Label", tint = if (it.showLabel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                        IconButton({ cfg = cfg.copy(items = cfg.items.map { x -> if (x == it) x.copy(showIcon = !x.showIcon) else x }) }) { Icon(Icons.Filled.EmojiEmotions, "Icon", tint = if (it.showIcon) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                        IconButton({ if (i > 0) cfg = cfg.copy(items = cfg.items.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Up") }
                        IconButton({ if (i < cfg.items.lastIndex) cfg = cfg.copy(items = cfg.items.toMutableList().apply { add(i + 1, removeAt(i)) }) }, enabled = i < cfg.items.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, "Down") }
                    }
                    if (it.param.isNotBlank()) Text(it.param.replace("|", " · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
                }
            } }
            item { Section("Layout") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Layout.entries.forEach { l -> FilterChip(cfg.layout == l, { cfg = cfg.copy(layout = l) }, { Text(l.label) }) } }
                Text(when (cfg.layout) { Layout.LIST -> "One signal per row."; Layout.GRID -> "Two columns."; Layout.HERO -> "First signal big, the rest in a row below." }, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } }
            item { Section("Style") {
                Text("Background", fontWeight = FontWeight.SemiBold)
                SwatchRow(Swatches, cfg.bg) { cfg = cfg.copy(bg = it) }
                SliderRow("Opacity", cfg.bgAlpha / 255f) { cfg = cfg.copy(bgAlpha = (it * 255).toInt()) }
                SliderRow("Corner radius", cfg.radius / 40f) { cfg = cfg.copy(radius = (it * 40).toInt()) }
                SliderRow("Padding", cfg.padding / 30f) { cfg = cfg.copy(padding = (it * 30).toInt()) }
                Text("Text", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                SwatchRow(listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFE6E7EE.toInt(), 0xFF171923.toInt()) + Accents, cfg.text) { cfg = cfg.copy(text = it) }
                Text("Accent", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                SwatchRow(Accents, cfg.accent) { cfg = cfg.copy(accent = it) }
                SliderRow("Text size", (cfg.scale - 60) / 100f) { cfg = cfg.copy(scale = 60 + (it * 100).toInt()) }
            } }
        }
    }

    paramFor?.let { i ->
        val item = cfg.items.getOrNull(i) ?: run { paramFor = null; return@let }
        var a by remember { mutableStateOf(item.param.substringBefore("|")) }
        var b by remember { mutableStateOf(item.param.substringAfter("|", "")) }
        AlertDialog({ paramFor = null }, title = { Text(if (item.signal == Signal.COUNTDOWN) "Countdown" else "Note") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.signal == Signal.COUNTDOWN) { OutlinedTextField(a, { a = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true); OutlinedTextField(b, { b = it }, label = { Text("Label") }, singleLine = true) }
                else OutlinedTextField(a, { a = it }, label = { Text("Text") })
            } },
            confirmButton = { TextButton({ cfg = cfg.copy(items = cfg.items.mapIndexed { j, x -> if (j == i) x.copy(param = if (item.signal == Signal.COUNTDOWN) "$a|$b" else a) else x }); paramFor = null }) { Text("OK") } },
            dismissButton = { TextButton({ paramFor = null }) { Text("Cancel") } })
    }
}

@Composable private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp); content() }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun SwatchRow(colors: List<Int>, sel: Int, on: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    colors.forEach { c -> Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c)).border(if (sel == c) 3.dp else 1.dp, if (sel == c) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape).clickable { on(c) }) }
}

@Composable private fun SliderRow(label: String, v: Float, on: (Float) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.width(100.dp), fontSize = 13.sp); Slider(v.coerceIn(0f, 1f), on, Modifier.weight(1f))
}
