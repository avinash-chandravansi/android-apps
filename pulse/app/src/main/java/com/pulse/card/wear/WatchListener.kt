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
            "/pulse/hello" -> { WatchSync.reset(icons = arg == "icons"); PulseWidget.request(this); WatchSync.pushTommy(this) }
            // "✓ Seen" on a slide: same as tapping it on the card.
            "/pulse/seen" -> if (arg.isNotEmpty() && arg != "greeting") { Feed.remove(arg); PulseWidget.request(this) }
            // "✓ Done" on a Tommy action.
            "/pulse/done" -> arg.toLongOrNull()?.let { id ->
                scope.launch { (application as App).db.actions().setDone(id, true); WatchSync.pushTommy(this@WatchListener) }
            }
        }
    }
}
