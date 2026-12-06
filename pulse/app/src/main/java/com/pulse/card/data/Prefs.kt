package com.pulse.card.data

import android.content.Context
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.pulse.card.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

/** Card colours, all from the wallpaper palette (Material You) on Android 12+. */
enum class Tone(val label: String, @DrawableRes val card: Int, @ColorRes val bg: Int, @ColorRes val tile: Int, @ColorRes val fg: Int, @ColorRes val fgVar: Int, @ColorRes val accent: Int) {
    PRIMARY("Primary", R.drawable.card_primary, R.color.w_primary_bg, R.color.w_primary_tile, R.color.w_primary_fg, R.color.w_primary_fgvar, R.color.w_primary_accent),
    SECONDARY("Secondary", R.drawable.card_secondary, R.color.w_secondary_bg, R.color.w_secondary_tile, R.color.w_secondary_fg, R.color.w_secondary_fgvar, R.color.w_secondary_accent),
    TERTIARY("Tertiary", R.drawable.card_tertiary, R.color.w_tertiary_bg, R.color.w_tertiary_tile, R.color.w_tertiary_fg, R.color.w_tertiary_fgvar, R.color.w_tertiary_accent),
    SURFACE("Neutral", R.drawable.card_surface, R.color.w_surface_bg, R.color.w_surface_tile, R.color.w_surface_fg, R.color.w_surface_fgvar, R.color.w_surface_accent),
}

enum class Show(val label: String) { IMPORTANT("Important only"), ALL("Everything") }
enum class Transition(val label: String, val layout: Int) {
    NONE("None", R.layout.widget_pulse_none), FADE("Fade", R.layout.widget_pulse_fade), RISE("Rise", R.layout.widget_pulse_rise)
}
enum class Look(val label: String) { COLOR("App colours"), OLED("OLED outline") }
enum class AiEngine(val label: String) { OFF("Off"), LOCAL("On-device"), CLOUD("Gemini API") }
enum class AiStyle(val label: String, val prompt: String) {
    CONCISE("Concise", "Be crisp and factual."),
    FRIENDLY("Friendly", "Sound warm and human, like a helpful friend."),
    PLAYFUL("Playful", "Be lightly witty, but never at the expense of clarity."),
}
/** Gemini API models (Google AI Studio). Flash-Lite is plenty for one-line summaries. */
val AI_MODELS = listOf(
    "gemini-3.5-flash-lite" to "Gemini 3.5 Flash-Lite · fastest",
    "gemini-3.8-flash" to "Gemini 3.8 Flash · smarter",
)

/** Slide lengths; each has its own border-timer animation (see tools/gen_rings.py). */
val INTERVALS = listOf(3, 5, 8, 10, 12)
/** How often (minutes) the Gemini API is asked to triage new notifications; one batched request each time. */
val AI_INTERVALS = listOf(1, 2, 5, 10, 15)

data class Settings(
    val messages: Boolean = true,
    val alerts: Boolean = true,
    val media: Boolean = true,
    val events: Boolean = true,
    val alarm: Boolean = true,
    val intervalSec: Int = 8,
    val tone: Tone = Tone.PRIMARY,
    val hideText: Boolean = false,
    val excluded: Set<String> = emptySet(),
    val show: Show = Show.IMPORTANT,
    val look: Look = Look.COLOR,
    val engine: AiEngine = AiEngine.OFF,
    val aiKey: String = "",
    val aiModel: String = AI_MODELS[0].first,
    val aiStyle: AiStyle = AiStyle.CONCISE,
    val localModelPath: String = "",
    val localModelName: String = "",
    val chargingOnly: Boolean = false,
    val transition: Transition = Transition.NONE,
    /** Gemini API only: hide notifications it rates low priority. */
    val dropLow: Boolean = true,
    val aiIntervalMin: Int = 2,
    /** Urgent (Gemini) items light up the lock screen with a masked full-screen alert, when the phone is lying still. */
    val lockAlert: Boolean = true,
) {
    val aiReady get() = when (engine) { AiEngine.OFF -> false; AiEngine.CLOUD -> aiKey.isNotBlank(); AiEngine.LOCAL -> localModelPath.isNotBlank() && java.io.File(localModelPath).exists() }
    /** Which model the cached summaries belong to. */
    val modelTag get() = if (engine == AiEngine.LOCAL) "local:$localModelName" else aiModel
}

