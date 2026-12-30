package com.family.guard.core

import java.util.Calendar

/** What the control decides. SCHEDULE = block only inside the daily hours. */
enum class Mode { SCHEDULE, BLOCK, ALLOW }

/** Everything that decides whether an app is blocked right now. Pure data: easy to test. */
data class Policy(
    val mode: Mode = Mode.SCHEDULE,
    val startMin: Int = 15 * 60,      // 3:00 PM
    val endMin: Int = 21 * 60,        // 9:00 PM
    val apps: Set<String> = emptySet(),
    val pauseUntil: Long = 0,         // a parent paused blocking until this time (epoch ms)
)

object Rules {
    /** Social apps offered at setup; the pre-ticked ones are [DEFAULT_ON]. WhatsApp, phone and SMS are not in this list, so they can never be blocked. */
    val KNOWN_APPS = linkedMapOf(
        "com.instagram.android" to "Instagram", "com.instagram.lite" to "Instagram Lite",
        "com.facebook.katana" to "Facebook", "com.facebook.lite" to "Facebook Lite",
        "com.instagram.barcelona" to "Threads",
        "com.zhiliaoapp.musically" to "TikTok", "com.ss.android.ugc.trill" to "TikTok", "com.zhiliaoapp.musically.go" to "TikTok Lite",
        "com.snapchat.android" to "Snapchat", "com.twitter.android" to "X (Twitter)",
        "com.reddit.frontpage" to "Reddit", "com.pinterest" to "Pinterest",
        "in.mohalla.sharechat" to "ShareChat", "in.mohalla.video" to "Moj", "com.eterno.shortvideos" to "Josh",
        "com.next.innovation.takatak" to "MX TakaTak", "org.telegram.messenger" to "Telegram", "com.discord" to "Discord",
        "com.google.android.youtube" to "YouTube", "com.facebook.orca" to "Messenger",
    )
    /** Ticked by default: Facebook, Instagram, YouTube and Snapchat. Everything else is an optional tick. */
    val DEFAULT_ON = setOf("com.facebook.katana", "com.facebook.lite", "com.instagram.android", "com.instagram.lite", "com.google.android.youtube", "com.snapchat.android")

    /** Sites blocked in browsers while blocking is on, matched against the address bar. */
    val SITES = mapOf(
        "instagram.com" to "com.instagram.android", "facebook.com" to "com.facebook.katana", "fb.com" to "com.facebook.katana",
        "threads.net" to "com.instagram.barcelona", "threads.com" to "com.instagram.barcelona", "tiktok.com" to "com.zhiliaoapp.musically",
        "snapchat.com" to "com.snapchat.android", "twitter.com" to "com.twitter.android", "x.com" to "com.twitter.android",
        "reddit.com" to "com.reddit.frontpage", "pinterest.com" to "com.pinterest", "sharechat.com" to "in.mohalla.sharechat",
        "youtube.com" to "com.google.android.youtube", "youtu.be" to "com.google.android.youtube",
    )

