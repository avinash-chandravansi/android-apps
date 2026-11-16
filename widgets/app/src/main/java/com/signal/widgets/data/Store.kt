package com.signal.widgets.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

private val Context.ds by preferencesDataStore("signal_widgets")

/** Saved designs + which design each placed widget id uses. */
class Store(private val ctx: Context) {
    private val DESIGNS = stringPreferencesKey("designs")
    private val BINDINGS = stringPreferencesKey("bindings")   // widgetId -> designId

    val designs: Flow<List<WidgetConfig>> = ctx.ds.data.map { p -> decode(p[DESIGNS]) }
    val bindings: Flow<Map<Int, String>> = ctx.ds.data.map { p -> decodeMap(p[BINDINGS]) }

    suspend fun save(c: WidgetConfig) = ctx.ds.edit { p ->
        val l = decode(p[DESIGNS]).filter { it.id != c.id } + c
        p[DESIGNS] = encode(l)
    }
    suspend fun delete(id: String) = ctx.ds.edit { p -> p[DESIGNS] = encode(decode(p[DESIGNS]).filter { it.id != id }) }
    suspend fun bind(widgetId: Int, designId: String) = ctx.ds.edit { p -> p[BINDINGS] = JSONObject(decodeMap(p[BINDINGS]).mapKeys { it.key.toString() } + (widgetId.toString() to designId)).toString() }
    suspend fun unbind(ids: IntArray) = ctx.ds.edit { p -> p[BINDINGS] = JSONObject(decodeMap(p[BINDINGS]).filterKeys { it !in ids }.mapKeys { it.key.toString() }).toString() }

    suspend fun design(id: String) = designs.first().firstOrNull { it.id == id }
    suspend fun configFor(widgetId: Int): WidgetConfig? = bindings.first()[widgetId]?.let { design(it) }
    fun configForBlocking(widgetId: Int) = runBlocking { configFor(widgetId) }
    suspend fun widgetsUsing(designId: String) = bindings.first().filterValues { it == designId }.keys.toIntArray()

    private fun encode(l: List<WidgetConfig>) = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()
    private fun decode(s: String?) = runCatching { val a = JSONArray(s ?: "[]"); List(a.length()) { WidgetConfig.from(a.getJSONObject(it)) } }.getOrDefault(emptyList())
    private fun decodeMap(s: String?) = runCatching { val o = JSONObject(s ?: "{}"); o.keys().asSequence().associate { it.toInt() to o.getString(it) } }.getOrDefault(emptyMap())
}
