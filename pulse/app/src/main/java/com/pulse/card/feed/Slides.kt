package com.pulse.card.feed

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.pulse.card.R
import com.pulse.card.data.Settings
import java.text.SimpleDateFormat
import java.util.*

/** One page of the card. Built once, drawn by both the widget and the in-app preview. */
data class Slide(
    val id: String,               // feed key, or "event:<id>" / "alarm:<time>" / "greeting"
    val kind: String,
    val eyebrow: String,          // app name / section
    val pkg: String?,             // app icon source
    @DrawableRes val icon: Int,   // fallback / info icon
    val time: String,
    val title: String,
    val text: String,
    val badge: String?,
    val avatar: Bitmap?,          // photo / album art; null = draw an icon or initial
    val round: Boolean = true,    // circle (people) vs rounded square (album art)
    val intent: PendingIntent? = null,
    val fallback: Intent? = null,
    val colorPkg: String? = pkg,  // whose icon colour paints this slide (null = wallpaper)
    val ai: Boolean = false,      // text rewritten by AI (on-device or Gemini API)
    val urgent: Boolean = false,  // Gemini rated it urgent: the card pulses
    // Cards the agent composed for the watch: its own icon (an emoji), colour, vibration and the masked label for the watch face.
    val emoji: String? = null, val tint: Int? = null, val vibe: String = "", val wake: Boolean = false, val label: String = "", val expires: Long = 0,
    val buttons: List<String> = emptyList(),   // labels of the buttons that act on the source notification
) {
    /** Big image is a person / album art, so the small app icon in the header adds context. */
    val heroIsPerson get() = avatar != null || kind == "message" || kind == "call"
}

object Slides {
    private const val MAX = 10
    /** Tommy's rules, applied to everything the card and the watch show (also older "Earlier" items, and right after a rule change). */
    private val tommyRules = com.pulse.card.tommy.classify.RulesClassifier()
    private fun tommyAllows(i: FeedItem) = tommyRules.classify(com.pulse.card.tommy.classify.Incoming(
        i.pkg, i.app, i.title, i.text, null, -1, i.kind == Kind.MESSAGE)).priority.rank >= com.pulse.card.tommy.data.Priority.IMPORTANT.rank

