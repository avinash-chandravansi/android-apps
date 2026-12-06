package com.pulse.card

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.pulse.card.alert.LayingDetector
import com.pulse.card.alert.UrgentAlert
import com.pulse.card.feed.FeedItem
import com.pulse.card.feed.Kind

/** Debug builds only. */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val ctx = c.applicationContext
        Thread {
            when (i.action) {
                // Sender flags of current SMS/RCS notifications (no message text): is it a bot, a saved contact, important?
                "com.pulse.card.DEBUG_SENDERS" -> com.pulse.card.feed.Listener.instance?.activeNotifications?.filter { it.packageName == "com.google.android.apps.messaging" }?.forEach { sbn ->
                    val ex = sbn.notification.extras
                    val msgs = (ex.getParcelableArray(android.app.Notification.EXTRA_MESSAGES) as Array<android.os.Parcelable>?)?.let { android.app.Notification.MessagingStyle.Message.getMessagesFromBundleArray(it) }.orEmpty()
                    val p = msgs.lastOrNull()?.senderPerson
                    Log.i("UrgentAlert", "sender title=${ex.getCharSequence(android.app.Notification.EXTRA_TITLE)} bot=${p?.isBot} important=${p?.isImportant} uri=${p?.uri?.substringBefore(":")}:… key=${p?.key != null} messages=${msgs.size}")
                }
                // Agent sandbox: install the Linux system, or run one command inside it (-e cmd "…").
                "com.pulse.card.DEBUG_BOX_INSTALL" -> kotlinx.coroutines.runBlocking { com.pulse.card.agent.Sandbox.install(ctx) }
                "com.pulse.card.DEBUG_BOX_EXEC" -> com.pulse.card.agent.Sandbox.exec(ctx, listOf("/bin/sh", "-c", i.getStringExtra("cmd") ?: "id"), timeoutSec = 300).let { r ->
                    Log.i("TommyAgent", "exit=${r.code}"); r.out.lines().takeLast(40).forEach { Log.i("TommyAgent", "| $it") }
                }
                // Bridge check without a Claude token: Claude Code inside the sandbox connects to Tommy's MCP server (it stops at "Not logged in").
                "com.pulse.card.DEBUG_AGENT_MCP" -> {
                    val tools = com.pulse.card.agent.AgentTools(ctx, false); val mcp = com.pulse.card.agent.McpServer(tools).also { it.start() }
                    val c2 = com.pulse.card.agent.Sandbox.exec(ctx, listOf("/bin/sh", "-c", "claude -p --debug-file /tmp/dbg.log --restricted --strict-mcp-config --mcp-config '${mcp.config()}' --permission-prompts none hi 2>&1 | tail -3; grep -E 'MCP server .tommy' /tmp/dbg.log | tail -6; rm -f /tmp/dbg.log"),
                        env = mapOf("USE_BUILTIN_RIPGREP" to "0", "DISABLE_AUTOUPDATER" to "1"), cwd = com.pulse.card.agent.Sandbox.WORK, timeoutSec = 120)
                    Log.i("TommyAgent", "claude exit=${c2.code}"); c2.out.lines().forEach { Log.i("TommyAgent", "| ${it.take(300)}") }
                    mcp.stop()
                }
                // An agent-raised alert without running the agent: should flash the watch.
                "com.pulse.card.DEBUG_AGENT_ALERT" -> { com.pulse.card.agent.AgentPolicy.raise(ctx, i.getStringExtra("title") ?: "Test from your agent", i.getStringExtra("text") ?: "This is what an agent card looks like.",
                    i.getStringExtra("icon") ?: "🚪", i.getStringExtra("color") ?: "amber", i.getStringExtra("vibe") ?: "double", i.getStringExtra("wake") != "false", i.getStringExtra("label") ?: "Visitor at gate", 30)
                    com.pulse.card.widget.PulseWidget.request(ctx) }
                // Actions list: tidy it and log how many are open, by kind (no content).
                "com.pulse.card.DEBUG_ACTIONS" -> kotlinx.coroutines.runBlocking {
                    val app = ctx as App; com.pulse.card.tommy.service.ActionCare.tidy(app)
                    val open = app.db.actions().pendingNow()
                    Log.i("TommyAgent", "actions open (top 12): ${open.size} " + open.groupBy { it.type }.map { "${it.key}=${it.value.size}" })
                    i.getStringExtra("open")?.let { t -> open.firstOrNull { it.type.name == t }?.let { Log.i("TommyAgent", "open ${it.type}: " + com.pulse.card.tommy.service.ActionCare.open(ctx, it)) } }
                }
                // Watch button, end to end, on a harmless notification of Tommy's own: its "Approve" button only writes a log line.
                "com.pulse.card.DEBUG_PRESSED" -> Log.i("TommyAgent", "TEST BUTTON PRESSED on the phone: ${i.getStringExtra("which")}")
                // What the phone does when the watch reports a button tap (first button of the newest card that has buttons).
                "com.pulse.card.DEBUG_ACT" -> com.pulse.card.agent.AgentPolicy.liveAlerts().lastOrNull { it.buttons.isNotEmpty() }.let { card ->
                    Log.i("TommyAgent", "simulated watch tap on: ${card?.label ?: "no card with buttons"}"); if (card != null) com.pulse.card.wear.WatchListener.act(ctx, "${card.id}|0")
                }
                "com.pulse.card.DEBUG_BUTTON_TEST" -> {
                    val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
                    nm.createNotificationChannel(android.app.NotificationChannel("debug", "Debug", android.app.NotificationManager.IMPORTANCE_LOW))
                    fun pi(which: String, rc: Int) = android.app.PendingIntent.getBroadcast(ctx, rc, Intent(ctx, DebugReceiver::class.java).setAction("com.pulse.card.DEBUG_PRESSED").putExtra("which", which), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
                    nm.notify(4242, androidx.core.app.NotificationCompat.Builder(ctx, "debug").setSmallIcon(R.drawable.ic_stat_tommy).setContentTitle("Button test").setContentText("Tap Approve on the watch.")
                        .addAction(0, "Approve", pi("Approve", 1)).addAction(0, "Deny", pi("Deny", 2)).build())
                    Thread.sleep(1500)
                    val key = com.pulse.card.feed.Listener.instance?.activeNotifications?.firstOrNull { it.packageName == ctx.packageName && it.id == 4242 }?.key
                    Log.i("TommyAgent", "button test notification key found: ${key != null}")
                    if (key != null) { com.pulse.card.agent.AgentPolicy.raise(ctx, "Button test", "Tap Approve: it should press the button on the phone.", "🧪", "teal", "double", true, "Button test", 15, "agent", key,
                        listOf(com.pulse.card.agent.AgentPolicy.Btn("Approve", "Approve"), com.pulse.card.agent.AgentPolicy.Btn("Deny", "Deny"))); com.pulse.card.widget.PulseWidget.request(ctx) }
                }
                "com.pulse.card.DEBUG_AGENT_LEARN" -> kotlinx.coroutines.runBlocking { Log.i("TommyAgent", "learned: " + com.pulse.card.agent.Agent.learn(ctx)) }
                // What the widget would show right now: which apps, and whether each slide was written by the agent (no message content).
                "com.pulse.card.DEBUG_SLIDES" -> {
                    val st = (ctx as App).prefs.now()
                    Log.i("TommyAgent", "agent active=${com.pulse.card.agent.Agent.active()}; feed has ${com.pulse.card.feed.Feed.items.value.count { it.active }} live notifications from " + com.pulse.card.feed.Feed.items.value.filter { it.active }.map { it.app }.distinct())
                    com.pulse.card.feed.Slides.build(ctx, st).forEach { Log.i("TommyAgent", "slide: ${it.kind} | ${it.eyebrow} | by agent=${it.ai || it.emoji != null || it.id.startsWith("agent:")}") }
                }
                // AI mode for testing: -e off true|false
                "com.pulse.card.DEBUG_AI_MODE" -> com.pulse.card.agent.AiMode.set(ctx, i.getStringExtra("off") == "true")
                // Classify a made-up notification as if it came from -e pkg (nothing is posted or stored): which rule wins, AI on or off.
                "com.pulse.card.DEBUG_CLASSIFY" -> kotlinx.coroutines.runBlocking {
                    val inc = com.pulse.card.tommy.classify.Incoming(i.getStringExtra("pkg").orEmpty(), "test", i.getStringExtra("title").orEmpty(), i.getStringExtra("text").orEmpty(), null)
                    val d = (ctx as App).pipeline.classify(inc)
                    Log.i("TommyAgent", "classify (AI off=${com.pulse.card.agent.AiMode.off}) ${inc.pkg}: ${d.priority} passed=${d.passed} source=${d.source} | ${d.reason.take(80)}")
                }
                "com.pulse.card.DEBUG_AGENT_RUN" -> kotlinx.coroutines.runBlocking { Log.i("TommyAgent", "summary: " + com.pulse.card.agent.Agent.run(ctx, force = true)) }
                "com.pulse.card.DEBUG_RETRIAGE" -> com.pulse.card.feed.Listener.instance?.retriageShade()
                "com.pulse.card.DEBUG_POCKET_CHECK" -> Log.i("UrgentAlert", "debug pocket check: ${LayingDetector.read(ctx) ?: "no sensor data"}")
                // Remove what shell-posted test notifications left behind: their inbox rows, actions and cached Gemini results.
                "com.pulse.card.DEBUG_CLEAN_TEST" -> kotlinx.coroutines.runBlocking {
                    val app = ctx as App
                    app.db.dao().deleteByPkg("com.android.shell"); app.db.actions().deleteByApp("Shell")
                    com.pulse.card.feed.Ai.removeMatching(listOf("suspicious login", "unauthorized transaction", "account blocked", "server is down", "482913", "private text"))
                    com.pulse.card.feed.Feed.items.value.filter { it.pkg == "com.android.shell" }.forEach { com.pulse.card.feed.Feed.remove(it.key) }
                    com.pulse.card.widget.PulseWidget.request(ctx); com.pulse.card.wear.WatchSync.reset(); com.pulse.card.wear.WatchSync.pushTommy(ctx)
                    // Clear only the notifications the shell posted for testing (nothing from your real apps).
                    com.pulse.card.feed.Listener.instance?.let { l -> l.activeNotifications?.filter { it.packageName == "com.android.shell" }?.forEach { l.cancelNotification(it.key) } }
                    Log.i("UrgentAlert", "test data cleaned")
                }
                "com.pulse.card.DEBUG_LOCK_ALERT" -> UrgentAlert.show(ctx, FeedItem("debug", "com.pulse.card", "Tommy", Kind.MESSAGE, "Test sender", "This private text must not show on the lock screen.", System.currentTimeMillis(), count = 2))
            }
        }.start()
    }
}
