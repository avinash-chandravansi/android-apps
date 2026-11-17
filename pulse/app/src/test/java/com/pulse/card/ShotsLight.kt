package com.pulse.card

import android.widget.FrameLayout
import android.widget.ViewFlipper
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import com.pulse.card.data.Settings
import com.pulse.card.feed.AppColors
import com.pulse.card.feed.FeedItem
import com.pulse.card.feed.Kind
import com.pulse.card.feed.Slides
import com.pulse.card.widget.PulseWidget
import org.junit.Rule
import org.junit.Test

class ShotsLight {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NOTNIGHT), maxPercentDifference = 1.0, appCompatEnabled = false)

    @Test fun light() {
        val ctx = paparazzi.context
        AppColors.prime("com.whatsapp", 0xFF25D366.toInt()); AppColors.prime("com.google.android.gm", 0xFFEA4335.toInt())
        val now = 1_763_300_000_000L
        val feed = listOf(
            FeedItem("1", "com.whatsapp", "WhatsApp", Kind.MESSAGE, "Priya", "Are we still on for dinner tonight? I booked the place near the lake", now - 120_000, 3),
            FeedItem("5", "com.google.android.gm", "Gmail", Kind.EMAIL, "Your order has shipped", "Amazon: Sony WH-1000XM5 will arrive tomorrow by 9 PM", now - 5_000_000),
        )
        val s = Settings(events = false, alarm = false)
        val slides = Slides.build(ctx, s, feed, now)
        val d = ctx.resources.displayMetrics.density
        listOf(0, 1).forEach { idx ->
            val host = FrameLayout(ctx).apply { setBackgroundColor(0xFFF1F1F4.toInt()); setPadding((16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt()) }
            val v = PulseWidget.views(ctx, s, slides).apply(ctx, host)
            v.findViewById<ViewFlipper>(R.id.flipper).apply { stopFlipping(); displayedChild = idx }
            staticRings(v)
            host.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, (180 * d).toInt()))
            paparazzi.snapshot(host, "light_$idx")
        }
    }
}
