package com.pulse.card.tommy.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pulse.card.tommy.data.Priority

@Composable
fun OnboardingScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(listenerEnabled(ctx)) }
    var threshold by remember { mutableStateOf(Priority.IMPORTANT) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) granted = listenerEnabled(ctx) }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(40.dp))
        Text("Tommy", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
        Text("Your notifications, triaged on-device. Nothing leaves your phone.", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))

        Step(1, "Let Tommy see notifications", if (granted) "Done" else "Required so alerts can be sorted and noise removed from the shade.", granted) {
            if (!granted) Button({ ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Grant notification access") }
        }
        Step(2, "What should ring through?", "Everything below this is muted into Tommy's inbox and summarised in a digest.", true) {
            Column {
                Priority.entries.filter { it != Priority.SILENT }.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(threshold == p, { threshold = p })
                        Column { Text(p.label + " and above", fontWeight = FontWeight.SemiBold); Text(when (p) {
                            Priority.URGENT -> "Only family, money and safety alerts."
                            Priority.IMPORTANT -> "Plus personal messages, reminders, orders. (Recommended)"
                            else -> "Nearly everything; only pure noise is muted."
                        }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
                    }
                }
            }
        }
        Step(3, "Tommy learns from you", "Relabel any alert in the inbox and the same sender is treated that way next time. You can see and erase what it learned any time.", true) {}
        Spacer(Modifier.weight(1f))
        Button(
            { vm.update { it.copy(onboarded = true, threshold = threshold) } }, Modifier.fillMaxWidth().height(52.dp), enabled = granted,
        ) { Text(if (granted) "Start" else "Grant access to continue", fontSize = 16.sp) }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String, done: Boolean, content: @Composable () -> Unit) = Panel(Modifier.fillMaxWidth()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (done) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.secondary) else Text("$n", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp)); Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
    Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
    content()
}
