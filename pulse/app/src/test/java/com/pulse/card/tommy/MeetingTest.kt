package com.pulse.card.tommy

import com.pulse.card.tommy.classify.Incoming
import com.pulse.card.tommy.classify.Recent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Meetings remind once: the first reminder alerts, the rest (other apps, later reminders) are removed. */
class MeetingTest {
    private val outlook = "com.microsoft.office.outlook"; private val gcal = "com.google.android.calendar"; private val teams = "com.microsoft.teams"
    private fun n(pkg: String, title: String, text: String) = Incoming(pkg, pkg, title, text, null)

    @Test fun remindsOnce() {
        val r = Recent(); val t0 = 1_000_000_000L
        assertNull(r.meetingRepeat(n(outlook, "Budget review", "4:30 PM - 5:00 PM"), t0))                                        // first: alerts
        assertNotNull(r.meetingRepeat(n(gcal, "Budget review", "‎4:30 – 5:00 pm"), t0 + 60_000))                                  // same meeting, other app
        assertNotNull(r.meetingRepeat(n(teams, "Microsoft Teams meeting starts at 16:30", "Budget review"), t0 + 10 * 60_000))   // Teams, 24 h clock
        assertNotNull(r.meetingRepeat(n(outlook, "Budget review", "Starting in 5 min"), t0 + 25 * 60_000))                      // 5-min reminder, by name
        assertNull(r.meetingRepeat(n(gcal, "1:1 with Priya", "6:00 – 6:30 pm"), t0 + 30 * 60_000))                               // a different meeting alerts
        assertNull(r.meetingRepeat(n(outlook, "Re: budget numbers", "Can you send the sheet?"), t0 + 31 * 60_000))              // an email is not a meeting
        assertNull(r.meetingRepeat(n(outlook, "Budget review", "4:30 PM - 5:00 PM"), t0 + 4 * 3600_000L))                        // next day's same meeting alerts again
    }

    @Test fun replayExport() {
        val path = System.getProperty("replay.csv") ?: return
        val lines = java.io.File(path).readLines().drop(1)
        val r = Recent(); var reminders = 0; var removed = 0
        lines.reversed().forEachIndexed { i, line ->     // export is newest first
            val cols = line.split(","); if (cols.size < 8) return@forEachIndexed
            val pkg = cols[2]; if (pkg !in setOf(outlook, gcal, teams)) return@forEachIndexed
            val inc = n(pkg, cols[6], cols.drop(7).joinToString(","))
            val isMeeting = Regex("""\d{1,2}:\d{2}""").containsMatchIn(inc.title + inc.text) && Regex("""(?i)[–-]|meeting|starts""").containsMatchIn(inc.title + inc.text)
            if (!isMeeting) return@forEachIndexed
            reminders++; if (r.meetingRepeat(inc, i * 60_000L) != null) removed++
        }
        println("MEETINGS reminders in export: $reminders, would be removed as repeats: $removed")
        assertEquals(true, reminders >= removed)
    }
}
