package com.family.guard.ui

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.family.guard.core.*
import com.family.guard.core.Owner
import com.family.guard.service.AdminReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        setContent { GuardTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { App(Store(this)) } } }
    }
}

private enum class Screen { STATUS, UNLOCK, PARENT }

@Composable
private fun App(store: Store) {
    var setup by remember { mutableStateOf(!store.setupDone) }
    var screen by remember { mutableStateOf(Screen.STATUS) }
    when {
        setup -> Settings(store, firstRun = true, onDone = { store.setupDone = true; Sync.schedule(store.ctx()); setup = false })
        screen == Screen.PARENT -> { BackHandler { store.parentUntil = 0; screen = Screen.STATUS }; Settings(store, firstRun = false, onDone = { store.parentUntil = 0; screen = Screen.STATUS }) }
        screen == Screen.UNLOCK -> { BackHandler { screen = Screen.STATUS }
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp), verticalArrangement = Arrangement.Center) {
                Text("Parent settings", style = MaterialTheme.typography.headlineSmall); Spacer(Modifier.height(16.dp))
                PasswordBox(store, "Open", Modifier.fillMaxWidth()) { store.parentUntil = System.currentTimeMillis() + 90_000; screen = Screen.PARENT }
                TextButton({ screen = Screen.STATUS }) { Text("Cancel") }
            } }
        else -> Status(store) { screen = Screen.UNLOCK }
    }
}

// Store keeps only the application context; expose it for scheduling.
private lateinit var appCtx: Context
private fun Store.ctx(): Context = appCtx

/** Re-reads system state (accessibility on? admin on?) whenever the screen comes back to the front, and once a second. */
@Composable
private fun rememberTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) { val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }; owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) } }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    return tick
}

