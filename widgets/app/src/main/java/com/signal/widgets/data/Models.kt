package com.signal.widgets.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Signal(val label: String, val icon: String, val hint: String) {
    CLOCK("Clock", "🕒", "Live time"),
    DATE("Date", "📅", "Day, date, month"),
    BATTERY("Battery", "🔋", "Level and charging"),
    STORAGE("Storage", "💾", "Free space"),
    MEMORY("Memory", "🧠", "Free RAM"),
    NETWORK("Network", "📶", "Wi-Fi / mobile / offline"),
    ALARM("Next alarm", "⏰", "From the Clock app"),
    CALENDAR("Next event", "🗓️", "Needs calendar permission"),
    NOTIFS("Notifications", "🔔", "Active count; needs notification access"),
    DND("Sound mode", "🔕", "Ring / vibrate / silent / DND"),
    COUNTDOWN("Countdown", "⏳", "Days until a date you set"),
    NOTE("Note", "📝", "Your own text"),
    UPTIME("Uptime", "⏱️", "Since last reboot"),
    WEEK("Week", "🗂️", "Week number and day of year"),
}

enum class Layout(val label: String) { LIST("List"), GRID("Grid"), HERO("Hero") }

data class SignalItem(val signal: Signal, val showLabel: Boolean = true, val showIcon: Boolean = true, val param: String = "")

data class WidgetConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "My widget",
    val items: List<SignalItem> = listOf(SignalItem(Signal.CLOCK), SignalItem(Signal.DATE), SignalItem(Signal.BATTERY)),
    val layout: Layout = Layout.HERO,
    val bg: Int = 0xFF101318.toInt(),
    val bgAlpha: Int = 230,          // 0..255
    val radius: Int = 24,            // dp
    val text: Int = 0xFFFFFFFF.toInt(),
    val accent: Int = 0xFF5CE2B0.toInt(),
    val scale: Int = 100,            // percent
    val padding: Int = 14,           // dp
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("layout", layout.name).put("bg", bg).put("bgAlpha", bgAlpha)
        .put("radius", radius).put("text", text).put("accent", accent).put("scale", scale).put("padding", padding)
        .put("items", JSONArray().also { a -> items.forEach { a.put(JSONObject().put("s", it.signal.name).put("l", it.showLabel).put("i", it.showIcon).put("p", it.param)) } })

    companion object {
        fun from(o: JSONObject) = WidgetConfig(
            o.getString("id"), o.optString("name", "My widget"),
            o.getJSONArray("items").let { a -> List(a.length()) { i -> val x = a.getJSONObject(i); SignalItem(Signal.valueOf(x.getString("s")), x.optBoolean("l", true), x.optBoolean("i", true), x.optString("p", "")) } },
            Layout.valueOf(o.optString("layout", "HERO")), o.optInt("bg"), o.optInt("bgAlpha", 230), o.optInt("radius", 24), o.optInt("text"), o.optInt("accent"), o.optInt("scale", 100), o.optInt("padding", 14),
        )

        val PRESETS = listOf(
            WidgetConfig(name = "Glance", items = listOf(SignalItem(Signal.CLOCK), SignalItem(Signal.DATE), SignalItem(Signal.BATTERY), SignalItem(Signal.ALARM)), layout = Layout.HERO),
            WidgetConfig(name = "Device", items = listOf(SignalItem(Signal.BATTERY), SignalItem(Signal.STORAGE), SignalItem(Signal.MEMORY), SignalItem(Signal.NETWORK)), layout = Layout.GRID, accent = 0xFF9DB4FF.toInt()),
            WidgetConfig(name = "Agenda", items = listOf(SignalItem(Signal.CALENDAR), SignalItem(Signal.ALARM), SignalItem(Signal.NOTIFS)), layout = Layout.LIST, accent = 0xFFFFB86B.toInt()),
            WidgetConfig(name = "Minimal clock", items = listOf(SignalItem(Signal.CLOCK, showLabel = false, showIcon = false), SignalItem(Signal.DATE, showLabel = false, showIcon = false)), layout = Layout.HERO, bgAlpha = 0),
            WidgetConfig(name = "Countdown", items = listOf(SignalItem(Signal.COUNTDOWN, param = "2027-01-01|New year"), SignalItem(Signal.WEEK)), layout = Layout.HERO, bg = 0xFF2C3E8F.toInt(), accent = 0xFFFFFFFF.toInt()),
        )
    }
}
