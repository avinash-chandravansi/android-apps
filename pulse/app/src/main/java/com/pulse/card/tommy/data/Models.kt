package com.pulse.card.tommy.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Priority(val label: String, val rank: Int) {
    URGENT("Urgent", 3), IMPORTANT("Important", 2), LOW("Low", 1), SILENT("Silent", 0);
    companion object {
        fun parse(s: String?): Priority? = entries.firstOrNull { s != null && s.contains(it.name, ignoreCase = true) }
    }
}

enum class Engine(val label: String) { RULES("Heuristics only"), NANO("Heuristics + Gemini Nano") }
enum class RuleAction { ALERT, MUTE }
data class RegexRule(val pattern: String, val action: RuleAction, val enabled: Boolean = true)

/** Which tier made the call. */
enum class Source(val label: String) {
    WHITELIST("Always-alert app"), BLACKLIST("Always-mute app"), REGEX("Your pattern"),
    MEMORY("Learned from you"), RULES("Heuristics"), NANO("Gemini Nano"), QUIET("Quiet hours"), AGENT("Learned by your agent"), GROUPED("Kept quiet: follow-up or repeat"),
}

@Entity(tableName = "alerts", indices = [Index("time"), Index("pkg")])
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
    val passed: Boolean,
    val archived: Boolean = false,
    val snoozedUntil: Long = 0,
    /** Included in a digest already. */
    val digested: Boolean = false,
)

/** [lifeHours]: how long an open item stays relevant; after that it marks itself done. */
enum class ActionType(val label: String, val lifeHours: Double) {
    OTP("Code", 0.25), DELIVERY("Delivery", 36.0), PAYMENT("Payment", 120.0), MEETING("Meeting", 6.0), CALL("Call back", 24.0), TODO("Follow up", 24.0)
}

@Entity(tableName = "actions", indices = [Index("done")])
data class ActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val alertId: Long,
    val type: ActionType,
    val title: String,
    val detail: String,
    val appName: String,
    val time: Long,
    /** Payload: the OTP code, tracking id, amount… */
    val payload: String = "",
    val done: Boolean = false,
)

/** What the user taught Tommy: this app + this sender/title → this priority. */
@Entity(tableName = "memory", primaryKeys = ["pkg", "key"])
data class MemoryEntity(val pkg: String, val key: String, val priority: Priority, val updated: Long)