private val Context.ds by preferencesDataStore("pulse")

class Prefs(private val ctx: Context) {
    private object K {
        val messages = booleanPreferencesKey("messages"); val alerts = booleanPreferencesKey("alerts"); val media = booleanPreferencesKey("media")
        val events = booleanPreferencesKey("events"); val alarm = booleanPreferencesKey("alarm"); val interval = intPreferencesKey("interval")
        val tone = stringPreferencesKey("tone"); val hide = booleanPreferencesKey("hide"); val excluded = stringSetPreferencesKey("excluded")
        val show = stringPreferencesKey("show"); val look = stringPreferencesKey("look"); val ai = booleanPreferencesKey("ai"); val engine = stringPreferencesKey("engine")
        val localPath = stringPreferencesKey("localPath"); val localName = stringPreferencesKey("localName"); val charging = booleanPreferencesKey("chargingOnly"); val transition = stringPreferencesKey("transition")
        val aiKey = stringPreferencesKey("aiKey"); val aiModel = stringPreferencesKey("aiModel"); val aiStyle = stringPreferencesKey("aiStyle")
        val dropLow = booleanPreferencesKey("dropLow"); val lockAlert = booleanPreferencesKey("lockAlert"); val aiInterval = intPreferencesKey("aiIntervalMin")
    }
    val flow: Flow<Settings> = ctx.ds.data.map { p ->
        val d = Settings()
        Settings(p[K.messages] ?: d.messages, p[K.alerts] ?: d.alerts, p[K.media] ?: d.media, p[K.events] ?: d.events, p[K.alarm] ?: d.alarm,
            p[K.interval] ?: d.intervalSec, runCatching { Tone.valueOf(p[K.tone]!!) }.getOrDefault(d.tone), p[K.hide] ?: d.hideText, p[K.excluded] ?: d.excluded,
            runCatching { Show.valueOf(p[K.show]!!) }.getOrDefault(d.show), runCatching { Look.valueOf(p[K.look]!!) }.getOrDefault(d.look),
            // The Gemini API engine is retired: the agent (Claude Code) writes the summaries and decides what matters.
            runCatching { AiEngine.valueOf(p[K.engine]!!) }.getOrDefault(d.engine).let { if (it == AiEngine.CLOUD) AiEngine.OFF else it },
            (p[K.aiKey] ?: d.aiKey).takeUnless { it.startsWith("nvapi-") } ?: "",
            (p[K.aiModel] ?: d.aiModel).takeUnless { it.startsWith("nvidia/") } ?: d.aiModel, runCatching { AiStyle.valueOf(p[K.aiStyle]!!) }.getOrDefault(d.aiStyle),
            p[K.localPath] ?: d.localModelPath, p[K.localName] ?: d.localModelName, p[K.charging] ?: d.chargingOnly,
            runCatching { Transition.valueOf(p[K.transition]!!) }.getOrDefault(d.transition),
            p[K.dropLow] ?: d.dropLow, p[K.aiInterval] ?: d.aiIntervalMin, p[K.lockAlert] ?: d.lockAlert)
    }
    fun now(): Settings = runBlocking { flow.first() }
    suspend fun update(f: (Settings) -> Settings) {
        val s = f(flow.first())
        ctx.ds.edit {
            it[K.messages] = s.messages; it[K.alerts] = s.alerts; it[K.media] = s.media; it[K.events] = s.events; it[K.alarm] = s.alarm
            it[K.interval] = s.intervalSec; it[K.tone] = s.tone.name; it[K.hide] = s.hideText; it[K.excluded] = s.excluded
            it[K.show] = s.show.name; it[K.look] = s.look.name; it[K.engine] = s.engine.name; it[K.localPath] = s.localModelPath; it[K.localName] = s.localModelName; it[K.charging] = s.chargingOnly; it[K.transition] = s.transition.name; it[K.aiKey] = s.aiKey.trim(); it[K.aiModel] = s.aiModel.trim(); it[K.aiStyle] = s.aiStyle.name
            it[K.dropLow] = s.dropLow; it[K.aiInterval] = s.aiIntervalMin; it[K.lockAlert] = s.lockAlert
        }
    }
}
