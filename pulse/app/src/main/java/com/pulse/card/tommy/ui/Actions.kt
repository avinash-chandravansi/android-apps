package com.pulse.card.tommy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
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

@Composable
fun ActionsScreen(vm: MainViewModel) {
    val list by vm.actionList.collectAsStateWithLifecycle()
    val showDone by vm.showDone.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("Actions", "Pulled out of your notifications so nothing slips") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!showDone, { vm.showDone.value = false }, { Text("To do") })
                FilterChip(showDone, { vm.showDone.value = true }, { Text("Done") })
                Spacer(Modifier.weight(1f))
                if (showDone && list.isNotEmpty()) TextButton({ vm.clearDone() }) { Text("Clear done") }
            }
        }
        if (list.isEmpty()) item { EmptyState(if (showDone) "Nothing done yet" else "All clear", "Tommy adds items here when a notification contains an OTP, a delivery update, a bill, a meeting or a missed call.") }
        val grouped = list.groupBy { it.type }
        ActionType.entries.forEach { t ->
            val items = grouped[t] ?: return@forEach
            item { Eyebrow(t.label + "s", Modifier.padding(top = 8.dp, start = 6.dp)) }
            items(items, key = { it.id }) { ActionRow(it, vm, ctx) }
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
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
        Row(Modifier.padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconDisc(a.type.icon(), if (a.done) MaterialTheme.colorScheme.onSurfaceVariant else tint)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(a.title, fontWeight = FontWeight.SemiBold, textDecoration = if (a.done) TextDecoration.LineThrough else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (a.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (a.detail.isNotBlank()) Text(a.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${a.appName} · ${fmtTime(a.time)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(top = 2.dp))
            }
            if (a.type == ActionType.OTP && a.payload.isNotEmpty() && !a.done) IconButton({
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("otp", a.payload))
                Toast.makeText(ctx, "Code copied", Toast.LENGTH_SHORT).show(); vm.setDone(a.id, true)
            }) { Icon(Icons.Filled.ContentCopy, "Copy code", tint = MaterialTheme.colorScheme.primary) }
            IconButton({ vm.setDone(a.id, !a.done) }) { Icon(if (a.done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, if (a.done) "Mark as not done" else "Mark as done", tint = if (a.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
            if (a.done) IconButton({ vm.deleteAction(a.id) }) { Icon(Icons.Filled.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
