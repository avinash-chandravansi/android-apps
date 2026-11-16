package com.signal.widgets.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signal.widgets.data.WidgetConfig
import com.signal.widgets.widget.Widgets
import kotlinx.coroutines.launch
import java.util.UUID

/** Launcher "add widget" / "reconfigure" flow: pick a design for this widget. */
class ConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContent { SignalTheme { Picker(id, done = {
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish()
        }) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Picker(widgetId: Int, done: () -> Unit, vm: Vm = viewModel()) {
    val designs by vm.designs.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var editing by remember { mutableStateOf<WidgetConfig?>(null) }
    fun use(c: WidgetConfig) = scope.launch { vm.store.save(c); vm.store.bind(widgetId, c.id); Widgets.refreshAll(ctx); done() }

    editing?.let { EditorScreen(it, "Use", onSave = { c -> use(c) }, onBack = { editing = null }); return }
    Scaffold(topBar = { LargeTopAppBar({ Text("Choose a design") }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, pad.calculateTopPadding(), 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { FilledTonalButton({ editing = WidgetConfig(name = "Widget ${designs.size + 1}") }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("Build a new one") } }
            if (designs.isNotEmpty()) item { SectionHeader("Your widgets") }
            items(designs, key = { it.id }) { d -> Choice(d) { use(d) } }
            item { SectionHeader("Templates") }
            items(WidgetConfig.TEMPLATES, key = { it.id }) { t -> Choice(t) { editing = t.copy(id = UUID.randomUUID().toString()) } }
        }
    }
}

@Composable
private fun Choice(d: WidgetConfig, onClick: () -> Unit) = Card(Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
    Backdrop(Modifier.fillMaxWidth().height(170.dp).padding(8.dp)) { WidgetPreview(d, 290.dp, 140.dp) }
    Text(d.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 0.dp, 16.dp, 16.dp))
}
