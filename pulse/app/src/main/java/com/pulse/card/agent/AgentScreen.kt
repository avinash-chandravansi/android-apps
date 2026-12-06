package com.pulse.card.agent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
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
private enum class Pane(val label: String) { Overview("Overview"), Rules("Rules"), Setup("Setup") }

@Composable private fun levelColor(l: String) = when (l) { "urgent" -> MaterialTheme.colorScheme.error; "normal" -> MaterialTheme.colorScheme.tertiary; "quiet" -> MaterialTheme.colorScheme.secondary; else -> MaterialTheme.colorScheme.onSurfaceVariant }
private fun levelWord(l: String) = when (l) { "urgent" -> "Urgent"; "normal" -> "Normal"; "quiet" -> "Quiet"; else -> "Muted" }
private fun levelMeans(l: String) = when (l) { "urgent" -> "arrives at once and goes to your watch"; "normal" -> "arrives as usual"; "quiet" -> "stays in the shade, silent"; else -> "removed on arrival" }

/**
 * The agent, in three short panes instead of one long page:
 *  Overview  what it is doing and the two things you press (run, learn)
 *  Rules     what it has learned, grouped by app, with search and filters
 *  Setup     the things you set once (sandbox, sign-in, model, your instructions, history)
 */
@OptIn(ExperimentalLayoutApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
@Composable
fun AgentScreen(start: String? = null) {
    val ctx = LocalContext.current.applicationContext
    val p by Agent.prefs.collectAsStateWithLifecycle()
    val box by Sandbox.state.collectAsStateWithLifecycle()
    val running by Agent.running.collectAsStateWithLifecycle()
    val policyVersion by AgentPolicy.version.collectAsStateWithLifecycle()
    val ready = box.stage == Sandbox.Stage.READY
    val usable = ready && p.token.isNotBlank()
    var pane by rememberSaveable { mutableStateOf(start?.let { n -> Pane.entries.firstOrNull { it.name == n } } ?: if (usable) Pane.Overview else Pane.Setup) }
    fun appName(pkg: String) = com.pulse.card.feed.Feed.appLabel(ctx, pkg)
    LaunchedEffect(Unit) { Agent.load(ctx) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            ScreenTitle("Agent")
            // Pane switcher: always in reach, never scrolls away.
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp)) {
                Row(Modifier.padding(4.dp)) {
                    Pane.entries.forEach { t ->
                        val on = t == pane
                        Box(Modifier.weight(1f).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent).clickable { pane = t }.padding(vertical = 10.dp), Alignment.Center) {
                            Text(if (t == Pane.Rules) "Rules · ${remember(policyVersion) { AgentPolicy.rules.size }}" else t.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        when (pane) {
            Pane.Overview -> Overview(p, usable, running) { pane = it }
            Pane.Rules -> Rules(policyVersion, ::appName)
            Pane.Setup -> Setup(p, box, ready, running)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- Overview

@OptIn(ExperimentalLayoutApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
@Composable
private fun Overview(p: AgentPrefs, usable: Boolean, running: Boolean, go: (Pane) -> Unit) {
    val ctx = LocalContext.current.applicationContext
    var runs by remember { mutableStateOf(emptyList<File>()) }
    var open by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(running, p.lastRun) { withContext(Dispatchers.IO) { runs = Agent.recentRuns(ctx, 6) } }

    val aiV by AiMode.version.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { key(aiV) {
            AiSwitch(AiMode.off, AiMode.offBySaver) { AiMode.set(ctx, it) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { AiMode.setFollowSaver(ctx, !AiMode.followSaver) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Pause with Battery Saver", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("AI switches itself off whenever your phone's Battery Saver is on: nothing is held, only learned rules apply. There is also a Tommy AI tile for Quick Settings.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Switch(AiMode.followSaver, { AiMode.setFollowSaver(ctx, it) })
            }
        } }
        if (!usable) item {
            Panel(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).clickable { go(Pane.Setup) }, tonal = true) {
                Text("Finish setting up", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("The agent needs its Linux sandbox and your Claude token. Tap to open Setup.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { Panel(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconDisc(Icons.Filled.SmartToy, if (p.enabled && usable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(when { running -> "Working…"; AiMode.off -> "Off"; !usable -> "Not set up"; p.enabled -> "On watch"; else -> "Asleep" }, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                    Text(when { !p.enabled -> "Schedule is off"; p.lastRun > 0 -> "Last woke ${fmtTime(p.lastRun)}"; else -> "Waiting for its first run" }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                Switch(p.enabled && usable, { v -> if (usable) Agent.update(ctx) { it.copy(enabled = v) } }, enabled = usable)
            }
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
            if (p.lastSummary.isNotBlank()) Text(p.lastSummary, Modifier.padding(top = 12.dp), fontSize = 14.sp, lineHeight = 20.sp,
                color = if (p.lastOk) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f) else MaterialTheme.colorScheme.error)
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ GlobalScope.launch { Agent.run(ctx, force = true) } }, enabled = usable && !running && !AiMode.off) { Text("Run now") }
                OutlinedButton({ GlobalScope.launch { Agent.learn(ctx) } }, enabled = usable && !running && !AiMode.off) { Text("Learn from history") }
            }
        } }

        item { Panel(Modifier.fillMaxWidth()) {
            Eyebrow("Wakes every")
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { AGENT_INTERVALS.forEach { m -> FilterChip(p.intervalMin == m, { Agent.update(ctx) { it.copy(intervalMin = m) } }, { Text(mins(m)) }) } }
            Hint("Ordinary notifications are held until then, read together, and come back with a summary. Your bypass apps, calls, codes and reminders never wait.")
        } }

        if (runs.isNotEmpty()) item { Panel(Modifier.fillMaxWidth()) {
            Eyebrow("Recent runs")
            Spacer(Modifier.height(4.dp))
            runs.forEachIndexed { i, f ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { open = f }.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.nameWithoutExtension.let { it.take(2) + ":" + it.drop(2) }, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(58.dp))
                    Text(f.parentFile?.parentFile?.name.orEmpty(), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                }
            }
        } }
    }
    open?.let { f -> AlertDialog(onDismissRequest = { open = null }, confirmButton = { TextButton({ open = null }) { Text("Close") } },
        text = { LazyColumn { item { Text(runCatching { f.readText() }.getOrDefault("This run was cleaned up."), fontSize = 13.sp, lineHeight = 19.sp) } } }) }
}

// ---------------------------------------------------------------------------------------------------------------- Rules

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Rules(version: Int, appName: (String) -> String) {
    val ctx = LocalContext.current.applicationContext
    var query by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf("") }             // "" = all
    var openApp by rememberSaveable { mutableStateOf("") }
    var pickApp by remember { mutableStateOf(false) }
    var recentApps by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) {
        recentApps = (ctx as com.pulse.card.App).db.dao().packagesSince(System.currentTimeMillis() - 30L * 86_400_000L).map { it to appName(it) }.sortedBy { it.second.lowercase() }
    } }
    val all = remember(version) { AgentPolicy.rules }
    val shown = remember(all, query, level) {
        all.filter { (level.isEmpty() || it.level == level) && (query.isBlank() || listOf(appName(it.pkg), it.pattern, it.note).any { f -> f.contains(query.trim(), true) }) }
            .groupBy { it.pkg }.entries.sortedBy { appName(it.key).lowercase() }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape, placeholder = { Text("Search apps and rules") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "Clear") } })
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("" to "All", "urgent" to "Urgent", "quiet" to "Quiet", "mute" to "Muted").forEach { (id, label) ->
                    val n = if (id.isEmpty()) all.size else all.count { it.level == id }
                    FilterChip(level == id, { level = id }, { Text("$label $n", maxLines = 1) }, leadingIcon = if (id.isEmpty()) null else { { Dot(levelColor(id)) } })
                }
            }
        }
        if (all.isEmpty()) item { EmptyState("Nothing learned yet", "Rules appear here as your agent learns. To teach it everything at once, press Learn from history on the Overview pane.") }
        else if (shown.isEmpty()) item { EmptyState("No match", "No rule matches that search.") }

        // One row per app; tap to open its rules. A search opens every match.
        items(shown, key = { it.key }) { (pkg, rules) ->
            val expanded = openApp == pkg || query.isNotBlank()
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
                Column {
                    Row(Modifier.fillMaxWidth().clickable { openApp = if (openApp == pkg) "" else pkg }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(pkg, appName(pkg), 36); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(appName(pkg), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rules.groupBy { it.level }.forEach { (l, rs) -> Row(verticalAlignment = Alignment.CenterVertically) { Dot(levelColor(l), 7); Spacer(Modifier.width(5.dp)); Text(if (rs.size > 1) "${rs.size} ${levelWord(l).lowercase()}" else levelWord(l), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                                if (rules.any { it.pattern.isEmpty() }) Text("· whole app", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AnimatedVisibility(expanded) {
                        Column(Modifier.padding(start = 14.dp, end = 6.dp, bottom = 8.dp)) {
                            rules.forEach { r ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) { Dot(levelColor(r.level)); Spacer(Modifier.width(7.dp)); Text("${levelWord(r.level)} · ${levelMeans(r.level)}", fontWeight = FontWeight.Medium, fontSize = 13.sp) }
                                        if (r.note.isNotBlank()) Text(r.note, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                                        Text(if (r.pattern.isEmpty()) "Every notification from this app" else r.pattern, fontFamily = if (r.pattern.isEmpty()) null else FontFamily.Monospace, fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                                    }
                                    IconButton({ AgentPolicy.removeRule(ctx, r.pkg, r.pattern); com.pulse.card.widget.PulseWidget.request(ctx) }) { Icon(Icons.Filled.DeleteOutline, "Remove this rule", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Panel(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Eyebrow("Protected apps")
            Hint("The agent can never hide, quiet or write rules for these. They reach you at once.")
            key(version) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AgentPolicy.protectedApps.sortedBy { appName(it).lowercase() }.forEach { pkg -> InputChip(true, { AgentPolicy.setProtected(ctx, pkg, false) }, { Text(appName(pkg)) }, trailingIcon = { Icon(Icons.Filled.Close, "Remove", Modifier.size(16.dp)) }) }
                AssistChip({ pickApp = true }, { Text("Add app") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(16.dp)) })
            } }
        } }
    }
    if (pickApp) AlertDialog(onDismissRequest = { pickApp = false }, confirmButton = { TextButton({ pickApp = false }) { Text("Done") } }, title = { Text("Protect an app") },
        text = { LazyColumn { items(recentApps.filter { it.first !in AgentPolicy.protectedApps }, key = { it.first }) { (pkg, name) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { AgentPolicy.setProtected(ctx, pkg, true); pickApp = false }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(pkg, name, 30); Spacer(Modifier.width(12.dp)); Text(name) } } } })
}

// ---------------------------------------------------------------------------------------------------------------- Setup

/** A setup section that folds away: the page is a short list of headings until you open one. */
@Composable
private fun Fold(title: String, status: String, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 18.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp); Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(open) { Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp), content = content) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
@Composable
private fun Setup(p: AgentPrefs, box: Sandbox.State, ready: Boolean, running: Boolean) {
    val ctx = LocalContext.current.applicationContext
    var token by remember { mutableStateOf("") }
    var sizeMb by remember { mutableStateOf(0L) }
    var confirmRemove by remember { mutableStateOf(false) }
    var wishes by remember { mutableStateOf("") }
    var wishesSaved by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { wishes = Agent.instructions(ctx) } }
    LaunchedEffect(box.stage, p.lastCleanup) { withContext(Dispatchers.IO) { sizeMb = Sandbox.sizeMb(ctx) } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Fold("Your instructions", "What matters to you, in your own words", startOpen = ready && p.token.isNotBlank()) {
            Hint("The agent reads this first on every run and cannot change it.")
            OutlinedTextField(wishes, { wishes = it; wishesSaved = false }, Modifier.fillMaxWidth(), minLines = 4, maxLines = 12, textStyle = LocalTextStyle.current.copy(fontSize = 14.sp))
            Button({ GlobalScope.launch(Dispatchers.IO) { Agent.saveInstructions(ctx, wishes) }; wishesSaved = true }, enabled = !wishesSaved, modifier = Modifier.padding(top = 8.dp)) { Text(if (wishesSaved) "Saved" else "Save") }
        } }

        item { Fold("Linux sandbox", when (box.stage) { Sandbox.Stage.READY -> "Ready · ${box.version}"; Sandbox.Stage.INSTALLING -> "Installing…"; Sandbox.Stage.FAILED -> "Install failed"; Sandbox.Stage.MISSING -> "Not installed" }, startOpen = !ready) {
            Hint(if (ready) "Alpine Linux with Claude Code, in Tommy's private storage ($sizeMb MB). It cannot see other apps or your files."
                 else "Downloads Alpine Linux, Node.js and Claude Code into Tommy's private storage: about 400 MB, a few minutes on Wi-Fi. Keep this screen open while it installs.")
            if (box.stage == Sandbox.Stage.INSTALLING) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
            if (box.stage == Sandbox.Stage.INSTALLING || box.stage == Sandbox.Stage.FAILED) box.log.takeLast(6).forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (box.stage != Sandbox.Stage.INSTALLING) Button({ GlobalScope.launch { Sandbox.install(ctx) } }, enabled = !running) { Text(if (ready) "Reinstall" else "Install") }
                if (ready) OutlinedButton({ confirmRemove = true }, enabled = !running) { Text("Remove") }
            }
        } }

        item { Fold("Claude sign-in", if (p.token.isBlank()) "No token yet" else "Token saved · ends ${p.token.takeLast(4)}", startOpen = ready && p.token.isBlank()) {
            Hint("On a computer with Claude Code, run  claude setup-token  and paste the token it prints. An Anthropic API key also works. It stays on this phone.")
            OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth().padding(top = 4.dp), singleLine = true, label = { Text("Token") },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ Agent.update(ctx) { it.copy(token = token.trim()) }; token = "" }, enabled = token.isNotBlank()) { Text("Save") }
                if (p.token.isNotBlank()) OutlinedButton({ Agent.update(ctx) { it.copy(token = "", enabled = false) } }) { Text("Forget token") }
            }
        } }

        item { Fold("Model and replies", "${AGENT_MODELS.firstOrNull { it.first == p.model }?.second ?: p.model} · replies ${if (p.canReply) "on" else "off"}") {
            Text("Model for scheduled runs", fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AGENT_MODELS.forEach { (id, label) -> FilterChip(p.model == id, { Agent.update(ctx) { it.copy(model = id) } }, { Text(label) }) } }
            Hint("A smarter model reads between the lines better and uses more of your Claude plan. Learning runs always use Sonnet.")
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ToggleRow("Let it reply to messages", "Off: it can dismiss, snooze, alert you and teach Tommy rules, but never sends anything to other people on its own.", p.canReply) { v -> Agent.update(ctx) { it.copy(canReply = v) } }
        } }

        item { Fold("History", "${Agent.historyDays(ctx).let { if (it == 1) "1 day" else "$it days" }} kept · cleaned weekly") {
            Hint("Each day has its own folder: every notification Tommy saw (codes hidden) and one file per run listing what the agent changed. What it learns about you lives in a separate memory folder and is kept.")
            Text("Keep history for", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AGENT_KEEP_WEEKS.forEach { w -> FilterChip(p.keepWeeks == w, { Agent.update(ctx) { it.copy(keepWeeks = w) } }, { Text("$w weeks") }) } }
            Hint("Older days are deleted once a week" + if (p.lastCleanup > 0) " · last cleanup ${fmtTime(p.lastCleanup)}." else ".")
            TextButton({ GlobalScope.launch(Dispatchers.IO) { Agent.cleanup(ctx) } }) { Text("Clean up now") }
        } }
    }
    if (confirmRemove) AlertDialog(onDismissRequest = { confirmRemove = false }, title = { Text("Remove the Linux sandbox?") },
        text = { Text("This frees about $sizeMb MB and turns the schedule off. The agent's history and memory are kept.") },
        confirmButton = { TextButton({ confirmRemove = false; Agent.update(ctx) { it.copy(enabled = false) }; GlobalScope.launch { Sandbox.uninstall(ctx) } }) { Text("Remove") } },
        dismissButton = { TextButton({ confirmRemove = false }) { Text("Cancel") } })
}
