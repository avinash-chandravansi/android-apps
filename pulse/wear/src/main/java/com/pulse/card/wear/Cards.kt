package com.pulse.card.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import java.time.LocalTime
import kotlin.math.floor

/**
 * What the Tommy watch face shows. The face (a Watch Face Format package, see :face) has three card slots, each fed by one of the
 * providers below. The data is masked here: app name and a generic label, never names or message text.
 *
 * The face reads everything from one RANGED_VALUE complication:
 *   value = the app's accent colour (0xRRGGBB, exact in a float)
 *   min   = -code, with code = (this card is urgent) + 2 * (urgent mode: only the urgent card is shown) + 4 * (cards in rotation)
 *   title = app name, text = generic label
 * The face draws the colour, the pulse, the border timer and the rotation from those numbers and the clock.
 */
object Cards {
    const val DWELL_SEC = 8
    const val SLOTS = 3
    private const val RGB_MAX = 16777215f

    class Card(val id: String, val pkg: String, val title: String, val text: String, val rgb: Int, val urgent: Boolean, val picture: Bitmap? = null)
    /** [cards] always has 3 entries when something is waiting (repeating if there are fewer), so the face can rotate on a fixed 24 s cycle; [count] is the real number. */
    class CardSet(val cards: List<Card>, val pinned: Boolean, val count: Int)

    private fun label(s: WSlide) = when (s.kind) {
        "message" -> "Message"; "call" -> "Missed call"; "email" -> "Email"; "media" -> "Now playing"; "event" -> "Coming up"; "alert" -> "Alert"
        else -> s.title     // alarm, greeting: nothing private
    }

    /** "New message", or "3 messages" when the app reported a count (the count is not private). */
    fun maskedLabel(s: WSlide) = s.label.ifBlank { labelWithCount(s) }

    private fun labelWithCount(s: WSlide): String {
        val n = Regex("· (\\d+) new").find(s.eyebrow)?.groupValues?.get(1)?.toIntOrNull()
        return if (s.kind == "message" && n != null && n > 1) "$n messages" else label(s)
    }

    /** Urgent (not snoozed) slides take over the face; otherwise up to three slides take turns. */
    fun compute(c: Context): CardSet {
        val slides = Store.state.value.slides.filter { it.live }
        val urgent = slides.firstOrNull { it.urgent && !Snooze.isSnoozed(c, it.id) }
        fun card(it: WSlide) = Card(it.id, it.pkg, it.eyebrow.substringBefore(" · "), maskedLabel(it), it.accent and 0xFFFFFF, it === urgent, it.picture)
        if (urgent != null) return CardSet(listOf(card(urgent)), true, 1)
        val chosen = slides.filter { it.kind != "greeting" }.ifEmpty { slides }.take(SLOTS)
        val filled = if (chosen.isEmpty()) emptyList() else List(SLOTS) { card(chosen[it % chosen.size]) }
        return CardSet(filled, false, chosen.size)
    }

    /** Same rule the face uses to decide which card is on screen right now (so a tap opens the right one). */
    fun currentIndex(set: CardSet, nowMs: Long = System.currentTimeMillis()): Int {
        if (set.cards.isEmpty()) return -1
        if (set.pinned) return 0
        val secondOfDay = LocalTime.now().toSecondOfDay() + (nowMs % 1000) / 1000.0
        return floor((secondOfDay % (DWELL_SEC * SLOTS)) / DWELL_SEC).toInt().coerceIn(0, set.cards.lastIndex)
    }

    fun currentId(c: Context): String? = compute(c).let { s -> currentIndex(s).let { s.cards.getOrNull(it)?.id } }

