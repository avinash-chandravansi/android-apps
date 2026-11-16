package com.tiles.launcher.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.store by preferencesDataStore("metro")

data class Settings(val accent: String = "cobalt", val dark: Boolean = true, val tiles: List<Tile>? = null, val showLabels: Boolean = true)

class Prefs(private val ctx: Context) {
    private val ACCENT = stringPreferencesKey("accent"); private val DARK = booleanPreferencesKey("dark")
    private val TILES = stringPreferencesKey("tiles"); private val LABELS = booleanPreferencesKey("labels")

    val flow: Flow<Settings> = ctx.store.data.map { p ->
        Settings(p[ACCENT] ?: "cobalt", p[DARK] ?: true, p[TILES]?.let(::decode), p[LABELS] ?: true)
    }
    suspend fun current() = flow.first()
    suspend fun update(f: (Settings) -> Settings) {
        val s = f(current())
        ctx.store.edit { it[ACCENT] = s.accent; it[DARK] = s.dark; it[LABELS] = s.showLabels; s.tiles?.let { t -> it[TILES] = encode(t) } }
    }

    private fun encode(t: List<Tile>) = JSONArray().also { a -> t.forEach { a.put(JSONObject().put("id", it.id).put("pkg", it.pkg).put("size", it.size.name).put("kind", it.kind.name)) } }.toString()
    private fun decode(s: String) = runCatching {
        val a = JSONArray(s); List(a.length()) { val o = a.getJSONObject(it)
            Tile(o.optString("id", UUID.randomUUID().toString()), o.getString("pkg"), TileSize.valueOf(o.getString("size")), TileKind.valueOf(o.optString("kind", "APP"))) }
    }.getOrNull()
}
