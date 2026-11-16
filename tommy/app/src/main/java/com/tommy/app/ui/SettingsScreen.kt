package com.tommy.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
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
import com.tommy.app.data.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val nano by vm.nanoStatus.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf<String?>(null) }   // "white" | "black"
    var addRule by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshNano() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Settings", fontSize = 30.sp, fontWeight = FontWeight.Bold) }

        item {
            TCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Classification active", fontWeight = FontWeight.Bold)
                        Text(if (listenerEnabled(ctx)) "Notification access granted" else "Notification access missing", color = Muted, fontSize = 13.sp)
                    }
                    Switch(!s.paused, { on -> vm.update { it.copy(paused = !on) } })
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton({ ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Notification access settings") }
            }
        }

        item {
            TCard(Modifier.fillMaxWidth()) {
                Text("AI engine", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                Engine.entries.forEach { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(s.engine == e, { vm.update { it.copy(engine = e) } })
                        Text(e.label)
                    }
                }
                Text(
                    if (s.engine == Engine.RULES) "Keyword heuristics only. Instant, ~0% battery."
                    else "Heuristics decide clear cases; Gemini Nano (on-device) only judges the unsure ones, so battery use stays tiny. Nano status: $nano. Falls back to heuristics if unavailable.",
                    color = Muted, fontSize = 13.sp,
                )
            }
        }

        item {
            TCard(Modifier.fillMaxWidth()) {
                Text("Ring through at or above", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Priority.URGENT, Priority.IMPORTANT, Priority.LOW).forEach { p ->
                        FilterChip(s.threshold == p, { vm.update { it.copy(threshold = p) } }, { Text(p.label) })
                    }
                }
                Text("Anything below your choice is removed from the shade and kept in history.", color = Muted, fontSize = 13.sp)
            }
        }

        item { AppListCard("Always alert", s.whitelist, vm, { picker = "white" }) { p -> vm.update { it.copy(whitelist = it.whitelist - p) } } }
        item { AppListCard("Always mute", s.blacklist, vm, { picker = "black" }) { p -> vm.update { it.copy(blacklist = it.blacklist - p) } } }

        item {
            Text("REGEX OVERRIDES", color = Green, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.5.sp)
            Text("Matched against title + text before any AI runs.", color = Muted, fontSize = 13.sp)
        }
        items(s.rules.size) { i ->
            val r = s.rules[i]
            TCard(Modifier.fillMaxWidth()) {
                Text(if (r.action == RuleAction.MUTE) "ALWAYS MUTE" else "ALWAYS ALERT", color = if (r.action == RuleAction.MUTE) Muted else Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(r.pattern, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 4)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(r.enabled, { on -> vm.update { st -> st.copy(rules = st.rules.mapIndexed { j, x -> if (j == i) x.copy(enabled = on) else x }) } })
                    Spacer(Modifier.weight(1f))
                    IconButton({ vm.update { st -> st.copy(rules = st.rules.filterIndexed { j, _ -> j != i }) } }) { Icon(Icons.Filled.Delete, "Delete", tint = Red) }
                }
            }
        }
        item {
            Button({ addRule = true }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("Add pattern rule") }
            TextButton({ vm.update { it.copy(rules = com.tommy.app.data.Settings.DEFAULT_RULES) } }) { Text("Reset rules to defaults", color = Muted) }
        }
    }

    picker?.let { which ->
        AppPickerDialog(vm, onDismiss = { picker = null }) { pkg ->
            vm.update { st -> if (which == "white") st.copy(whitelist = st.whitelist + pkg, blacklist = st.blacklist - pkg) else st.copy(blacklist = st.blacklist + pkg, whitelist = st.whitelist - pkg) }
            picker = null
        }
    }
    if (addRule) AddRuleDialog({ addRule = false }) { r -> vm.update { it.copy(rules = it.rules + r) }; addRule = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppListCard(title: String, pkgs: Set<String>, vm: MainViewModel, onAdd: () -> Unit, onRemove: (String) -> Unit) =
    TCard(Modifier.fillMaxWidth()) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pkgs.forEach { p ->
                InputChip(false, { onRemove(p) }, { Text(vm.labelFor(p)) }, trailingIcon = { Icon(Icons.Filled.Close, "Remove", Modifier.size(16.dp), tint = Red) })
            }
        }
        TextButton(onAdd) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(4.dp)); Text("Select app") }
    }

@Composable
private fun AppPickerDialog(vm: MainViewModel, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val apps by vm.installed.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        title = { Text("Choose app") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Search…") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(apps.filter { q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true) }, key = { it.pkg }) {
                        TextButton({ onPick(it.pkg) }, Modifier.fillMaxWidth()) { Text(it.label, Modifier.fillMaxWidth()) }
                    }
                }
            }
        },
    )
}

@Composable
private fun AddRuleDialog(onDismiss: () -> Unit, onAdd: (RegexRule) -> Unit) {
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(RuleAction.MUTE) }
    val valid = pattern.isNotBlank() && runCatching { Regex(pattern) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New pattern rule") },
        text = {
            Column {
                OutlinedTextField(pattern, { pattern = it }, label = { Text("Regex, e.g. (?i)otp|bank") }, isError = pattern.isNotBlank() && !valid,
                    keyboardOptions = KeyboardOptions.Default)
                Row { RuleAction.entries.forEach { a ->
                    FilterChip(action == a, { action = a }, { Text(if (a == RuleAction.MUTE) "Always mute" else "Always alert") }, modifier = Modifier.padding(end = 8.dp))
                } }
            }
        },
        confirmButton = { TextButton({ onAdd(RegexRule(pattern, action)) }, enabled = valid) { Text("Add") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
