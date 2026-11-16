package com.signal.widgets.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signal.widgets.data.WidgetConfig
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        val fromWidget = intent.getIntExtra("widgetId", -1)
        setContent { SignalTheme { Home(fromWidget) } }
    }
}

@Composable
private fun Home(fromWidget: Int, vm: Vm = viewModel()) {
    val designs by vm.designs.collectAsStateWithLifecycle()
    val bindings by vm.bindings.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<WidgetConfig?>(null) }
    val scope = rememberCoroutineScope()
    // Tapping a placed widget opens its design.
    LaunchedEffect(fromWidget, designs) { if (fromWidget > 0 && editing == null) bindings[fromWidget]?.let { id -> designs.firstOrNull { it.id == id }?.let { editing = it } } }

    editing?.let { e ->
        BackHandler { editing = null }
        EditorScreen(e, "Save", onSave = { vm.save(it) { editing = null } }, onBack = { editing = null })
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 40.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Signal Widgets", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold); Text("Design a widget from the signals you care about, then put it on your home screen.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { Button({ editing = WidgetConfig(name = "Widget ${designs.size + 1}") }, Modifier.fillMaxWidth().height(52.dp)) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("New widget design") } }

        if (designs.isNotEmpty()) item { Text("YOUR DESIGNS", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
        items(designs, key = { it.id }) { d ->
            val placed = bindings.count { it.value == d.id }
            DesignCard(d, "$placed on home screen", { editing = d },
                pin = { if (!vm.pin(d)) Toast.makeText(ctx, "Add it from your launcher's widget picker", Toast.LENGTH_LONG).show() },
                delete = { vm.delete(d.id) })
        }

        item { Text("TEMPLATES", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
        items(WidgetConfig.PRESETS, key = { "p" + it.name }) { p ->
            DesignCard(p, "template · tap to customise", { editing = p.copy(id = java.util.UUID.randomUUID().toString()) }, pin = null, delete = null)
        }
        item { Text("Tip: you can also add “Signal widget” from your launcher's widget picker and choose a design there. Resize it on the home screen; it re-renders to fit.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp)) }
    }
}

@Composable
private fun DesignCard(d: WidgetConfig, sub: String, open: () -> Unit, pin: (() -> Unit)?, delete: (() -> Unit)?) =
    Surface(Modifier.fillMaxWidth().clickable(onClick = open), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp)) {
            Box(Modifier.fillMaxWidth(), Alignment.Center) { WidgetPreview(d, 280, 120) }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(d.name, fontWeight = FontWeight.Bold, fontSize = 17.sp); Text("${d.items.joinToString(" · ") { it.signal.label }}\n$sub", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (pin != null) FilledTonalButton(pin) { Icon(Icons.Filled.AddToHomeScreen, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add") }
                if (delete != null) IconButton(delete) { Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
            }
        }
    }
