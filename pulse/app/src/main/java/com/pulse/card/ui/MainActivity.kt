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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulse.card.tommy.ui.*

/** One app: Tommy triage (Home, Inbox, Actions, Settings) + the Pulse widget. */
class MainActivity : ComponentActivity() {
    private val tabRequest = mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        tabRequest.value = intent.getStringExtra("tab")
        setContent {
            val dark = isSystemInDarkTheme(); val ctx = LocalContext.current
            MaterialTheme(colorScheme = when {
                Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                dark -> darkColorScheme() else -> lightColorScheme()
            }) { Root(tabRequest) }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); tabRequest.value = intent.getStringExtra("tab") }
}

enum class Tab(val label: String, val icon: ImageVector, val outlined: ImageVector) {
    Home("Home", Icons.Filled.Home, Icons.Outlined.Home),
    Inbox("Inbox", Icons.Filled.Inbox, Icons.Outlined.Inbox),
    Actions("Actions", Icons.Filled.CheckCircle, Icons.Outlined.CheckCircle),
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
        when (tabRequest.value) { "inbox" -> tab = Tab.Inbox; "actions" -> tab = Tab.Actions; "widget" -> tab = Tab.Widget; "agent" -> tab = Tab.Agent }
        tabRequest.value = null
    }

    if (!settings.onboarded) { OnboardingScreen(vm); return }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t }, label = { Text(t.label, maxLines = 1, softWrap = false) },
                        icon = {
                            val ic = if (tab == t) t.icon else t.outlined
                            if (t == Tab.Actions && pending > 0) BadgedBox({ Badge { Text("$pending") } }) { Icon(ic, null) } else Icon(ic, null)
                        },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                Tab.Home -> HomeScreen(vm, { tab = Tab.Inbox }, { tab = Tab.Actions })
                Tab.Inbox -> InboxScreen(vm)
                Tab.Actions -> ActionsScreen(vm)
                Tab.Widget -> WidgetScreen()
                Tab.Agent -> com.pulse.card.agent.AgentScreen()
                Tab.Settings -> SettingsScreen(vm)
            }
        }
    }
}
