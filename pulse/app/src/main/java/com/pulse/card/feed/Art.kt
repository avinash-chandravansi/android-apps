package com.pulse.card.feed

import android.content.Context
import android.graphics.*
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.pulse.card.data.Tone

/** Bitmaps for slides: same pixels in the widget and the app preview. */
object Art {
    private fun crop(src: Bitmap, size: Int): Bitmap {
        val s = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - s) / 2, (src.height - s) / 2, s, s)
        return Bitmap.createScaledBitmap(sq, size, size, true)
    }

    private fun mask(src: Bitmap, size: Int, radius: Float): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(crop(src, size), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        c.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, p)
        return out
    }

    fun circle(src: Bitmap, size: Int) = mask(src, size, size / 2f)
    fun rounded(src: Bitmap, size: Int) = mask(src, size, size * 0.22f)

    fun initial(name: String, bg: Int, fg: Int, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        c.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })
        val letter = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•"
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fg; textSize = size * 0.46f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
        c.drawText(letter, size / 2f, size / 2f - (tp.descent() + tp.ascent()) / 2, tp)
        return out
    }

    fun iconDisc(ctx: Context, res: Int, bg: Int, fg: Int, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        c.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })
        ContextCompat.getDrawable(ctx, res)?.mutate()?.apply {
            setTint(fg); val pad = (size * 0.27f).toInt(); setBounds(pad, pad, size - pad, size - pad); draw(c)
        }
        return out
    }

    fun appIcon(ctx: Context, pkg: String?, size: Int): Bitmap? = pkg?.let {
        runCatching { ctx.packageManager.getApplicationIcon(it).toBitmap(size, size) }.getOrNull()
    }

    /** The big picture on a slide. */
    fun hero(ctx: Context, s: Slide, t: Tone, size: Int): Bitmap {
        val accent = ctx.getColor(t.accent); val bg = ctx.getColor(t.bg)
        return when {
            s.avatar != null -> if (s.round) circle(s.avatar, size) else rounded(s.avatar, size)
            s.kind == "message" || s.kind == "call" -> initial(s.title, accent, bg, size)
            else -> iconDisc(ctx, s.icon, accent, bg, size)
        }
    }

    /** Segmented progress: ━━━ for the current slide, ── for the others. */
    fun dots(index: Int, total: Int, on: Int, off: Int): CharSequence {
        if (total <= 1) return ""
        val b = SpannableStringBuilder()
        repeat(total) { i ->
            val start = b.length; b.append(if (i == index) "━━━" else "━"); if (i < total - 1) b.append("  ")
            b.setSpan(ForegroundColorSpan(if (i == index) on else off), start, start + if (i == index) 3 else 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return b
    }
}
