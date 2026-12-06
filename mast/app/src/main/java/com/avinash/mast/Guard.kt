package com.avinash.mast

import android.content.Context
import kotlinx.coroutines.delay
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

sealed class Change {
    data class Bands(val on: Set<Int>) : Change()
    data class LockCell(val lock: Lock) : Change()
    object Unlock : Change()
    val label get() = when (this) {
        is Bands -> if (on.size == 1) "Pin B${on.first()}" else "Bands " + on.sorted().joinToString(" ") { "B$it" }
        is LockCell -> "Lock ${lock.earfcn}/${lock.pci}"
        Unlock -> "Unlock cell"
    }
}

/** Step of the write → readback → register → validate transaction, for the UI stepper. */
enum class Step { Write, Readback, Register, Validate, Done }

sealed class ApplyResult {
    data class Ok(val note: String = "") : ApplyResult()
    data class Reverted(val why: String) : ApplyResult()
    data class Refused(val why: String) : ApplyResult()
}

/**
 * Every write proves itself or undoes itself (design: Fable).
 * pending marker + helper dead-man → write → read back → wait for the modem to register on the target → HTTP 204 over mobile data.
 */
class ChangeGuard(private val ctx: Context, private val api: ModemApi, private val cells: CellRepo) {
    private val dir = MastHelper.DIR

    fun baseline(): Mask? = Mask.parse(Prefs.get(ctx, "baseline"))

    /** First run: what the modem has now is the tablet's own band set. Write-once. */
    suspend fun ensureBaseline(): Mask? {
        baseline()?.let { installBootScript(); return it }
        val cur = api.readMask() ?: return null
        val sup = api.supported()
        val base = if (sup != null && sup.bands.containsAll(cur.bands)) cur else cur
        Prefs.put(ctx, "baseline", base.toString())
        Root.sh("mkdir -p $dir; [ -f $dir/baseline ] || echo '$base' > $dir/baseline")
        installBootScript()
        return base
    }

    suspend fun apply(change: Change, fast: Boolean = false, confirm: Boolean = true, onStep: (Step) -> Unit): ApplyResult {
        val base = baseline() ?: return ApplyResult.Refused("Modem not read yet")
        val prevMask = api.readMask() ?: return ApplyResult.Refused("Modem didn't answer")
        val prevLock = api.readLock().getOrElse { return ApplyResult.Refused("Modem didn't answer") }
        if (change is Change.Bands) {
            if (change.on.isEmpty()) return ApplyResult.Refused("At least one band must stay on")
            if (!base.bands.containsAll(change.on)) return ApplyResult.Refused("Only the tablet's own bands can be used")
        }
        val safeMask = Mask.parse(Prefs.get(ctx, "confirmed")) ?: prevMask
        val safeLock = if (Prefs.get(ctx, "confirmed") != null) Prefs.get(ctx, "confirmed_lock")?.split("/")?.let { Lock(it[0].toInt(), it[1].toInt()) } else prevLock
        if (Prefs.get(ctx, "confirmed") == null) Prefs.put(ctx, "confirmed", prevMask.toString())
        // what to go back to if this fails or the app dies: the last setting the user confirmed
        val restoreCmds = listOf(
            if (safeLock == null) "AT+EMMCHLCK=0" else "AT+EMMCHLCK=1,7,0,${safeLock.earfcn},${safeLock.pci}",
            "AT+EPBSE=$safeMask",
        )
        Root.sh("mkdir -p $dir; echo '$safeMask' > $dir/pending")
        api.s.send("ARM 180 " + restoreCmds.joinToString(";"))   // well past the longest wait below

        onStep(Step.Write)
        val target = (change as? Change.Bands)?.let { prevMask.with(it.on) }
        val wrote = when (change) {
            is Change.Bands -> api.writeMask(target!!)
            is Change.LockCell -> api.lock(change.lock)
            Change.Unlock -> api.unlock()
        }
        onStep(Step.Readback)
        val readOk = when (change) {
            is Change.Bands -> api.readMask() == target
            is Change.LockCell -> api.readLock().getOrNull() == change.lock
            Change.Unlock -> api.readLock().getOrNull() == null
        }
        if (!wrote || !readOk) return revert(restoreCmds, "The modem didn't accept it")

        val radio = cells.radio()
        if (!radio.sim) { finish(change, prevMask); onStep(Step.Done); return ApplyResult.Ok("Saved. Takes effect once a SIM is in.") }

        onStep(Step.Register)
        // Restart only the cellular radio so the modem searches again with the new setting (Wi-Fi untouched).
        // This modem needs about a minute to register (it looks for the home circle first), so allow 100 s.
        api.radioCycle()
        when (waitFor(change, 75_000)) {
            Reg.Ok -> {}
            Reg.NoLte -> return revert(restoreCmds, "No 4G on it here (only 2G/3G)")
            Reg.Timeout -> return revert(restoreCmds, if (fast) "No service on it here" else "The tablet couldn't get service on it")
        }

        onStep(Step.Validate)
        if (!probe()) { delay(3000); if (!probe()) return revert(restoreCmds, "Connected, but no internet through it") }

        // A sweep's test band is never "confirmed": keep the dead-man armed through its speed test.
        if (confirm) finish(change, prevMask) else api.s.send("ARM 300 " + restoreCmds.joinToString(";"))
        onStep(Step.Done)
        return ApplyResult.Ok()
    }