    fun minuteOfDay(now: Long): Int = Calendar.getInstance().run { timeInMillis = now; get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE) }

    fun inWindow(startMin: Int, endMin: Int, minute: Int): Boolean = when {
        startMin == endMin -> false
        startMin < endMin -> minute in startMin until endMin
        else -> minute >= startMin || minute < endMin          // crosses midnight, e.g. 22:00–06:00
    }

    /** Is blocking in force at this moment? */
    fun blockingNow(p: Policy, now: Long, minute: Int = minuteOfDay(now)): Boolean = when {
        now < p.pauseUntil -> false
        p.mode == Mode.ALLOW -> false
        p.mode == Mode.BLOCK -> true
        else -> inWindow(p.startMin, p.endMin, minute)
    }

    fun isBlocked(p: Policy, pkg: String, now: Long, minute: Int = minuteOfDay(now)) = pkg in p.apps && blockingNow(p, now, minute)

    /** Which blocked app a browser address belongs to, or null. Matches the host and its subdomains only. */
    fun siteApp(p: Policy, url: String): String? {
        val host = url.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore('?').substringBefore(':')
        if (host.isEmpty() || ' ' in host) return null
        return SITES.entries.firstOrNull { (site, app) -> (host == site || host.endsWith(".$site")) && app in p.apps }?.value
    }

    fun fmt(min: Int): String { val h = min / 60; val m = min % 60; val h12 = if (h % 12 == 0) 12 else h % 12
        return "$h12:${m.toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}" }

    /** One line for people: what is happening and until when. */
    fun describe(p: Policy, now: Long, minute: Int = minuteOfDay(now)): String = when {
        now < p.pauseUntil -> "Paused for ${((p.pauseUntil - now) / 60000 + 1)} min"
        p.mode == Mode.ALLOW -> "Social apps are allowed"
        p.mode == Mode.BLOCK -> "Social apps are blocked"
        inWindow(p.startMin, p.endMin, minute) -> "Social apps are blocked until ${fmt(p.endMin)}"
        else -> "Social apps are allowed. Blocked ${fmt(p.startMin)} – ${fmt(p.endMin)}"
    }
}

/**
 * The control page: any web page (plain HTML is fine) that contains lines like
 *   MODE: SCHEDULE      (or BLOCK, or ALLOW)
 *   HOURS: 15:00-21:00  (optional; 24-hour times)
 * Lines at the top apply to every phone. A "DEVICE: name" line starts a section that applies only
 * to the phone with that device name and overrides the top:
 *   DEVICE: riya
 *   MODE: BLOCK
 * Everything else on the page is ignored.
 */
data class Remote(val mode: Mode?, val startMin: Int?, val endMin: Int?, val matchedDevice: Boolean = false)

object ControlPage {
    private val mode = Regex("""MODE\s*[:=]\s*(SCHEDULE|BLOCK|ALLOW)\b""", RegexOption.IGNORE_CASE)
    private val hours = Regex("""HOURS\s*[:=]\s*(\d{1,2})(?::(\d{2}))?\s*(?:-|–|to)\s*(\d{1,2})(?::(\d{2}))?""", RegexOption.IGNORE_CASE)
    private val device = Regex("""DEVICE\s*[:=]\s*([A-Za-z0-9_.-]+)""", RegexOption.IGNORE_CASE)

    fun cleanName(n: String) = n.trim().lowercase().replace(Regex("[^a-z0-9_.-]"), "")

    private fun section(text: String): Remote {
        val m = mode.find(text)?.groupValues?.get(1)?.uppercase()?.let(Mode::valueOf)
        val h = hours.find(text)?.groupValues
        fun min(hh: String, mm: String) = (hh.toInt() * 60 + (mm.toIntOrNull() ?: 0)).takeIf { hh.toInt() in 0..24 && (mm.toIntOrNull() ?: 0) in 0..59 }?.let { it % 1440 }
        val s = h?.let { min(it[1], it[2]) }; val e = h?.let { min(it[3], it[4]) }
        return if (s != null && e != null) Remote(m, s, e) else Remote(m, null, null)
    }

    fun parse(page: String, deviceName: String = ""): Remote {
        val text = page.replace(Regex("(?s)<!--.*?-->"), " ").replace(Regex("(?s)<(script|style)\\b.*?</\\1>"), " ").replace(Regex("<[^>]+>"), " ")
        val marks = device.findAll(text).toList()
        val all = section(if (marks.isEmpty()) text else text.substring(0, marks[0].range.first))
        val me = cleanName(deviceName)
        val i = if (me.isEmpty()) -1 else marks.indexOfFirst { cleanName(it.groupValues[1]) == me }
        if (i < 0) return all
        val mine = section(text.substring(marks[i].range.last + 1, marks.getOrNull(i + 1)?.range?.first ?: text.length))
        // The device's own lines win; anything it leaves out comes from the top of the page.
        return Remote(mine.mode ?: all.mode, mine.startMin ?: all.startMin, if (mine.startMin != null) mine.endMin else all.endMin, matchedDevice = true)
    }
}
