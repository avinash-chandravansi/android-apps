package com.pulse.card.tommy.classify

import android.content.Context
import com.pulse.card.tommy.data.*
import java.util.Calendar

data class Incoming(
    val pkg: String, val appName: String, val title: String, val text: String, val category: String?,
    val sysImportance: Int = -1, val isConversation: Boolean = false, val channel: String = "",
)

/** [passed]: stays in the shade. [buzz]: worth a sound/vibration (a follow-up or repeat stays in the shade quietly). */
data class Decision(val priority: Priority, val source: Source, val reason: String, val passed: Boolean, val buzz: Boolean = passed, val hold: Boolean = false)
/** [deferrable]: worth seeing, but can wait for the next batch (email, order and bank updates, business SMS, generic app updates). */
data class Verdict(val priority: Priority, val reason: String, val confident: Boolean, val deferrable: Boolean = false)

/** Sender key for memory: the title (sender name) normalised. */
fun memoryKey(n: Incoming) = n.title.trim().lowercase().take(60)

/**
 * Tiers, cheapest first: app lists → your regex → what you taught Tommy → heuristics →
 * Gemini Nano (only when unsure). Quiet hours are applied last.
 */
class ClassifierPipeline(ctx: Context, private val settings: SettingsRepo, private val memory: MemoryDao) {
    private val rules = RulesClassifier()
    private val recent = Recent()
    val nano = NanoClassifier(ctx)

    suspend fun classify(n: Incoming, now: Long = System.currentTimeMillis()): Decision {
        val s = settings.current()
        val base = decide(n, s)
        // Meetings: the first reminder alerts; later ones (other apps, 5-min/at-start reminders) are removed quietly.
        if (base.passed) recent.meetingRepeat(n, now)?.let { why -> return base.copy(source = Source.GROUPED, reason = why, passed = false, buzz = false) }
        if (base.passed && base.priority != Priority.URGENT) {
            recent.quiet(n, now)?.let { why -> return base.copy(source = Source.GROUPED, reason = why, buzz = false) }
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val mod = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            if (s.inQuietHours(mod)) return base.copy(source = Source.QUIET, reason = "Held during quiet hours.", passed = false)
        }
        return base
    }

    private suspend fun decide(n: Incoming, s: Settings): Decision {
        val th = s.thresholdFor(n.pkg)
        fun d(p: Priority, src: Source, why: String, forcePass: Boolean? = null, deferrable: Boolean = false): Decision {
            val pass = forcePass ?: (p.rank >= th.rank)
            // Hold it for the next batch: shown later together, silently, instead of popping up now.
            val hold = s.holdUpdates && deferrable && pass && p != Priority.URGENT
            return Decision(p, src, why, pass, buzz = pass && !hold, hold = hold)
        }

        if (n.pkg in s.whitelist) return d(Priority.IMPORTANT, Source.WHITELIST, "On your Always-alert list.", true)
        if (n.pkg in s.blacklist) return d(Priority.SILENT, Source.BLACKLIST, "On your Always-mute list.", false)

        val body = "${n.title}\n${n.text}"
        for (r in s.rules.filter { it.enabled }) {
            if (runCatching { Regex(r.pattern).containsMatchIn(body) }.getOrDefault(false)) return when (r.action) {
                RuleAction.ALERT -> d(Priority.URGENT, Source.REGEX, "Matched your alert pattern.", true)
                RuleAction.MUTE -> d(Priority.SILENT, Source.REGEX, "Matched your mute pattern.", false)
            }
        }

        // What your agent learned (never for protected apps).
        com.pulse.card.agent.AgentPolicy.match(n.pkg, n.title, n.text)?.let { r ->
            val why = "Your agent: " + r.note.ifBlank { r.level }
            return when (r.level) {
                "urgent" -> d(Priority.URGENT, Source.AGENT, why, true)
                "normal" -> d(Priority.IMPORTANT, Source.AGENT, why, true)
                "quiet" -> Decision(Priority.LOW, Source.AGENT, why, passed = true, buzz = false)
                else -> d(Priority.SILENT, Source.AGENT, why, false)
            }
        }

        if (s.learn) memory.get(n.pkg, memoryKey(n))?.let {
            return d(it.priority, Source.MEMORY, "You marked “${n.title.take(30)}” as ${it.priority.label} before.")
        }

        val v = rules.classify(n)
        if (v.confident || s.engine != Engine.NANO || com.pulse.card.agent.AiMode.off) return d(v.priority, Source.RULES, v.reason, deferrable = v.deferrable)
        val ai = nano.classify(n)
        return if (ai != null) d(ai.priority, Source.NANO, ai.reason) else d(v.priority, Source.RULES, v.reason, deferrable = v.deferrable)
    }
}

