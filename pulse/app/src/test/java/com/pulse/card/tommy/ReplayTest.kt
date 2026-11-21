package com.pulse.card.tommy

import com.pulse.card.tommy.classify.Incoming
import com.pulse.card.tommy.classify.Recent
import com.pulse.card.tommy.classify.RulesClassifier
import com.pulse.card.tommy.data.Priority
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Replays a Tommy CSV export through the real rules (no private data in the repo: pass the file with -Dreplay.csv=/path).
 * Prints how many alerts would buzz per day before and after.
 */
class ReplayTest {
    private fun parse(f: File): List<List<String>> {
        val rows = ArrayList<List<String>>(); val row = ArrayList<String>(); val cell = StringBuilder(); var q = false
        val s = f.readText(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (q) { if (c == '"') { if (i + 1 < s.length && s[i + 1] == '"') { cell.append('"'); i++ } else q = false } else cell.append(c) }
            else when (c) { '"' -> q = true; ',' -> { row += cell.toString(); cell.clear() }; '\n' -> { row += cell.toString(); cell.clear(); rows += ArrayList(row); row.clear() }; '\r' -> {}; else -> cell.append(c) }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += ArrayList(row) }
        return rows
    }

    @Test fun replay() {
        val path = System.getProperty("replay.csv"); assumeTrue(path != null && File(path).exists())
        val all = parse(File(path!!)); val h = all.first()
        val idx = { name: String -> h.indexOf(name) }
        val fmt = SimpleDateFormat("EEE MMM dd HH:mm:ss 'GMT'XXX yyyy", Locale.US)
        data class R(val t: Long, val pkg: String, val app: String, val title: String, val text: String, val passed: Boolean)
        val rows = all.drop(1).filter { it.size >= h.size }.map {
            R(fmt.parse(it[idx("time")])!!.time, it[idx("package")], it[idx("app")], it[idx("title")], it[idx("text")], it[idx("passed")] == "true")
        }.sortedBy { it.t }
        val days = (rows.last().t - rows.first().t) / 86_400_000.0
        val rules = RulesClassifier(); val recent = Recent()
        var buzz = 0; val byApp = HashMap<String, Int>(); val keep = HashMap<String, Int>()
        for (r in rows) {
            val v = rules.classify(Incoming(r.pkg, r.app, r.title, r.text, null, -1, false))
            val passes = v.priority.rank >= Priority.IMPORTANT.rank
            if (!passes) continue
            if (v.priority != Priority.URGENT && recent.quiet(Incoming(r.pkg, r.app, r.title, r.text, null), r.t) != null) continue
            buzz++; byApp.merge(r.app, 1, Int::plus); keep.merge(v.reason, 1, Int::plus)
        }
        val before = rows.count { it.passed }
        println("REPLAY alerts/day before %.0f -> after %.0f".format(before / days, buzz / days))
        println("REPLAY top apps still buzzing: " + byApp.entries.sortedByDescending { it.value }.take(8).joinToString { "${it.key}=${it.value}" })
        println("REPLAY reasons kept: " + keep.entries.sortedByDescending { it.value }.take(8).joinToString { "${it.key}=${it.value}" })
    }
}