    private fun tap(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 11, Intent(c, DetailActivity::class.java).putExtra("current", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun data(c: Context, slot: Int): ComplicationData {
        val set = compute(c); val card = set.cards.getOrNull(slot)
        val code = (if (card?.urgent == true) 1 else 0) + (if (set.pinned) 2 else 0) + 4 * set.count
        return RangedValueComplicationData.Builder(
            (card?.rgb ?: 0).toFloat(), -code.toFloat(), RGB_MAX, PlainComplicationText.Builder("Tommy").build())
            .setText(PlainComplicationText.Builder(card?.text.orEmpty()).build())
            .setTitle(PlainComplicationText.Builder(card?.title.orEmpty()).build())
            .setTapAction(tap(c))
            .build()
    }

    /** The app's real icon (saved ahead of time by the phone), or a coloured letter disc until it arrives. Style PHOTO marks "urgent mode" for the face. */
    fun iconData(c: Context, slot: Int): ComplicationData {
        // Nothing to show: hand the face an empty picture (with "no data" it keeps drawing the last icon).
        val set = compute(c); val card = set.cards.getOrNull(slot) ?: return SmallImageComplicationData.Builder(
            SmallImage.Builder(Icon.createWithBitmap(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), SmallImageType.ICON).build(), PlainComplicationText.Builder("Tommy").build()).build()
        val bmp = Icons.get(card.pkg) ?: card.picture ?: letterDisc(card)       // an app's icon, else the emoji the agent chose
        return SmallImageComplicationData.Builder(
            SmallImage.Builder(Icon.createWithBitmap(bmp), if (set.pinned) SmallImageType.PHOTO else SmallImageType.ICON).build(),
            PlainComplicationText.Builder("Tommy").build())
            .setTapAction(tap(c)).build()
    }

    private fun letterDisc(card: Card, size: Int = 96): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val cv = Canvas(out)
        cv.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() or card.rgb })
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = size * 0.5f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
        cv.drawText(card.title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•", size / 2f, size / 2f - (tp.descent() + tp.ascent()) / 2, tp)
        return out
    }

    fun previewIcon(): ComplicationData = SmallImageComplicationData.Builder(
        SmallImage.Builder(Icon.createWithBitmap(letterDisc(Card("p", "", "Tommy", "", 0x6BE3A6, false))), SmallImageType.ICON).build(),
        PlainComplicationText.Builder("Tommy").build()).build()

    fun preview(): ComplicationData = RangedValueComplicationData.Builder(0x6BE3A6.toFloat(), -4f, RGB_MAX, PlainComplicationText.Builder("Tommy").build())
        .setText(PlainComplicationText.Builder("New message").build()).setTitle(PlainComplicationText.Builder("WhatsApp").build()).build()

    /** Tell the watch face to re-read all three cards (call whenever slides or snoozes change). */
    fun refreshAll(c: Context) {
        val ctx = c.applicationContext
        listOf(CardProvider0::class.java, CardProvider1::class.java, CardProvider2::class.java,
            CardIconProvider0::class.java, CardIconProvider1::class.java, CardIconProvider2::class.java).forEach {
            runCatching { ComplicationDataSourceUpdateRequester.create(ctx, ComponentName(ctx, it)).requestUpdateAll() }
        }
    }
}

abstract class CardProvider(private val slot: Int) : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.RANGED_VALUE) return NoDataComplicationData()
        Store.refresh(this)
        return Cards.data(this, slot)
    }
    override fun getPreviewData(type: ComplicationType): ComplicationData? = if (type == ComplicationType.RANGED_VALUE) Cards.preview() else null
}
class CardProvider0 : CardProvider(0)
class CardProvider1 : CardProvider(1)
class CardProvider2 : CardProvider(2)

/** The app icon for card [slot] (a SMALL_IMAGE complication, so the face can draw it in full colour). */
abstract class CardIconProvider(private val slot: Int) : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SMALL_IMAGE) return NoDataComplicationData()
        Store.refresh(this)
        return Cards.iconData(this, slot)
    }
    override fun getPreviewData(type: ComplicationType): ComplicationData? = if (type == ComplicationType.SMALL_IMAGE) Cards.previewIcon() else null
}
class CardIconProvider0 : CardIconProvider(0)
class CardIconProvider1 : CardIconProvider(1)
class CardIconProvider2 : CardIconProvider(2)