/**
 * Keeps the phone quiet for things you have effectively already been told about: the next messages in the same chat within 5 minutes,
 * the same notification posted again, one meeting reminded by two calendar apps, and email bursts. They stay in the shade, just silently.
 * Measured on your Nov 2026 export: these were about a third of all alerts.
 */
class Recent {
    private val thread = HashMap<String, Long>(); private val exact = HashMap<String, Long>(); private val other = HashMap<String, Long>()
    private val eventTime = Regex("""(?i)\d{1,2}:\d{2}\s*(am|pm)?\s*[–-]\s*\d{1,2}:\d{2}\s*(am|pm)?""")
    private val emailApps = setOf("com.microsoft.office.outlook", "com.google.android.gm", "com.samsung.android.email.provider")

    private val calendarApps = setOf("com.google.android.calendar", "com.samsung.android.calendar", "com.microsoft.office.outlook", "com.microsoft.teams")
    private val meetingWords = Regex("""(?i)\b(meeting|starts? (at|in)|starting (at|in|soon)|in \d+ min|join|reminder|event|call)\b""")
    private val clock = Regex("""(?i)\b(\d{1,2}):(\d{2})\s*(am|pm)?\b""")
    private val meetings = HashMap<String, Long>()

    /** A reminder for a meeting you were already reminded about (any app) in the last 3 hours, matched by start time or by meeting name. */
    @Synchronized fun meetingRepeat(n: Incoming, now: Long): String? {
        if (n.pkg !in calendarApps) return null
        val body = "${n.title} ${n.text}"
        val range = eventTime.containsMatchIn(body)
        if (!range && !meetingWords.containsMatchIn(body)) return null
        if (meetings.size > 300) meetings.clear()
        val keys = buildList {
            clock.find(body)?.let { m -> add("t|${m.groupValues[1].toInt() % 12}:${m.groupValues[2]}") }   // 4:30, 4:30 pm and 16:30 match
            n.title.lowercase().replace(Regex("""^(reminder|meeting|event)\s*:\s*"""), "").replace(Regex("""\W+"""), " ").trim().takeIf { it.length >= 4 }?.let { add("s|$it") }
        }
        if (keys.isEmpty()) return null
        val seen = keys.any { k -> meetings[k]?.let { now - it <= 3 * 3600_000L } == true }
        keys.forEach { meetings[it] = now }
        return if (seen) "Meeting already reminded once." else null
    }

    @Synchronized fun quiet(n: Incoming, now: Long): String? {
        if (exact.size > 600) { exact.clear(); thread.clear(); other.clear() }
        fun within(map: HashMap<String, Long>, k: String, ms: Long): Boolean { val last = map[k]; map[k] = now; return last != null && now - last <= ms }
        if (within(exact, "${n.pkg}|${n.title}|${n.text}", 10 * 60_000L)) return "Same notification again."
        val event = (eventTime.find(n.text) ?: eventTime.find(n.title))?.value?.replace(Regex("\\s"), "")?.lowercase()
        if (event != null && within(other, "event|$event", 30 * 60_000L)) return "Same meeting, already reminded by another app."
        if (event == null && n.pkg in emailApps && within(other, "mail|${n.pkg}", 10 * 60_000L)) return "Another email within 10 minutes (it is in your inbox)."
        if (within(thread, "${n.pkg}|${n.title.trim().lowercase()}", 5 * 60_000L)) return "Follow-up in the same chat within 5 minutes."
        return null
    }
}