@Composable
private fun Status(store: Store, openParent: () -> Unit) {
    val ctx = LocalContext.current; appCtx = ctx.applicationContext
    val tick = rememberTick()
    val now = remember(tick) { System.currentTimeMillis() }
    val policy = remember(tick) { store.policy() }
    val blocking = Rules.blockingNow(policy, now)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Family Guard", style = MaterialTheme.typography.headlineMedium)
        if (store.masterOff) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
            Text("Emergency off is on: nothing is blocked. Turn it back in Parent settings.", Modifier.padding(16.dp)) }
        Card(colors = CardDefaults.cardColors(containerColor = if (blocking) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (blocking) Icons.Filled.Shield else Icons.Filled.LockOpen, null, Modifier.size(36.dp))
                Column(Modifier.padding(start = 16.dp)) {
                    Text(if (blocking) "Blocking now" else "Not blocking now", style = MaterialTheme.typography.titleLarge)
                    Text(Rules.describe(policy, now), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Panel("This phone") {
            Check(blockingOn(ctx), "Blocking service is on", "Blocking service is OFF: nothing is blocked")
            Check(uninstallLockOn(ctx), "Uninstall lock is on", "Uninstall lock is OFF: anyone can remove this app")
            Check(remember(tick) { Owner.isOwner(ctx) }, "Tamper-proof: Android blocks uninstall", "Not tamper-proof: can still be removed through Settings")
            if (!store.clockTrusted) Check(false, "", "Automatic time is off: schedule treated as blocked")
            Line("${policy.apps.size} apps on the block list")
            if (store.controlUrl.isNotBlank()) {
                Line(when {
                    store.remoteAt == 0L -> "Control page: not read yet"
                    else -> "Control page read ${ago(now - store.remoteAt)}" + (if (store.deviceName.isNotBlank()) " · device “${store.deviceName}”" + (if (store.remoteMatchedDevice) "" else " (no section; using the page's top)") else "")
                })
                store.remoteError?.let { Text("Last check failed: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            } else Line("No control page: using this phone's own schedule")
            if (store.reportRepo.isNotBlank()) { Line(if (store.reportAt == 0L) "Check-in: not sent yet" else "Checked in ${ago(now - store.reportAt)}")
                store.reportError?.let { Text("Last check-in failed: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
        }
        OutlinedButton(openParent, Modifier.fillMaxWidth()) { Icon(Icons.Filled.Lock, null); Spacer(Modifier.width(8.dp)); Text("Parent settings") }
        Text("Family Guard only checks which app is open. It does not read messages or send anything about this phone anywhere.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun ago(ms: Long) = when { ms < 90_000 -> "just now"; ms < 3600_000 -> "${ms / 60_000} min ago"; else -> "${ms / 3600_000} h ago" }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Settings(store: Store, firstRun: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current; appCtx = ctx.applicationContext
    val scope = rememberCoroutineScope()
    val tick = rememberTick()
    // Keep the guard's own settings pages open to the parent while this screen is in use.
    // The guard steps aside only while this screen is open, and for 90 seconds after you leave it for a system page.
    LaunchedEffect(tick) { if (!firstRun) store.parentUntil = System.currentTimeMillis() + 90_000 }

    var hasPw by remember { mutableStateOf(store.hasPassword) }
    var pw1 by remember { mutableStateOf("") }; var pw2 by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf(store.apps) }
    var mode by remember { mutableStateOf(store.localMode) }
    var start by remember { mutableIntStateOf(store.startMin) }; var end by remember { mutableIntStateOf(store.endMin) }
    var device by remember { mutableStateOf(store.deviceName) }
    var url by remember { mutableStateOf(store.controlUrl) }
    var syncMsg by remember { mutableStateOf<String?>(null) }
    var repRepo by remember { mutableStateOf(store.reportRepo) }; var repToken by remember { mutableStateOf(store.reportToken) }
    var repMsg by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<String?>(null) }
    val installed = remember { Rules.KNOWN_APPS.keys.filter { runCatching { ctx.packageManager.getApplicationInfo(it, 0) }.isSuccess }.toSet() }
    val accOn = remember(tick) { blockingOn(ctx) }; val adminOn = remember(tick) { uninstallLockOn(ctx) }; val battOk = remember(tick) { batteryFree(ctx) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(if (firstRun) "Set up Family Guard" else "Parent settings", style = MaterialTheme.typography.headlineMedium)
        if (firstRun) Text("Do this together with the person who uses this phone. It takes about two minutes.", color = MaterialTheme.colorScheme.onSurfaceVariant)

        Panel(if (hasPw) "Master password" else "1. Create the master password") {
            if (hasPw && firstRun) Check(true, "Password saved", "")
            else {
                if (hasPw) Line("Type a new one to change it.")
                OutlinedTextField(pw1, { pw1 = it }, Modifier.fillMaxWidth(), label = { Text(if (hasPw) "New password" else "Password (6 or more)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                OutlinedTextField(pw2, { pw2 = it }, Modifier.fillMaxWidth(), label = { Text("Again") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), isError = pw2.isNotEmpty() && pw1 != pw2)
                Button({ store.setPassword(pw1); hasPw = true; pw1 = ""; pw2 = "" }, enabled = pw1.length >= 6 && pw1 == pw2) { Text("Save password") }
                Line("Stored only on this phone and works without internet. It overrides everything: pause, change settings, switch off, uninstall. Keep it safe: there is no reset.")
            }
        }

        Panel((if (firstRun) "2. " else "") + "Apps to block") {
            Line("Phone, SMS and WhatsApp are never blocked.")
            Rules.KNOWN_APPS.entries.sortedByDescending { it.key in installed }.forEach { (pkg, name) ->
                Row(Modifier.fillMaxWidth().clickable { apps = if (pkg in apps) apps - pkg else apps + pkg; store.apps = apps }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(pkg in apps, { on -> apps = if (on) apps + pkg else apps - pkg; store.apps = apps })
                    Text(name, Modifier.weight(1f)); if (pkg in installed) Text("installed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Panel((if (firstRun) "3. " else "") + "When") {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(Mode.SCHEDULE to "Schedule", Mode.BLOCK to "Always", Mode.ALLOW to "Never").forEachIndexed { i, (m, l) ->
                    SegmentedButton(mode == m, { mode = m; store.localMode = m }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ picking = "start" }, enabled = mode == Mode.SCHEDULE) { Text("From ${Rules.fmt(start)}") }
                OutlinedButton({ picking = "end" }, enabled = mode == Mode.SCHEDULE) { Text("To ${Rules.fmt(end)}") }
            }
            Line("Used when there is no control page, or before it has been read.")
        }

        Panel((if (firstRun) "4. " else "") + "One-time codes") {
            var secret by remember { mutableStateOf(store.otpSecret) }
            var minutes by remember { mutableIntStateOf(store.otpMinutes) }
            var show by remember { mutableStateOf(false) }
            Line("When someone needs a blocked app, you read them a 6-digit code from your authenticator app. They type it on the blocked screen and it unlocks for a while. No internet needed; each code works once.")
            if (secret.isBlank()) {
                var phrase by remember { mutableStateOf("") }
                var working by remember { mutableStateOf(false) }
                Text("One key for all your family's phones", style = MaterialTheme.typography.titleSmall)
                Line("Type the same family key phrase on every phone. They all get the same key, so you scan the QR once and one authenticator entry works everywhere.")
                OutlinedTextField(phrase, { phrase = it }, Modifier.fillMaxWidth(), label = { Text("Family key phrase (${Totp.MIN_PHRASE}+ characters)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), supportingText = { Text("Several words work best. Don't reuse the master password.") })
                Button({ working = true; scope.launch {
                    val key = withContext(Dispatchers.Default) { Totp.secretFromPhrase(phrase) }
                    store.setOtpSecret(key); secret = key; show = true; working = false; phrase = "" } },
                    enabled = phrase.trim().length >= Totp.MIN_PHRASE && !working) { Text(if (working) "Making key…" else "Use this phrase") }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("Or a separate key for this phone only", style = MaterialTheme.typography.titleSmall)
                Line("A code then works on this phone alone; you'll have one authenticator entry per phone.")
                OutlinedButton({ secret = store.newOtpSecret(); show = true }) { Text("Make a key for this phone") }
            }
            else {
                Check(true, "Codes are set up", "")
                Text("A code unlocks for", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(15, 30, 60, 120).forEachIndexed { i, m -> SegmentedButton(minutes == m, { minutes = m; store.otpMinutes = m }, SegmentedButtonDefaults.itemShape(i, 4)) { Text(if (m < 60) "$m min" else "${m / 60} h") } }
                }
                if (show) {
                    Line("On YOUR phone: open Google Authenticator (or any authenticator app) → add → scan this code. If you already scanned it from another phone with the same family phrase, skip this: it's the same key. Anyone who scans it can make codes.")
                    Box(Modifier.fillMaxWidth(), Alignment.Center) { QrCode(Totp.uri(secret, "family"), 220.dp) }
                    Line("Can't scan? Type this key into the authenticator (time-based):")
                    Text(secret.chunked(4).joinToString(" "), style = MaterialTheme.typography.bodyLarge, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    Button({ show = false }) { Text("I've added it. Hide.") }
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ show = true }) { Text("Show QR again") }
                    TextButton({ store.clearOtp(); secret = "" }) { Text("Change key / turn off") }
                }
            }
        }

        Panel((if (firstRun) "5. " else "") + "Remote control (optional)") {
            Line("A page you host (for example on GitHub Pages) decides Block / Allow / Schedule for this phone.")
            OutlinedTextField(device, { device = ControlPage.cleanName(it); store.deviceName = device }, Modifier.fillMaxWidth(), label = { Text("This phone's device name") }, placeholder = { Text("riya") }, singleLine = true)
            OutlinedTextField(url, { url = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Control page address") }, placeholder = { Text("https://you.github.io/family/control.txt") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ store.controlUrl = url; if (url.isBlank()) syncMsg = "Remote control off." else { syncMsg = "Checking…"; scope.launch {
                    val err = withContext(Dispatchers.IO) { Sync.now(ctx) }
                    syncMsg = err?.let { "✗ $it" } ?: ("✓ Page says: " + Rules.describe(store.policy(), System.currentTimeMillis()) + (if (device.isNotBlank() && !store.remoteMatchedDevice) "  (no “DEVICE: $device” section, using the top of the page)" else "")) } } }) { Text("Save and test") }
            }
            syncMsg?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }

        Panel((if (firstRun) "6. " else "") + "Check-in (optional)") {
            Line("Lets your control panel show that this phone is set up and still protected. It sends the device name and the guard's status only, never which apps were opened.")
            OutlinedTextField(repRepo, { repRepo = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Check-in repository") }, placeholder = { Text("you/family-status") }, singleLine = true)
            OutlinedTextField(repToken, { repToken = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Check-in token (Issues only)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Button({ store.reportRepo = repRepo; store.reportToken = repToken
                if (repRepo.isBlank()) repMsg = "Check-in off." else { repMsg = "Sending…"; scope.launch {
                    val err = withContext(Dispatchers.IO) { Report.send(ctx, blockingOn(ctx), uninstallLockOn(ctx)) }
                    repMsg = err?.let { "✗ $it" } ?: "✓ Checked in as “${Report.deviceName(store)}”" } } }) { Text("Save and test") }
            repMsg?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }

        Panel((if (firstRun) "7. " else "") + "Turn on blocking") {
            Check(accOn, "Blocking service is on", "Off: nothing is blocked yet")
            if (!accOn) {
                Line("Open Accessibility → Installed apps → Family Guard → turn on.")
                Line("If the switch is greyed out (“Restricted setting”): open App info for Family Guard, tap ⋮ at the top right, choose “Allow restricted settings”, then come back.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Accessibility") }
                    OutlinedButton({ ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }) { Text("App info") }
                }
            }
        }

        Panel((if (firstRun) "8. " else "") + "Lock uninstall") {
            Check(adminOn, "Uninstall lock is on", "Off: the app can be removed like any other")
            if (!adminOn) Button({ ctx.startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, AdminReceiver.component(ctx))
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Stops Family Guard from being uninstalled without the master password. It uses no other admin powers.")) }) { Text("Turn on") }
            else if (!firstRun) OutlinedButton({ ctx.getSystemService(DevicePolicyManager::class.java).removeActiveAdmin(AdminReceiver.component(ctx)) }) { Text("Turn off (to uninstall)") }
            if (!firstRun && !adminOn) Line("You can now uninstall Family Guard from the phone's settings within 5 minutes.")
        }

        Panel((if (firstRun) "9. " else "") + "Keep it running") {
            Check(battOk, "Battery saving won't stop it", "The phone may stop it to save battery")
            if (!battOk) Button({ runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) } }) { Text("Allow") }
        }

        val owner = remember(tick) { Owner.isOwner(ctx) }
        LaunchedEffect(owner) { if (owner) Owner.protect(ctx, store.blockReset) }   // the adb command may run after the service started
        Panel((if (firstRun) "6b. " else "") + "Tamper-proof lock" + if (owner) " ✓" else "") {
            if (owner) {
                Check(true, "Device Owner: this app cannot be uninstalled", "")
                Line("Safe mode is blocked too. Only “Remove Family Guard” below (master password) can take it off.")
                var reset by remember { mutableStateOf(store.blockReset) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Also block factory reset", style = MaterialTheme.typography.bodyLarge); Line("Strongest. Leave off if you are unsure.") }
                    Switch(reset, { reset = it; store.blockReset = it; Owner.protect(ctx, it) })
                }
            } else {
                Line("The in-app lock can be bypassed in Settings or safe mode. The only true block is Android's Device Owner, set once from a computer on a freshly reset phone. The app stays fully visible.")
                Text("Steps:", style = MaterialTheme.typography.titleSmall)
                Line("1. Factory reset the phone. During setup, DO NOT add a Google account yet.")
                Line("2. Enable Developer options → USB debugging. Install this APK.")
                Line("3. On a computer with ADB, connect the phone and run:")
                Text("adb shell dpm set-device-owner com.family.guard/.service.AdminReceiver",
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(10.dp),
                    style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                TextButton({ val cm = ctx.getSystemService(android.content.ClipboardManager::class.java); cm.setPrimaryClip(android.content.ClipData.newPlainText("cmd", "adb shell dpm set-device-owner com.family.guard/.service.AdminReceiver")) }) { Text("Copy command") }
                Line("4. Reopen Family Guard — this will show a green tick. Now add your Google account.")
            }
        }

        if (!firstRun) Panel("Protect the guard") {
            var lock by remember { mutableStateOf(store.lockSettings) }
            var showDiag by remember { mutableStateOf(false) }
            Line("Family Guard asks for the master password on the settings pages that could switch it off or uninstall it. This steps aside while you are in Parent settings, and for 90 seconds after.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lock the whole Settings app", style = MaterialTheme.typography.bodyLarge)
                    Line("Strongest: every Settings screen needs the master password first. Use this if the normal guard doesn't trigger on this phone. Wi-Fi, Bluetooth and brightness still work from the pull-down panel.")
                }
                Switch(lock, { lock = it; store.lockSettings = it })
            }
            val seenAt = remember(tick) { store.serviceSeenAt }
            Line("Blocking service last active: " + if (seenAt == 0L) "never (it is not running)" else ago(System.currentTimeMillis() - seenAt))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ showDiag = !showDiag }) { Text(if (showDiag) "Hide guard log" else "Show guard log") }
                if (showDiag) TextButton({ ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                    "Family Guard guard log (${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE})\n" + store.diagLines().joinToString("\n")), "Share guard log")) }) { Text("Share") }
            }
            if (showDiag) { val lines = remember(tick) { store.diagLines() }
                if (lines.isEmpty()) Line("Nothing yet. Leave this screen, wait 2 minutes, open the phone's Settings → Device admin apps → Family Guard, then come back.")
                else Text(lines.joinToString("\n"), style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) }
        }

        if (!firstRun) Panel("Emergency off") {
            var off by remember { mutableStateOf(store.masterOff) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Switch all blocking off", style = MaterialTheme.typography.bodyLarge)
                    Line("Works without internet and wins over the control page. Stays off until you switch it back.")
                }
                Switch(off, { off = it; store.masterOff = it })
            }
        }

        if (!firstRun) Panel("Pause") {
            val paused = remember(tick) { store.pauseUntil > System.currentTimeMillis() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 60).forEach { m -> OutlinedButton({ store.pauseUntil = System.currentTimeMillis() + m * 60_000L }) { Text("$m min") } }
                if (paused) TextButton({ store.pauseUntil = 0 }) { Text("Resume now") }
            }
        }

        if (!firstRun) Panel("Remove Family Guard") {
            var confirm by remember { mutableStateOf(false) }
            Line("Takes it off this phone completely: blocking stops, the uninstall lock is released, and Android asks to uninstall the app.")
            OutlinedButton({ confirm = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove from this phone") }
            if (confirm) AlertDialog({ confirm = false }, title = { Text("Remove Family Guard?") },
                text = { Text("Blocking stops now. Next, Android will ask you to confirm the uninstall. All settings on this phone are deleted with the app.") },
                confirmButton = { TextButton({
                    confirm = false
                    store.masterOff = true                                           // stop blocking immediately
                    store.parentUntil = System.currentTimeMillis() + 10 * 60_000     // let the uninstall screens through
                    Owner.release(ctx)                                               // drop Device Owner + unblock uninstall/safe-boot
                    runCatching { ctx.getSystemService(DevicePolicyManager::class.java).removeActiveAdmin(AdminReceiver.component(ctx)) }
                    scope.launch { delay(900)                                        // give Android a moment to release the admin lock
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
        }

        Button(onDone, Modifier.fillMaxWidth().height(52.dp), enabled = hasPw && (!firstRun || (accOn && adminOn))) { Text(if (firstRun) (if (!hasPw) "Create a password first" else if (!accOn) "Turn on blocking to finish" else if (!adminOn) "Turn on the uninstall lock to finish" else "Finish") else "Done") }
        Spacer(Modifier.height(24.dp))
    }

    picking?.let { which ->
        val init = if (which == "start") start else end
        val st = rememberTimePickerState(init / 60, init % 60)
        AlertDialog({ picking = null }, text = { TimePicker(st) },
            confirmButton = { TextButton({ val m = st.hour * 60 + st.minute; if (which == "start") { start = m; store.startMin = m } else { end = m; store.endMin = m }; picking = null }) { Text("OK") } },
            dismissButton = { TextButton({ picking = null }) { Text("Cancel") } })
    }
}

@Composable private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); content() } }
@Composable private fun Line(t: String) = Text(t, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
@Composable private fun Check(ok: Boolean, yes: String, no: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(24.dp).clip(CircleShape).background(if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error), Alignment.Center) {
        Icon(if (ok) Icons.Filled.Check else Icons.Filled.Close, null, Modifier.size(16.dp), tint = if (ok) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onError) }
    Text(if (ok) yes else no, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyLarge)
}

/** QR code drawn on the phone itself (dark squares on white, with a quiet border so cameras read it in dark mode too). */
@Composable
private fun QrCode(text: String, size: androidx.compose.ui.unit.Dp) {
    val matrix = remember(text) { com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0, mapOf(com.google.zxing.EncodeHintType.MARGIN to 2)) }
    androidx.compose.foundation.Canvas(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White)) {
        val cell = this.size.width / matrix.width
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) if (matrix.get(x, y))
            drawRect(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.geometry.Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell + 0.5f, cell + 0.5f))
    }
}
