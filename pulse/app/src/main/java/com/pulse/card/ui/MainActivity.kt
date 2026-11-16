package com.pulse.card.ui

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings as SysSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulse.card.App
import com.pulse.card.R
import com.pulse.card.data.Settings
import com.pulse.card.data.Tone
import com.pulse.card.feed.Feed
import com.pulse.card.feed.Slides
import com.pulse.card.widget.PulseWidget
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class Vm(app: Application) : AndroidViewModel(app) {
    private val a = app as App
    val settings = a.prefs.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val slides = combine(a.prefs.flow, Feed.items) { s, f -> Slides.build(a, s, f) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val seenApps = Feed.items.map { l -> l.map { it.pkg to it.app }.distinct() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun update(f: (Settings) -> Settings) = viewModelScope.launch { a.prefs.update(f); PulseWidget.request(a) }
    fun pin(): Boolean {
        val m = AppWidgetManager.getInstance(a)
        return m.isRequestPinAppWidgetSupported && m.requestPinAppWidget(ComponentName(a, PulseWidget::class.java), null, null)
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
    val apps by vm.seenApps.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(hasAccess(ctx)) }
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
                PulseCard(slides, s.tone, s.intervalSec)
                Text("Live preview · this is exactly what your home screen shows", Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!access) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Let Pulse see your notifications", style = MaterialTheme.typography.titleMedium)
                        Text("That's where your messages, calls and music come from. Nothing leaves your phone.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                        Button({ ctx.startActivity(Intent(SysSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Allow access") }
                    }
                }
            }
            item {
                Button({ if (!vm.pin()) scope.launch { snack.showSnackbar("Long-press your home screen → Widgets → Pulse") } }, Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.Filled.AddToHomeScreen, null); Spacer(Modifier.width(8.dp)); Text("Add to home screen")
                }
            }
            item { Group("Show on the card") {
                Toggle(R.drawable.ic_chat, "Messages & missed calls", "Latest from each chat, with photos", s.messages) { v -> vm.update { it.copy(messages = v) } }
                Toggle(R.drawable.ic_bell, "Important alerts", "Email, deliveries, bank alerts. Silent ones are skipped", s.alerts) { v -> vm.update { it.copy(alerts = v) } }
                Toggle(R.drawable.ic_music, "Now playing", "Song and album art", s.media) { v -> vm.update { it.copy(media = v) } }
                Toggle(R.drawable.ic_sig_calendar, "Next event", "From your calendar", s.events) { v ->
                    vm.update { it.copy(events = v) }; if (v) cal.launch(Manifest.permission.READ_CALENDAR) }
                Toggle(R.drawable.ic_sig_alarm, "Next alarm", "When it's within 24 hours", s.alarm) { v -> vm.update { it.copy(alarm = v) } }
            } }
            item { Group("Change every") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val opts = listOf(3, 5, 8, 12)
                    opts.forEachIndexed { i, sec -> SegmentedButton(s.intervalSec == sec, { vm.update { it.copy(intervalSec = sec) } }, SegmentedButtonDefaults.itemShape(i, opts.size)) { Text("${sec}s") } }
                }
            } }
            item { Group("Colour") {
                Text("From your wallpaper", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { Tone.entries.forEach { t -> Swatch(t, s.tone == t) { vm.update { it.copy(tone = t) } } } }
            } }
            item { Group("Privacy") {
                Toggle(R.drawable.ic_chat, "Hide message text", "Show who wrote, not what they said", s.hideText) { v -> vm.update { it.copy(hideText = v) } }
            } }
            if (apps.isNotEmpty()) item { Group("Apps") {
                Text("Turn off apps you don't want on the card", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                apps.forEach { (pkg, label) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val icon = remember(pkg) { com.pulse.card.feed.Art.appIcon(ctx, pkg, 72) }
                        if (icon != null) androidx.compose.foundation.Image(icon.asImageBitmap(), null, Modifier.size(32.dp))
                        Text(label, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                        Switch(pkg !in s.excluded, { on -> vm.update { it.copy(excluded = if (on) it.excluded - pkg else it.excluded + pkg) } })
                    }
                }
            } }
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

@Composable
private fun Swatch(t: Tone, sel: Boolean, onClick: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
    Box(Modifier.size(52.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(colorResource(t.bg), colorResource(t.tile))))
        .border(if (sel) 3.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape), Alignment.Center) {
        if (sel) Icon(Icons.Filled.Check, null, tint = colorResource(t.fg)) else Box(Modifier.size(14.dp).clip(CircleShape).background(colorResource(t.accent)))
    }
    Text(t.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
}
