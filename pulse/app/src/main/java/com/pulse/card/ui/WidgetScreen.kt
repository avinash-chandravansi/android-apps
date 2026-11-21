package com.pulse.card.ui

import android.Manifest
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as SysSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulse.card.App
import com.pulse.card.R
import com.pulse.card.data.*
import com.pulse.card.feed.Ai
import com.pulse.card.feed.AppColors
import com.pulse.card.feed.Art
import com.pulse.card.feed.Feed
import com.pulse.card.feed.Slides
import com.pulse.card.widget.PulseWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppEntry(val pkg: String, val label: String, val recent: Boolean)

class Vm(app: Application) : AndroidViewModel(app) {
    private val a = app as App
    val settings = a.prefs.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val slides = combine(a.prefs.flow, Feed.items, Ai.version, Feed.hidden) { s, f, _, _ -> Slides.build(a, s, f) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val apps = MutableStateFlow<List<AppEntry>>(emptyList())
    fun loadApps() = viewModelScope.launch(Dispatchers.IO) {
        val pm = a.packageManager
        val recent = Feed.items.value.map { it.pkg }.toSet()
        apps.value = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.activityInfo.packageName in recent) }
            .plus(Feed.items.value.map { AppEntry(it.pkg, it.app, true) })
            .filter { it.pkg != a.packageName }.distinctBy { it.pkg }
            .sortedWith(compareByDescending<AppEntry> { it.recent }.thenBy { it.label.lowercase() })
    }

    fun update(f: (Settings) -> Settings) = viewModelScope.launch { a.prefs.update(f); PulseWidget.request(a) }
    fun pin(): Boolean {
        val m = AppWidgetManager.getInstance(a)
        return m.isRequestPinAppWidgetSupported && m.requestPinAppWidget(ComponentName(a, PulseWidget::class.java), null, null)
    }

    val test = MutableStateFlow<String?>(null)
    /** Runs one sample right now (the only time AI runs with the screen on: you asked for it). */
    fun testAi(s: Settings) = viewModelScope.launch {
        test.value = if (s.engine == AiEngine.LOCAL) "Loading model and thinking…" else "Asking ${s.aiModel}…"
        test.value = withContext(Dispatchers.IO) {
            val t0 = System.currentTimeMillis()
            runCatching {
                val sample = com.pulse.card.feed.FeedItem("t", "com.whatsapp", "WhatsApp", com.pulse.card.feed.Kind.MESSAGE, "Priya",
                    "hey are we still on for dinner tonight?? i booked the place near the lake for 8:30, let me know if that works", System.currentTimeMillis(), 2)
                val r = if (s.engine == AiEngine.LOCAL) com.pulse.card.feed.LocalLlm.open(a, s.localModelPath).use { Ai.rewrite(sample, s, it) } else Ai.rewrite(sample, s)
                r ?: error("The model answered but not in the expected format.")
                "✓ ${(System.currentTimeMillis() - t0) / 100 / 10.0}s · “${r.line}”" + (r.action?.let { " → $it" } ?: "")
            }.getOrElse { "✗ ${it.message ?: it.javaClass.simpleName}" }
        }
    }

    val importing = MutableStateFlow<String?>(null)
    /** Copies a picked .task model into the app's private storage. */
    fun importModel(uri: Uri) = viewModelScope.launch {
        importing.value = "Copying model…"
        importing.value = withContext(Dispatchers.IO) {
            runCatching {
                val name = a.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "model.task"
                require(name.endsWith(".task") || name.endsWith(".litertlm") || name.endsWith(".bin")) { "Pick a .task model file (MediaPipe / LiteRT format)." }
                val dir = java.io.File(a.filesDir, "models").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }   // keep one model only
                val out = java.io.File(dir, name)
                a.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
                a.prefs.update { it.copy(localModelPath = out.absolutePath, localModelName = name, engine = AiEngine.LOCAL) }
                "✓ ${name} · ${out.length() / 1_000_000} MB"
            }.getOrElse { "✗ ${it.message}" }
        }
    }
}

