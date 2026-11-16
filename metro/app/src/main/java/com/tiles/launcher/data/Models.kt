package com.tiles.launcher.data

import androidx.compose.ui.graphics.Color

enum class TileSize(val w: Int, val h: Int, val label: String) { SMALL(1, 1, "small"), MEDIUM(2, 2, "medium"), WIDE(4, 2, "wide");
    fun next() = entries[(ordinal + 1) % entries.size]
}

/** Built-in live tiles that aren't plain app shortcuts. */
enum class TileKind { APP, CLOCK, CALENDAR }

data class Tile(val id: String, val pkg: String, val size: TileSize, val kind: TileKind = TileKind.APP)

data class AppInfo(val label: String, val pkg: String, val activity: String)

data class Notif(val pkg: String, val title: String, val text: String, val time: Long)

/** The classic Windows Phone accent palette. */
val Accents = listOf(
    "lime" to Color(0xFFA4C400), "green" to Color(0xFF60A917), "emerald" to Color(0xFF008A00), "teal" to Color(0xFF00ABA9),
    "cyan" to Color(0xFF1BA1E2), "cobalt" to Color(0xFF0050EF), "indigo" to Color(0xFF6A00FF), "violet" to Color(0xFFAA00FF),
    "pink" to Color(0xFFF472D0), "magenta" to Color(0xFFD80073), "crimson" to Color(0xFFA20025), "red" to Color(0xFFE51400),
    "orange" to Color(0xFFFA6800), "amber" to Color(0xFFF0A30A), "yellow" to Color(0xFFE3C800), "brown" to Color(0xFF825A2C),
    "olive" to Color(0xFF6D8764), "steel" to Color(0xFF647687), "mauve" to Color(0xFF76608A), "taupe" to Color(0xFF87794E),
)

/** Packs tiles left-to-right, top-to-bottom into a 4-column grid. Returns (col,row) per tile id. */
fun pack(tiles: List<Tile>, cols: Int = 4): Map<String, Pair<Int, Int>> {
    val occ = HashSet<Pair<Int, Int>>()
    val out = HashMap<String, Pair<Int, Int>>()
    for (t in tiles) {
        var row = 0
        outer@ while (true) {
            for (c in 0..cols - t.size.w) {
                var fits = true
                for (dy in 0 until t.size.h) for (dx in 0 until t.size.w) if ((c + dx) to (row + dy) in occ) { fits = false; break }
                if (fits) {
                    for (dy in 0 until t.size.h) for (dx in 0 until t.size.w) occ += (c + dx) to (row + dy)
                    out[t.id] = c to row; break@outer
                }
            }
            row++
        }
    }
    return out
}

fun rows(tiles: List<Tile>, pos: Map<String, Pair<Int, Int>>) = tiles.maxOfOrNull { (pos[it.id]?.second ?: 0) + it.size.h } ?: 0
