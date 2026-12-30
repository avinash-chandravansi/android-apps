package com.family.guard.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.family.guard.core.Policy
import com.family.guard.core.Rules
import com.family.guard.core.Store

/** What people see instead of a blocked app, and the password gate in front of the guard's own off-switches. */
class LockActivity : ComponentActivity() {
    private val args = mutableStateOf<Pair<String?, Boolean>>(null to false)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge(); read(intent)
        val store = Store(this)
        setContent { GuardTheme {
            val (pkg, guard) = args.value
            BackHandler { goHome() }
            if (guard) GuardGate(store, onUnlocked = { store.parentUntil = System.currentTimeMillis() + 3 * 60_000; finish() }, onLeave = ::goHome)
            else BlockedScreen(appName(pkg), store.policy(), System.currentTimeMillis(), store, onPause = { store.pauseUntil = System.currentTimeMillis() + 15 * 60_000; finish() }, onLeave = ::goHome)
        } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }
    private fun read(i: Intent) { args.value = i.getStringExtra("pkg") to i.getBooleanExtra("guard", false) }
    private fun appName(pkg: String?) = pkg?.let { p -> runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() }.getOrNull() ?: Rules.KNOWN_APPS[p] } ?: "This app"
    private fun goHome() { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() }
}

@Composable
fun BlockedScreen(app: String, policy: Policy, now: Long, store: Store?, onPause: () -> Unit, onLeave: () -> Unit, minute: Int = Rules.minuteOfDay(now)) {
    var askParent by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                Icon(Icons.Filled.Shield, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            Spacer(Modifier.height(24.dp))
            Text("$app is off right now", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(Rules.describe(policy, now, minute) + ".", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Text("Set by your family with Family Guard.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Button(onLeave, Modifier.fillMaxWidth().height(52.dp)) { Text("OK") }
            Spacer(Modifier.height(8.dp))
            if (!askParent) TextButton({ askParent = true }) { Text("Pause for 15 minutes (master password)") }
            else if (store != null) PasswordBox(store, "Pause 15 minutes", Modifier.fillMaxWidth().padding(top = 8.dp), onPause)
        }
    }
}

@Composable
fun GuardGate(store: Store?, onUnlocked: () -> Unit, onLeave: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer), Alignment.Center) {
                Icon(Icons.Filled.Lock, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer) }
            Spacer(Modifier.height(24.dp))
            Text("Master password needed", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("That settings page can switch Family Guard off or remove it. Enter the password, then open the page again within 3 minutes.",
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if (store != null) PasswordBox(store, "Unlock for 3 minutes", Modifier.fillMaxWidth(), onUnlocked)
            TextButton(onLeave) { Text("Cancel") }
        }
    }
}
