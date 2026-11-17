package com.pulse.card

import android.graphics.*
import android.widget.FrameLayout
import android.widget.ViewFlipper
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import com.pulse.card.data.Settings
import com.pulse.card.data.Look
import com.pulse.card.feed.Ai
import com.pulse.card.feed.AppColors
import com.pulse.card.feed.FeedItem
import com.pulse.card.feed.Kind
import com.pulse.card.feed.Slides
import com.pulse.card.widget.PulseWidget
import org.junit.Rule
import org.junit.Test

class Shots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT), maxPercentDifference = 1.0, appCompatEnabled = false)

    /** Stand-in "photo": soft gradient portrait. */
    private fun photo(a: Int, b: Int): Bitmap {
        val bm = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888); val c = Canvas(bm)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 200f, 200f, a, b, Shader.TileMode.CLAMP) })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF }
        c.drawCircle(100f, 80f, 38f, p); c.drawOval(RectF(40f, 130f, 160f, 240f), p)
        return bm
    }

    private val now = 1_763_300_000_000L
    private val feed by lazy { listOf(
        FeedItem("1", "com.whatsapp", "WhatsApp", Kind.MESSAGE, "Priya", "Are we still on for dinner tonight? I booked the place near the lake 🍝", now - 120_000, 3, photo(0xFFF6A08C.toInt(), 0xFF8E5BD8.toInt())),
        FeedItem("2", "com.spotify.music", "Spotify", Kind.MEDIA, "Blinding Lights", "The Weeknd", now - 60_000, avatar = photo(0xFFE53935.toInt(), 0xFF1A0B2E.toInt())),
        FeedItem("3", "com.slack", "Slack", Kind.MESSAGE, "#design-team", "Rahul: Pushed the new onboarding screens, can you take a look before standup?", now - 900_000),
        FeedItem("4", "com.google.android.dialer", "Phone", Kind.CALL, "Mom", "Missed call", now - 3_000_000),
        FeedItem("5", "com.google.android.gm", "Gmail", Kind.EMAIL, "Your order has shipped", "Amazon: Sony WH-1000XM5 will arrive tomorrow by 9 PM", now - 5_000_000),
    ) }

    private fun card(look: Look, index: Int, ai: Boolean = false) {
        val ctx = paparazzi.context
        mapOf("com.whatsapp" to 0xFF25D366, "com.slack" to 0xFF4A154B, "com.spotify.music" to 0xFF1DB954,
            "com.google.android.dialer" to 0xFF1A73E8, "com.google.android.gm" to 0xFFEA4335).forEach { (p, c) -> AppColors.prime(p, c.toInt()) }
        com.pulse.card.feed.Art.testIcons = mapOf("com.whatsapp" to 0xFF25D366.toInt(), "com.slack" to 0xFF4A154B.toInt())
        val s = Settings(look = look, events = false, alarm = false, engine = if (ai) com.pulse.card.data.AiEngine.CLOUD else com.pulse.card.data.AiEngine.OFF, aiKey = if (ai) "x" else "")
        if (ai) {
            Ai.prime(feed[0], s, Ai.Result("Dinner tonight at 8:30 by the lake, still on?", "Reply to Priya"))
            Ai.prime(feed[2], s, Ai.Result("Rahul shipped new onboarding screens and wants your review before standup.", "Review"))
            Ai.prime(feed[4], s, Ai.Result("Sony WH-1000XM5 arrives tomorrow by 9 PM.", "Track order"))
        }
        val slides = Slides.build(ctx, s, feed, now)
        val rv = PulseWidget.views(ctx, s, slides)
        val d = ctx.resources.displayMetrics.density
        val host = FrameLayout(ctx).apply { setBackgroundColor(if (look == Look.OLED) 0xFF000000.toInt() else 0xFF15161A.toInt()); setPadding((16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt()) }
        val v = rv.apply(ctx, host)
        (v.findViewById<ViewFlipper>(R.id.flipper)).apply { stopFlipping(); displayedChild = index }
        staticRings(v)
        host.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, (140 * d).toInt()))
        paparazzi.snapshot(host, "${look.name.lowercase()}_${if (ai) "ai_" else ""}$index")
    }

    @Test fun color() { (0 until 6).forEach { card(Look.COLOR, it) } }
    @Test fun oled() { (0 until 6).forEach { card(Look.OLED, it) } }
    @Test fun ai() { listOf(0, 2, 4).forEach { card(Look.COLOR, it, ai = true) } }
}
