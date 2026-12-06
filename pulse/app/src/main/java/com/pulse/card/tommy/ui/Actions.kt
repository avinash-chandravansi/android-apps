package com.pulse.card.tommy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.card.tommy.data.ActionEntity
import com.pulse.card.tommy.data.ActionType

/** How many open items show before "Show more": enough to act on, not a wall. */
private const val SHORT_LIST = 6

@Composable
fun ActionsScreen(vm: MainViewModel) {
    val list by vm.actionList.collectAsStateWithLifecycle()
    val showDone by vm.showDone.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var all by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.tidyActions() }
    // Most pressing first: money, then people waiting on you, then the rest; newest first within each.
    val sorted = remember(list) { list.sortedWith(compareBy<ActionEntity> { when (it.type) { ActionType.OTP -> 0; ActionType.PAYMENT -> 1; ActionType.CALL -> 2; ActionType.MEETING -> 3; ActionType.TODO -> 4; ActionType.DELIVERY -> 5 } }.thenByDescending { it.time }) }
    val shown = if (all || showDone) sorted else sorted.take(SHORT_LIST)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Actions", if (showDone) "Finished in the last week" else if (list.isEmpty()) "Nothing waiting on you" else "${list.size} open · tap one to go straight to it") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(!showDone, { vm.showDone.value = false }, { Text("To do") })
                FilterChip(showDone, { vm.showDone.value = true }, { Text("Done") })
                Spacer(Modifier.weight(1f))
                if (list.isNotEmpty()) TextButton({ if (showDone) vm.clearDone() else vm.doneAll() }) { Text(if (showDone) "Clear" else "All done") }
            }
        }
        if (list.isEmpty()) item { EmptyState(if (showDone) "Nothing here" else "All clear", "Calls to return, people waiting for a reply, payments and deliveries show up here, and clear themselves once you deal with them or they go stale.") }
        items(shown, key = { it.id }) { ActionRow(it, vm, ctx) }
        if (!showDone && !all && sorted.size > SHORT_LIST) item {
            TextButton({ all = true }, Modifier.fillMaxWidth()) { Text("Show ${sorted.size - SHORT_LIST} more") }
        }
    }
}

private fun ActionType.icon() = when (this) {
    ActionType.OTP -> Icons.Filled.Key; ActionType.DELIVERY -> Icons.Filled.LocalShipping; ActionType.PAYMENT -> Icons.Filled.Payments
    ActionType.MEETING -> Icons.Filled.Event; ActionType.CALL -> Icons.Filled.Call; ActionType.TODO -> Icons.Filled.Reply
}

@Composable
private fun ActionRow(a: ActionEntity, vm: MainViewModel, ctx: Context) {
    val tint = when (a.type) { ActionType.OTP -> MaterialTheme.colorScheme.primary; ActionType.PAYMENT -> MaterialTheme.colorScheme.error; ActionType.MEETING, ActionType.CALL -> MaterialTheme.colorScheme.tertiary; else -> MaterialTheme.colorScheme.secondary }
    Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(enabled = !a.done) { vm.openAction(a) { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() } },
        shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconDisc(a.type.icon(), if (a.done) MaterialTheme.colorScheme.onSurfaceVariant else tint)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(a.title, fontWeight = FontWeight.SemiBold, textDecoration = if (a.done) TextDecoration.LineThrough else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (a.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                Text("${a.type.label} · ${a.appName} · ${fmtTime(a.time)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!a.done) Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            IconButton({ vm.setDone(a.id, !a.done) }) { Icon(if (a.done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, if (a.done) "Mark as not done" else "Mark as done", tint = if (a.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
