package com.signal.widgets.data

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import com.signal.widgets.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Signal(val label: String, val hint: String, @DrawableRes val icon: Int) {
    CLOCK("Clock", "Live time", R.drawable.ic_sig_clock),
    DATE("Date", "Day and date", R.drawable.ic_sig_date),
    BATTERY("Battery", "Level and charging", R.drawable.ic_sig_battery),
    ALARM("Next alarm", "From your clock app", R.drawable.ic_sig_alarm),
    CALENDAR("Next event", "From your calendar", R.drawable.ic_sig_calendar),
    NOTIFS("Notifications", "How many are waiting", R.drawable.ic_sig_notifs),
    COUNTDOWN("Countdown", "Days until a date", R.drawable.ic_sig_countdown),
    NOTE("Note", "Your own text", R.drawable.ic_sig_note),
    NETWORK("Network", "Wi-Fi or mobile", R.drawable.ic_sig_network),
    DND("Sound", "Ring, vibrate, silent, DND", R.drawable.ic_sig_ring),
    STORAGE("Storage", "Free space", R.drawable.ic_sig_storage),
    MEMORY("Memory", "Free RAM", R.drawable.ic_sig_memory),
    UPTIME("Uptime", "Since last restart", R.drawable.ic_sig_uptime),
    WEEK("Week", "Week number", R.drawable.ic_sig_week),
}

enum class Layout(val label: String) { HERO("Hero"), GRID("Grid"), LIST("List") }

/** Colour roles, all taken from the wallpaper (Material You) palette on Android 12+. */
enum class Tone(val label: String, @ColorRes val bg: Int, @ColorRes val tile: Int, @ColorRes val fg: Int, @ColorRes val fgVar: Int, @ColorRes val accent: Int) {
    SURFACE("Neutral", R.color.w_surface_bg, R.color.w_surface_tile, R.color.w_surface_fg, R.color.w_surface_fgvar, R.color.w_surface_accent),
    PRIMARY("Primary", R.color.w_primary_bg, R.color.w_primary_tile, R.color.w_primary_fg, R.color.w_primary_fgvar, R.color.w_primary_accent),
    SECONDARY("Secondary", R.color.w_secondary_bg, R.color.w_secondary_tile, R.color.w_secondary_fg, R.color.w_secondary_fgvar, R.color.w_secondary_accent),
    TERTIARY("Tertiary", R.color.w_tertiary_bg, R.color.w_tertiary_tile, R.color.w_tertiary_fg, R.color.w_tertiary_fgvar, R.color.w_tertiary_accent),
    CLEAR("Clear", R.color.w_clear_bg, R.color.w_clear_tile, R.color.w_clear_fg, R.color.w_clear_fgvar, R.color.w_clear_accent),
}

enum class TextSize(val label: String, val scale: Float) { SMALL("Small", 0.88f), MEDIUM("Medium", 1f), LARGE("Large", 1.14f) }

data class SignalItem(val signal: Signal, val param: String = "")

data class WidgetConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "My widget",
    val items: List<SignalItem> = listOf(SignalItem(Signal.CLOCK), SignalItem(Signal.DATE), SignalItem(Signal.BATTERY)),
    val layout: Layout = Layout.HERO,
    val tone: Tone = Tone.PRIMARY,
    val textSize: TextSize = TextSize.MEDIUM,
    val showLabels: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("layout", layout.name).put("tone", tone.name)
        .put("textSize", textSize.name).put("labels", showLabels)
        .put("items", JSONArray().also { a -> items.forEach { a.put(JSONObject().put("s", it.signal.name).put("p", it.param)) } })

    companion object {
        private inline fun <reified E : Enum<E>> e(v: String?, d: E) = runCatching { enumValueOf<E>(v!!) }.getOrDefault(d)
        fun from(o: JSONObject) = WidgetConfig(
            id = o.getString("id"), name = o.optString("name", "My widget"),
            items = o.getJSONArray("items").let { a -> (0 until a.length()).mapNotNull { i -> val x = a.getJSONObject(i)
                runCatching { SignalItem(Signal.valueOf(x.getString("s")), x.optString("p", "")) }.getOrNull() } },
            layout = e(o.optString("layout"), Layout.HERO), tone = e(o.optString("tone"), Tone.PRIMARY),
            textSize = e(o.optString("textSize"), TextSize.MEDIUM), showLabels = o.optBoolean("labels", true),
        )

        val TEMPLATES = listOf(
            WidgetConfig(id = "tpl-glance", name = "At a glance", items = listOf(SignalItem(Signal.CLOCK), SignalItem(Signal.DATE), SignalItem(Signal.BATTERY), SignalItem(Signal.ALARM)), layout = Layout.HERO, tone = Tone.PRIMARY),
            WidgetConfig(id = "tpl-day", name = "My day", items = listOf(SignalItem(Signal.CALENDAR), SignalItem(Signal.ALARM), SignalItem(Signal.NOTIFS)), layout = Layout.LIST, tone = Tone.SECONDARY),
            WidgetConfig(id = "tpl-device", name = "Device", items = listOf(SignalItem(Signal.BATTERY), SignalItem(Signal.STORAGE), SignalItem(Signal.MEMORY), SignalItem(Signal.NETWORK)), layout = Layout.GRID, tone = Tone.SURFACE),
            WidgetConfig(id = "tpl-clock", name = "Big clock", items = listOf(SignalItem(Signal.CLOCK), SignalItem(Signal.DATE)), layout = Layout.HERO, tone = Tone.CLEAR, showLabels = false, textSize = TextSize.LARGE),
            WidgetConfig(id = "tpl-countdown", name = "Countdown", items = listOf(SignalItem(Signal.COUNTDOWN, "2027-01-01|New Year"), SignalItem(Signal.WEEK)), layout = Layout.HERO, tone = Tone.TERTIARY),
        )
    }
}