    fun build(ctx: Context, s: Settings, feed: List<FeedItem> = Feed.items.value, now: Long = System.currentTimeMillis()): List<Slide> {
        val items = candidates(s, feed, now)

        // Order: newest important thing, then what's playing, then the rest.
        val main = items.filter { it.kind != Kind.MEDIA }.map { item(ctx, it, s) }
            .distinctBy { it.title to it.text }   // same text twice (re-posted or mirrored notifications) shows once
            .take(if (s.show == com.pulse.card.data.Show.ALL) MAX - 2 else MAX - 4)
        val music = items.firstOrNull { it.kind == Kind.MEDIA }?.let { media(ctx, it) }
        // The agent's watch cards also show here, unless the card is about a notification this card already shows (same notification,
        // or the same sender): one missed call is one slide, not two.
        val shown = items.map { it.key }.toSet(); val senders = items.map { it.title.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val sources = com.pulse.card.agent.AgentPolicy.liveAlerts(now).associate { it.id to it.srcKey }
        val extra = agentAlerts(ctx, now).filter { a -> sources[a.id].orEmpty() !in shown && a.title.trim().lowercase() !in senders }
        // An agent card leads only while it is new (45 minutes); after that it gives way to what has arrived since.
        val raised = com.pulse.card.agent.AgentPolicy.liveAlerts(now).associate { it.id to it.time }
        val (newCards, olderCards) = extra.partition { now - (raised[it.id] ?: 0L) < 45 * 60_000L }
        val out = (newCards + main.take(1) + listOfNotNull(music) + main.drop(1) + olderCards).toMutableList()

        if (s.events) nextEvent(ctx, now)?.let { out += it }
        if (s.alarm) nextAlarm(ctx, now)?.let { out += it }
        out += greeting(ctx, items.count { it.active && (it.kind == Kind.MESSAGE || it.kind == Kind.CALL) }, now)
        return out.take(MAX)
    }

    /** Feed items that may become slides, best first. */
    fun candidates(s: Settings, feed: List<FeedItem> = Feed.items.value, now: Long = System.currentTimeMillis()): List<FeedItem> {
        val agentOnly = com.pulse.card.agent.Agent.active()
        fun priority(it: FeedItem) = when (learned(it)) { "urgent" -> Ai.URGENT; null -> note(it, s)?.priority ?: Ai.NORMAL; else -> Ai.NORMAL }
        return feed.filter { it.pkg !in s.excluded }
            .filter { Feed.fresh(it, now) }                                             // old news leaves the card by itself, even if it is still in the shade
            .filter { !(it.muted && s.show == com.pulse.card.data.Show.IMPORTANT) }   // Tommy muted it
            .filter { learned(it) !in setOf("quiet", "mute") }                          // your agent learned this is noise
            .filter { !Sensitive.looksLikeCode(it) }                                    // verification codes never go on the widget or the watch
            .filter { s.show == com.pulse.card.data.Show.ALL || it.kind == Kind.MEDIA || it.pkg == ContextBridge.CLIENT || tommyAllows(it) }   // promos, gate logs, chatter: never on the card
            // With the agent on, the card shows only what the agent has read and written up. A raw notification never appears here:
            // it waits for the agent's next wake-up, and shows with the agent's own line, or not at all.
            // (What the Avinash Claude agent sends is already an agent's own words, so it shows as it is.)
            .filter { it.kind == Kind.MEDIA || !agentOnly || it.pkg == ContextBridge.CLIENT || com.pulse.card.agent.AgentNotes.get(it) != null }
            .filter { com.pulse.card.agent.AgentNotes.get(it)?.priority != Ai.LOW }                // your agent read it: not worth a card
            // No repeats: one slide per chat / sender (the latest), and one per identical text (mirrored or re-posted).
            .sortedByDescending { it.time }
            .distinctBy { if (it.kind == Kind.MEDIA) it.key else "${it.pkg}|${it.title.trim().lowercase()}" }
            .distinctBy { if (it.kind == Kind.MEDIA || it.text.isBlank()) it.key else it.text.trim().lowercase() }
            .filter { when (it.kind) {
                Kind.MESSAGE, Kind.CALL -> s.messages
                Kind.MEDIA -> s.media && it.active
                Kind.EMAIL, Kind.ALERT -> s.alerts && it.active && (s.show == com.pulse.card.data.Show.ALL || it.important)
            } }
            // Newest first. People and what the agent marked high get a head start, but an hour-old item never outranks a much newer one for long.
            .sortedWith(compareByDescending<FeedItem> { it.active }.thenByDescending {
                it.time + (if (priority(it) == Ai.URGENT) 30 * 60_000L else 0L) + (if (it.kind == Kind.MESSAGE || it.kind == Kind.CALL) 20 * 60_000L else 0L) })
    }

    private fun hm(t: Long) = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(t))
    private fun launch(ctx: Context, pkg: String) = ctx.packageManager.getLaunchIntentForPackage(pkg)

    /** What is known about this notification: the agent's note, or an on-device summary if you use one. */
    private fun note(i: FeedItem, s: Settings): Ai.Result? = com.pulse.card.agent.AgentNotes.get(i) ?: Ai.cached(i, s)

    private fun item(ctx: Context, i: FeedItem, s: Settings) = note(i, s).let { ai -> Slide(
        id = i.key, kind = i.kind.name.lowercase(), eyebrow = i.app + if (i.count > 1 && i.kind == Kind.MESSAGE) " · ${i.count} new" else "", pkg = i.pkg,
        icon = when (i.kind) { Kind.CALL -> R.drawable.ic_call; Kind.EMAIL -> R.drawable.ic_mail; Kind.MESSAGE -> R.drawable.ic_chat; else -> R.drawable.ic_bell },
        time = hm(i.time),
        title = i.title.ifBlank { i.app },
        text = if (s.hideText && i.kind == Kind.MESSAGE) "New message" else ai?.line ?: i.text,
        badge = ai?.action ?: when {
            i.kind == Kind.CALL -> "Call back"
            !i.active -> "Earlier"
            i.kind == Kind.MESSAGE -> "Reply"
            i.kind == Kind.EMAIL -> "Open"
            else -> null
        },
        avatar = i.avatar, intent = i.intent, fallback = launch(ctx, i.pkg), ai = ai != null, urgent = when (learned(i)) { "urgent" -> true; null -> ai?.priority == Ai.URGENT; else -> false },
    ) }

    /** What your agent decided for this kind of notification (null: no rule, Gemini's rating stands). */
    private fun learned(i: FeedItem) = com.pulse.card.agent.AgentPolicy.match(i.pkg, i.title, i.text)?.level

