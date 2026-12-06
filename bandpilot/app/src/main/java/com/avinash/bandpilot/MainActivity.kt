package com.avinash.bandpilot

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.*

/** Everything the screens show, in one place. Plain Compose state; written on the main thread. */
class SignalState(private val app: Context) {
    var cell by mutableStateOf(Cell())
    var testing by mutableStateOf(false)
    var phase by mutableStateOf("")
    var live by mutableStateOf(0.0)             // Mbps while testing
    var last by mutableStateOf<SpeedTest.Result?>(null)
    var lastShownAt by mutableStateOf(0L)
    var offLte by mutableStateOf(Store.disabled(app, "LTE").toSet())
    var offNr by mutableStateOf(Store.disabled(app, "NR").toSet())
    var appliedLte by mutableStateOf(Store.applied(app, "LTE").toSet())
    var appliedNr by mutableStateOf(Store.applied(app, "NR").toSet())
    var historyVersion by mutableStateOf(0)
    var dataBytes by mutableStateOf(Store.dataThisMonth(app))
    var flow by mutableStateOf<Flow>(Flow.None)
    var profiles by mutableStateOf(allProfiles())
    private var previous: Pair<Set<Int>, Set<Int>>? = null
    private var before: Double = -1.0

    sealed class Flow {
        object None : Flow()
        object Preflight : Flow()
        object Applying : Flow()
        data class Settling(val left: Int) : Flow()
        object Testing : Flow()
        data class Result(val label: String, val now: Double, val was: Double, val band: String) : Flow()
        data class Failed(val why: String) : Flow()
    }

    val lteBands get() = Store.known(app, "LTE", intArrayOf(1, 3, 5, 8, 28, 40, 41)).toList()
    val nrBands get() = Store.known(app, "NR", intArrayOf(1, 3, 5, 8, 28, 40, 78)).toList()
    val pendingChanges get() = (offLte - appliedLte).size + (appliedLte - offLte).size + (offNr - appliedNr).size + (appliedNr - offNr).size

    fun setOff(tab: String, s: Set<Int>) { if (tab == "LTE") offLte = s else offNr = s; Store.setDisabled(app, tab, java.util.TreeSet(s)) }

    fun profileLabel(l: Set<Int> = offLte, n: Set<Int> = offNr): String {
        profiles.entries.firstOrNull { it.value == l to n }?.let { return it.key }
        if (l.isEmpty() && n.isEmpty()) return "All on"
        return "Off: " + (l.map { "B$it" } + n.map { "n$it" }).joinToString(", ")
    }

    // ---- profiles: built-ins plus your own
    private fun ints(x: String): Set<Int> = x.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    private fun parse(v: String): Pair<Set<Int>, Set<Int>> { val p = v.split("|"); return ints(p.getOrElse(0) { "" }) to ints(p.getOrElse(1) { "" }) }
    fun allProfiles(): Map<String, Pair<Set<Int>, Set<Int>>> = linkedMapOf<String, Pair<Set<Int>, Set<Int>>>(
        "All on" to (emptySet<Int>() to emptySet<Int>()),
        "Fast" to (setOf(5, 8, 28) to emptySet<Int>()),          // capacity bands only (B1/B3/B40/B41), B8 stays (locked)
        "Coverage" to (setOf(1, 3, 40, 41) to emptySet<Int>()),  // low bands for weak-signal places
        "No B1" to (setOf(1) to emptySet<Int>()),
    ).also { m -> Store.profiles(app).forEach { (k, v) -> m[k] = parse(v) } }
    fun saveProfile(name: String) { Store.saveProfile(app, name, offLte.joinToString(",") + "|" + offNr.joinToString(",")); profiles = allProfiles() }
    fun deleteProfile(name: String) { Store.saveProfile(app, name, null); profiles = allProfiles() }
    fun choose(p: Pair<Set<Int>, Set<Int>>) { setOff("LTE", p.first - 8); setOff("NR", p.second) }

    // ---- speed test
    fun runTest(scope: CoroutineScope, label: String? = null, onDone: (SpeedTest.Result, Cell) -> Unit = { _, _ -> }) {
        if (testing) return
        testing = true; live = 0.0; phase = "Connecting"
        scope.launch {
            val r = withContext(Dispatchers.IO) { SpeedTest.run(app) { p, mbps -> scope.launch { phase = p; live = mbps } } }
            val c = withContext(Dispatchers.IO) { Cell.read(app) }
            testing = false; phase = ""; cell = c
            if (r.bytes > 0) { Store.addData(app, r.bytes); dataBytes = Store.dataThisMonth(app) }
            if (r.downMbps >= 0 && r.error == null) { last = r; lastShownAt = System.currentTimeMillis(); Store.addResult(app, c, r, label ?: profileLabel()); historyVersion++ }
            else last = r
            onDone(r, c)
        }
    }

