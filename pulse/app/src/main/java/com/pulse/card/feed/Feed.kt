package com.pulse.card.feed

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

enum class Kind(val score: Int) { MESSAGE(100), CALL(95), MEDIA(70), EMAIL(60), ALERT(40) }

data class FeedItem(
    val key: String,
    val pkg: String,
    val app: String,
    val kind: Kind,
    val title: String,
    val text: String,
    val time: Long,
    val count: Int = 1,
    val avatar: Bitmap? = null,
    val intent: PendingIntent? = null,
    val active: Boolean = true,
    /** Ranked important by Android (default+ importance, or a person/conversation). */
    val important: Boolean = true,
    /** Tommy triage muted it (below your threshold). */
    val muted: Boolean = false,
)

/** In-memory feed of what matters, fed by the notification listener. */
object Feed {
    val items = MutableStateFlow<List<FeedItem>>(emptyList())
    val connected = MutableStateFlow(false)
    private const val KEEP_DISMISSED_MS = 3 * 3600_000L

    /** Info slides (event / alarm) the user already tapped. */
    val hidden = MutableStateFlow<Set<String>>(emptySet())
    /** Tapped: it's been seen, take it off the card. */
    fun remove(id: String) {
        items.update { l -> l.filter { it.key != id } }
        if (id.startsWith("event:") || id.startsWith("alarm:") || id.startsWith("agent:")) hidden.update { it + id }
    }

    fun markMuted(key: String) = items.update { l -> l.map { if (it.key == key) it.copy(muted = true) else it } }
    fun unmute(keys: Collection<String>) = items.update { l -> l.map { if (it.key in keys) it.copy(muted = false) else it } }

    fun upsert(i: FeedItem) = items.update { l -> (listOf(i) + l.filter { it.key != i.key }).take(24) }

    /** You opened it, swiped it away, or read it in its app: it leaves the card at once. Nothing you have dealt with lingers. */
    fun dismissed(key: String) = items.update { l -> l.filter { it.key != key } }

    /**
     * How long something may stay on the card. A notification you never swipe away stays in the shade for days; the card is for what is current,
     * so it lets go by itself: messages and missed calls after [KEEP_PEOPLE_MS], everything else after [KEEP_OTHER_MS]. What is playing stays while it plays.
     */
    private const val KEEP_PEOPLE_MS = 8 * 3600_000L
    private const val KEEP_OTHER_MS = 3 * 3600_000L
    fun fresh(i: FeedItem, now: Long = System.currentTimeMillis()) = when (i.kind) {
        Kind.MEDIA -> true
        Kind.MESSAGE, Kind.CALL -> now - i.time < KEEP_PEOPLE_MS
        else -> now - i.time < KEEP_OTHER_MS
    }

    fun prune(now: Long = System.currentTimeMillis()) = items.update { l -> l.filter { fresh(it, now) && (it.active || now - it.time < KEEP_DISMISSED_MS) } }

    // ---------- parsing ----------

    private val noisePkgs = setOf("android", "com.android.systemui", "com.android.providers.downloads", "com.google.android.gms", "com.android.vending")
    private val skipCategories = setOf(Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE, Notification.CATEGORY_SYSTEM,
        Notification.CATEGORY_STATUS, Notification.CATEGORY_RECOMMENDATION, Notification.CATEGORY_PROMO, Notification.CATEGORY_NAVIGATION)

    fun parse(ctx: Context, sbn: StatusBarNotification, ranking: NotificationListenerService.Ranking?): FeedItem? {
        val n = sbn.notification; val ex = n.extras
        if (sbn.packageName == ctx.packageName || sbn.packageName in noisePkgs) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null

        val isMedia = ex.containsKey(Notification.EXTRA_MEDIA_SESSION) || ex.getString(Notification.EXTRA_TEMPLATE).orEmpty().contains("MediaStyle")
        if (sbn.isOngoing && !isMedia) return null
        if (!isMedia && n.category in skipCategories) return null
        val importance = ranking?.importance ?: NotificationManager.IMPORTANCE_DEFAULT
        val conversation = Build.VERSION.SDK_INT >= 30 && ranking?.isConversation == true

        val app = appLabel(ctx, sbn.packageName)
        var title = (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE))?.toString().orEmpty()
        var text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        var avatar: Bitmap? = null
        var count = 1

        // Messaging style: use the latest message and the sender's photo.
        val msgs = (ex.getParcelableArray(Notification.EXTRA_MESSAGES) as Array<Parcelable>?)
            ?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }.orEmpty()
        if (msgs.isNotEmpty()) {
            val last = msgs.last(); count = msgs.size
            val sender = if (Build.VERSION.SDK_INT >= 28) last.senderPerson?.name?.toString() else last.sender?.toString()
            val isGroup = ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) || ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null
            text = last.text?.toString().orEmpty().let { if (isGroup && !sender.isNullOrBlank()) "$sender: $it" else it }
            if (title.isBlank()) title = sender.orEmpty()
            if (Build.VERSION.SDK_INT >= 28 && !isGroup) avatar = last.senderPerson?.icon?.let { runCatching { it.loadDrawable(ctx)?.toBitmap(160, 160) }.getOrNull() }
        }
        if (avatar == null) avatar = runCatching { n.getLargeIcon()?.loadDrawable(ctx)?.toBitmap(if (isMedia) 240 else 160, if (isMedia) 240 else 160) }.getOrNull()
        if (title.isBlank() && text.isBlank()) return null

        val kind = when {
            isMedia -> Kind.MEDIA
            n.category == Notification.CATEGORY_MISSED_CALL || text.contains("missed call", true) || title.contains("missed call", true) -> Kind.CALL
            msgs.isNotEmpty() || conversation || n.category == Notification.CATEGORY_MESSAGE -> Kind.MESSAGE
            n.category == Notification.CATEGORY_EMAIL -> Kind.EMAIL
            else -> Kind.ALERT
        }
        val important = kind != Kind.ALERT || importance >= NotificationManager.IMPORTANCE_DEFAULT
        if (kind == Kind.MEDIA && title.isBlank()) return null
        return FeedItem(sbn.key, sbn.packageName, app, kind, title.trim(), text.trim().replace(Regex("\\s+"), " "), sbn.postTime, count, avatar, n.contentIntent, true, important)
    }

    private val labels = HashMap<String, String>()
    fun appLabel(ctx: Context, pkg: String) = labels.getOrPut(pkg) {
        runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }
}
