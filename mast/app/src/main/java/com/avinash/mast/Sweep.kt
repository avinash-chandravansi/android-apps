package com.avinash.mast

import android.content.Context
import kotlinx.coroutines.delay

enum class RowState { Waiting, Switching, Testing, Done, Skipped }

data class SweepRow(
    val label: String, val band: Int?,               // band = null for the control run (current setting)
    val state: RowState = RowState.Waiting, val live: Double = 0.0,
    val down: Double = -1.0, val up: Double = -1.0, val rsrp: Int? = null, val earfcn: Int? = null, val pci: Int? = null, val note: String = "",
) { val score get() = if (down < 0) -1.0 else 0.8 * down + 0.2 * maxOf(up, 0.0) }

/** Find Fastest (design: Fable): control run, then each candidate band alone; rank; apply the winner only if it's clearly better. */
class SweepEngine(private val ctx: Context, private val api: ModemApi, private val guard: ChangeGuard, private val cells: CellRepo) {
    @Volatile var cancel = false
    var budgetBytes = 300L * 1024 * 1024

    suspend fun run(bands: List<Int>, update: (List<SweepRow>) -> Unit): Pair<SweepRow?, String> {
        cancel = false
        val original = api.readMask() ?: return null to "Modem didn't answer"
        var rows = listOf(SweepRow("Now (auto)", null)) + bands.map { SweepRow("B$it", it) }
        fun set(i: Int, r: SweepRow) { rows = rows.toMutableList().also { it[i] = r }; update(rows) }
        update(rows)
        var used = 0L
        for (i in rows.indices) {
            if (cancel || used > budgetBytes) break
            val row = rows[i]
            if (row.band != null) {
                set(i, row.copy(state = RowState.Switching))
                val r = guard.apply(Change.Bands(setOf(row.band)), fast = true, confirm = false) { }
                if (r !is ApplyResult.Ok) { set(i, rows[i].copy(state = RowState.Skipped, note = (r as? ApplyResult.Reverted)?.why?.substringBefore(".") ?: "refused")); continue }
                delay(3000)
            }
            if (row.band == null) {   // auto run: make sure mobile data is actually up first
                val until = System.currentTimeMillis() + 60_000
                while (!cells.radio().dataUp && System.currentTimeMillis() < until && !cancel) delay(1000)
            }
            set(i, rows[i].copy(state = RowState.Testing))
            val best = rows.maxOf { it.score }
            val t0 = System.currentTimeMillis()
            val res = SpeedTest.run(ctx, { phase, mbps ->
                set(i, rows[i].copy(live = mbps))
                // early-out: clearly worse than the best so far after 3 s of download
                if (phase == "Download" && best > 0 && System.currentTimeMillis() - t0 > 6000 && mbps < best * 0.25) SpeedTest.stop = true
                if (cancel) SpeedTest.stop = true
            }, 6000, 4000, 3)
            used += res.bytes
            val s = cells.cells().firstOrNull { it.serving }
            set(i, rows[i].copy(state = if (res.downMbps >= 0) RowState.Done else RowState.Skipped, down = res.downMbps, up = res.upMbps, rsrp = s?.rsrp, earfcn = s?.earfcn, pci = s?.pci,
                note = if (res.error != null && res.downMbps < 0) res.error ?: "" else if (SpeedTest.stop && !cancel) "cut short: slow" else ""))
        }
        // Decide
        val control = rows.first()
        val winner = rows.drop(1).filter { it.state == RowState.Done && (it.rsrp ?: -999) >= -118 }.maxByOrNull { it.score }
        val ok = !cancel && winner != null && (control.score <= 0 || winner.score >= control.score * 1.15)
        return if (ok) {
            val r = guard.apply(Change.Bands(setOf(winner!!.band!!))) { }
            if (r is ApplyResult.Ok) winner to "Pinned ${winner.label}" else { guard.apply(Change.Bands(original.bands)) { }; null to "Couldn't keep ${winner.label}; back to auto" }
        } else {
            guard.apply(Change.Bands(original.bands)) { }
            null to if (cancel) "Cancelled. Back to your previous bands." else "Auto is already the best here."
        }.also { Places.saveSweep(ctx, cells, rows, it.first) }
    }
}
