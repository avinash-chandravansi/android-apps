package com.pulse.card.agent

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.card.tommy.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun mins(m: Int) = if (m < 60) "$m min" else "${m / 60} h"

@OptIn(ExperimentalLayoutApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
@Composable
fun AgentScreen() {
    val ctx = LocalContext.current.applicationContext
    val p by Agent.prefs.collectAsStateWithLifecycle()
    val box by Sandbox.state.collectAsStateWithLifecycle()
    val running by Agent.running.collectAsStateWithLifecycle()
    var token by remember { mutableStateOf("") }
    var sizeMb by remember { mutableStateOf(0L) }
    var runs by remember { mutableStateOf(emptyList<File>()) }
    var open by remember { mutableStateOf<File?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Agent.load(ctx) }
    LaunchedEffect(box.stage, running, p.lastCleanup) { withContext(Dispatchers.IO) { sizeMb = Sandbox.sizeMb(ctx); runs = Agent.recentRuns(ctx) } }
    val ready = box.stage == Sandbox.Stage.READY

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("Agent", "Claude Code, running in a small Linux inside Tommy") }

        item { Panel(Modifier.fillMaxWidth()) {
            Eyebrow("Linux sandbox")
            Text(when (box.stage) {
                Sandbox.Stage.READY -> "Ready · ${box.version}"
                Sandbox.Stage.INSTALLING -> "Installing…"
                Sandbox.Stage.FAILED -> "Install failed"
                Sandbox.Stage.MISSING -> "Not installed"
            }, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 6.dp))
            Hint(if (ready) "Alpine Linux with Claude Code, in Tommy's private storage ($sizeMb MB). It cannot see other apps or your files."
                 else "Downloads Alpine Linux, Node.js and Claude Code into Tommy's private storage: about 400 MB, a few minutes on Wi-Fi. Keep this screen open while it installs.")
            if (box.stage == Sandbox.Stage.INSTALLING) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
            if (box.stage == Sandbox.Stage.INSTALLING || box.stage == Sandbox.Stage.FAILED) box.log.takeLast(6).forEach {
                Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (box.stage != Sandbox.Stage.INSTALLING) Button({ GlobalScope.launch { Sandbox.install(ctx) } }, enabled = !running) { Text(if (ready) "Reinstall" else "Install") }
                if (ready) OutlinedButton({ confirmRemove = true }, enabled = !running) { Text("Remove") }
            }
        } }

        item { Panel(Modifier.fillMaxWidth()) {
            Eyebrow("Claude sign-in")
            Text(if (p.token.isBlank()) "No token yet" else "Token saved · ends ${p.token.takeLast(4)}", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 6.dp))
            Hint("On a computer with Claude Code, run  claude setup-token  and paste the token it prints. An Anthropic API key also works. It stays on this phone.")
            OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text("Token") },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ Agent.update(ctx) { it.copy(token = token.trim()) }; token = "" }, enabled = token.isNotBlank()) { Text("Save") }
                if (p.token.isNotBlank()) OutlinedButton({ Agent.update(ctx) { it.copy(token = "", enabled = false) } }) { Text("Forget token") }
            }
        } }

        item { Panel(Modifier.fillMaxWidth()) {
            Eyebrow("Schedule")
            ToggleRow("Wake the agent on a schedule", "Each wake-up it reads what arrived, tidies the shade, and tells you only what matters. It stays asleep when nothing new came in.", p.enabled && ready && p.token.isNotBlank()) { v ->
                if (ready && p.token.isNotBlank()) Agent.update(ctx) { it.copy(enabled = v) }
            }
            if (!ready || p.token.isBlank()) Hint("Install the sandbox and add a token to turn this on.")
            Text("Wake every", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AGENT_INTERVALS.forEach { m -> FilterChip(p.intervalMin == m, { Agent.update(ctx) { it.copy(intervalMin = m) } }, { Text(mins(m)) }) } }
            Hint("Android runs background work at roughly this pace, not to the minute, and waits for a network connection.")
            Text("Model", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AGENT_MODELS.forEach { (id, label) -> FilterChip(p.model == id, { Agent.update(ctx) { it.copy(model = id) } }, { Text(label) }) } }
            Divider(Modifier.padding(vertical = 8.dp))
            ToggleRow("Let it reply to messages", "Off: it can dismiss, snooze, notify you and change Tommy's rules, but never sends anything to other people.", p.canReply) { v -> Agent.update(ctx) { it.copy(canReply = v) } }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ GlobalScope.launch { Agent.run(ctx, force = true) } }, enabled = ready && p.token.isNotBlank() && !running) { Text(if (running) "Running…" else "Run now") }
            }
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            if (p.lastSummary.isNotBlank()) {
                Eyebrow(if (p.lastRun > 0) "Last run · ${fmtTime(p.lastRun)}" else "Status", Modifier.padding(top = 12.dp))
                Text(p.lastSummary, color = if (p.lastOk) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
            }
        } }

        item { Panel(Modifier.fillMaxWidth()) {
            Eyebrow("History")
            Text("${Agent.historyDays(ctx).let { if (it == 1) "1 day" else "$it days" }} on this phone", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 6.dp))
            Hint("Each day has its own folder: every notification Tommy saw (codes hidden) and one file per run listing what the agent changed. What it learns about you lives in a separate memory folder and is kept.")
            Text("Keep history for", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AGENT_KEEP_WEEKS.forEach { w -> FilterChip(p.keepWeeks == w, { Agent.update(ctx) { it.copy(keepWeeks = w) } }, { Text("$w weeks") }) } }
            Hint("Older days are deleted once a week" + if (p.lastCleanup > 0) " · last cleanup ${fmtTime(p.lastCleanup)}." else ".")
            TextButton({ GlobalScope.launch(Dispatchers.IO) { Agent.cleanup(ctx) } }) { Text("Clean up now") }
            if (runs.isNotEmpty()) {
                Divider(Modifier.padding(vertical = 8.dp))
                runs.forEach { f -> TextButton({ open = f }) { Text("${f.parentFile?.parentFile?.name} · ${f.nameWithoutExtension.let { it.take(2) + ":" + it.drop(2) }}") } }
            }
        } }
    }

    open?.let { f -> AlertDialog(onDismissRequest = { open = null }, confirmButton = { TextButton({ open = null }) { Text("Close") } },
        text = { LazyColumn { item { Text(runCatching { f.readText() }.getOrDefault("This run was cleaned up."), fontSize = 13.sp) } } }) }
    if (confirmRemove) AlertDialog(onDismissRequest = { confirmRemove = false }, title = { Text("Remove the Linux sandbox?") },
        text = { Text("This frees about $sizeMb MB and turns the schedule off. The agent's history and memory are kept.") },
        confirmButton = { TextButton({ confirmRemove = false; Agent.update(ctx) { it.copy(enabled = false) }; GlobalScope.launch { Sandbox.uninstall(ctx) } }) { Text("Remove") } },
        dismissButton = { TextButton({ confirmRemove = false }) { Text("Cancel") } })
}
