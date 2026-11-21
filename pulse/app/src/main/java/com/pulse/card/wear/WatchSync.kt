package com.pulse.card.wear

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.pulse.card.App
import com.pulse.card.data.Look
import com.pulse.card.feed.AppColors
import com.pulse.card.feed.Art
import com.pulse.card.feed.Slide
import com.pulse.card.tommy.data.Priority
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import java.io.ByteArrayOutputStream
import java.util.Calendar

/**
 * Sends what the phone knows to the Tommy watch app over the Wearable Data Layer (Bluetooth, encrypted, stays between your devices):
 *  - /pulse/slides: the same Gemini-cleaned slides as the widget, in the same app colours (OLED look)
 *  - /pulse/tommy: pending Tommy actions (codes, deliveries, bills…) and today's triage numbers
 * Unchanged content is never re-sent. The watch answers with small messages, see [WatchListener].
 */
object WatchSync {
    const val SLIDES = "/pulse/slides"
    const val TOMMY = "/pulse/tommy"
    /** A DataItem is capped at 100 KB; stay well under it. */
    private const val BUDGET = 86_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var sigSlides = 0
    @Volatile private var sigTommy = 0
    private var tommyJob: Job? = null

    /** The watch (re)connected or asks for everything again. */
    private val iconSig = ConcurrentHashMap<String, Int>()

    /** [icons]: the watch holds no icons (fresh install), so send them all again. */
    fun reset(icons: Boolean = false) { sigSlides = 0; sigTommy = 0; if (icons) iconSig.clear() }

    /** Every app you installed (plus updated system apps like Gmail), so the watch can show any app's real icon. */
    private fun installedApps(c: Context): List<String> {
        val pm = c.packageManager
        val launcher = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        return launcher.mapNotNull { r ->
            val ai = r.activityInfo.applicationInfo
            val user = ai.flags and ApplicationInfo.FLAG_SYSTEM == 0 || ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
            ai.packageName.takeIf { user && it != c.packageName }
        }.distinct()
    }

    private fun png(b: Bitmap) = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    fun pushSlides(c: Context, slides: List<Slide>) {
        val sig = slides.map { listOf(it.id, it.title, it.text, it.badge, it.time, it.eyebrow, it.colorPkg, it.urgent, it.ai, it.avatar?.generationId, it.emoji, it.tint, it.vibe, it.wake, it.label, it.buttons) }.hashCode()
        if (sig == sigSlides) return
        sigSlides = sig
        val ctx = c.applicationContext
        scope.launch {
            runCatching {
                var budget = BUDGET
                val list = ArrayList<DataMap>()
                slides.forEach { sl ->
                    val sc = AppColors.scheme(sl.tint ?: AppColors.seed(ctx, sl.colorPkg), Look.OLED, true)
                    val dm = DataMap().apply {
                        putString("id", sl.id); putString("pkg", if (sl.emoji != null) "" else sl.pkg.orEmpty())
                        putString("vibe", sl.vibe); putBoolean("wake", sl.wake); putString("label", sl.label); putLong("expires", sl.expires); putString("emoji", sl.emoji.orEmpty()); putStringArrayList("buttons", ArrayList(sl.buttons)); putString("kind", sl.kind); putString("eyebrow", sl.eyebrow); putString("title", sl.title)
                        putString("text", sl.text.take(220)); putString("badge", sl.badge.orEmpty()); putString("time", sl.time)
                        putBoolean("urgent", sl.urgent); putBoolean("ai", sl.ai)
                        putInt("accent", sc.accent); putInt("fgVar", sc.fgVar); putInt("chip", sc.chip)
                        val hero = png(if (sl.emoji != null) Art.emoji(sl.emoji, 96) else Art.hero(ctx, sl, sc, 80))
                        if (hero.size < budget) { putByteArray("hero", hero); budget -= hero.size }
                    }
                    budget -= 600
                    list += dm
                }
                put(ctx, SLIDES) { putDataMapArrayList("slides", list) }
            }
        }
        pushIcons(ctx, slides.filter { it.emoji == null }.map { it.pkg })
    }

    /**
     * App icons, saved on the watch ahead of time (one small DataItem per app, kept by the Data Layer), so the watch face can show the
     * real icon of any app at runtime. Sent for the apps on the card now and for every app that notified you in the last 30 days.
     */
    fun pushIcons(c: Context, pkgs: Collection<String?>) {
        val ctx = c.applicationContext
        scope.launch {
            runCatching {
                pkgs.filterNotNull().distinct().forEach { pkg ->
                    val icon = Art.appIcon(ctx, pkg, 96) ?: return@forEach
                    val png = png(Art.circle(icon, 96))
                    val h = png.contentHashCode()
                    if (iconSig.put(pkg, h) == h) return@forEach       // already on the watch
                    put(ctx, "/pulse/icon/$pkg") { putByteArray("png", png) }
                    delay(40)                                          // do not flood the Bluetooth link
                }
            }
        }
    }

    /** Debounced: Tommy's database is written a moment after a notification arrives. */
    fun pushTommy(c: Context) {
        val ctx = c.applicationContext
        tommyJob?.cancel()
        tommyJob = scope.launch {
            delay(1_500)
            runCatching {
                val app = ctx as App
                val midnight = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                val today = app.db.dao().since(midnight)
                val pending = app.db.actions().pendingNow()
                val actions = pending.filter { it.type != com.pulse.card.tommy.data.ActionType.OTP }   // codes stay on the phone
                android.util.Log.i("WatchSync", "actions to watch: ${actions.size}, verification codes kept on the phone: ${pending.size - actions.size}")
                pushIcons(ctx, app.db.dao().packagesSince(System.currentTimeMillis() - 30L * 24 * 3600 * 1000) + installedApps(ctx))
                val sig = listOf(today.size, today.count { !it.passed }, today.count { it.priority == Priority.URGENT }, actions.map { it.id }).hashCode()
                if (sig == sigTommy) return@runCatching
                sigTommy = sig
                val list = ArrayList(actions.map { a ->
                    DataMap().apply {
                        putLong("id", a.id); putString("type", a.type.name); putString("title", a.title.take(60))
                        putString("detail", a.detail.take(90)); putString("app", a.appName); putString("payload", a.payload.take(24))
                    }
                })
                put(ctx, TOMMY) {
                    putInt("total", today.size); putInt("muted", today.count { !it.passed })
                    putInt("urgent", today.count { it.priority == Priority.URGENT })
                    putDataMapArrayList("actions", list)
                }
            }
        }
    }

    private fun put(c: Context, path: String, fill: DataMap.() -> Unit) {
        val req = PutDataMapRequest.create(path).apply { dataMap.fill(); dataMap.putLong("ts", System.currentTimeMillis()) }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(c).putDataItem(req)
    }
}
