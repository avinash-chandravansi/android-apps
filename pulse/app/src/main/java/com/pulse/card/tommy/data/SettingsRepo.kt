package com.pulse.card.tommy.data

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
    val onboarded: Boolean = false,
    val paused: Boolean = false,
    val engine: Engine = Engine.RULES,
    /** Alerts with priority >= threshold ring through. */
    val threshold: Priority = Priority.IMPORTANT,
    /** Per-app override of threshold. */
    val appThreshold: Map<String, Priority> = emptyMap(),
    val whitelist: Set<String> = emptySet(),
    val blacklist: Set<String> = emptySet(),
    val rules: List<RegexRule> = DEFAULT_RULES,
    val quietEnabled: Boolean = false,
    val quietStart: Int = 22 * 60,   // minutes since midnight
    val quietEnd: Int = 7 * 60,
    val digestEnabled: Boolean = true,
    val digestHours: Int = 4,
    val extractActions: Boolean = true,
    val learn: Boolean = true,
    /** Tommy decides what buzzes: the system plays no notification sounds/vibrations, Tommy alerts only for what passes. Calls are not affected. */
    val takeOverAlerts: Boolean = true,
    /** Routine updates (email, orders, bank and business SMS, generic app updates) are held and released together every 30 minutes. */
    val holdUpdates: Boolean = true,
) {
    fun thresholdFor(pkg: String) = appThreshold[pkg] ?: threshold

    fun inQuietHours(minuteOfDay: Int): Boolean {
        if (!quietEnabled) return false
        return if (quietStart <= quietEnd) minuteOfDay in quietStart until quietEnd
        else minuteOfDay >= quietStart || minuteOfDay < quietEnd
    }

    companion object {
        val DEFAULT_RULES = listOf(
            RegexRule("(?i)\\b(promo|discount|sale|deal|coupon|exclusive|cashback|flat \\d+% off)\\b", RuleAction.MUTE),
            RegexRule(
                "(?i)(pre[-\\s]?approved\\s+(loan|cash|credit|limit)|instant\\s+(loan|credit)|personal\\s+loan|" +
                    "get\\s+upto?\\s+\\d+\\s+lac|apply\\s+now|recharge\\s+now|plan\\s+expired.*recharge|unlimited\\s+\\d+g)",
                RuleAction.MUTE),
            RegexRule("(?i)\\b(otp|one[-\\s]?time\\s+password|verification\\s+code)\\b", RuleAction.ALERT),
        )
    }
}

class SettingsRepo(private val ctx: Context) {
    private val K = object {
        val onboarded = booleanPreferencesKey("onboarded"); val paused = booleanPreferencesKey("paused")
        val engine = stringPreferencesKey("engine"); val threshold = stringPreferencesKey("threshold")
        val appThreshold = stringPreferencesKey("appThreshold")
        val white = stringSetPreferencesKey("whitelist"); val black = stringSetPreferencesKey("blacklist")
        val rules = stringPreferencesKey("rules")
        val quietEnabled = booleanPreferencesKey("quietEnabled"); val quietStart = intPreferencesKey("quietStart"); val quietEnd = intPreferencesKey("quietEnd")
        val digestEnabled = booleanPreferencesKey("digestEnabled"); val digestHours = intPreferencesKey("digestHours")
        val extract = booleanPreferencesKey("extract"); val learn = booleanPreferencesKey("learn")
        val takeOver = booleanPreferencesKey("takeOverAlerts"); val hold = booleanPreferencesKey("holdUpdates")
    }

    val flow: Flow<Settings> = ctx.store.data.map { p ->
        val d = Settings()
        Settings(
            onboarded = p[K.onboarded] ?: d.onboarded,
            paused = p[K.paused] ?: d.paused,
            engine = p[K.engine]?.let { runCatching { Engine.valueOf(it) }.getOrNull() } ?: d.engine,
            threshold = p[K.threshold]?.let { runCatching { Priority.valueOf(it) }.getOrNull() } ?: d.threshold,
            appThreshold = p[K.appThreshold]?.let(::decodeMap) ?: d.appThreshold,
            whitelist = p[K.white] ?: d.whitelist,
            blacklist = p[K.black] ?: d.blacklist,
            rules = p[K.rules]?.let(::decodeRules) ?: d.rules,
            quietEnabled = p[K.quietEnabled] ?: d.quietEnabled,
            quietStart = p[K.quietStart] ?: d.quietStart,
            quietEnd = p[K.quietEnd] ?: d.quietEnd,
            digestEnabled = p[K.digestEnabled] ?: d.digestEnabled,
            digestHours = p[K.digestHours] ?: d.digestHours,
            extractActions = p[K.extract] ?: d.extractActions,
            learn = p[K.learn] ?: d.learn,
            takeOverAlerts = p[K.takeOver] ?: d.takeOverAlerts,
            holdUpdates = p[K.hold] ?: d.holdUpdates,
        )
    }

    suspend fun current() = flow.first()

    suspend fun update(f: (Settings) -> Settings) {
        val s = f(current())
        ctx.store.edit {
            it[K.onboarded] = s.onboarded; it[K.paused] = s.paused
            it[K.engine] = s.engine.name; it[K.threshold] = s.threshold.name
            it[K.appThreshold] = JSONObject(s.appThreshold.mapValues { v -> v.value.name }).toString()
            it[K.white] = s.whitelist; it[K.black] = s.blacklist
            it[K.rules] = encodeRules(s.rules)
            it[K.quietEnabled] = s.quietEnabled; it[K.quietStart] = s.quietStart; it[K.quietEnd] = s.quietEnd
            it[K.digestEnabled] = s.digestEnabled; it[K.digestHours] = s.digestHours
            it[K.extract] = s.extractActions; it[K.learn] = s.learn; it[K.takeOver] = s.takeOverAlerts; it[K.hold] = s.holdUpdates
        }
    }

    private fun decodeMap(s: String) = runCatching {
        val o = JSONObject(s); o.keys().asSequence().associateWith { Priority.valueOf(o.getString(it)) }
    }.getOrDefault(emptyMap())

    private fun encodeRules(r: List<RegexRule>) = JSONArray().also { a ->
        r.forEach { a.put(JSONObject().put("p", it.pattern).put("a", it.action.name).put("e", it.enabled)) }
    }.toString()

    private fun decodeRules(s: String) = runCatching {
        val a = JSONArray(s)
        List(a.length()) { val o = a.getJSONObject(it); RegexRule(o.getString("p"), RuleAction.valueOf(o.getString("a")), o.optBoolean("e", true)) }
    }.getOrDefault(Settings.DEFAULT_RULES)
}