    /** Alerts the agent raised itself: urgent cards, so they flash the watch like any other urgent item. */
    private fun agentAlerts(ctx: Context, now: Long) = com.pulse.card.agent.AgentPolicy.liveAlerts(now).filter { it.id !in Feed.hidden.value }.map { a ->
        val app = a.icon.removePrefix("app:").takeIf { a.icon.startsWith("app:") && runCatching { ctx.packageManager.getApplicationInfo(it, 0) }.isSuccess }
        Slide(a.id, "alert", if (a.source == "agent") "Tommy agent" else a.source, app ?: ctx.packageName, R.drawable.ic_bell, hm(a.time), a.title, a.text, a.label, null,
            fallback = ctx.packageManager.getLaunchIntentForPackage(app ?: ctx.packageName), urgent = a.wake,
            emoji = if (app == null) a.icon.removePrefix("app:").ifBlank { "🔔" } else null, tint = com.pulse.card.agent.AgentPolicy.colorOf(a.color), vibe = a.vibe, wake = a.wake, label = a.label, expires = a.expires, buttons = a.buttons.map { it.label })
    }

    /** What the watch gets: only the cards the agent composed (or its urgent rules fired). Nothing else reaches the wrist. */
    fun watch(ctx: Context, now: Long = System.currentTimeMillis()): List<Slide> = agentAlerts(ctx, now).asReversed()

    private fun media(ctx: Context, i: FeedItem) = Slide(i.key, "media", i.app, i.pkg, R.drawable.ic_music, "", i.title, i.text.ifBlank { "Now playing" },
        "Now playing", i.avatar, round = false, intent = i.intent, fallback = launch(ctx, i.pkg))

    private fun nextEvent(ctx: Context, now: Long): Slide? {
        if (ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath("$now").appendPath("${now + 2 * 86_400_000L}").build()
        return runCatching { ctx.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.EVENT_LOCATION),
            "${CalendarContract.Instances.END} > ? AND ${CalendarContract.Instances.ALL_DAY} = 0", arrayOf("$now"), "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            if (!c.moveToFirst()) return@use null
            val begin = c.getLong(1); val loc = c.getString(4).orEmpty()
            val day = if (SimpleDateFormat("yyyyMMdd", Locale.US).run { format(Date(begin)) == format(Date(now)) }) "Today" else "Tomorrow"
            val mins = (begin - now) / 60_000
            val id = "event:${c.getLong(3)}:$begin"
            if (id in Feed.hidden.value) return@use null
            Slide(id, "event", "Up next", null, R.drawable.ic_sig_calendar, "", c.getString(0) ?: "Event",
                "$day at ${hm(begin)}" + if (loc.isNotBlank()) " · $loc" else "",
                if (mins in 0..59) "In $mins min" else if (begin < now) "Now" else day, null,
                fallback = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, c.getLong(3))).let { it },
                colorPkg = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, c.getLong(3))), 0)?.activityInfo?.packageName)
        } }.getOrNull()
    }

    private fun nextAlarm(ctx: Context, now: Long): Slide? {
        val a = ctx.getSystemService(AlarmManager::class.java).nextAlarmClock ?: return null
        if (a.triggerTime - now > 24 * 3600_000L) return null
        val h = (a.triggerTime - now) / 3600_000; val m = ((a.triggerTime - now) / 60_000) % 60
        val id = "alarm:${a.triggerTime}"
        if (id in Feed.hidden.value) return null
        return Slide(id, "alarm", "Alarm", null, R.drawable.ic_sig_alarm, "", hm(a.triggerTime), "Rings in ${if (h > 0) "${h}h " else ""}${m}m", "Set", null,
            intent = a.showIntent, fallback = Intent(AlarmClock.ACTION_SHOW_ALARMS), colorPkg = a.showIntent?.creatorPackage)
    }

    private fun greeting(ctx: Context, waiting: Int, now: Long): Slide {
        val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        val hello = when (h) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Late night" }
        return Slide("greeting", "greeting", SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(now)), null,
            if (h in 6..18) R.drawable.ic_sun else R.drawable.ic_moon, "", hello,
            if (waiting == 0) "You're all caught up. Nothing needs you right now." else "$waiting conversation${if (waiting == 1) "" else "s"} waiting for you.",
            if (waiting == 0) "All clear" else "$waiting waiting", null, fallback = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName))
    }
}