fun hasAccess(c: Context) = SysSettings.Secure.getString(c.contentResolver, "enabled_notification_listeners")?.contains(c.packageName) == true

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetScreen(vm: Vm = viewModel()) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val slides by vm.slides.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(hasAccess(ctx)) }
    var appsOpen by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { access = hasAccess(ctx); PulseWidget.request(ctx) } }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }
    val cal = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { PulseWidget.request(ctx) }
    val snack = remember { SnackbarHostState() }; val scope = rememberCoroutineScope()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(Modifier.nestedScroll(scroll.nestedScrollConnection), topBar = { LargeTopAppBar({ Text("Widget") }, scrollBehavior = scroll) },
        snackbarHost = { SnackbarHost(snack) }, contentWindowInsets = WindowInsets(0, 0, 0, 0)) { pad ->
        LazyColumn(contentPadding = PaddingValues(16.dp, pad.calculateTopPadding(), 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                PulseCard(slides, s.look, s.intervalSec, s.transition)
                Text("Live preview · tap a slide on your home screen to open it and clear it from the card", Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!access) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Let Pulse see your notifications", style = MaterialTheme.typography.titleMedium)
                        Text("That's where your messages, calls and music come from.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                        Button({ ctx.startActivity(Intent(SysSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Allow access") }
                    }
                }
            }
            item {
                Button({ if (!vm.pin()) scope.launch { snack.showSnackbar("Long-press your home screen → Widgets → Pulse") } }, Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.Filled.AddToHomeScreen, null); Spacer(Modifier.width(8.dp)); Text("Add to home screen")
                }
            }

            item { Group("Look") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Look.entries.forEach { l -> LookOption(l, s.look == l, Modifier.weight(1f)) { vm.update { it.copy(look = l) } } }
                }
            } }

            item { Group("What to show") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Show.entries.forEachIndexed { i, o -> SegmentedButton(s.show == o, { vm.update { it.copy(show = o) } }, SegmentedButtonDefaults.itemShape(i, Show.entries.size)) { Text(o.label) } }
                }
                Text(if (s.show == Show.IMPORTANT) "Messages, calls and alerts Android ranks as important. Silent ones are skipped."
                     else "Every app's notifications, including quiet ones. Only progress bars and system noise are skipped.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(8.dp))
                Toggle(R.drawable.ic_chat, "Messages & missed calls", "Latest from each chat, with photos", s.messages) { v -> vm.update { it.copy(messages = v) } }
                Toggle(R.drawable.ic_bell, "Other notifications", "Email, deliveries, bank alerts, app updates", s.alerts) { v -> vm.update { it.copy(alerts = v) } }
                Toggle(R.drawable.ic_music, "Now playing", "Song and album art", s.media) { v -> vm.update { it.copy(media = v) } }
                Toggle(R.drawable.ic_sig_calendar, "Next event", "From your calendar", s.events) { v -> vm.update { it.copy(events = v) }; if (v) cal.launch(Manifest.permission.READ_CALENDAR) }
                Toggle(R.drawable.ic_sig_alarm, "Next alarm", "When it's within 24 hours", s.alarm) { v -> vm.update { it.copy(alarm = v) } }
                ListItem(headlineContent = { Text("Apps") }, supportingContent = { Text(if (s.excluded.isEmpty()) "All apps" else "${s.excluded.size} hidden") },
                    trailingContent = { Icon(Icons.Filled.ChevronRight, null) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { vm.loadApps(); appsOpen = true })
            } }

            item { AiGroup(s, vm) }

            item { Group("Motion") {
                Text("Slide change", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 6.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Transition.entries.forEachIndexed { i, t -> SegmentedButton(s.transition == t, { vm.update { it.copy(transition = t) } }, SegmentedButtonDefaults.itemShape(i, Transition.entries.size)) { Text(t.label) } }
                }
                Text("Next slide when the border line completes a loop", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                Text("Loop time", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val opts = INTERVALS
                    opts.forEachIndexed { i, sec -> SegmentedButton(s.intervalSec == sec, { vm.update { it.copy(intervalSec = sec) } }, SegmentedButtonDefaults.itemShape(i, opts.size)) { Text("${sec}s") } }
                }
            } }
            item { Group("Privacy") {
                Toggle(R.drawable.ic_chat, "Hide message text", "Show who wrote, not what they said. Also keeps messages away from AI.", s.hideText) { v -> vm.update { it.copy(hideText = v) } }
            } }
        }
    }
    if (appsOpen) AppsSheet(vm, s) { appsOpen = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiGroup(s: Settings, vm: Vm) {
    val ctx = LocalContext.current
    val test by vm.test.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importModel(uri) }
    var key by remember(s.aiKey) { mutableStateOf(s.aiKey) }
    var show by remember { mutableStateOf(false) }
    var custom by remember(s.aiModel) { mutableStateOf(if (AI_MODELS.none { it.first == s.aiModel }) s.aiModel else "") }

    Group("Card summaries") {
        Text("Your agent (Agent tab) writes the line and the next step on each card when it wakes. Until then a card shows the notification's own text. An on-device model can fill that gap while the screen is off; it never leaves the phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val engines = listOf(AiEngine.OFF, AiEngine.LOCAL)
            engines.forEachIndexed { i, e -> SegmentedButton(s.engine == e, { vm.update { it.copy(engine = e) } }, SegmentedButtonDefaults.itemShape(i, engines.size)) { Text(e.label) } }
        }

        if (s.engine == AiEngine.LOCAL) {
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(if (s.localModelName.isNotBlank()) s.localModelName else "No model yet", style = MaterialTheme.typography.titleSmall)
                    Text("Private: nothing leaves your phone.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Recommended: Gemma 3 1B (≈0.5 GB). Get it once:\n1. Open the Gemma 3 1B page on Hugging Face (litert-community) or Kaggle and accept Google's licence.\n2. Download the int4 “.task” file.\n3. Tap Import model and pick it.",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ picker.launch(arrayOf("*/*")) }, enabled = importing?.startsWith("Copying") != true) { Text(if (s.localModelName.isBlank()) "Import model" else "Replace model") }
                TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://huggingface.co/litert-community/Gemma3-1B-IT")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Open download page") }
            }
            if (importing != null) Text(importing!!, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Only while charging", style = MaterialTheme.typography.bodyLarge)
                    Text("Zero battery cost; summaries appear after you plug in", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(s.chargingOnly, { v -> vm.update { it.copy(chargingOnly = v) } })
            }
        }

        if (s.engine == AiEngine.CLOUD) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Gemini API key") }, placeholder = { Text("AIza…") }, singleLine = true,
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Show key") } },
                supportingText = { Text("Free key from Google AI Studio. Stored only on this phone.") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ vm.update { it.copy(aiKey = key) } }, enabled = key != s.aiKey) { Text("Save key") }
                TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Get a free key") }
            }
            Text("Model", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            AI_MODELS.forEach { (id, label) ->
                Row(Modifier.fillMaxWidth().clickable { vm.update { it.copy(aiModel = id) } }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(s.aiModel == id, { vm.update { it.copy(aiModel = id) } }); Text(label)
                }
            }
            OutlinedTextField(custom, { custom = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Or another model name") }, placeholder = { Text("gemini-…") },
                trailingIcon = { if (custom.isNotBlank()) TextButton({ vm.update { it.copy(aiModel = custom) } }) { Text("Use") } })
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hide low-priority", style = MaterialTheme.typography.bodyLarge)
                    Text("Promos, likes, reactions and other noise Gemini rates low stay off the card (they remain in Tommy's inbox)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(s.dropLow, { v -> vm.update { it.copy(dropLow = v) } })
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lock-screen alert", style = MaterialTheme.typography.bodyLarge)
                    Text("Urgent items light up a locked phone with only the app and a label. Skipped in a pocket or hand: it only shows when the phone is lying still.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(s.lockAlert, { v -> vm.update { it.copy(lockAlert = v) } })
            }
            val fsAllowed = if (android.os.Build.VERSION.SDK_INT >= 34) ctx.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent() else true
            if (s.lockAlert && !fsAllowed) {
                OutlinedButton({ ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.padding(top = 6.dp)) { Text("Allow full-screen alerts") }
            }
            Text("Check with Gemini every", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AI_INTERVALS.forEachIndexed { i, m -> SegmentedButton(s.aiIntervalMin == m, { vm.update { it.copy(aiIntervalMin = m) } }, SegmentedButtonDefaults.itemShape(i, AI_INTERVALS.size)) { Text("${m}m") } }
            }
            Text("One request per interval keeps you inside the free tier. Urgent items pulse softly in the app's colour.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Surface(Modifier.padding(top = 12.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.padding(12.dp)) {
                    Icon(Icons.Filled.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Gemini API sends notification text to Google. On the free tier Google may use it to improve its products. OTP/PIN-looking text is never sent. On-device keeps everything on your phone.",
                        Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (s.engine != AiEngine.OFF) {
            Text("Tone", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AiStyle.entries.forEachIndexed { i, st -> SegmentedButton(s.aiStyle == st, { vm.update { it.copy(aiStyle = st) } }, SegmentedButtonDefaults.itemShape(i, AiStyle.entries.size)) { Text(st.label) } }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ vm.testAi(if (s.engine == AiEngine.CLOUD) s.copy(aiKey = key) else s) }, enabled = if (s.engine == AiEngine.CLOUD) key.isNotBlank() else s.aiReady) { Text("Test now") }
                if (test != null) Text(test!!, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
            Ai.lastError?.let { Text("Last background error: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
        }
    }
}

@Composable
private fun LookOption(l: Look, sel: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current; val dark = isSystemInDarkTheme()
    val seeds = listOf(0xFF25D366.toInt(), 0xFF4A154B.toInt(), 0xFFEA4335.toInt())   // sample brand colours
    OutlinedCard(onClick, modifier, border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            seeds.forEach { seed -> val sc = AppColors.scheme(seed, l, dark)
                Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(sc.fill)).border(if (sc.strokeWidthStrong) 2.dp else 1.dp, Color(sc.stroke), RoundedCornerShape(10.dp)), Alignment.Center) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(sc.accent)))
                }
            }
        }
        Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (sel) Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(l.label, Modifier.padding(start = if (sel) 6.dp else 0.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppsSheet(vm: Vm, s: Settings, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val apps by vm.apps.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Apps on the card", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 12.dp), singleLine = true, placeholder = { Text("Search apps") }, leadingIcon = { Icon(Icons.Filled.Search, null) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ vm.update { it.copy(excluded = emptySet()) } }, { Text("Allow all") })
                AssistChip({ vm.update { it.copy(excluded = apps.map { a -> a.pkg }.toSet()) } }, { Text("Hide all") })
            }
        }
        val list = apps.filter { q.isBlank() || it.label.contains(q, true) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            items(list, key = { it.pkg }) { a ->
                val icon = remember(a.pkg) { Art.appIcon(ctx, a.pkg, 72)?.asImageBitmap() }
                ListItem(
                    leadingContent = { if (icon != null) Image(icon, null, Modifier.size(36.dp)) },
                    headlineContent = { Text(a.label) },
                    supportingContent = if (a.recent) ({ Text("Recently notified") }) else null,
                    trailingContent = { Switch(a.pkg !in s.excluded, { on -> vm.update { it.copy(excluded = if (on) it.excluded - a.pkg else it.excluded + a.pkg) } }) },
                )
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    // Folds away, like the sections in Settings and Agent: the tab opens as a short list of headings.
    var open by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.animation.AnimatedVisibility(open) { Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp), content = content) }
        }
    }
}

@Composable
private fun Toggle(icon: Int, title: String, sub: String, v: Boolean, on: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable { on(!v) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(v, on)
    }
