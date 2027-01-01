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
        val urgent = i.action == "com.pulse.card.wear.DEBUG_URGENT"
        val tag = System.currentTimeMillis()     // new ids each time, so every test counts as a fresh urgent item
        val list = arrayListOf(
            slide("dbg-$tag-1", "com.whatsapp.w4b", "message", "WHATSAPP · 2 new", "Test sender", "This is the private text that the face must never show.", "Reply", urgent, 0xFF4ADE80.toInt()),
            slide("dbg-$tag-2", "com.instagram.android", "message", "INSTAGRAM", "Someone", "Another private message.", "Reply", false, 0xFFF59E0B.toInt()),
            slide("dbg-$tag-3", "com.google.android.gm", "email", "GMAIL", "A person", "Private email subject.", "Open", false, 0xFFEF4444.toInt()),
        )
        Store.frozen = false
        Store.apply("/pulse/slides", DataMap().apply { putDataMapArrayList("slides", list) }, force = true)
        Store.frozen = true
        Alerts.onSlides(app, Store.state.value.slides)
        Cards.refreshAll(app)
    }
}
