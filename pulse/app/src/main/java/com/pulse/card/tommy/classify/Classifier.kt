package com.pulse.card.tommy.classify

import android.content.Context
import com.pulse.card.tommy.data.*
import java.util.Calendar

data class Incoming(
    val pkg: String, val appName: String, val title: String, val text: String, val category: String?,
    val sysImportance: Int = -1, val isConversation: Boolean = false, val channel: String = "",
)

data class Decision(val priority: Priority, val source: Source, val reason: String, val passed: Boolean)
data class Verdict(val priority: Priority, val reason: String, val confident: Boolean)

/** Sender key for memory: the title (sender name) normalised. */
fun memoryKey(n: Incoming) = n.title.trim().lowercase().take(60)

/**
 * Tiers, cheapest first: app lists → your regex → what you taught Tommy → heuristics →
 * Gemini Nano (only when unsure). Quiet hours are applied last.
 */
class ClassifierPipeline(ctx: Context, private val settings: SettingsRepo, private val memory: MemoryDao) {
    private val rules = RulesClassifier()
    val nano = NanoClassifier(ctx)

    suspend fun classify(n: Incoming, now: Long = System.currentTimeMillis()): Decision {
        val s = settings.current()
        val base = decide(n, s)
        if (base.passed && base.priority != Priority.URGENT) {
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val mod = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            if (s.inQuietHours(mod)) return base.copy(source = Source.QUIET, reason = "Held during quiet hours.", passed = false)
        }
        return base
    }

    private suspend fun decide(n: Incoming, s: Settings): Decision {
        val th = s.thresholdFor(n.pkg)
        fun d(p: Priority, src: Source, why: String, forcePass: Boolean? = null) =
            Decision(p, src, why, forcePass ?: (p.rank >= th.rank))

        if (n.pkg in s.whitelist) return d(Priority.IMPORTANT, Source.WHITELIST, "On your Always-alert list.", true)
        if (n.pkg in s.blacklist) return d(Priority.SILENT, Source.BLACKLIST, "On your Always-mute list.", false)

        val body = "${n.title}\n${n.text}"
        for (r in s.rules.filter { it.enabled }) {
            if (runCatching { Regex(r.pattern).containsMatchIn(body) }.getOrDefault(false)) return when (r.action) {
                RuleAction.ALERT -> d(Priority.URGENT, Source.REGEX, "Matched your alert pattern.", true)
                RuleAction.MUTE -> d(Priority.SILENT, Source.REGEX, "Matched your mute pattern.", false)
            }
        }

        if (s.learn) memory.get(n.pkg, memoryKey(n))?.let {
            return d(it.priority, Source.MEMORY, "You marked “${n.title.take(30)}” as ${it.priority.label} before.")
        }

        val v = rules.classify(n)
        if (v.confident || s.engine != Engine.NANO) return d(v.priority, Source.RULES, v.reason)
        val ai = nano.classify(n)
        return if (ai != null) d(ai.priority, Source.NANO, ai.reason) else d(v.priority, Source.RULES, v.reason)
    }
}
