package com.pulse.card.wear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream

/** The watch app's pages with sample agent cards: `gradle :wear:recordPaparazziDebug`. */
class WearShots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.WEAR_OS_SMALL_ROUND, maxPercentDifference = 1.0, appCompatEnabled = false)

    private fun emoji(e: String): ByteArray {
        val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Canvas(b).drawText(e, 48f, 68f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 66f; textAlign = Paint.Align.CENTER })
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
    private fun card(id: String, label: String, title: String, text: String, color: Long, e: String, wake: Boolean) =
        WSlide(id, "alert", "Tommy agent", title, text, label, "3:42 pm", wake, false, color.toInt(), 0xFFCFD8D3.toInt(), 0xFF26463A.toInt(), emoji(e), "", "triple", wake, label)

    private val gate by lazy { card("1", "Visitor at gate", "NoBroker Hood", "Ramesh (delivery) is waiting for your approval at Gate 2.", 0xFFFFD166, "🚪", true) }
    private val nani by lazy { card("2", "Call back", "Nani", "Called twice in the last hour. No message.", 0xFFF472B6, "📞", false) }

    @Test fun cardHot() = paparazzi.snapshot("card_hot") { SlidePage(gate, {}, {}) }
    @Test fun cardButtons() = paparazzi.snapshot("card_buttons") { SlidePage(WSlide(gate.id, gate.kind, gate.eyebrow, gate.title, gate.text, gate.badge, gate.time, true, false, gate.accent, gate.fgVar, gate.chip, gate.hero, "", "triple", true, gate.label, 0, listOf("Approve", "Deny")), {}, {}) }
    @Test fun cardCalm() = paparazzi.snapshot("card_calm") { SlidePage(nani, {}, {}) }
    @Test fun today() = paparazzi.snapshot("today") { WatchApp(WState(emptyList(), emptyList(), WStats(86, 63, 2, 3), true), {}, {}, {}) }
    @Test fun action() = paparazzi.snapshot("action") { WatchApp(WState(emptyList(), listOf(WAction(1, "DELIVERY", "Amazon: arriving today", "Sony headphones, by 9 PM", "Amazon", "")), null, true), {}, {}, {}) }
}
