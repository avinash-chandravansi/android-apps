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
        if (urgent != null) return CardSet(listOf(card(urgent)), true, slides.size)
        // One card at a time on the face: the newest. The count tells the face how many more are waiting.
        val top = slides.firstOrNull { it.kind != "greeting" } ?: return CardSet(emptyList(), false, 0)
        return CardSet(listOf(card(top)), false, slides.count { it.kind != "greeting" })
    }

    /** The face shows one card, so a tap opens that one. */
    fun currentIndex(set: CardSet, nowMs: Long = System.currentTimeMillis()): Int = if (set.cards.isEmpty()) -1 else 0

    /** One line for the empty face: what Tommy has kept away from you today. */
    fun quietLine(): String = Store.state.value.stats.let { st -> when { st == null -> "Nothing waiting"; st.muted > 0 -> "${st.muted} kept quiet today"; else -> "Nothing waiting" } }

    private fun openApp(c: Context): PendingIntent = PendingIntent.getActivity(c, 12, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** A small tick for the orb when nothing is waiting. */
    private fun tick(size: Int = 96): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val cv = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF6BE3A6.toInt(); style = Paint.Style.STROKE; strokeWidth = size * 0.09f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        cv.drawPath(android.graphics.Path().apply { moveTo(size * 0.30f, size * 0.52f); lineTo(size * 0.45f, size * 0.66f); lineTo(size * 0.71f, size * 0.37f) }, p)
        return out
    }

    fun currentId(c: Context): String? = compute(c).let { s -> currentIndex(s).let { s.cards.getOrNull(it)?.id } }

    private fun tap(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 11, Intent(c, DetailActivity::class.java).putExtra("current", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun data(c: Context, slot: Int): ComplicationData {
        val set = compute(c); val card = set.cards.getOrNull(slot)
        // Nothing waiting: the face shows how the day is going instead of an empty space.
        if (card == null && slot == 0) return RangedValueComplicationData.Builder(0x6BE3A6.toFloat(), 0f, RGB_MAX, PlainComplicationText.Builder("Tommy").build())
            .setTitle(PlainComplicationText.Builder("All quiet").build()).setText(PlainComplicationText.Builder(quietLine()).build()).setTapAction(openApp(c)).build()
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
        val set = compute(c); val card = set.cards.getOrNull(slot) ?: return SmallImageComplicationData.Builder(
            SmallImage.Builder(Icon.createWithBitmap(if (slot == 0) tick() else Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)), SmallImageType.ICON).build(), PlainComplicationText.Builder("Tommy").build())
            .setTapAction(openApp(c)).build()
        val bmp = card.picture ?: letterDisc(card)       // the picture the agent chose (an emoji or an app icon), sent with the card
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

    @Volatile private var lastShown = 0

    /** Tell the watch face to re-read its cards, but only when what it would show has actually changed (each request wakes six providers). */
    fun refreshAll(c: Context) {
        val ctx = c.applicationContext
        val set = compute(ctx)
        val sig = listOf(set.pinned, set.count, set.cards.map { listOf(it.id, it.text, it.rgb, it.urgent) }, if (set.cards.isEmpty()) quietLine() else "").hashCode()
        if (sig == lastShown) return
        lastShown = sig
        // The face shows one card, so only its two sources need waking.
        listOf(CardProvider0::class.java, CardIconProvider0::class.java).forEach {
            runCatching { ComplicationDataSourceUpdateRequester.create(ctx, ComponentName(ctx, it)).requestUpdateAll() }
        }
    }
}

abstract class CardProvider(private val slot: Int) : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.RANGED_VALUE) return NoDataComplicationData()
        Store.ensure(this)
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
        Store.ensure(this)
        return Cards.iconData(this, slot)
    }
    override fun getPreviewData(type: ComplicationType): ComplicationData? = if (type == ComplicationType.SMALL_IMAGE) Cards.previewIcon() else null
}
class CardIconProvider0 : CardIconProvider(0)
class CardIconProvider1 : CardIconProvider(1)
class CardIconProvider2 : CardIconProvider(2)
