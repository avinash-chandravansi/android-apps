package com.signal.widgets.render

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.signal.widgets.data.Signal
import com.signal.widgets.data.SignalItem
import com.signal.widgets.widget.CountListener
import java.text.SimpleDateFormat
import java.util.*

/** A rendered signal: big value, small caption, 0..1 progress for bars (or null). */
data class Reading(val value: String, val caption: String, val progress: Float? = null)

object Signals {
    fun read(c: Context, item: SignalItem): Reading = runCatching { when (item.signal) {
        Signal.CLOCK -> Reading(SimpleDateFormat("h:mm", Locale.getDefault()).format(Date()), SimpleDateFormat("a", Locale.getDefault()).format(Date()).lowercase())
        Signal.DATE -> Reading(SimpleDateFormat("EEEE", Locale.getDefault()).format(Date()), SimpleDateFormat("d MMMM", Locale.getDefault()).format(Date()))
        Signal.BATTERY -> {
            val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val sc = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (lvl < 0) 0 else lvl * 100 / sc
            val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            Reading("$pct%", if (charging) "charging" else "battery", pct / 100f)
        }
        Signal.STORAGE -> { val s = StatFs(Environment.getDataDirectory().path); val free = s.availableBytes; val total = s.totalBytes
            Reading(gb(free), "free of ${gb(total)}", 1f - free.toFloat() / total) }
        Signal.MEMORY -> { val mi = ActivityManager.MemoryInfo(); c.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
            Reading(gb(mi.availMem), "RAM free", 1f - mi.availMem.toFloat() / mi.totalMem) }
        Signal.NETWORK -> { val cm = c.getSystemService(ConnectivityManager::class.java); val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when { caps == null -> Reading("Offline", "no connection")
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Reading("Wi-Fi", "connected")
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Reading("Mobile", "cellular data")
                else -> Reading("Online", "connected") } }
        Signal.ALARM -> { val a = c.getSystemService(AlarmManager::class.java).nextAlarmClock
            if (a == null) Reading("None", "no alarm set") else Reading(SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(a.triggerTime)), SimpleDateFormat("EEE", Locale.getDefault()).format(Date(a.triggerTime))) }
        Signal.CALENDAR -> nextEvent(c)
        Signal.NOTIFS -> { val n = CountListener.count.value; if (n < 0) Reading("—", "grant access") else Reading("$n", if (n == 1) "notification" else "notifications") }
        Signal.DND -> { val nm = c.getSystemService(NotificationManager::class.java); val am = c.getSystemService(AudioManager::class.java)
            when { nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN -> Reading("DND", "do not disturb")
                am.ringerMode == AudioManager.RINGER_MODE_SILENT -> Reading("Silent", "ringer off")
                am.ringerMode == AudioManager.RINGER_MODE_VIBRATE -> Reading("Vibrate", "ringer")
                else -> Reading("Ring", "volume ${am.getStreamVolume(AudioManager.STREAM_RING) * 100 / am.getStreamMaxVolume(AudioManager.STREAM_RING)}%") } }
        Signal.COUNTDOWN -> { val (dateStr, label) = item.param.split("|").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
            val target = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr) }.getOrNull()
            if (target == null) Reading("Set a date", "tap to edit") else {
                val days = ((target.time - startOfToday()) / 86_400_000L).toInt()
                Reading(if (days == 0) "Today" else if (days < 0) "${-days}d ago" else "$days days", label.ifBlank { dateStr }) } }
        Signal.NOTE -> Reading(item.param.ifBlank { "Your note" }, "")
        Signal.UPTIME -> { val h = SystemClock.elapsedRealtime() / 3_600_000; Reading(if (h >= 48) "${h / 24}d ${h % 24}h" else "${h}h ${(SystemClock.elapsedRealtime() / 60_000) % 60}m", "uptime") }
        Signal.WEEK -> { val cal = Calendar.getInstance(); Reading("W${cal.get(Calendar.WEEK_OF_YEAR)}", "day ${cal.get(Calendar.DAY_OF_YEAR)} of ${cal.getActualMaximum(Calendar.DAY_OF_YEAR)}") }
    } }.getOrElse { Reading("—", item.signal.label.lowercase()) }

    private fun gb(b: Long) = String.format(Locale.US, "%.1f GB", b / 1e9)
    private fun startOfToday() = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private fun nextEvent(c: Context): Reading {
        if (ContextCompat.checkSelfPermission(c, android.Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return Reading("—", "grant calendar access")
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath("$now").appendPath("${now + 7 * 86_400_000L}").build()
        c.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
            "${CalendarContract.Instances.END} > ?", arrayOf("$now"), "${CalendarContract.Instances.BEGIN} ASC LIMIT 1")?.use { cur ->
            if (cur.moveToFirst()) {
                val title = cur.getString(0) ?: "(untitled)"; val begin = cur.getLong(1); val allDay = cur.getInt(2) == 1
                val d = Date(begin); val today = SimpleDateFormat("yyyyMMdd", Locale.US).let { it.format(d) == it.format(Date()) }
                val whenStr = if (allDay) (if (today) "all day today" else SimpleDateFormat("EEE", Locale.getDefault()).format(d)) else (if (today) SimpleDateFormat("h:mm a", Locale.getDefault()).format(d) else SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(d))
                return Reading(title, whenStr)
            }
        }
        return Reading("Free", "no events this week")
    }
}
