package com.signal.widgets.render

import android.content.Context
import android.graphics.*
import com.signal.widgets.data.Layout
import com.signal.widgets.data.Signal
import com.signal.widgets.data.WidgetConfig

/**
 * Draws the whole widget to a bitmap so styling is unlimited (RemoteViews can't do this).
 * The clock signal is left as a transparent slot; the widget overlays a live TextClock there.
 * Returns the bitmap and the clock slot (in px) if any.
 */
data class Rendered(val bitmap: Bitmap, val clockSlot: RectF?)

object Renderer {
    fun render(c: Context, cfg: WidgetConfig, wPx: Int, hPx: Int, density: Float, readings: Map<Int, Reading>): Rendered {
        val w = wPx.coerceAtLeast(10); val h = hPx.coerceAtLeast(10)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val s = cfg.scale / 100f * density
        val pad = cfg.padding * density
        val radius = cfg.radius * density

        // Background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cfg.bg; alpha = cfg.bgAlpha }
        cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, bgPaint)

        val items = cfg.items
        if (items.isEmpty()) return Rendered(bmp, null)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cfg.text; typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL) }
        val bold = Paint(text).apply { typeface = Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD) }
        val light = Paint(text).apply { typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cfg.accent }
        val dim = Paint(text).apply { alpha = 160 }
        var clockSlot: RectF? = null

        fun cell(i: Int, r: RectF, hero: Boolean) {
            val item = items[i]; val rd = readings[i] ?: Reading("—", "")
            val icon = if (item.showIcon) item.signal.icon + " " else ""
            val labelSize = 11f * s; val valueSize = (if (hero) 34f else 19f) * s; val capSize = 12f * s
            var y = r.top
            if (item.showLabel) { light.textSize = labelSize; light.alpha = 170; cv.drawText((icon + item.signal.label).uppercase(), r.left, y + labelSize, light); y += labelSize * 1.6f }
            if (item.signal == Signal.CLOCK) {
                // reserve the slot; value is drawn live by TextClock
                val slotH = valueSize * 1.25f
                clockSlot = RectF(r.left, y, r.right, y + slotH); y += slotH
                if (item.showIcon && !item.showLabel) {} // nothing
                if (rd.caption.isNotEmpty()) { dim.textSize = capSize; cv.drawText(rd.caption, r.left, y + capSize, dim) }
                return
            }
            val vp = if (hero) light else bold
            vp.textSize = valueSize; vp.color = if (hero) cfg.text else cfg.accent
            val v = ellipsize(rd.value, vp, r.width())
            cv.drawText(v, r.left, y + valueSize * 0.95f, vp); y += valueSize * 1.15f
            if (rd.caption.isNotEmpty()) { dim.textSize = capSize; cv.drawText(ellipsize(rd.caption, dim, r.width()), r.left, y + capSize, dim); y += capSize * 1.5f }
            rd.progress?.let { p ->
                val bh = 4f * s; val track = Paint(accent).apply { alpha = 50 }
                val by = (y + bh).coerceAtMost(r.bottom - bh)
                cv.drawRoundRect(RectF(r.left, by, r.right, by + bh), bh, bh, track)
                cv.drawRoundRect(RectF(r.left, by, r.left + r.width() * p.coerceIn(0f, 1f), by + bh), bh, bh, accent)
            }
        }

        val inner = RectF(pad, pad, w - pad, h - pad)
        val gap = 10f * s
        when (cfg.layout) {
            Layout.LIST -> { val rh = (inner.height() - gap * (items.size - 1)) / items.size
                items.indices.forEach { i -> cell(i, RectF(inner.left, inner.top + i * (rh + gap), inner.right, inner.top + i * (rh + gap) + rh), false) } }
            Layout.GRID -> { val cols = 2; val rowsN = (items.size + 1) / 2; val cw = (inner.width() - gap) / cols; val rh = (inner.height() - gap * (rowsN - 1)) / rowsN
                items.indices.forEach { i -> val cx = i % cols; val cy = i / cols
                    cell(i, RectF(inner.left + cx * (cw + gap), inner.top + cy * (rh + gap), inner.left + cx * (cw + gap) + cw, inner.top + cy * (rh + gap) + rh), false) } }
            Layout.HERO -> {
                if (items.size == 1) cell(0, inner, true) else {
                    val heroH = inner.height() * 0.55f
                    cell(0, RectF(inner.left, inner.top, inner.right, inner.top + heroH), true)
                    val rest = items.size - 1; val cw = (inner.width() - gap * (rest - 1)) / rest
                    (1 until items.size).forEach { i -> val k = i - 1; cell(i, RectF(inner.left + k * (cw + gap), inner.top + heroH + gap, inner.left + k * (cw + gap) + cw, inner.bottom), false) }
                }
            }
        }
        return Rendered(bmp, clockSlot)
    }

    private fun ellipsize(t: String, p: Paint, maxW: Float): String {
        if (p.measureText(t) <= maxW) return t
        var s = t; while (s.isNotEmpty() && p.measureText("$s…") > maxW) s = s.dropLast(1); return "$s…"
    }
}
