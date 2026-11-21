package com.pulse.card.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.wearable.DataMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Debug builds only. Feeds the watch app fake slides, exactly as the phone would send them. */
class DebugReceiver : BroadcastReceiver() {
    private fun slide(id: String, pkg: String, kind: String, eyebrow: String, title: String, text: String, badge: String, urgent: Boolean, accent: Int) = DataMap().apply {
        putString("id", id); putString("pkg", pkg); putString("kind", kind); putString("eyebrow", eyebrow); putString("title", title); putString("text", text)
        putString("badge", badge); putString("time", "2:20 am"); putBoolean("urgent", urgent); putBoolean("ai", true)
        putInt("accent", accent); putInt("fgVar", 0xFFCFD8D3.toInt()); putInt("chip", 0xFF26463A.toInt())
    }

    override fun onReceive(c: Context, i: Intent) {
        val app = c.applicationContext
        if (i.action == "com.pulse.card.wear.DEBUG_RESET") {
            Store.frozen = false
            CoroutineScope(Dispatchers.Default).launch { Store.refresh(app); Cards.refreshAll(app) }
            return
        }
        // Preview the "all quiet" face without touching real cards (DEBUG_RESET brings them back).
        if (i.action == "com.pulse.card.wear.DEBUG_EMPTY") {
            Store.frozen = false; Store.apply("/pulse/slides", DataMap().apply { putDataMapArrayList("slides", arrayListOf()) }, force = true); Store.frozen = true
            Cards.refreshAll(app); return
        }
        val urgent = i.action == "com.pulse.card.wear.DEBUG_URGENT"
        val tag = System.currentTimeMillis()     // new ids each time, so every test counts as a fresh urgent item
        fun card(n: Int, label: String, title: String, text: String, color: Int, vibe: String, wake: Boolean) =
            slide("dbg-$tag-$n", "", "alert", "TOMMY AGENT", title, text, label, wake, color).apply { putString("label", label); putString("vibe", vibe); putBoolean("wake", wake) }
        val list = arrayListOf(
            card(1, "Visitor at gate", "NoBroker Hood", "Ramesh (delivery) is waiting for your approval at Gate 2.", 0xFFFFD166.toInt(), if (urgent) "triple" else "tap", urgent).apply { putStringArrayList("buttons", arrayListOf("Approve", "Deny")) },
            card(2, "Call back", "Nani", "Called twice in the last hour. No message.", 0xFFF472B6.toInt(), "none", false),
        )
        Store.frozen = false
        Store.apply("/pulse/slides", DataMap().apply { putDataMapArrayList("slides", list) }, force = true)
        Store.frozen = true
        Alerts.onSlides(app, Store.state.value.slides)
        Cards.refreshAll(app)
    }
}
