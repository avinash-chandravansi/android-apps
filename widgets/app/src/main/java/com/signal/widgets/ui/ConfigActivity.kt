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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signal.widgets.App
import com.signal.widgets.data.WidgetConfig
import com.signal.widgets.widget.SignalWidget
import kotlinx.coroutines.launch

/** Launcher "add widget" flow: pick a saved design or build a new one for this widget id. */
class ConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(Activity.RESULT_CANCELED)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        setContent { SignalTheme { Picker(id, done = { finishOk(id) }) } }
    }
    private fun finishOk(id: Int) { SignalWidget.update(this, AppWidgetManager.getInstance(this), id); setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish() }
}

@Composable
private fun Picker(widgetId: Int, done: () -> Unit, vm: Vm = viewModel()) {
    val designs by vm.designs.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<WidgetConfig?>(null) }
    fun use(c: WidgetConfig) = scope.launch { vm.store.save(c); vm.store.bind(widgetId, c.id); done() }

    editing?.let { EditorScreen(it, "Use", onSave = { c -> use(c) }, onBack = { editing = null }); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 40.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Choose a design", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold) }
        item { Button({ editing = WidgetConfig(name = "Widget ${designs.size + 1}") }, Modifier.fillMaxWidth()) { Text("Build a new one") } }
        items(designs + WidgetConfig.PRESETS.map { it.copy(id = "tpl-" + it.name) }, key = { it.id }) { d ->
            Surface(Modifier.fillMaxWidth().clickable { if (d.id.startsWith("tpl-")) editing = d.copy(id = java.util.UUID.randomUUID().toString()) else use(d) }, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) { WidgetPreview(d, 280, 120); Text(d.name + if (d.id.startsWith("tpl-")) " (template)" else "", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
    }
}
