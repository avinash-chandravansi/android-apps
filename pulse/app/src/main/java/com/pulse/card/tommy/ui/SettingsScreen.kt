package com.pulse.card.tommy.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.card.tommy.data.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val nano by vm.nanoStatus.collectAsStateWithLifecycle()
    val memories by vm.memories.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf<String?>(null) }   // white | black | perapp
    var addRule by remember { mutableStateOf(false) }
    var timePick by remember { mutableStateOf<String?>(null) } // start | end
    LaunchedEffect(Unit) { vm.refreshNano() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { ScreenTitle("Settings") }

        item { Section("Triage") {
            ToggleRow("Classification active", if (listenerEnabled(ctx)) "Notification access granted" else "Notification access missing", !s.paused) { on -> vm.update { it.copy(paused = !on) } }
            TextButton({ ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Notification access settings") }
            Divider()
            Text("Ring through at or above", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Priority.URGENT, Priority.IMPORTANT, Priority.LOW).forEach { p -> FilterChip(s.threshold == p, { vm.update { it.copy(threshold = p) } }, { Text(p.label) }, leadingIcon = { Dot(p.tint) }) }
            }
            Hint("Below this, alerts are removed from the shade and kept in Tommy's history.")
            Divider(Modifier.padding(vertical = 8.dp))
            ToggleRow("Tommy decides what buzzes", "Your phone stays quiet; Tommy sounds or vibrates only for what passes, once per chat burst. Calls ring as usual.", s.takeOverAlerts) { v ->
                vm.update { it.copy(takeOverAlerts = v) }; com.pulse.card.feed.Listener.instance?.applyAlertTakeover(v)
            }
            ToggleRow("Hold for the agent", "With your agent on: everything except your bypass apps, calls, codes and reminders waits silently for its next wake-up, then comes back read and summarised. With the agent off: email, orders and bank SMS arrive together every 30 minutes.", s.holdUpdates) { v ->
                vm.update { it.copy(holdUpdates = v) }
            }
        } }

        item { Section("Engine") {
            Engine.entries.forEach { e -> Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(s.engine == e, { vm.update { it.copy(engine = e) } }); Text(e.label) } }
            Hint(if (s.engine == Engine.RULES) "Keyword and Android-signal heuristics only. Instant, ~0% battery."
                 else "Heuristics decide clear cases; Gemini Nano on-device judges only the unsure ones and writes the digest summary. Status: $nano.")
            Divider(Modifier.padding(vertical = 8.dp))
            ToggleRow("Learn from relabels", "Same app + sender gets the priority you chose next time", s.learn) { v -> vm.update { it.copy(learn = v) } }
            ToggleRow("Pull out codes", "Verification codes go to the Actions tab, ready to copy. Everything else there is chosen by your agent.", s.extractActions) { v -> vm.update { it.copy(extractActions = v) } }
        } }

        item { Section("Quiet hours") {
            ToggleRow("Enabled", "Only Urgent rings through; the rest waits quietly", s.quietEnabled) { v -> vm.update { it.copy(quietEnabled = v) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ timePick = "start" }, enabled = s.quietEnabled) { Text("From ${fmtMinutes(s.quietStart)}") }
                OutlinedButton({ timePick = "end" }, enabled = s.quietEnabled) { Text("To ${fmtMinutes(s.quietEnd)}") }
            }
        } }

        item { Section("Digest") {
            ToggleRow("Summary of muted alerts", "One quiet notification instead of many", s.digestEnabled) { v -> vm.update { it.copy(digestEnabled = v) } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 4, 8, 12).forEach { h -> FilterChip(s.digestHours == h, { vm.update { it.copy(digestHours = h) } }, { Text("${h}h") }, enabled = s.digestEnabled) }
            }
        } }

        item { AppList("Always alert", s.whitelist, vm, { picker = "white" }) { p -> vm.update { it.copy(whitelist = it.whitelist - p) } } }
        item { AppList("Always mute", s.blacklist, vm, { picker = "black" }) { p -> vm.update { it.copy(blacklist = it.blacklist - p) } } }

        item { Section("Per-app threshold") {
            Hint("Override the global threshold for specific apps.")
            s.appThreshold.forEach { (pkg, p) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Text(vm.labelFor(pkg), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    listOf(Priority.URGENT, Priority.IMPORTANT, Priority.LOW).forEach { q ->
                        FilterChip(p == q, { vm.update { it.copy(appThreshold = it.appThreshold + (pkg to q)) } }, { Text(q.label.take(3)) }, modifier = Modifier.padding(start = 4.dp))
                    }
                    IconButton({ vm.update { it.copy(appThreshold = it.appThreshold - pkg) } }) { Icon(Icons.Filled.Close, "Remove") }
                }
            }
            TextButton({ picker = "perapp" }) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(4.dp)); Text("Add app") }
        } }

        item { Section("Patterns") {
            Hint("Your own text patterns, matched against title and text before anything else runs.")
            s.rules.forEachIndexed { i, r ->
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (r.action == RuleAction.MUTE) "Always mute" else "Always alert", fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                            color = if (r.action == RuleAction.MUTE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary)
                        Text(r.pattern, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 3, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(r.enabled, { on -> vm.update { st -> st.copy(rules = st.rules.mapIndexed { j, x -> if (j == i) x.copy(enabled = on) else x }) } })
                    IconButton({ vm.update { st -> st.copy(rules = st.rules.filterIndexed { j, _ -> j != i }) } }) { Icon(Icons.Filled.DeleteOutline, "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            Row(Modifier.padding(top = 8.dp)) { FilledTonalButton({ addRule = true }) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Add pattern") }
                  TextButton({ vm.update { it.copy(rules = com.pulse.card.tommy.data.Settings.DEFAULT_RULES) } }) { Text("Reset") } }
        } }

        item { Section("What Tommy learned") {
            if (memories.isEmpty()) Hint("Nothing yet. Tap a recent alert on Home and relabel it to teach Tommy.")
            memories.take(30).forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(m.priority.tint); Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) { Text(m.key.ifBlank { "(no title)" }, fontWeight = FontWeight.SemiBold, maxLines = 1); Text("${vm.labelFor(m.pkg)} → ${m.priority.label}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton({ vm.forget(m) }) { Icon(Icons.Filled.Close, "Forget") }
                }
            }
            if (memories.isNotEmpty()) TextButton({ vm.forgetAll() }) { Text("Forget everything", color = MaterialTheme.colorScheme.error) }
        } }

        item { Section("Data") {
            Hint("Everything stays on this phone. History is pruned after 30 days.")
            OutlinedButton({ scope.launch { ctx.startActivity(vm.exportCsv()) } }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Export last 30 days (CSV)") }
        } }
    }

    picker?.let { which ->
        AppPicker(vm, { picker = null }) { pkg ->
            vm.update { st -> when (which) {
                "white" -> st.copy(whitelist = st.whitelist + pkg, blacklist = st.blacklist - pkg)
                "black" -> st.copy(blacklist = st.blacklist + pkg, whitelist = st.whitelist - pkg)
                else -> st.copy(appThreshold = st.appThreshold + (pkg to st.threshold))
            } }
            picker = null
        }
    }
    if (addRule) AddRuleDialog({ addRule = false }) { r -> vm.update { it.copy(rules = it.rules + r) }; addRule = false }
    timePick?.let { which ->
        val init = if (which == "start") s.quietStart else s.quietEnd
        val st = rememberTimePickerState(init / 60, init % 60)
        AlertDialog({ timePick = null }, text = { TimePicker(st) },
            confirmButton = { TextButton({ val m = st.hour * 60 + st.minute; vm.update { if (which == "start") it.copy(quietStart = m) else it.copy(quietEnd = m) }; timePick = null }) { Text("OK") } },
            dismissButton = { TextButton({ timePick = null }) { Text("Cancel") } })
    }
}

