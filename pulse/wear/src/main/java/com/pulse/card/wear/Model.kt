package com.pulse.card.wear

import android.content.Context
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import android.util.Log
import kotlinx.coroutines.tasks.await

/** One slide, as the phone built it (same text, same app colour as the widget). */
class WSlide(
    val id: String, val kind: String, val eyebrow: String, val title: String, val text: String, val badge: String, val time: String,
    val urgent: Boolean, val ai: Boolean, val accent: Int, val fgVar: Int, val chip: Int, val hero: ByteArray?, val pkg: String = "",
    /** Chosen by the agent for this card: vibration pattern, whether it wakes the screen, the public label for the watch face, when it lapses. */
    val vibe: String = "", val wake: Boolean = false, val label: String = "", val expires: Long = 0,
    /** Buttons that press the source notification's own action on the phone. */
    val buttons: List<String> = emptyList(),
) {
    val live get() = expires == 0L || expires > System.currentTimeMillis()
    /** The card's picture (the agent's emoji, or an app icon), decoded once. */
    val picture: android.graphics.Bitmap? by lazy { hero?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }
}

/** A Tommy action: a code, delivery, bill, meeting, call-back or follow-up. */
class WAction(val id: Long, val type: String, val title: String, val detail: String, val app: String, val payload: String)

/** Today's Tommy triage numbers. */
class WStats(val total: Int, val muted: Int, val urgent: Int, val actions: Int)

class WState(
    val slides: List<WSlide> = emptyList(),
    val actions: List<WAction> = emptyList(),
    val stats: WStats? = null,
    val synced: Boolean = false,
)

/** Latest data from the phone. The Data Layer keeps the last items on the watch, so this survives restarts. */
object Store {
    private val _state = MutableStateFlow(WState())
    val state: StateFlow<WState> = _state

    /** Debug builds can hold fake data in place (see DebugReceiver); real updates from the phone are ignored meanwhile. */
    @Volatile var frozen = false

    fun apply(path: String, m: DataMap, force: Boolean = false) {
        if (path.startsWith("/pulse/icon/")) return      // left over from an old version; ignored
        if (frozen && !force) return
        when (path) {
            "/pulse/slides" -> {
                val slides = m.getDataMapArrayList("slides").orEmpty().map { d ->
                    WSlide(d.getString("id").orEmpty(), d.getString("kind").orEmpty(), d.getString("eyebrow").orEmpty(), d.getString("title").orEmpty(),
                        d.getString("text").orEmpty(), d.getString("badge").orEmpty(), d.getString("time").orEmpty(), d.getBoolean("urgent"), d.getBoolean("ai"),
                        d.getInt("accent"), d.getInt("fgVar"), d.getInt("chip"), d.getByteArray("hero"), d.getString("pkg").orEmpty(),
                        d.getString("vibe").orEmpty(), d.getBoolean("wake", d.getBoolean("urgent")), d.getString("label").orEmpty(), d.getLong("expires", 0L), d.getStringArrayList("buttons").orEmpty())
                }.filter { it.live }
                _state.value = _state.value.let { WState(slides, it.actions, it.stats, true) }
            }
            "/pulse/tommy" -> {
                val actions = m.getDataMapArrayList("actions").orEmpty().map { d ->
                    WAction(d.getLong("id"), d.getString("type").orEmpty(), d.getString("title").orEmpty(), d.getString("detail").orEmpty(), d.getString("app").orEmpty(), d.getString("payload").orEmpty())
                }
                val stats = WStats(m.getInt("total"), m.getInt("muted"), m.getInt("urgent"), actions.size)
                _state.value = _state.value.let { WState(it.slides, actions, stats, it.synced) }
            }
        }
    }

    /** Read the two things the phone keeps for us (cards and Tommy's numbers). Cheap: nothing else is fetched or decoded. */
    suspend fun refresh(c: Context) {
        if (frozen) return
        runCatching {
            for (path in listOf("/pulse/slides", "/pulse/tommy")) {
                val items = Wearable.getDataClient(c).getDataItems(android.net.Uri.parse("wear://*$path"), com.google.android.gms.wearable.DataClient.FILTER_LITERAL).await()
                try { items.forEach { item -> apply(path, DataMapItem.fromDataItem(item).dataMap) } } finally { items.release() }
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else Log.e("TommyWear", "refresh failed", it) }
    }

    /** For the watch face: only read from the Data Layer when this process has nothing yet (it is told about every later change). */
    suspend fun ensure(c: Context) { if (!_state.value.synced) refresh(c) }

    /** Optimistic: drop it now, the phone confirms a moment later. */
    fun dismissSlide(id: String) { _state.value = _state.value.let { s -> WState(s.slides.filter { it.id != id }, s.actions, s.stats, s.synced) } }
    fun dismissAction(id: Long) { _state.value = _state.value.let { s -> WState(s.slides, s.actions.filter { it.id != id }, s.stats, s.synced) } }
}

/** Messages back to the phone. */
object Link {
    /** A card's button was tapped: the phone presses that action on the notification; the card has done its job. */
    fun act(c: Context, s: WSlide, index: Int) {
        send(c, "/pulse/act", "${s.id}|$index")
        Store.dismissSlide(s.id); Cards.refreshAll(c)
        runCatching { @Suppress("DEPRECATION") c.getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createOneShot(40, 180),
            android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build()) }
    }
    fun send(c: Context, path: String, data: String = "") {
        val app = c.applicationContext
        Wearable.getNodeClient(app).connectedNodes.addOnSuccessListener { nodes ->
            nodes.forEach { Wearable.getMessageClient(app).sendMessage(it.id, path, data.toByteArray()) }
        }
    }
}
