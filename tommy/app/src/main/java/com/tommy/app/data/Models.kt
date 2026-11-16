package com.tommy.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class Priority(val label: String, val rank: Int) {
    URGENT("Urgent", 3), IMPORTANT("Important", 2), LOW("Low", 1), SILENT("Silent", 0);

    companion object {
        fun parse(s: String?): Priority? =
            entries.firstOrNull { s != null && s.contains(it.name, ignoreCase = true) }
    }
}

enum class Engine(val label: String) { RULES("Local Rules"), NANO("Gemini Nano (on-device)") }

enum class RuleAction { ALERT, MUTE }

/** User regex rule: if the pattern matches title+text, force an action and skip the AI. */
data class RegexRule(val pattern: String, val action: RuleAction, val enabled: Boolean = true)

/** Where a decision came from, shown in the inbox "decision report". */
enum class Source { WHITELIST, BLACKLIST, REGEX, RULES, NANO }

@Entity(tableName = "alerts")
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pkg: String,
    val appName: String,
    val title: String,
    val text: String,
    val time: Long,
    val priority: Priority,
    val source: Source,
    val reason: String,
    /** true = let through to the shade, false = removed from shade (muted). */
    val passed: Boolean,
    val archived: Boolean = false,
)
