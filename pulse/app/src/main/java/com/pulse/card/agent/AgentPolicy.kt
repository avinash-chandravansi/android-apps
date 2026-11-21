package com.pulse.card.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * What the agent has learned, applied by Tommy the moment a notification arrives (the agent itself only wakes now and then).
 *
 * A rule names one app and, optionally, a text pattern, and sets how loud matching notifications are:
 *   urgent  buzzes the phone and flashes the watch
 *   normal  arrives as usual, but never flashes the watch or the lock screen
 *   quiet   stays in the shade silently; not on the widget or the watch
 *   mute    removed from the shade (kept in Tommy's inbox)
 * Protected apps (your work apps) are never touched: no rule applies to them and the agent cannot dismiss, snooze or mute them.
 */
object AgentPolicy {
    data class Rule(val pkg: String, val pattern: String, val level: String, val note: String, val time: Long)
    data class Alert(val id: String, val title: String, val text: String, val time: Long)
    data class Flash(val app: String, val title: String, val time: Long)

    val LEVELS = setOf("urgent", "normal", "quiet", "mute")
    val DEFAULT_PROTECTED = setOf("com.microsoft.office.outlook", "com.microsoft.teams")
    private const val MAX_RULES = 80
    private const val ALERT_LIFE_MS = 2 * 3600_000L

    @Volatile var rules: List<Rule> = emptyList(); private set
    @Volatile var protectedApps: Set<String> = DEFAULT_PROTECTED; private set
    @Volatile private var alerts: List<Alert> = emptyList()
    @Volatile private var flashes: List<Flash> = emptyList()
    private val flashed = ConcurrentHashMap.newKeySet<String>()
    private val compiled = ConcurrentHashMap<String, Regex>()
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    private fun sp(c: Context) = c.getSharedPreferences("agent_policy", Context.MODE_PRIVATE)

    fun load(c: Context) {
        val p = sp(c)
        rules = runCatching { JSONArray(p.getString("rules", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Rule(getString("pkg"), optString("pattern"), getString("level"), optString("note"), optLong("time")) } } } }.getOrDefault(emptyList())
        protectedApps = p.getStringSet("protected", null)?.toSet() ?: DEFAULT_PROTECTED
        flashes = runCatching { JSONArray(p.getString("flashes", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Flash(getString("app"), getString("title"), getLong("time")) } } } }.getOrDefault(emptyList())
        version.value++
    }

    private fun save(c: Context) {
        sp(c).edit().putString("rules", JSONArray().apply { rules.forEach { put(JSONObject().put("pkg", it.pkg).put("pattern", it.pattern).put("level", it.level).put("note", it.note).put("time", it.time)) } }.toString())
            .putStringSet("protected", protectedApps)
            .putString("flashes", JSONArray().apply { flashes.forEach { put(JSONObject().put("app", it.app).put("title", it.title).put("time", it.time)) } }.toString()).apply()
        version.value++
    }

    /** The learned rule for this notification, if any. Never one for a protected app. */
    fun match(pkg: String, title: String, text: String): Rule? {
        if (rules.isEmpty() || pkg in protectedApps) return null
        val body = "$title\n$text"
        return rules.firstOrNull { r -> r.pkg == pkg && (r.pattern.isEmpty() || runCatching { compiled.getOrPut(r.pattern) { Regex(r.pattern) }.containsMatchIn(body) }.getOrDefault(false)) }
    }

    fun setRule(c: Context, pkg: String, pattern: String, level: String, note: String) {
        require(level in LEVELS) { "level must be one of $LEVELS" }
        require(pkg !in protectedApps) { "That app is protected by the user. Leave it alone." }
        require(pkg != c.packageName && runCatching { c.packageManager.getApplicationInfo(pkg, 0) }.isSuccess) { "No such app installed." }
        require(pattern.length <= 300) { "Pattern too long." }
        if (pattern.isNotEmpty()) Regex(pattern)
        val rest = rules.filter { !(it.pkg == pkg && it.pattern == pattern) }
        require(rest.size < MAX_RULES) { "Too many rules; remove some first." }
        // Specific patterns are checked before an app-wide rule.
        rules = (rest + Rule(pkg, pattern, level, note.take(200), System.currentTimeMillis())).sortedBy { it.pattern.isEmpty() }
        save(c)
    }

    fun removeRule(c: Context, pkg: String, pattern: String): Boolean {
        val rest = rules.filter { !(it.pkg == pkg && it.pattern == pattern) }
        if (rest.size == rules.size) return false
        rules = rest; save(c); return true
    }

    fun setProtected(c: Context, pkg: String, on: Boolean) {
        protectedApps = if (on) protectedApps + pkg else protectedApps - pkg
        if (on) rules = rules.filter { it.pkg != pkg }
        save(c)
    }

    /** The agent wants your attention now: shows as an urgent card, which flashes and buzzes the watch. */
    fun raise(title: String, text: String): Alert {
        val now = System.currentTimeMillis()
        val a = Alert("agent:$now", title, text, now)
        alerts = (alerts.filter { now - it.time < ALERT_LIFE_MS } + a).takeLast(3)
        return a
    }
    fun liveAlerts(now: Long = System.currentTimeMillis()) = alerts.filter { now - it.time < ALERT_LIFE_MS }

    /** Remember what flashed the watch, so the agent can review whether it deserved to. */
    fun logFlash(c: Context, id: String, app: String, title: String) {
        if (!flashed.add(id)) return
        flashes = (flashes + Flash(app, title.take(80), System.currentTimeMillis())).takeLast(60)
        save(c)
    }
    fun recentFlashes(sinceMs: Long) = flashes.filter { it.time >= sinceMs }
}
