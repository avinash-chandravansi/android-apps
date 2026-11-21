package com.pulse.card.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulse.card.tommy.ui.*

/** One app: Tommy triage (Home, Actions, Settings), the Pulse widget and the agent. */
class MainActivity : ComponentActivity() {
    private val tabRequest = mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        tabRequest.value = intent.getStringExtra("tab")
        setContent { TommyTheme { Root(tabRequest) } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); tabRequest.value = intent.getStringExtra("tab") }
}

enum class Tab(val label: String, val icon: ImageVector, val outlined: ImageVector) {
    Home("Home", Icons.Filled.Home, Icons.Outlined.Home),
    Actions("Actions", Icons.Filled.TaskAlt, Icons.Outlined.TaskAlt),
    Widget("Widget", Icons.Filled.Widgets, Icons.Outlined.Widgets),
    Agent("Agent", Icons.Filled.SmartToy, Icons.Outlined.SmartToy),
    Settings("Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
}

@Composable
private fun Root(tabRequest: MutableState<String?>, vm: MainViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val pending by vm.pendingActions.collectAsStateWithLifecycle()
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS); vm.loadInstalled() }
    LaunchedEffect(tabRequest.value) {
        when (tabRequest.value) { "inbox", "home" -> tab = Tab.Home; "actions" -> tab = Tab.Actions; "widget" -> tab = Tab.Widget; "agent" -> tab = Tab.Agent }
        tabRequest.value = null
    }

    if (!settings.onboarded) { OnboardingScreen(vm); return }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { PillBar(tab, pending) { tab = it } },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                Tab.Home -> HomeScreen(vm, { tab = Tab.Agent }, { tab = Tab.Actions })
                Tab.Actions -> ActionsScreen(vm)
                Tab.Widget -> WidgetScreen()
                Tab.Agent -> com.pulse.card.agent.AgentScreen()
                Tab.Settings -> SettingsScreen(vm)
            }
        }
    }
}

/** Floating pill navigation: icons only, the current tab opens into a labelled pill. */
@Composable
fun PillBar(current: Tab, pending: Int, select: (Tab) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp), Alignment.Center) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)), shadowElevation = 10.dp) {
            Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Tab.entries.forEach { t ->
                    val on = t == current
                    val bg by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, label = "tab")
                    val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    Row(Modifier.clip(CircleShape).background(bg).clickable { select(t) }.animateContentSize().padding(horizontal = if (on) 16.dp else 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val icon = if (on) t.icon else t.outlined
                        if (t == Tab.Actions && pending > 0 && !on) BadgedBox({ Badge { Text("$pending") } }) { Icon(icon, t.label, tint = fg) } else Icon(icon, t.label, tint = fg)
                        if (on) Text(t.label, Modifier.padding(start = 8.dp), color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}
