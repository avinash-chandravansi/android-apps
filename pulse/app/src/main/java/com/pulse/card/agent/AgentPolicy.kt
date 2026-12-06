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
    /** [icon], [color], [vibe], [label]: how the watch card looks and feels when an urgent rule fires (blank = defaults). */
    data class Rule(val pkg: String, val pattern: String, val level: String, val note: String, val time: Long,
                    val icon: String = "", val color: String = "", val vibe: String = "", val label: String = "",
                    /** Titles of the notification's own actions to offer as buttons on the watch card (comma-separated), e.g. "Approve,Deny". */
                    val buttons: String = "")
    /** A button on a watch card: tapping it presses [action] (one of the source notification's own actions) on the phone; [text] is what to send when that action is a reply box. */
    data class Btn(val label: String, val action: String, val text: String = "")
    /**
     * A card on the watch. Everything about it is the agent's choice: [icon] is an emoji or "app:<package>" for that app's icon,
     * [color] and [vibe] are names from [COLORS] and [VIBES], [wake] lights the screen with a full-page popup,
     * [label] is the short, non-private line the watch face shows (the title and text only appear after a tap).
     */
    data class Alert(val id: String, val title: String, val text: String, val time: Long, val icon: String = "🔔", val color: String = "blue",
                     val vibe: String = "triple", val wake: Boolean = true, val label: String = "Alert", val keepMin: Int = 120, val source: String = "agent",
                     /** The notification this card is about (its key), and the buttons that act on it. */
                     val srcKey: String = "", val buttons: List<Btn> = emptyList()) {
        val expires get() = time + keepMin * 60_000L
    }
    data class Flash(val app: String, val title: String, val time: Long)

    val LEVELS = setOf("urgent", "normal", "quiet", "mute")
    val COLORS = linkedMapOf("red" to 0xFFFF5A5F.toInt(), "orange" to 0xFFFF9F43.toInt(), "amber" to 0xFFFFD166.toInt(), "green" to 0xFF4ADE80.toInt(), "teal" to 0xFF2DD4BF.toInt(),
        "blue" to 0xFF60A5FA.toInt(), "purple" to 0xFFA78BFA.toInt(), "pink" to 0xFFF472B6.toInt(), "white" to 0xFFE5E7EB.toInt())
    /** none: silent · tap: one short buzz · double: two · triple: three firm buzzes and a long one · long: one long buzz · heartbeat: soft pairs · alarm: insistent, for emergencies. */
    val VIBES = setOf("none", "tap", "double", "triple", "long", "heartbeat", "alarm")
    fun colorOf(name: String) = COLORS[name.lowercase()] ?: COLORS.getValue("blue")
    val DEFAULT_PROTECTED = setOf("com.microsoft.office.outlook", "com.microsoft.teams")
    private const val MAX_RULES = 80
    private const val MAX_CARDS = 6

    @Volatile var rules: List<Rule> = emptyList(); private set
    @Volatile var protectedApps: Set<String> = DEFAULT_PROTECTED; private set
    @Volatile private var alerts: List<Alert> = emptyList()
    @Volatile private var flashes: List<Flash> = emptyList()
    private val flashed = ConcurrentHashMap.newKeySet<String>()
    private val compiled = ConcurrentHashMap<String, Regex>()
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    /** Screenshot tests only: show these rules without touching storage. */
    @androidx.annotation.VisibleForTesting fun preview(list: List<Rule>) { rules = list; version.value++ }

    private fun sp(c: Context) = c.getSharedPreferences("agent_policy", Context.MODE_PRIVATE)

    fun load(c: Context) {
        val p = sp(c)
        rules = runCatching { JSONArray(p.getString("rules", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Rule(getString("pkg"), optString("pattern"), getString("level"), optString("note"), optLong("time"), optString("icon"), optString("color"), optString("vibe"), optString("label"), optString("buttons")) } } } }.getOrDefault(emptyList())
        alerts = runCatching { JSONArray(p.getString("cards", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Alert(getString("id"), getString("title"), getString("text"), getLong("time"), getString("icon"), getString("color"), getString("vibe"), getBoolean("wake"), getString("label"), getInt("keep"), optString("source", "agent"), optString("src"),
            optJSONArray("btn")?.let { b -> List(b.length()) { i -> b.getJSONObject(i).run { Btn(getString("l"), getString("a"), optString("t")) } } }.orEmpty()) } } } }.getOrDefault(emptyList())
        protectedApps = p.getStringSet("protected", null)?.toSet() ?: DEFAULT_PROTECTED
        flashes = runCatching { JSONArray(p.getString("flashes", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Flash(getString("app"), getString("title"), getLong("time")) } } } }.getOrDefault(emptyList())
        version.value++
    }

    private fun save(c: Context) {
        sp(c).edit().putString("rules", JSONArray().apply { rules.forEach { put(JSONObject().put("pkg", it.pkg).put("pattern", it.pattern).put("level", it.level).put("note", it.note).put("time", it.time).put("icon", it.icon).put("color", it.color).put("vibe", it.vibe).put("label", it.label).put("buttons", it.buttons)) } }.toString())
            .putString("cards", JSONArray().apply { alerts.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("text", it.text).put("time", it.time).put("icon", it.icon).put("color", it.color).put("vibe", it.vibe).put("wake", it.wake).put("label", it.label).put("keep", it.keepMin).put("source", it.source).put("src", it.srcKey).put("btn", JSONArray().apply { it.buttons.forEach { b -> put(JSONObject().put("l", b.label).put("a", b.action).put("t", b.text)) } })) } }.toString())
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

    fun setRule(c: Context, pkg: String, pattern: String, level: String, note: String, icon: String = "", color: String = "", vibe: String = "", label: String = "", buttons: String = "") {
        require(color.isEmpty() || color.lowercase() in COLORS) { "color must be one of ${COLORS.keys}" }
        require(vibe.isEmpty() || vibe.lowercase() in VIBES) { "vibration must be one of $VIBES" }
        require(level in LEVELS) { "level must be one of $LEVELS" }
        require(pkg !in protectedApps) { "That app is protected by the user. Leave it alone." }
        require(pkg != c.packageName && runCatching { c.packageManager.getApplicationInfo(pkg, 0) }.isSuccess) { "No such app installed." }
        require(pattern.length <= 300) { "Pattern too long." }
        if (pattern.isNotEmpty()) Regex(pattern)
        val rest = rules.filter { !(it.pkg == pkg && it.pattern == pattern) }
        require(rest.size < MAX_RULES) { "Too many rules; remove some first." }
        // Specific patterns are checked before an app-wide rule.
        rules = (rest + Rule(pkg, pattern, level, note.take(200), System.currentTimeMillis(), icon.take(40), color.lowercase(), vibe.lowercase(), label.take(24), buttons.take(80))).sortedBy { it.pattern.isEmpty() }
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

    /** Put a card on the watch. Returns it; the caller asks the widget to refresh, which sends it. */
    fun raise(c: Context, title: String, text: String, icon: String = "🔔", color: String = "blue", vibe: String = "triple", wake: Boolean = true,
              label: String = "Alert", keepMin: Int = 120, source: String = "agent", srcKey: String = "", buttons: List<Btn> = emptyList()): Alert {
        require(color.lowercase() in COLORS) { "color must be one of ${COLORS.keys}" }
        require(vibe.lowercase() in VIBES) { "vibration must be one of $VIBES" }
        val now = System.currentTimeMillis()
        val a = Alert("agent:$now", title.take(60), text.take(300), now, icon.ifBlank { "🔔" }.take(40), color.lowercase(), vibe.lowercase(), wake, label.ifBlank { "Alert" }.take(24), keepMin.coerceIn(5, 240), source, srcKey, buttons.take(2))
        alerts = (alerts.filter { it.expires > now } + a).takeLast(MAX_CARDS)
        flashes = (flashes + Flash(if (source == "agent") "Agent" else source, "${a.icon} ${a.title}".take(80), now)).takeLast(60)
        save(c)
        return a
    }
    fun clearCard(c: Context, id: String): Boolean { val rest = alerts.filter { it.id != id }; if (rest.size == alerts.size) return false; alerts = rest; save(c); return true }
    /** You dealt with the notification a card was about: the card has nothing left to say. Returns true if one was removed. */
    fun clearBySource(c: Context, key: String): Boolean { val rest = alerts.filter { it.srcKey != key }; if (rest.size == alerts.size) return false; alerts = rest; save(c); return true }
    /** Cards still worth showing: not expired (four hours at most, whatever an older card asked for), and never a receipt for a payment that went through. */
    fun liveAlerts(now: Long = System.currentTimeMillis()) = alerts.filter { it.expires > now && now - it.time < 240 * 60_000L && !com.pulse.card.feed.Receipt.looks(it.title, it.text) }

    /** An urgent rule just matched a notification: show its card on the watch right away, in the look the agent chose for this rule. Once per notification. */
    fun fire(c: Context, key: String, r: Rule, app: String, title: String, text: String, offered: List<String> = emptyList()) {
        if (!flashed.add("rule:$key")) return
        // Offer only the buttons this notification really has.
        val btns = r.buttons.split(',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { want -> offered.firstOrNull { it.equals(want, true) }?.let { Btn(it.take(14), it) } }
        raise(c, title.ifBlank { app }, text, r.icon.ifBlank { "🔔" }, r.color.ifBlank { "red" }, r.vibe.ifBlank { "triple" }, true, r.label.ifBlank { app }, 60, app, key, btns)
    }

    /** What reached the watch recently, so the agent can review whether it deserved to. */
    fun recentFlashes(sinceMs: Long) = flashes.filter { it.time >= sinceMs }
}
