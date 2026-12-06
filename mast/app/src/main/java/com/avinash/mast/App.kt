package com.avinash.mast

import android.content.Context
import android.os.Bundle
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import kotlinx.coroutines.*

/** Everything on screen. Compose state, written on the main thread. */
class MastState(val app: Context, private val scope: CoroutineScope) {
    val session = ModemSession(app)
    val api = ModemApi(session)
    val cellRepo = CellRepo(app)
    val guard = ChangeGuard(app, api, cellRepo)
    val sweeper = SweepEngine(app, api, guard, cellRepo)

    var radio by mutableStateOf(Radio())
    var cells by mutableStateOf<List<CellRow>>(emptyList())
    val serving get() = cells.firstOrNull { it.serving }
    var rsrpHistory by mutableStateOf<List<Int>>(emptyList())
    var seenBands by mutableStateOf<Map<Int, Long>>(emptyMap())     // band -> last time seen in the cell list
    var mask by mutableStateOf<Mask?>(null)
    var lock by mutableStateOf<Lock?>(null)
    var baseline by mutableStateOf<Set<Int>>(guard.baseline()?.bands ?: emptySet())
    var linkError by mutableStateOf<String?>(null)

    // apply transaction
    var applying by mutableStateOf<Change?>(null)
    var step by mutableStateOf(Step.Write)
    var toast by mutableStateOf<Pair<String, Boolean>?>(null)   // message, ok

    // quick test on the Live screen
    var testing by mutableStateOf(false)
    var trace by mutableStateOf<List<Float>>(emptyList())
    var testPhase by mutableStateOf("")
    var lastTest by mutableStateOf<SpeedTest.Result?>(null)

    // sweep
    var sweepRows by mutableStateOf<List<SweepRow>>(emptyList())
    var sweeping by mutableStateOf(false)
    var sweepResult by mutableStateOf<Pair<SweepRow?, String>?>(null)
    var placesVersion by mutableStateOf(0)

    val busy get() = applying != null || sweeping || testing
    val pinned get() = mask != null && baseline.isNotEmpty() && mask!!.bands != baseline
    val stateLabel get() = when { lock != null -> "LOCKED ${lock!!.earfcn}/${lock!!.pci}"; pinned -> if (mask!!.bands.size == 1) "PINNED B${mask!!.bands.first()}" else "${mask!!.bands.size} BANDS"; else -> "AUTO" }

    fun start() = scope.launch {
        val base = guard.ensureBaseline()
        if (base == null) { linkError = if (session.link.value == Link.NoRoot) "Root access needed: allow Mast in Magisk." else "The modem didn't answer."; return@launch }
        baseline = base.bands; linkError = null
        refreshModem()
    }

    suspend fun refreshModem() { mask = api.readMask(); lock = api.readLock().getOrNull() }

    private var noServiceSince = 0L
    /** Every 2 s while the app is in front. */
    suspend fun tick() {
        val c = withContext(Dispatchers.IO) { cellRepo.cells() }
        radio = withContext(Dispatchers.IO) { cellRepo.radio() }
        cells = c
        val now = System.currentTimeMillis()
        seenBands = seenBands + c.filter { it.band > 0 }.associate { it.band to now }
        c.firstOrNull { it.serving }?.rsrp?.let { rsrpHistory = (rsrpHistory + it).takeLast(60) }
        // Watchdog: pinned or locked and no service for a minute -> let go.
        if (!busy && (lock != null || pinned) && radio.sim && !radio.inService) {
            if (noServiceSince == 0L) noServiceSince = now
            else if (now - noServiceSince > 60_000) { noServiceSince = 0; restoreAll("No service for a minute, so Mast restored auto.") }
        } else noServiceSince = 0
    }

    fun apply(change: Change) {
        if (busy) return
        applying = change; step = Step.Write
        scope.launch {
            val r = guard.apply(change) { s -> scope.launch { step = s } }
            refreshModem()
            applying = null
            toast = when (r) { is ApplyResult.Ok -> (r.note.ifEmpty { "${change.label}: working" }) to true; is ApplyResult.Reverted -> r.why to false; is ApplyResult.Refused -> r.why to false }
        }
    }

    fun restoreAll(msg: String = "Restored: all bands, no lock") {
        if (applying != null) return
        applying = Change.Unlock; step = Step.Write
        scope.launch { val ok = guard.restoreAll(); refreshModem(); applying = null; toast = (if (ok) msg else "Restore failed. Try again.") to ok }
    }

    fun test() {
        if (busy) return
        testing = true; trace = emptyList(); testPhase = "Connecting"
        scope.launch {
            val r = withContext(Dispatchers.IO) { SpeedTest.run(app, { p, m -> scope.launch { testPhase = p; if (p != "Ping") trace = (trace + m.toFloat()).takeLast(120) } }, 8000, 5000, 6) }
            lastTest = r; testing = false; testPhase = ""
            if (r.downMbps < 0) toast = (r.error ?: "Test failed") to false
        }
    }

    fun candidates(deep: Boolean): List<Int> {
        val recent = seenBands.filter { System.currentTimeMillis() - it.value < 120_000 }.keys
        val common = setOf(1, 3, 5, 8, 40, 41)            // bands Indian carriers use
        return (if (deep) baseline else (recent + common) intersect baseline).sortedByDescending { b -> cells.filter { it.band == b }.maxOfOrNull { it.rsrp ?: -200 } ?: -200 }
    }

    fun sweep(bands: List<Int>) {
        if (busy) return
        sweeping = true; sweepResult = null
        scope.launch {
            val r = sweeper.run(bands) { rows -> scope.launch { sweepRows = rows } }
            refreshModem(); sweeping = false; sweepResult = r; placesVersion++
        }
    }
}

class MainActivity : ComponentActivity() {
    private val scope = MainScope()
    private lateinit var state: MastState
    private var poll: Job? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        state = MastState(applicationContext, scope)
        requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.READ_PHONE_STATE), 1)
        state.start()
        setContent { MastTheme { MastApp(state) } }
    }
    override fun onResume() { super.onResume(); poll = scope.launch { while (isActive) { state.tick(); delay(2000) } } }
    override fun onPause() { super.onPause(); poll?.cancel() }
    override fun onDestroy() { super.onDestroy(); if (!state.busy) runBlocking { state.session.close() }; scope.cancel() }
}

/** Quick Settings tile: restore everything without opening the app. */
class RestoreTile : TileService() {
    override fun onClick() {
        val apk = applicationInfo.sourceDir
        Thread {
            val r = Root.sh("start atcid-daemon-u; CLASSPATH=$apk app_process / com.avinash.mast.MastHelper restore; stop atcid-daemon-u", 40)
            android.os.Handler(mainLooper).post { Toast.makeText(this, if (r.contains("OK restored")) "Mast: all bands, no lock" else "Mast: restore failed", Toast.LENGTH_SHORT).show() }
        }.start()
    }
}
