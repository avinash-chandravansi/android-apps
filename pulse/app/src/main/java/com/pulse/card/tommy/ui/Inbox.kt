package com.pulse.card.tommy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.card.tommy.data.AlertEntity
import com.pulse.card.tommy.data.Priority

@Composable
fun InboxScreen(vm: MainViewModel) {
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val q by vm.query.collectAsStateWithLifecycle()
    val archived by vm.archivedOnly.collectAsStateWithLifecycle()
    val mutedOnly by vm.mutedOnly.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<Long?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Inbox", "${alerts.size} alerts · tap one to act on it") }
        item {
            OutlinedTextField(q, { vm.query.value = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(18.dp),
                placeholder = { Text("Search app, sender or text") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (q.isNotEmpty()) IconButton({ vm.query.value = "" }) { Icon(Icons.Filled.Close, "Clear") } })
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(filter == null && !mutedOnly && !archived, { vm.filter.value = null; vm.mutedOnly.value = false; vm.archivedOnly.value = false }, { Text("All") }) }
                item { FilterChip(mutedOnly, { vm.mutedOnly.value = !mutedOnly }, { Text("Muted") }, leadingIcon = { Icon(Icons.Filled.NotificationsOff, null, Modifier.size(16.dp)) }) }
                items(Priority.entries) { p -> FilterChip(filter == p, { vm.filter.value = if (filter == p) null else p }, { Text(p.label) }, leadingIcon = { Dot(p.tint) }) }
                item { FilterChip(archived, { vm.archivedOnly.value = !archived }, { Text("Archived") }) }
            }
        }
        if (alerts.isEmpty()) item { EmptyState("Nothing here", if (q.isBlank()) "New notifications will show up as they arrive." else "No alerts match “$q”.") }
        items(alerts, key = { it.id }) { a ->
            AlertRow(a, expanded == a.id, { expanded = if (expanded == a.id) null else a.id }, vm)
        }
        if (alerts.isNotEmpty()) item {
            TextButton({ confirmClear = true }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.DeleteSweep, null); Spacer(Modifier.width(6.dp)); Text("Clear history") }
        }
    }
    if (confirmClear) AlertDialog({ confirmClear = false }, title = { Text("Clear all history?") }, text = { Text("Deletes every stored alert. Learned preferences are kept.") },
        confirmButton = { TextButton({ vm.clearAll(); confirmClear = false }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } })
}

@Composable
private fun AlertRow(a: AlertEntity, open: Boolean, toggle: () -> Unit, vm: MainViewModel) {
    var relabel by remember { mutableStateOf(false) }
    var snooze by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth().clickable(onClick = toggle), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                AppAvatar(a.appName); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.appName, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(fmtTime(a.time), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (a.title.isNotBlank()) Text(a.title, fontWeight = FontWeight.SemiBold, maxLines = if (open) 5 else 1, overflow = TextOverflow.Ellipsis)
                    if (a.text.isNotBlank()) Text(a.text, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (open) 20 else 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp)); PriorityPill(a.priority, !a.passed)
                }
            }
            AnimatedVisibility(open) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Psychology, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Column { Text(a.source.label, fontWeight = FontWeight.Bold, fontSize = 13.sp); Text(a.reason, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip({ relabel = true }, { Text("Relabel") }, leadingIcon = { Icon(Icons.Filled.Flag, null, Modifier.size(16.dp)) })
                        if (!a.passed) AssistChip({ snooze = true }, { Text("Remind me") }, leadingIcon = { Icon(Icons.Filled.Snooze, null, Modifier.size(16.dp)) })
                        AssistChip({ vm.archive(a.id, !a.archived) }, { Text(if (a.archived) "Unarchive" else "Archive") }, leadingIcon = { Icon(Icons.Filled.Archive, null, Modifier.size(16.dp)) })
                        Spacer(Modifier.weight(1f))
                        IconButton({ vm.delete(a.id) }) { Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                    }
                    if (a.snoozedUntil > 0) Text("Reminder set for ${fmtTime(a.snoozedUntil)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    if (relabel) AlertDialog({ relabel = false }, title = { Text("Treat “${a.title.take(30)}” from ${a.appName} as…") },
        text = { Column { Priority.entries.forEach { p ->
            TextButton({ vm.relabel(a, p); relabel = false }, Modifier.fillMaxWidth()) { Dot(p.tint); Spacer(Modifier.width(8.dp)); Text(p.label, Modifier.fillMaxWidth()) }
        }; Text("Tommy remembers this for next time.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        confirmButton = {}, dismissButton = { TextButton({ relabel = false }) { Text("Cancel") } })
    if (snooze) AlertDialog({ snooze = false }, title = { Text("Bring this back in…") },
        text = { Column { listOf(15 to "15 minutes", 60 to "1 hour", 180 to "3 hours", 1440 to "Tomorrow").forEach { (m, l) ->
            TextButton({ vm.snooze(a.id, m); snooze = false }, Modifier.fillMaxWidth()) { Text(l, Modifier.fillMaxWidth()) } } } },
        confirmButton = {}, dismissButton = { TextButton({ snooze = false }) { Text("Cancel") } })
}
