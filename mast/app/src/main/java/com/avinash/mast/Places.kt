package com.avinash.mast

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A place = the network area you're in (operator + tracking area), no GPS. Remembers what was fastest there. */
object Places {
    data class Place(val key: String, val name: String, val band: Int?, val down: Double, val up: Double, val auto: Double, val at: Long)

    fun keyFor(c: CellRow?): String? = c?.takeIf { it.tac != null }?.let { "${it.plmn ?: "?"}:${it.tac}" }

    fun all(ctx: Context): List<Place> = runCatching {
        val o = JSONObject(Prefs.get(ctx, "places") ?: "{}")
        o.keys().asSequence().map { k -> val p = o.getJSONObject(k); Place(k, p.optString("name", "Area ${k.substringAfter(':')}"), p.optInt("band", 0).takeIf { it > 0 }, p.optDouble("down"), p.optDouble("up"), p.optDouble("auto"), p.optLong("at")) }
            .sortedByDescending { it.at }.toList()
    }.getOrDefault(emptyList())

    fun get(ctx: Context, key: String?) = all(ctx).firstOrNull { it.key == key }

    fun rename(ctx: Context, key: String, name: String) = edit(ctx) { it.optJSONObject(key)?.put("name", name) }
    fun delete(ctx: Context, key: String) = edit(ctx) { it.remove(key) }

    suspend fun saveSweep(ctx: Context, cells: CellRepo, rows: List<SweepRow>, winner: SweepRow?) {
        val key = keyFor(cells.cells().firstOrNull { it.serving }) ?: return
        val control = rows.first()
        edit(ctx) { o ->
            val p = o.optJSONObject(key) ?: JSONObject().also { o.put(key, it) }
            p.put("band", winner?.band ?: 0); p.put("down", (winner ?: control).down); p.put("up", (winner ?: control).up); p.put("auto", control.down); p.put("at", System.currentTimeMillis())
        }
        // sweep history
        val h = JSONArray(Prefs.get(ctx, "sweeps") ?: "[]")
        h.put(JSONObject().put("at", System.currentTimeMillis()).put("place", key).put("winner", winner?.label ?: "Auto")
            .put("rows", JSONArray(rows.filter { it.down >= 0 }.map { JSONObject().put("l", it.label).put("d", it.down).put("u", it.up) })))
        val trimmed = JSONArray((maxOf(0, h.length() - 30) until h.length()).map { h.get(it) })
        Prefs.put(ctx, "sweeps", trimmed.toString())
    }

    fun sweeps(ctx: Context): List<JSONObject> = runCatching { JSONArray(Prefs.get(ctx, "sweeps") ?: "[]").let { a -> (a.length() - 1 downTo 0).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())

    private fun edit(ctx: Context, f: (JSONObject) -> Unit) { val o = JSONObject(Prefs.get(ctx, "places") ?: "{}"); f(o); Prefs.put(ctx, "places", o.toString()) }
}
