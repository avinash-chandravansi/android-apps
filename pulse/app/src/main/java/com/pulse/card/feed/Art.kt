package com.pulse.card.feed

import android.content.Context
import android.graphics.*
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap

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

    /** For screenshots/tests, where no apps are installed. */
    var testIcons: Map<String, Int> = emptyMap()

    /** An emoji as a picture (the agent's icon for a watch card): drawn large and centred on a transparent square. */
    fun emoji(e: String, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val cv = Canvas(out)
        val p = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * 0.74f; textAlign = Paint.Align.CENTER }
        while (p.measureText(e) > size * 0.98f && p.textSize > 8f) p.textSize *= 0.9f      // some emoji sequences are wide
        cv.drawText(e, size / 2f, size / 2f - (p.descent() + p.ascent()) / 2, p)
        return out
    }

    fun appIcon(ctx: Context, pkg: String?, size: Int): Bitmap? = pkg?.let {
        testIcons[it]?.let { col -> return iconDisc(ctx, com.pulse.card.R.drawable.ic_chat, col, 0xFFFFFFFF.toInt(), size) }
        runCatching { ctx.packageManager.getApplicationIcon(it).toBitmap(size, size) }.getOrNull()
    }

    /** The one picture on a slide. People/album art get the app's icon as a corner badge. */
    fun hero(ctx: Context, s: Slide, sc: Scheme, size: Int): Bitmap {
        val base = heroBase(ctx, s, sc, size)
        if (!s.heroIsPerson) return base
        val icon = appIcon(ctx, s.pkg, (size * 0.36f).toInt()) ?: return base
        val out = base.copy(Bitmap.Config.ARGB_8888, true); val c = Canvas(out)
        val r = size * 0.2f; val cx = size - r; val cy = size - r
        c.drawCircle(cx, cy, r + size * 0.035f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sc.fill })   // ring cut-out in card colour
        c.drawBitmap(circle(icon, (r * 2).toInt()), cx - r, cy - r, Paint(Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun heroBase(ctx: Context, s: Slide, sc: Scheme, size: Int): Bitmap {
        val accent = sc.accent; val bg = sc.fill
        return when {
            s.avatar != null -> if (s.round) circle(s.avatar, size) else rounded(s.avatar, size)
            s.kind == "message" || s.kind == "call" -> initial(s.title, accent, bg, size)
            // Email/alerts: the app's own icon is the picture (no second icon in the header).
            else -> appIcon(ctx, s.pkg, size) ?: iconDisc(ctx, s.icon, accent, bg, size)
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
