package com.tommy.app.classify

import android.content.Context
import com.tommy.app.data.*

/** Raw notification as seen by the listener. */
data class Incoming(val pkg: String, val appName: String, val title: String, val text: String, val category: String?,
    /** Android's own ranking signals (NotificationListenerService.Ranking). */
    val sysImportance: Int = -1, val isConversation: Boolean = false, val channel: String = "")

data class Decision(val priority: Priority, val source: Source, val reason: String, val passed: Boolean)

/** A classifier either decides, or returns null when it is not confident. */
data class Verdict(val priority: Priority, val reason: String, val confident: Boolean)

/**
 * Tiered pipeline, cheapest first, so battery cost stays near zero:
 * 1. user whitelist / blacklist  2. user regex rules  3. keyword heuristics
 * 4. Gemini Nano, only when enabled AND the heuristics were unsure.
 */
class ClassifierPipeline(ctx: Context, private val settings: SettingsRepo) {
    private val rules = RulesClassifier()
    val nano = NanoClassifier(ctx)

    suspend fun classify(n: Incoming): Decision {
        val s = settings.current()
        fun d(p: Priority, src: Source, why: String, forcePass: Boolean? = null) =
            Decision(p, src, why, forcePass ?: (p.rank >= s.threshold.rank))

        if (n.pkg in s.whitelist) return d(Priority.IMPORTANT, Source.WHITELIST, "App is on your Always Alert list.", true)
        if (n.pkg in s.blacklist) return d(Priority.SILENT, Source.BLACKLIST, "App is on your Always Mute list.", false)

        val body = "${n.title}\n${n.text}"
        for (r in s.rules.filter { it.enabled }) {
            val hit = runCatching { Regex(r.pattern).containsMatchIn(body) }.getOrDefault(false)
            if (hit) return when (r.action) {
                RuleAction.ALERT -> d(Priority.URGENT, Source.REGEX, "Matched your alert pattern.", true)
                RuleAction.MUTE -> d(Priority.SILENT, Source.REGEX, "Matched your mute pattern.", false)
            }
        }

        val v = rules.classify(n)
        if (v.confident || s.engine != Engine.NANO) return d(v.priority, Source.RULES, v.reason)

        val ai = nano.classify(n)
        return if (ai != null) d(ai.priority, Source.NANO, ai.reason) else d(v.priority, Source.RULES, v.reason)
    }
}