    private suspend fun finish(change: Change, prevMask: Mask) {
        api.s.send("DISARM")
        Root.sh("rm -f $dir/pending")
        Prefs.put(ctx, "prev_mask", prevMask.toString())
        api.readMask()?.let { Prefs.put(ctx, "confirmed", it.toString()) }
        Prefs.put(ctx, "confirmed_lock", api.readLock().getOrNull()?.let { "${it.earfcn}/${it.pci}" })
    }

    private suspend fun revert(cmds: List<String>, why: String): ApplyResult {
        api.s.send("DISARM")
        cmds.forEach { api.s.at(it) }
        api.radioCycle()
        Root.sh("rm -f $dir/pending")
        return ApplyResult.Reverted("$why. Put back the previous setting.")
    }

    private enum class Reg { Ok, NoLte, Timeout }

    /**
     * Serving LTE cell matches the target and mobile data is up. The radio restart takes ~4 s; if the band has no 4G here
     * the modem falls back to 2G/3G for calls almost at once, so give up after 12 s of that instead of waiting it out.
     */
    private suspend fun waitFor(change: Change, ms: Long): Reg {
        delay(3000)
        val end = System.currentTimeMillis() + ms
        var notLteSince = 0L
        while (System.currentTimeMillis() < end) {
            val r = cells.radio(); val s = cells.cells().firstOrNull { it.serving }
            val match = r.inService && s != null && when (change) {
                is Change.Bands -> s.band in change.on
                is Change.LockCell -> s.earfcn == change.lock.earfcn && (s.pci == change.lock.pci || s.pci < 0)
                Change.Unlock -> true
            }
            if (match && r.dataUp) return Reg.Ok
            val onlyLegacy = r.inService && (s == null || r.tech == "2G" || r.tech == "3G")
            if (onlyLegacy) { if (notLteSince == 0L) notLteSince = System.currentTimeMillis() else if (System.currentTimeMillis() - notLteSince > 12_000) return Reg.NoLte }
            else notLteSince = 0
            delay(1000)
        }
        return Reg.Timeout
    }

    /** HTTP 204 through mobile data only (Wi-Fi stays the default network). */
    suspend fun probe(): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val n = SpeedTest.cellular(ctx, 15_000)
            try {
                val c = n.openConnection(URL("http://connectivitycheck.gstatic.com/generate_204")) as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000; c.instanceFollowRedirects = false
                c.responseCode == 204
            } finally { SpeedTest.release(ctx) }
        }.getOrDefault(false)
    }

    /** Unlock + original bands + radio cycle. Same routine as the tile and the boot script. */
    suspend fun restoreAll(): Boolean {
        val base = baseline() ?: return false
        api.s.send("DISARM")
        val a = api.unlock(); val b = api.writeMask(base)
        api.radioCycle()
        Root.sh("rm -f $dir/pending $dir/pinned")
        Prefs.put(ctx, "confirmed", base.toString()); Prefs.put(ctx, "confirmed_lock", null)
        return a && b
    }

    /** Boot: a cell lock never survives a reboot, and an unconfirmed band change is undone. */
    private fun installBootScript() {
        val s = "\$"
        val script = """#!/system/bin/sh
# Mast: after boot, always release any cell lock; restore bands if a change was never confirmed.
until [ "$s(getprop sys.boot_completed)" = 1 ]; do sleep 5; done; sleep 20
APK=$s(pm path com.avinash.mast | cut -d: -f2)
[ -n "${s}APK" ] || exit 0
if [ -f $dir/airplane ]; then cmd connectivity airplane-mode disable; rm -f $dir/airplane; fi
start atcid-daemon-u
CLASSPATH=${s}APK app_process / com.avinash.mast.MastHelper once AT+EMMCHLCK=0 >> $dir/boot.log 2>&1
if [ -f $dir/pending ]; then CLASSPATH=${s}APK app_process / com.avinash.mast.MastHelper once "AT+EPBSE=$s(cat $dir/pending)" >> $dir/boot.log 2>&1; rm -f $dir/pending; fi
stop atcid-daemon-u
"""
        val f = File(ctx.cacheDir, "mast.sh"); f.writeText(script)
        Root.sh("cp ${f.absolutePath} /data/adb/service.d/mast.sh && chmod 755 /data/adb/service.d/mast.sh")
    }
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("mast", Context.MODE_PRIVATE)
    fun get(c: Context, k: String) = sp(c).getString(k, null)
    fun put(c: Context, k: String, v: String?) = sp(c).edit().putString(k, v).apply()
}