/** A settings section that folds away: the tab opens as a short list of headings; tap one to open it. */
@Composable private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.animation.AnimatedVisibility(open) { Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp), content = content) }
        }
    }
}
@Composable fun Hint(t: String) = Text(t, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
@Composable fun ToggleRow(title: String, sub: String, v: Boolean, on: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
    Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold); Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
    Switch(v, on)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppList(title: String, pkgs: Set<String>, vm: MainViewModel, onAdd: () -> Unit, onRemove: (String) -> Unit) = Section(title) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pkgs.forEach { p -> InputChip(false, { onRemove(p) }, { Text(vm.labelFor(p)) }, trailingIcon = { Icon(Icons.Filled.Close, "Remove", Modifier.size(16.dp)) }) }
    }
    TextButton(onAdd) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(4.dp)); Text("Add app") }
}

@Composable
private fun AppPicker(vm: MainViewModel, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val apps by vm.installed.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    AlertDialog(onDismiss, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel") } }, title = { Text("Choose app") },
        text = { Column {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search…") })
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(apps.filter { q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true) }, key = { it.pkg }) {
                    TextButton({ onPick(it.pkg) }, Modifier.fillMaxWidth()) { AppAvatar(it.label, 28); Spacer(Modifier.width(10.dp)); Text(it.label, Modifier.fillMaxWidth()) }
                }
            }
        } })
}

@Composable
private fun AddRuleDialog(onDismiss: () -> Unit, onAdd: (RegexRule) -> Unit) {
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(RuleAction.MUTE) }
    val valid = pattern.isNotBlank() && runCatching { Regex(pattern) }.isSuccess
    AlertDialog(onDismiss, title = { Text("New pattern") },
        text = { Column {
            OutlinedTextField(pattern, { pattern = it }, label = { Text("Regex, e.g. (?i)otp|bank") }, isError = pattern.isNotBlank() && !valid)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { RuleAction.entries.forEach { a -> FilterChip(action == a, { action = a }, { Text(if (a == RuleAction.MUTE) "Always mute" else "Always alert") }) } }
        } },
        confirmButton = { TextButton({ onAdd(RegexRule(pattern, action)) }, enabled = valid) { Text("Add") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
