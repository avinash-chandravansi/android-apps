package com.pulse.card.feed

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.pulse.card.App
import com.pulse.card.tommy.classify.ActionExtractor
import com.pulse.card.tommy.classify.Incoming
import com.pulse.card.tommy.data.AlertEntity
import com.pulse.card.tommy.service.DigestWorker
import com.pulse.card.widget.PulseWidget
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/**
 * The one notification listener. Every notification feeds two things:
 *  - Tommy triage: classify, mute below your threshold, keep in the inbox, pull out actions.
 *  - Pulse widget feed: what the slideshow card shows.
 */
class Listener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app get() = application as App

    /** Notifications Tommy itself removed from the shade (muted): not a user dismissal. */
    private val mutedByTommy = ConcurrentHashMap.newKeySet<String>()
    /** Keys already seen, to tell a new notification from an update of one (updates marked "alert once" never buzz again). */
    private val seenKeys = ConcurrentHashMap.newKeySet<String>()
    /** Notifications Tommy snoozed until the next batch; when the system brings them back they go straight to the shade, silently. */
    private val held = ConcurrentHashMap.newKeySet<String>()

    /** Released from a hold and waiting for the agent to read them: kept off the widget until it has. */
    private val awaiting = ConcurrentHashMap.newKeySet<String>()

    /**
     * Milliseconds until the next wake-up slot. With the agent on, slots follow its interval on the clock (every 15 minutes: :00, :15, :30, :45);
     * held notifications all come back at that moment, which is also what wakes the agent. Without it: every half hour.
     */
    private fun untilNextBatch(now: Long = System.currentTimeMillis()): Long {
        val every = (if (com.pulse.card.agent.Agent.active()) com.pulse.card.agent.Agent.prefs.value.intervalMin else 30).coerceIn(15, 720) * 60_000L
        val tz = java.util.TimeZone.getDefault().getOffset(now)
        var ms = every - ((now + tz) % every)
        if (ms < 45_000L) ms += every        // too close to hide and bring back: take the following slot
        return ms
    }

    /** The agent finished a run: everything it has now read may show on the widget (with its summary). */
    fun agentFinished() {
        if (awaiting.isEmpty()) return
        val keys = awaiting.toSet(); awaiting.removeAll(keys)
        Feed.unmute(keys); PulseWidget.request(this)
    }

    /** Tommy decides what buzzes: ask the system to play no notification sounds/vibrations. It ends automatically if Tommy stops. Calls are untouched. */
    fun applyAlertTakeover(on: Boolean) {
        runCatching { requestListenerHints(if (on) HINT_HOST_DISABLE_NOTIFICATION_EFFECTS else 0) }
        android.util.Log.i("TommyAlert", "take over alerts: $on (hints=${runCatching { currentListenerHints }.getOrDefault(-1)})")
    }

    companion object { @Volatile var instance: Listener? = null }

    override fun onListenerConnected() {
        instance = this
        Feed.connected.value = true
        val ranking = currentRanking
        activeNotifications?.sortedBy { it.postTime }?.forEach { sbn ->
            Feed.parse(this, sbn, Ranking().takeIf { ranking.getRanking(sbn.key, it) })?.let(Feed::upsert)
        }
        PulseWidget.request(this); Summarizer.onNewItem(this)
        scope.launch {
            applyAlertTakeover(app.settings.current().takeOverAlerts)
            app.db.dao().prune(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
            com.pulse.card.tommy.service.ActionCare.tidy(app)
            val s = app.settings.current()
            DigestWorker.schedule(this@Listener, s.digestHours, s.digestEnabled)
        }
    }
    override fun onListenerDisconnected() { Feed.connected.value = false; if (instance === this) instance = null }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        val ranking = Ranking().takeIf { rankingMap.getRanking(sbn.key, it) }
        Feed.parse(this, sbn, ranking)?.let {
            Feed.upsert(it); PulseWidget.request(this); Summarizer.onNewItem(this)
        }
        triage(sbn, ranking)
    }

    /** You dealt with it (tapped it, swiped it away, or the app withdrew it because you read it there): its follow-ups are done. */
    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap, reason: Int) {
        if (reason == REASON_CLICK || reason == REASON_CANCEL || reason == REASON_CANCEL_ALL || reason == REASON_APP_CANCEL) {
            val title = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            if (title.isNotBlank()) scope.launch { app.db.actions().doneFor(sbn.packageName, title); com.pulse.card.wear.WatchSync.pushTommy(this@Listener) }
            // ...and so is any watch card the agent made about it.
            if (com.pulse.card.agent.AgentPolicy.clearBySource(this, sbn.key)) PulseWidget.request(this)
        }
        super.onNotificationRemoved(sbn, rankingMap, reason)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (mutedByTommy.remove(sbn.key)) return      // Tommy muted it; the feed already knows
        Feed.dismissed(sbn.key); PulseWidget.request(this)
    }

    /** Tommy: classify, maybe mute, store in the inbox, extract actions. */
    private fun triage(sbn: StatusBarNotification, rank: Ranking?) {
        if (sbn.packageName == packageName) return
        if (held.remove(sbn.key)) {                 // its hold is over: back in the shade, silently. With the agent on, this is its cue to wake and read the batch.
            if (com.pulse.card.agent.Agent.active()) { awaiting.add(sbn.key); Feed.markMuted(sbn.key); PulseWidget.request(this); com.pulse.card.agent.Agent.runSoon(this) }
            return
        }
        val n = sbn.notification
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val key = sbn.key; val pkg = sbn.packageName
        val update = !seenKeys.add(key)
        if (seenKeys.size > 2000) seenKeys.clear()
        val alertOnce = n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
        val inc = Incoming(pkg, Feed.appLabel(this, pkg), title, text, n.category,
            rank?.importance ?: -1, android.os.Build.VERSION.SDK_INT >= 30 && rank?.isConversation == true, rank?.channel?.id.orEmpty())

        scope.launch {
            val s = app.settings.current()
            if (s.paused) return@launch
            val guess = app.pipeline.classify(inc)
            // With the agent on, Tommy's built-in heuristics no longer throw anything away: what they would have muted is held for the agent
            // to judge instead. Only your own choices still act at once (always-mute apps, your patterns, what you taught Tommy, the agent's rules).
            val agentJudges = com.pulse.card.agent.Agent.active() && s.holdUpdates
            val yours = guess.source in setOf(com.pulse.card.tommy.data.Source.BLACKLIST, com.pulse.card.tommy.data.Source.WHITELIST, com.pulse.card.tommy.data.Source.REGEX,
                com.pulse.card.tommy.data.Source.MEMORY, com.pulse.card.tommy.data.Source.AGENT)
            // Avinash Claude is the user's other agent: what it sends was already judged worth an interruption. Never muted, never held.
            val partner = pkg == ContextBridge.CLIENT
            // AI off (by the switch or Battery Saver): nothing waits for a review that will not happen, and Tommy's built-in guesses remove nothing.
            // Only learned rules and your own choices act; everything else arrives at once, silently if the guess was "low".
            val aiOff = com.pulse.card.agent.AiMode.off
            val d = if (partner) guess.copy(passed = true, buzz = true, reason = "From your Avinash Claude agent.")
                else if (aiOff && !guess.passed && !yours) guess.copy(passed = true, buzz = false, hold = false, reason = "AI is off: only learned rules remove notifications.")
                else if (agentJudges && !guess.passed && !yours) guess.copy(passed = true, buzz = false, reason = "Held for your agent to read.") else guess
            if (d.passed && d.priority == com.pulse.card.tommy.data.Priority.URGENT) CloudBatch.kick(this@Listener, fast = true)   // let Gemini confirm it now
            // Tommy decides what buzzes: only what passed, not follow-ups/repeats, and not updates of a notification that asked to alert once.
            // With the agent on, everything waits for its next wake-up, where it is read properly, except what must not wait:
            // your bypass apps (always-alert and protected), calls, verification codes, calendar reminders and alarms, and the agent's own urgent rules.
            val bypass = partner || pkg in s.whitelist || pkg in com.pulse.card.agent.AgentPolicy.protectedApps
            val cannotWait = bypass || Sensitive.looksLikeCode(title, text) || n.category in setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_MISSED_CALL, Notification.CATEGORY_ALARM, Notification.CATEGORY_EVENT, Notification.CATEGORY_REMINDER, Notification.CATEGORY_NAVIGATION) ||
                (d.source == com.pulse.card.tommy.data.Source.AGENT && d.priority == com.pulse.card.tommy.data.Priority.URGENT)
            val hold = if (aiOff) false else if (agentJudges) d.passed && !cannotWait && !update else d.hold
            // The watch: only the agent reaches it. One of its urgent rules matched -> its card goes out now; otherwise, if this looks urgent, wake the agent to decide.
            if (d.passed && !hold && d.priority == com.pulse.card.tommy.data.Priority.URGENT && !update && !com.pulse.card.feed.Sensitive.looksLikeCode(title, text)) {
                val rule = com.pulse.card.agent.AgentPolicy.match(pkg, title, text)
                if (rule != null && rule.level == "urgent") { com.pulse.card.agent.AgentPolicy.fire(this@Listener, key, rule, inc.appName, title, text, actionTitles(sbn)); PulseWidget.request(this@Listener) }
                else if (rule == null) com.pulse.card.agent.Agent.wakeForUrgent(this@Listener, inc.appName, title)
            }
            if (s.takeOverAlerts && d.passed && d.buzz && !hold && !(update && alertOnce)) com.pulse.card.tommy.service.Alerter.alert(this@Listener, d.priority, inc.sysImportance)
            if (!d.passed) {
                mutedByTommy.add(key); Feed.markMuted(key); PulseWidget.request(this@Listener)
                cancelNotification(key)
            } else if (hold) {
                held.add(key); mutedByTommy.add(key)
                Feed.markMuted(key); PulseWidget.request(this@Listener)       // not on the widget or the watch until its batch is released
                runCatching { snoozeNotification(key, untilNextBatch()) }.onFailure { held.remove(key); mutedByTommy.remove(key) }
                android.util.Log.i("TommyAlert", "held for the next wake-up: ${inc.appName}")
            }
            val now = System.currentTimeMillis()
            val id = app.db.dao().insert(AlertEntity(
                pkg = pkg, appName = inc.appName, title = title, text = text, time = now,
                priority = d.priority, source = d.source, reason = d.reason, passed = d.passed,
            ))
            if (s.extractActions) {
                ActionExtractor.extract(id, inc, now).filter { it.type == com.pulse.card.tommy.data.ActionType.OTP }.forEach { a ->
                    if (a.payload.isEmpty() || app.db.actions().dup(a.type, a.payload, now - 6 * 3600_000L) == 0) { app.db.actions().dropOpen(a.type, a.title); app.db.actions().insert(a) }
                }
                com.pulse.card.tommy.service.ActionCare.tidy(app)
            }
            com.pulse.card.wear.WatchSync.pushTommy(this@Listener)
        }
    }

    /** Apply the current rules to notifications already in the shade (after a rule change): removes what is now noise. No buzz, no inbox rows. */
    fun retriageShade() {
        scope.launch {
            val now = System.currentTimeMillis()
            activeNotifications?.filter { it.packageName != packageName && !it.isOngoing }?.forEach { sbn ->
                val ex = sbn.notification.extras
                val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
                val inc = Incoming(sbn.packageName, Feed.appLabel(this@Listener, sbn.packageName), title, text, sbn.notification.category)
                val d = app.pipeline.classify(inc, now)
                val mine = d.source in setOf(com.pulse.card.tommy.data.Source.BLACKLIST, com.pulse.card.tommy.data.Source.REGEX, com.pulse.card.tommy.data.Source.MEMORY, com.pulse.card.tommy.data.Source.AGENT)
                if (!d.passed && (mine || !com.pulse.card.agent.AiMode.off)) { mutedByTommy.add(sbn.key); Feed.markMuted(sbn.key); cancelNotification(sbn.key); android.util.Log.i("TommyAlert", "retriage removed: ${inc.appName} (${d.reason})") }
            }
            PulseWidget.request(this@Listener)
        }
    }

    /** Titles of a notification's own action buttons ("Approve", "Mark as read"...); ones that open a text box are marked. */
    fun actionTitles(sbn: StatusBarNotification): List<String> = sbn.notification.actions.orEmpty().mapNotNull { it.title?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }

    /**
     * Press one of a notification's own action buttons, as if you had tapped it in the shade (called when you tap a button on a watch card).
     * [text] fills the box when the action is a reply. Returns null on success, or why it could not be done.
     */
    fun pressAction(key: String, title: String, text: String = ""): String? {
        val sbn = activeNotifications?.firstOrNull { it.key == key } ?: return "That notification is gone from your phone."
        val act = sbn.notification.actions?.firstOrNull { it.title?.toString()?.trim().equals(title, true) } ?: return "\"$title\" is no longer offered."
        val inputs = act.remoteInputs.orEmpty()
        return runCatching {
            val fill = android.content.Intent()
            if (inputs.isNotEmpty()) {
                if (text.isBlank()) return "That action needs text."
                val b = android.os.Bundle(); inputs.forEach { b.putCharSequence(it.resultKey, text) }
                android.app.RemoteInput.addResultsToIntent(inputs, fill, b)
            }
            val opts = if (android.os.Build.VERSION.SDK_INT >= 34) android.app.ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
            act.actionIntent.send(this, 0, fill, null, null, null, opts)
            android.util.Log.i("TommyAgent", "pressed \"$title\" on ${sbn.packageName} from the watch")
            null
        }.getOrElse { "Could not do that: ${it.message}" }
    }

    /** For the agent: remove a notification from the shade. */
    fun agentDismiss(key: String): Boolean = runCatching { cancelNotification(key) }.isSuccess
    /** For the agent: hide a notification and bring it back later. */
    fun agentSnooze(key: String, ms: Long): Boolean = runCatching { snoozeNotification(key, ms) }.isSuccess

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
