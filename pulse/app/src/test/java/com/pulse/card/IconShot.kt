package com.pulse.card

import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.AdaptiveIconDrawable
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class IconShot {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, maxPercentDifference = 1.0, appCompatEnabled = false)

    @Test fun icon() {
        val ctx = paparazzi.context; val d = ctx.resources.displayMetrics.density
        fun circle(v: View) { v.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(view: View, o: Outline) { o.setOval(0, 0, view.width, view.height) } }; v.clipToOutline = true }
        val row = LinearLayout(ctx).apply { setBackgroundColor(Color.rgb(40, 44, 52)); setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt()) }
        // 1. Full colour icon (circle mask, as most launchers show it)
        // Launchers show the middle 72 of the icon's 108 units; crop the same way.
        fun adaptive(vararg layers: Int, tint: Int? = null, bg: Int? = null) = ImageView(ctx).apply {
            val ld = android.graphics.drawable.LayerDrawable(layers.map { ctx.getDrawable(it)!!.mutate().apply { if (tint != null) setTint(tint) } }.toTypedArray())
            setImageDrawable(ld); scaleType = ImageView.ScaleType.MATRIX
            val v = 96 * d; val sc = v / (72 * d)
            imageMatrix = android.graphics.Matrix().apply { setScale(sc, sc); postTranslate(-18 * d * sc, -18 * d * sc) }
            if (bg != null) setBackgroundColor(bg); circle(this)
        }
        val full = adaptive(R.drawable.ic_launcher_bg, R.drawable.ic_launcher_fg)
        // 2. Themed icon (Android 13+): monochrome layer tinted on a pastel background
        val themed = adaptive(R.drawable.ic_launcher_mono, tint = Color.rgb(16, 52, 96), bg = Color.rgb(208, 228, 255))
        // 3. Status bar icon
        val stat = ImageView(ctx).apply { setImageDrawable(ctx.getDrawable(R.drawable.ic_stat_tommy)); setBackgroundColor(Color.BLACK); val p = (14 * d).toInt(); setPadding(p, p, p, p) }
        listOf(full, themed, stat).forEach { row.addView(it, LinearLayout.LayoutParams((96 * d).toInt(), (96 * d).toInt()).apply { marginEnd = (20 * d).toInt() }) }
        paparazzi.snapshot(row, "icon")
    }
}
