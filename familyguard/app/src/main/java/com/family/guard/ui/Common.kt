package com.family.guard.ui

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.family.guard.core.Store
import com.family.guard.service.AdminReceiver
import com.family.guard.service.GuardService

@Composable
fun GuardTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme(); val ctx = LocalContext.current
    MaterialTheme(colorScheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme() else -> lightColorScheme()
    }, content = content)
}

fun blockingOn(c: Context): Boolean = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    ?.split(':')?.any { ComponentName.unflattenFromString(it) == ComponentName(c, GuardService::class.java) } == true
fun uninstallLockOn(c: Context): Boolean = c.getSystemService(DevicePolicyManager::class.java).isAdminActive(AdminReceiver.component(c))
fun batteryFree(c: Context): Boolean = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

/** Password box with the 5-tries lockout message. Calls [onOk] when the password is right. */
@Composable
fun PasswordBox(store: Store, button: String, modifier: Modifier = Modifier, onOk: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun submit() {
        val wait = store.lockedOutMs()
        error = when {
            wait > 0 -> "Too many wrong tries. Wait ${wait / 1000 + 1} seconds."
            store.checkPassword(pw) -> { pw = ""; onOk(); null }
            else -> "Wrong password"
        }
    }
    Column(modifier) {
        OutlinedTextField(pw, { pw = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Master password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), isError = error != null, supportingText = error?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() }))
        Spacer(Modifier.height(8.dp))
        Button({ submit() }, enabled = pw.isNotEmpty()) { Text(button) }
    }
}