    // ---- applying bands through Motorola's menu
    fun startApply(ctx: Context) {
        if (!Assist.canToggle(ctx)) { flow = Flow.Failed("One-time setup needed from a computer:\nadb shell pm grant com.avinash.bandpilot android.permission.WRITE_SECURE_SETTINGS"); return }
        previous = appliedLte to appliedNr
        before = Store.history(app).firstOrNull()?.optDouble("down", -1.0) ?: -1.0
        flow = Flow.Applying
        BandAssistant.queue(ctx, java.util.TreeSet(offLte), java.util.TreeSet(offNr))
        Assist.set(ctx, true)
        CoroutineScope(Dispatchers.Main).launch {
            delay(600)
            val dial = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName("com.google.android.dialer", "com.google.android.dialer.extensions.GoogleDialtactsActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            try { ctx.startActivity(dial) } catch (e: Exception) { Assist.set(ctx, false); flow = Flow.Failed("Couldn't open the dialler.") }
            delay(150_000)                                 // safety net
            if (flow == Flow.Applying) { Assist.set(ctx, false); flow = Flow.Failed("The switch took too long and was stopped.\nCheck your bands, or tap All bands on.") }
        }
    }

    fun cancelApply(ctx: Context) { Assist.set(ctx, false); Store.put(app, "job", ""); flow = Flow.None }

    /** Called when the app comes back after the assistant ran. */
    fun onReturn(scope: CoroutineScope) {
        val done = Store.get(app, "applied"); if (done.isEmpty()) return
        Store.put(app, "applied", "")
        if (!done.startsWith("ok")) {
            flow = Flow.Failed(when (done) {
                "cancelled", "interrupted" -> "Stopped before anything was saved.\nYour bands are unchanged."
                "cancelled-partial", "interrupted-partial" -> "Stopped part-way: some bands were already saved.\nTry again, or tap All bands on to reset."
                else -> "Couldn't finish ($done).\nTry again, or tap All bands on to reset."
            }); return
        }
        Store.setApplied(app, "LTE", java.util.TreeSet(offLte)); Store.setApplied(app, "NR", java.util.TreeSet(offNr))
        appliedLte = offLte; appliedNr = offNr
        val label = profileLabel()
        scope.launch {
            if (done == "ok") for (s in 12 downTo 1) { flow = Flow.Settling(s); delay(1000) }
            flow = Flow.Testing
            runTest(scope, label) { r, c -> flow = if (r.error == null && r.downMbps >= 0) Flow.Result(label, r.downMbps, before, c.bandName()) else Flow.Failed("Test failed: mobile data dropped.") }
        }
    }

    fun undo(ctx: Context) { previous?.let { (l, n) -> setOff("LTE", l); setOff("NR", n); startApply(ctx) } ?: run { flow = Flow.None } }
}

class MainActivity : ComponentActivity() {
    private lateinit var state: SignalState
    private val scope = MainScope()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        state = SignalState(applicationContext)
        requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.READ_PHONE_STATE), 1)
        setContent { SignalTheme { SignalApp(state, scope) } }
    }
    // 5G NSA is only attached while data flows, so follow the phone's own 5G indicator live.
    private val displayCb = object : android.telephony.TelephonyCallback(), android.telephony.TelephonyCallback.DisplayInfoListener {
        override fun onDisplayInfoChanged(d: android.telephony.TelephonyDisplayInfo) {
            val o = d.overrideNetworkType
            Cell.live5g = o == android.telephony.TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA || o == android.telephony.TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED
            scope.launch { state.cell = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Cell.read(applicationContext) } }
        }
    }
    override fun onResume() {
        super.onResume(); state.onReturn(scope)
        try { Cell.data(this).registerTelephonyCallback(mainExecutor, displayCb) } catch (_: Exception) { }
    }
    override fun onPause() { super.onPause(); try { Cell.data(this).unregisterTelephonyCallback(displayCb) } catch (_: Exception) { } }
    override fun onDestroy() { super.onDestroy(); scope.cancel() }
}

fun android.view.View.tick() = performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
fun android.view.View.confirm() = performHapticFeedback(HapticFeedbackConstants.CONFIRM)
fun android.view.View.reject() = performHapticFeedback(HapticFeedbackConstants.REJECT)

/** "850 kbps" below 1 Mbps (switching back at 0.8), otherwise Mbps. */
fun speedParts(mbps: Double): Pair<String, String> = when {
    mbps < 0 -> "—" to ""
    mbps < 1 -> String.format(java.util.Locale.US, "%.0f", mbps * 1000) to "kbps"
    mbps < 10 -> String.format(java.util.Locale.US, "%.1f", mbps) to "Mbps"
    else -> String.format(java.util.Locale.US, "%.0f", mbps) to "Mbps"
}
fun speedText(mbps: Double) = speedParts(mbps).let { "${it.first} ${it.second}".trim() }
fun bytesText(b: Long) = if (b < 1_000_000_000) String.format(java.util.Locale.US, "%.0f MB", b / 1e6) else String.format(java.util.Locale.US, "%.2f GB", b / 1e9)
