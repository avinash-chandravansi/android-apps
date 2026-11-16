package com.signal.widgets.render

import com.signal.widgets.data.Layout
import com.signal.widgets.data.WidgetConfig
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Decides what fits at a given size so nothing ever overlaps. Shared by the real widget
 * (Glance) and the in-app preview (Compose), so they always match.
 */
data class Plan(
    val padding: Float,          // dp
    val visible: List<Int>,      // item indices to draw
    val cols: Int = 1,           // GRID
    val showCaption: Boolean = true,
    val showLabel: Boolean = true,
    val heroValueSp: Float = 0f, // HERO
    val heroOnly: Boolean = false,
    val innerW: Float = 0f,
)

/** Shrink a single-line value so it fits the width too (≈0.56em per glyph for Roboto/Google Sans). */
fun fitSp(text: String, maxSp: Float, widthDp: Float): Float =
    if (text.isEmpty()) maxSp else minOf(maxSp, widthDp / (text.length * 0.56f)).coerceAtLeast(14f)

const val GAP = 8f

fun plan(cfg: WidgetConfig, wDp: Float, hDp: Float): Plan {
    val n = cfg.items.size
    if (n == 0) return Plan(16f, emptyList())
    val s = cfg.textSize.scale
    val pad = if (min(wDp, hDp) < 120) 12f else 16f
    val innerW = wDp - 2 * pad; val innerH = hDp - 2 * pad
    return when (cfg.layout) {
        Layout.LIST -> {
            val rowH = 48f * s
            val fit = max(1, floor((innerH + GAP) / (rowH + GAP)).toInt())
            // Right-hand caption only when there is room for it; never squeeze the main text.
            Plan(pad, (0 until min(n, fit)).toList(), showLabel = cfg.showLabels, showCaption = innerW >= 240)
        }
        Layout.GRID -> {
            val cols = if (innerW >= 220) 2 else 1
            val minTile = 56f * s
            val rowsFit = max(1, floor((innerH + GAP) / (minTile + GAP)).toInt())
            val visible = min(n, rowsFit * cols)
            val rows = ceil(visible / cols.toFloat()).toInt()
            val tileH = (innerH - GAP * (rows - 1)) / rows
            Plan(pad, (0 until visible).toList(), cols = cols, showCaption = tileH >= 76 * s, showLabel = cfg.showLabels && tileH >= 64 * s)
        }
        Layout.HERO -> {
            val restRowH = 52f * s
            val heroOnly = n == 1 || innerH < 96
            val restFit = if (heroOnly) 0 else min(n - 1, max(1, floor((innerW + GAP) / (84f + GAP)).toInt()))
            val heroH = if (heroOnly) innerH else innerH - restRowH - GAP
            // Label and caption only when the hero area is tall enough; otherwise the value gets it all.
            val showLabel = cfg.showLabels && heroH >= 96
            val labelH = if (showLabel) 22f else 0f
            val showCaption = heroH - labelH >= 104
            val captionH = if (showCaption) 22f else 0f
            val valueSp = min((heroH - labelH - captionH) / 1.25f, 88f * s).coerceAtLeast(18f)
            Plan(pad, (0..restFit).toList(), showCaption = showCaption, showLabel = showLabel, heroValueSp = valueSp, heroOnly = heroOnly, innerW = innerW)
        }
    }
}
