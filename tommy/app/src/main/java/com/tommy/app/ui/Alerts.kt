package com.tommy.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tommy.app.data.AlertEntity
import com.tommy.app.data.Priority
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsScreen(vm: MainViewModel) {
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val q by vm.query.collectAsStateWithLifecycle()
    val archived by vm.archivedOnly.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Alert Inbox", fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Every notification Tommy classified", color = Muted)
        }
        item {
            OutlinedTextField(
                value = q, onValueChange = { vm.query.value = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), placeholder = { Text("Search app or keyword…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(archived, { vm.archivedOnly.value = it })
                Text("Archived only", Modifier.weight(1f), color = Muted)
                TextButton(onClick = { confirmClear = true }) {
                    Icon(Icons.Filled.Delete, null, tint = Red); Spacer(Modifier.width(4.dp)); Text("Clear all", color = Red)
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(filter == null, { vm.filter.value = null }, { Text("All") }) }
                items(Priority.entries) { p ->
                    FilterChip(filter == p, { vm.filter.value = if (filter == p) null else p }, { Text(p.label) })
                }
            }
        }
        if (alerts.isEmpty()) item { Text("No alerts here.", color = Muted, modifier = Modifier.padding(24.dp)) }
        items(alerts, key = { it.id }) { AlertCard(it, vm) }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear all alerts?") }, text = { Text("This deletes Tommy's history. It can't be undone.") },
        confirmButton = { TextButton({ vm.clearAll(); confirmClear = false }) { Text("Clear", color = Red) } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun AlertCard(a: AlertEntity, vm: MainViewModel) {
    var relabel by remember { mutableStateOf(false) }
    Surface(
        color = Card, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, a.priority.color().copy(alpha = 0.5f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.appName, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(a.time)), color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            PriorityChip(a)
            Spacer(Modifier.height(8.dp))
            if (a.title.isNotBlank()) Text(a.title, fontWeight = FontWeight.SemiBold)
            if (a.text.isNotBlank()) Text(a.text, color = Muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text("${a.source.name} · ${a.reason}", color = Green, fontSize = 12.sp, fontStyle = FontStyle.Italic)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton({ relabel = true }) { Icon(Icons.Filled.Flag, "Change priority") }
                IconButton({ vm.archive(a.id, !a.archived) }) {
                    Icon(if (a.archived) Icons.Filled.Unarchive else Icons.Filled.Archive, "Archive")
                }
                IconButton({ vm.delete(a.id) }) { Icon(Icons.Filled.Delete, "Delete", tint = Red) }
            }
        }
    }
    if (relabel) AlertDialog(
        onDismissRequest = { relabel = false }, title = { Text("Mark as…") },
        text = { Column { Priority.entries.forEach { p ->
            TextButton({ vm.relabel(a.id, p); relabel = false }) { Text(p.label, color = p.color()) }
        } } },
        confirmButton = {},
    )
}
