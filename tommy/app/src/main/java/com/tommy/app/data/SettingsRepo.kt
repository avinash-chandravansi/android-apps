package com.tommy.app.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.store by preferencesDataStore("tommy_settings")

data class Settings(
    val engine: Engine = Engine.RULES,
    /** Alerts with priority >= threshold ring through; the rest are muted to history. */
    val threshold: Priority = Priority.IMPORTANT,
    val whitelist: Set<String> = emptySet(),
    val blacklist: Set<String> = emptySet(),
    val rules: List<RegexRule> = DEFAULT_RULES,
    val paused: Boolean = false,
) {
    companion object {
        val DEFAULT_RULES = listOf(
            RegexRule("(?i)\\b(promo|discount|sale|deal|coupon|exclusive|cashback)\\b", RuleAction.MUTE),
            RegexRule(
                "(?i)(pre[-\\s]?approved\\s+(loan|cash|credit|limit)|instant\\s+(loan|credit)|" +
                    "personal\\s+loan|get\\s+upto?\\s+\\d+\\s+lac|apply\\s+now|click\\s+(on\\s+)?link\\s+offer|" +
                    "recharge\\s+now|plan\\s+expired.*recharge|unlimited\\s+\\d+g)", RuleAction.MUTE),
            RegexRule("(?i)\\b(otp|one[-\\s]?time\\s+password|verification\\s+code)\\b", RuleAction.ALERT),
        )
    }
}

class SettingsRepo(private val ctx: Context) {
    private val ENGINE = stringPreferencesKey("engine")
    private val THRESHOLD = stringPreferencesKey("threshold")
    private val WHITE = stringSetPreferencesKey("whitelist")
    private val BLACK = stringSetPreferencesKey("blacklist")
    private val RULES = stringPreferencesKey("rules")
    private val PAUSED = booleanPreferencesKey("paused")

    val flow: Flow<Settings> = ctx.store.data.map { p ->
        Settings(
            engine = p[ENGINE]?.let { runCatching { Engine.valueOf(it) }.getOrNull() } ?: Engine.RULES,
            threshold = p[THRESHOLD]?.let { runCatching { Priority.valueOf(it) }.getOrNull() } ?: Priority.IMPORTANT,
            whitelist = p[WHITE] ?: emptySet(),
            blacklist = p[BLACK] ?: emptySet(),
            rules = p[RULES]?.let(::decodeRules) ?: Settings.DEFAULT_RULES,
            paused = p[PAUSED] ?: false,
        )
    }

    suspend fun current() = flow.first()

    suspend fun update(f: (Settings) -> Settings) {
        val s = f(current())
        ctx.store.edit {
            it[ENGINE] = s.engine.name
            it[THRESHOLD] = s.threshold.name
            it[WHITE] = s.whitelist
            it[BLACK] = s.blacklist
            it[RULES] = encodeRules(s.rules)
            it[PAUSED] = s.paused
        }
    }

    private fun encodeRules(r: List<RegexRule>) = JSONArray().also { a ->
        r.forEach {
            a.put(JSONObject().put("p", it.pattern).put("a", it.action.name).put("e", it.enabled))
        }
    }.toString()

    private fun decodeRules(s: String) = runCatching {
        val a = JSONArray(s)
        List(a.length()) {
            val o = a.getJSONObject(it)
            RegexRule(o.getString("p"), RuleAction.valueOf(o.getString("a")), o.optBoolean("e", true))
        }
    }.getOrDefault(Settings.DEFAULT_RULES)
}
