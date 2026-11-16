package com.signal.widgets.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.signal.widgets.data.*

private enum class PreviewSize(val label: String, val w: Int, val h: Int) { S("2×2", 160, 160), M("4×2", 320, 160), L("4×4", 320, 320) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(initial: WidgetConfig, saveLabel: String, onSave: (WidgetConfig) -> Unit, onBack: () -> Unit) {
    var cfg by remember { mutableStateOf(initial) }
    var size by remember { mutableStateOf(PreviewSize.M) }
    var paramFor by remember { mutableStateOf<Signal?>(null) }
    val ctx = LocalContext.current
    val calPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun toggle(s: Signal) {
        val has = cfg.items.any { it.signal == s }
        cfg = cfg.copy(items = if (has) cfg.items.filter { it.signal != s } else cfg.items + SignalItem(s))
        if (!has) when (s) {
            Signal.CALENDAR -> calPerm.launch(Manifest.permission.READ_CALENDAR)
            Signal.NOTIFS -> if (Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")?.contains(ctx.packageName) != true)
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            Signal.COUNTDOWN, Signal.NOTE -> paramFor = s
            else -> {}
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (initial.items.isEmpty() || initial.id.startsWith("tpl-")) "New widget" else "Edit widget") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { Button({ onSave(cfg) }, Modifier.padding(end = 12.dp), enabled = cfg.items.isNotEmpty()) { Text(saveLabel) } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // Pinned live preview.
            Column(Modifier.padding(horizontal = 16.dp)) {
                Backdrop(Modifier.fillMaxWidth().height(if (size == PreviewSize.L) 360.dp else 200.dp).animateContentSize()) {
                    if (cfg.items.isEmpty()) Text("Pick at least one signal", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    else WidgetPreview(cfg, size.w.dp, size.h.dp)
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    PreviewSize.entries.forEachIndexed { i, s -> SegmentedButton(size == s, { size = s }, SegmentedButtonDefaults.itemShape(i, PreviewSize.entries.size)) { Text(s.label) } }
                }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { OutlinedTextField(cfg.name, { cfg = cfg.copy(name = it) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true) }

                item { Group("Signals", "Tap to add. The first one is the big one in Hero layout.") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Signal.entries.forEach { s ->
                            val on = cfg.items.any { it.signal == s }
                            FilterChip(on, { toggle(s) }, { Text(s.label) }, leadingIcon = { Icon(painterResource(s.icon), null, Modifier.size(FilterChipDefaults.IconSize)) })
                        }
                    }
                } }

                if (cfg.items.isNotEmpty()) item { Group("Order", null) {
                    cfg.items.forEachIndexed { i, it ->
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            leadingContent = { Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
                                Icon(painterResource(it.signal.icon), null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp)) } },
                            headlineContent = { Text(it.signal.label) },
                            supportingContent = { Text(if (it.param.isNotBlank()) it.param.replace("|", " · ") else it.signal.hint) },
                            trailingContent = { Row {
                                if (it.signal == Signal.COUNTDOWN || it.signal == Signal.NOTE) IconButton({ paramFor = it.signal }) { Icon(Icons.Filled.Edit, "Edit") }
                                IconButton({ cfg = cfg.copy(items = cfg.items.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Move up") }
                                IconButton({ cfg = cfg.copy(items = cfg.items.toMutableList().apply { add(i + 1, removeAt(i)) }) }, enabled = i < cfg.items.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, "Move down") }
                            } },
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)),
                        )
                        if (i < cfg.items.lastIndex) Spacer(Modifier.height(4.dp))
                    }
                } }

                item { Group("Layout", null) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        Layout.entries.forEachIndexed { i, l -> SegmentedButton(cfg.layout == l, { cfg = cfg.copy(layout = l) }, SegmentedButtonDefaults.itemShape(i, Layout.entries.size)) { Text(l.label) } }
                    }
                } }

                item { Group("Colour", "From your wallpaper. Changes when your wallpaper does.") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Tone.entries.forEach { tn -> ToneSwatch(tn, cfg.tone == tn) { cfg = cfg.copy(tone = tn) } }
                    }
                } }

                item { Group("Text", null) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        TextSize.entries.forEachIndexed { i, s -> SegmentedButton(cfg.textSize == s, { cfg = cfg.copy(textSize = s) }, SegmentedButtonDefaults.itemShape(i, TextSize.entries.size)) { Text(s.label) } }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Show labels", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(cfg.showLabels, { cfg = cfg.copy(showLabels = it) })
                    }
                } }
            }
        }
    }

    paramFor?.let { sig ->
        val cur = cfg.items.firstOrNull { it.signal == sig }?.param.orEmpty()
        var a by remember(sig) { mutableStateOf(cur.substringBefore("|")) }
        var b by remember(sig) { mutableStateOf(cur.substringAfter("|", "")) }
        AlertDialog({ paramFor = null },
            icon = { Icon(painterResource(sig.icon), null) },
            title = { Text(if (sig == Signal.COUNTDOWN) "Count down to" else "Note text") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sig == Signal.COUNTDOWN) {
                    OutlinedTextField(a, { a = it }, label = { Text("Date") }, placeholder = { Text("2027-01-01") }, singleLine = true)
                    OutlinedTextField(b, { b = it }, label = { Text("What's happening") }, singleLine = true)
                } else OutlinedTextField(a, { a = it }, label = { Text("Text") }, maxLines = 3)
            } },
            confirmButton = { TextButton({ cfg = cfg.copy(items = cfg.items.map { if (it.signal == sig) it.copy(param = if (sig == Signal.COUNTDOWN) "$a|$b" else a) else it }); paramFor = null }) { Text("Done") } },
            dismissButton = { TextButton({ paramFor = null }) { Text("Cancel") } })
    }
}

@Composable
private fun Group(title: String, sub: String?, content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp)); content()
        }
    }

@Composable
private fun ToneSwatch(t: Tone, selected: Boolean, onClick: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
    val clear = t == Tone.CLEAR
    Box(
        Modifier.size(52.dp).clip(CircleShape)
            .background(if (clear) MaterialTheme.colorScheme.surfaceVariant else colorResource(t.bg))
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
        Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, null, tint = if (clear) MaterialTheme.colorScheme.onSurfaceVariant else colorResource(t.fg))
        else if (!clear) Box(Modifier.size(16.dp).clip(CircleShape).background(colorResource(t.accent)))
        else Icon(Icons.Filled.Wallpaper, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
    Text(t.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
}
