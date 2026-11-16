package com.signal.widgets.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signal.widgets.R
import com.signal.widgets.data.WidgetConfig
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {
    private val fromWidget = mutableIntStateOf(-1)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        fromWidget.intValue = intent.getIntExtra("widgetId", -1)
        setContent { SignalTheme { Home(fromWidget) } }
    }
    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); fromWidget.intValue = intent.getIntExtra("widgetId", -1) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Home(fromWidget: MutableIntState, vm: Vm = viewModel()) {
    val designs by vm.designs.collectAsStateWithLifecycle()
    val bindings by vm.bindings.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<WidgetConfig?>(null) }
    var confirmDelete by remember { mutableStateOf<WidgetConfig?>(null) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    // Tapping a widget on the home screen opens its design.
    LaunchedEffect(fromWidget.intValue, designs, bindings) {
        val id = fromWidget.intValue
        if (id > 0) bindings[id]?.let { d -> designs.firstOrNull { it.id == d } }?.let { editing = it; fromWidget.intValue = -1 }
    }

    editing?.let { e ->
        BackHandler { editing = null }
        EditorScreen(e, "Save", onSave = { c ->
            val isNew = designs.none { it.id == c.id }
            vm.save(c) { editing = null; if (isNew) scope.launch {
                if (snack.showSnackbar("Saved “${c.name}”", "Add to home screen", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.pin(c)
            } }
        }, onBack = { editing = null })
        return
    }

    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { LargeTopAppBar({ Text("Widgets") }, scrollBehavior = scroll) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { editing = WidgetConfig(name = "Widget ${designs.size + 1}") }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New widget") })
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (designs.isEmpty()) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(20.dp)) {
                        Icon(painterResource(R.drawable.ic_sig_widgets), null, Modifier.size(32.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Build a widget from what matters to you", style = MaterialTheme.typography.titleMedium)
                        Text("Mix clock, battery, calendar, countdowns and more. Colours follow your wallpaper.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (designs.isNotEmpty()) item { SectionHeader("Your widgets") }
            items(designs, key = { it.id }) { d ->
                val placed = bindings.count { it.value == d.id }
                DesignCard(d, placed, onOpen = { editing = d }, onPin = {
                    if (!vm.pin(d)) scope.launch { snack.showSnackbar("Your launcher can't add widgets from apps. Long-press the home screen → Widgets → Signal widget.") }
                }, onDelete = { confirmDelete = d })
            }
            item { SectionHeader("Start from a template") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(end = 16.dp)) {
                    items(WidgetConfig.TEMPLATES, key = { it.id }) { t ->
                        Card(Modifier.width(220.dp).clickable { editing = t.copy(id = UUID.randomUUID().toString()) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                            Backdrop(Modifier.fillMaxWidth().height(140.dp).padding(8.dp)) { WidgetPreview(t, 190.dp, 110.dp) }
                            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                                Text(t.name, style = MaterialTheme.typography.titleSmall)
                                Text(t.items.joinToString(", ") { it.signal.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { d ->
        AlertDialog({ confirmDelete = null }, icon = { Icon(Icons.Outlined.Delete, null) }, title = { Text("Delete “${d.name}”?") },
            text = { Text("Widgets using it on your home screen will ask you to pick another design.") },
            confirmButton = { TextButton({ vm.delete(d.id); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Cancel") } })
    }
}

@Composable
fun SectionHeader(t: String) = Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, start = 4.dp))

@Composable
private fun DesignCard(d: WidgetConfig, placed: Int, onOpen: () -> Unit, onPin: () -> Unit, onDelete: () -> Unit) =
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Backdrop(Modifier.fillMaxWidth().height(190.dp).padding(8.dp)) { WidgetPreview(d, 300.dp, 150.dp) }
        Column(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.name, style = MaterialTheme.typography.titleMedium)
                    Text(d.items.joinToString(", ") { it.signal.label }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onDelete) { Icon(Icons.Outlined.Delete, "Delete") }
            }
            Row(Modifier.padding(top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (placed > 0) AssistChip({}, { Text(if (placed == 1) "On home screen" else "$placed on home screen") }, leadingIcon = { Icon(Icons.Filled.CheckCircle, null, Modifier.size(AssistChipDefaults.IconSize)) })
                Spacer(Modifier.weight(1f))
                FilledTonalButton(onPin) { Icon(Icons.Filled.AddToHomeScreen, null, Modifier.size(ButtonDefaults.IconSize)); Spacer(Modifier.width(ButtonDefaults.IconSpacing)); Text("Add to home") }
            }
        }
    }
