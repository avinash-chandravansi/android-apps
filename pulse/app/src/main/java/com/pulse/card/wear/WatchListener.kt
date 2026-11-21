package com.pulse.card.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.pulse.card.App
import com.pulse.card.feed.Feed
import com.pulse.card.widget.PulseWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Taps coming back from the watch app. */
class WatchListener : WearableListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(e: MessageEvent) {
        val arg = String(e.data)
        when (e.path) {
            "/pulse/hello" -> { WatchSync.reset(); WatchSync.clearOldIcons(this); PulseWidget.request(this); WatchSync.pushTommy(this) }
            // "✓ Seen" on a slide: same as tapping it on the card.
            "/pulse/seen" -> if (arg.isNotEmpty() && arg != "greeting") { Feed.remove(arg); PulseWidget.request(this) }
            // A button on an agent card: press that action on the source notification, here on the phone.
            "/pulse/act" -> act(this, arg)
            // "✓ Done" on a Tommy action.
            "/pulse/done" -> arg.toLongOrNull()?.let { id ->
                scope.launch { (application as App).db.actions().setDone(id, true); WatchSync.pushTommy(this@WatchListener) }
            }
        }
    }

    companion object {
        /** [arg] is "<card id>|<button index>". Presses that button's action on the source notification, then takes the card away. */
        fun act(c: android.content.Context, arg: String) {
            val id = arg.substringBefore('|'); val n = arg.substringAfter('|', "").toIntOrNull() ?: return
            val card = com.pulse.card.agent.AgentPolicy.liveAlerts().firstOrNull { it.id == id } ?: return
            val b = card.buttons.getOrNull(n) ?: return
            val problem = com.pulse.card.feed.Listener.instance.let { if (it == null) "Tommy's notification access is not connected." else it.pressAction(card.srcKey, b.action, b.text) }
            Feed.remove(id)
            if (problem != null) com.pulse.card.agent.AgentPolicy.raise(c, "Could not do that", problem, "⚠️", "orange", "double", false, "Check your phone", 15)
            PulseWidget.request(c)
        }
    }
}
