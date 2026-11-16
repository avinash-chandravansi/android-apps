package com.pulse.card.feed

import android.content.Context
import android.content.res.Configuration
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.pulse.card.R
import com.pulse.card.data.Look

/** Colours for one slide, derived from the app's icon. */
data class Scheme(val fill: Int, val glow: Int, val stroke: Int, val track: Int, val fg: Int, val fgVar: Int, val accent: Int, val chip: Int, val showGlow: Boolean, val strokeWidthStrong: Boolean)

object AppColors {
    private val seeds = HashMap<String, Int>()
    /** For screenshots/tests, where no real icons exist. */
    fun prime(pkg: String, color: Int) { seeds[pkg] = color }

    /** The app's brand colour: most vibrant swatch of its icon; wallpaper accent if the icon is grey. */
    fun seed(ctx: Context, pkg: String?): Int {
        val fallback = ctx.getColor(R.color.w_primary_accent)
        if (pkg == null) return fallback
        return seeds.getOrPut(pkg) {
            val bmp = Art.appIcon(ctx, pkg, 96) ?: return@getOrPut fallback
            val p = Palette.from(bmp).maximumColorCount(16).generate()
            val pick = listOfNotNull(p.vibrantSwatch, p.darkVibrantSwatch, p.lightVibrantSwatch, p.mutedSwatch, p.dominantSwatch)
                .firstOrNull { FloatArray(3).also { hsl -> ColorUtils.colorToHSL(it.rgb, hsl) }[1] > 0.22f }
            pick?.rgb ?: fallback
        }
    }

    private fun hsl(seed: Int, s: Float? = null, l: Float, maxS: Float = 1f): Int {
        val h = FloatArray(3); ColorUtils.colorToHSL(seed, h)
        h[1] = (s ?: h[1]).coerceAtMost(maxS); h[2] = l
        return ColorUtils.HSLToColor(h)
    }

    fun dark(ctx: Context) = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** All colours are opaque: RemoteViews tints blend translucent colours with the drawable's white, not the card. */
    fun scheme(seed: Int, look: Look, dark: Boolean): Scheme {
        fun mix(base: Int, top: Int, f: Float) = ColorUtils.blendARGB(base, top, f)
        return when {
            look == Look.OLED -> {
                val fill = 0xFF000000.toInt(); val accent = hsl(seed, l = 0.64f, maxS = 0.9f)
                val ring = hsl(seed, l = 0.58f, maxS = 0.9f)
                Scheme(fill = fill, glow = 0, stroke = ring, track = mix(fill, ring, 0.22f), fg = 0xFFF2F2F2.toInt(), fgVar = hsl(seed, l = 0.80f, maxS = 0.35f),
                    accent = accent, chip = mix(fill, accent, 0.24f), showGlow = false, strokeWidthStrong = true)
            }
            dark -> {
                val fill = hsl(seed, l = 0.14f, maxS = 0.55f); val accent = hsl(seed, l = 0.70f, maxS = 0.85f)
                Scheme(fill = fill, glow = hsl(seed, l = 0.42f, maxS = 0.85f), stroke = hsl(seed, l = 0.66f, maxS = 0.9f), track = mix(fill, hsl(seed, l = 0.55f, maxS = 0.8f), 0.30f),
                    fg = hsl(seed, l = 0.96f, maxS = 0.3f), fgVar = hsl(seed, l = 0.80f, maxS = 0.45f), accent = accent,
                    chip = mix(fill, accent, 0.26f), showGlow = true, strokeWidthStrong = false)
            }
            else -> {
                val fill = hsl(seed, l = 0.93f, maxS = 0.6f); val accent = hsl(seed, l = 0.38f, maxS = 0.8f)
                Scheme(fill = fill, glow = hsl(seed, l = 0.78f, maxS = 0.8f), stroke = hsl(seed, l = 0.42f, maxS = 0.85f), track = mix(fill, hsl(seed, l = 0.45f, maxS = 0.8f), 0.22f),
                    fg = hsl(seed, l = 0.12f, maxS = 0.4f), fgVar = hsl(seed, l = 0.32f, maxS = 0.35f), accent = accent,
                    chip = mix(fill, accent, 0.16f), showGlow = true, strokeWidthStrong = false)
            }
        }
    }
}
