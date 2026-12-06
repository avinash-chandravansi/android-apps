package com.pulse.card.agent

import android.content.Context
import com.pulse.card.feed.Ai
import com.pulse.card.feed.FeedItem
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * What the agent wrote about each notification it has read: the one line the widget shows, the next step, and how much it matters.
 * Keyed by the notification's content, so a new message in the same chat is unread again until the agent's next wake-up.
 */
object AgentNotes {
    private val notes = ConcurrentHashMap<String, Ai.Result>()
    private val order = ArrayDeque<String>()
    private const val KEEP = 120
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    private fun sig(pkg: String, title: String, text: String) = "$pkg|${title.trim()}|${text.trim()}".hashCode().toString()
    fun get(i: FeedItem): Ai.Result? = notes[sig(i.pkg, i.title, i.text)]

    @Synchronized fun put(c: Context, i: FeedItem, line: String, action: String?, priority: Int) {
        val k = sig(i.pkg, i.title, i.text)
        if (notes.put(k, Ai.Result(line.take(140), action?.take(18)?.ifBlank { null }, priority)) == null) order.addLast(k)
        while (order.size > KEEP) notes.remove(order.removeFirst())
        save(c); version.value++
    }

    private fun sp(c: Context) = c.getSharedPreferences("agent_notes", Context.MODE_PRIVATE)
    @Synchronized fun load(c: Context) {
        runCatching { JSONObject(sp(c).getString("n", "{}")!!).let { o -> o.keys().forEach { k -> o.getJSONObject(k).run { notes[k] = Ai.Result(getString("l"), optString("a").ifBlank { null }, getInt("p")); order.addLast(k) } } } }
    }
    private fun save(c: Context) = sp(c).edit().putString("n", JSONObject().apply { order.forEach { k -> notes[k]?.let { put(k, JSONObject().put("l", it.line).put("a", it.action.orEmpty()).put("p", it.priority)) } } }.toString()).apply()
}
