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
    val slides = combine(a.prefs.flow, Feed.items, Ai.version) { s, f, _ ->
        if (s.aiReady) Ai.prefetch(Slides.candidates(s, f).take(8), s) { PulseWidget.request(a) }
        Slides.build(a, s, f)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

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
    fun testAi(s: Settings) = viewModelScope.launch {
        test.value = "Asking ${s.aiModel.substringAfter('/')}…"
        test.value = withContext(Dispatchers.IO) {
            runCatching {
                val sample = com.pulse.card.feed.FeedItem("t", "com.whatsapp", "WhatsApp", com.pulse.card.feed.Kind.MESSAGE, "Priya",
                    "hey are we still on for dinner tonight?? i booked the place near the lake for 8:30, let me know if that works", System.currentTimeMillis(), 2)
                val r = Ai.rewrite(sample, s.copy(ai = true)) ?: error("The model answered but not in the expected format.")
                "✓ Works.\n“${r.line}”" + (r.action?.let { "\nAction: $it" } ?: "")
            }.getOrElse { "✗ ${it.message ?: it.javaClass.simpleName}" }
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme(); val ctx = LocalContext.current
            MaterialTheme(colorScheme = when {
                Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                dark -> darkColorScheme() else -> lightColorScheme()
            }) { Home() }
        }
    }
}

fun hasAccess(c: Context) = SysSettings.Secure.getString(c.contentResolver, "enabled_notification_listeners")?.contains(c.packageName) == true

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Home(vm: Vm = viewModel()) {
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

    Scaffold(Modifier.nestedScroll(scroll.nestedScrollConnection), topBar = { LargeTopAppBar({ Text("Pulse") }, scrollBehavior = scroll) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
        LazyColumn(contentPadding = PaddingValues(16.dp, pad.calculateTopPadding(), 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                PulseCard(slides, s.look, s.intervalSec)
                Text("Live preview · each slide takes the colour of its app", Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

            item { Group("Change every") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val opts = listOf(3, 5, 8, 12)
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

@Composable
private fun AiGroup(s: Settings, vm: Vm) {
    val ctx = LocalContext.current
    val test by vm.test.collectAsStateWithLifecycle()
    var key by remember(s.aiKey) { mutableStateOf(s.aiKey) }
    var show by remember { mutableStateOf(false) }
    var custom by remember(s.aiModel) { mutableStateOf(if (AI_MODELS.none { it.first == s.aiModel }) s.aiModel else "") }
    Group("AI rewrite") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_spark), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Summarise with NVIDIA Nemotron", style = MaterialTheme.typography.bodyLarge)
                Text("Clear one-liners and a next step on each card", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(s.ai, { v -> vm.update { it.copy(ai = v) } })
        }
        if (s.ai) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text("API key") }, placeholder = { Text("nvapi-…") }, singleLine = true,
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Show key") } },
                supportingText = { Text("Free key: build.nvidia.com → any Nemotron model → Get API key. Stored only on this phone.") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ vm.update { it.copy(aiKey = key) } }, enabled = key != s.aiKey) { Text("Save key") }
                TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://build.nvidia.com/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Get a key") }
            }
            Text("Model", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            AI_MODELS.forEach { (id, label) ->
                Row(Modifier.fillMaxWidth().clickable { vm.update { it.copy(aiModel = id) } }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(s.aiModel == id, { vm.update { it.copy(aiModel = id) } }); Text(label)
                }
            }
            OutlinedTextField(custom, { custom = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Or another model ID") }, placeholder = { Text("nvidia/…") },
                trailingIcon = { if (custom.isNotBlank()) TextButton({ vm.update { it.copy(aiModel = custom) } }) { Text("Use") } })
            Text("Tone", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AiStyle.entries.forEachIndexed { i, st -> SegmentedButton(s.aiStyle == st, { vm.update { it.copy(aiStyle = st) } }, SegmentedButtonDefaults.itemShape(i, AiStyle.entries.size)) { Text(st.label) } }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ vm.testAi(s.copy(aiKey = key)) }, enabled = key.isNotBlank()) { Text("Test") }
                if (test != null) Text(test!!, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
            Surface(Modifier.padding(top = 12.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.padding(12.dp)) {
                    Icon(Icons.Filled.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("With AI on, the text of notifications shown on the card is sent to NVIDIA to be rewritten. Codes that look like OTPs or PINs are never sent, and each message is sent once.",
                        Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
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
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp)) { Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp)); content() }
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
