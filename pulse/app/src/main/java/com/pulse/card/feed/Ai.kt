package com.pulse.card.feed

import android.content.Context
import com.pulse.card.data.AiEngine
import com.pulse.card.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Rewrites notifications into a card line + next action, with an on-device model or the
 * Gemini API. Nothing is generated while you use the phone: [Summarizer] runs batches when the
 * screen goes off. Results are cached on disk, so each message is processed once.
 */
object Ai {
    const val LOW = 0
    const val NORMAL = 1
    const val URGENT = 2
    /** [priority] is only decided by the Gemini API (batch mode); other engines leave it NORMAL. */
    data class Result(val line: String, val action: String?, val priority: Int = NORMAL)

    private const val GEMINI = "https://generativelanguage.googleapis.com/v1beta/models/"
    private val cache = ConcurrentHashMap<String, Result>()
    private var file: File? = null
    @Volatile var lastError: String? = null; private set
    /** Bumps whenever a new rewrite lands, so the in-app preview recomposes. */
    val version = MutableStateFlow(0)

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "ai_cache.json")
        runCatching { val o = JSONObject(file!!.readText()); o.keys().forEach { k -> val r = o.getJSONObject(k); cache[k] = Result(r.getString("l"), r.optString("a").takeIf { it.isNotEmpty() }, r.optInt("p", NORMAL)) } }
    }
    @Synchronized private fun save() = runCatching {
        val o = JSONObject(); cache.entries.toList().takeLast(300).forEach { (k, r) -> o.put(k, JSONObject().put("l", r.line).put("a", r.action ?: "").put("p", r.priority)) }
        file?.writeText(o.toString())
    }


    fun eligible(i: FeedItem, s: Settings) = s.aiReady && i.kind != Kind.MEDIA && i.text.length >= 12 &&
        !(s.hideText && i.kind == Kind.MESSAGE) && !Sensitive.looksLikeCode(i)

    private fun key(i: FeedItem, s: Settings) = sha("v4|${s.modelTag}|${s.aiStyle}|${i.app}|${i.title}|${i.text}")
    /** For screenshots/tests. */
    fun prime(i: FeedItem, s: Settings, r: Result) { cache[key(i, s)] = r }
    fun cached(i: FeedItem, s: Settings): Result? = if (eligible(i, s)) cache[key(i, s)] else null
    fun pending(items: List<FeedItem>, s: Settings) = items.filter { eligible(it, s) && !cache.containsKey(key(it, s)) }
    fun store(i: FeedItem, s: Settings, r: Result) { cache[key(i, s)] = r; save(); lastError = null; version.value++ }
    fun fail(msg: String?) { lastError = msg }
    /** Drop cached results whose line contains any of [parts] (used to clean up after tests). */
    fun removeMatching(parts: List<String>) { cache.entries.removeAll { e -> parts.any { e.value.line.contains(it, ignoreCase = true) } }; save(); version.value++ }

    private val LINE_RULES = """
        - line: the gist of the content itself, max 16 words, plain text. The card already shows the app and the title (usually the sender or chat name) above the line, so never repeat them and never write "X sent you...", "X says" or "You have N new messages". Say what was said or asked, e.g. "Vamoos" or "Can you review the PR before 5pm?". For photos, reels or stickers with no text, write a short label like "Photo", "Reel" or "Voice note". Keep names, amounts, times, places and numbers exactly as given. Never invent facts.
        - action: what the user would most likely do next, 1 to 3 words (e.g. "Reply", "Pay ₹4,200", "Track order", "Join call"), or null.
    """.trimIndent()

    private fun system(s: Settings) = """
        You turn one phone notification into a home-screen card. Reply with JSON only:
        {"line": "...", "action": "..."}
${LINE_RULES.prependIndent("        ")}
        ${s.aiStyle.prompt}
    """.trimIndent()

    private fun batchSystem(s: Settings) = """
        You triage phone notifications for a home-screen card. You get a numbered list. Reply with a JSON array only, one object per item:
        [{"id": 0, "line": "...", "action": "...", "priority": "urgent"}]
${LINE_RULES.prependIndent("        ")}
        - priority: "urgent", "normal" or "low".
          urgent = rare: something that will cost the user if they do not act within minutes. Only: fraud or security alerts about their own accounts, missed calls from a person, a person explicitly saying it is urgent or an emergency ("call me now", "urgent", "emergency"), a production outage or incident.
          NOT urgent, even if time-related: meeting or calendar reminders and "starts at" notices (normal), deliveries, orders and parcels (normal), gate or visitor logs (low unless asking for approval), questions or requests in ordinary chats (normal), loan, credit card and other offers (low).
          low = safe to hide: promotions, loans and credit offers, "people viewed your profile", likes, reactions, follows and story shares, game or app nudges, battery or system status, automated digests and bot reports, group chatter with no question and no mention of the user.
          normal = everything else. When unsure between urgent and normal, choose normal; between normal and low, choose normal.
        ${s.aiStyle.prompt}
    """.trimIndent()

    private fun user(i: FeedItem) = "App: ${i.app}\nType: ${i.kind.name.lowercase()}\nFrom/subject: ${i.title}\nText: ${i.text.take(600)}" +
        if (i.count > 1) "\nUnread in this chat: ${i.count}" else ""

    private fun batchUser(items: List<FeedItem>) = items.mapIndexed { n, i ->
        "#$n | App: ${i.app} | Type: ${i.kind.name.lowercase()} | From/subject: ${i.title} | Text: ${i.text.take(400)}" + if (i.count > 1) " | Unread in this chat: ${i.count}" else ""
    }.joinToString("\n")

    /** One Gemini request for several notifications. Returns a result per item that came back readable (missing ones are retried later). */
    fun rewriteBatch(items: List<FeedItem>, s: Settings): Map<Int, Result> {
        val raw = chat(s.aiKey, s.aiModel, batchSystem(s), batchUser(items), 4096) ?: error("No answer from ${s.aiModel}")
        return parseBatch(raw).filterKeys { it in items.indices }.ifEmpty { error("Unreadable answer from ${s.aiModel}") }
    }

    fun parseBatch(raw: String): Map<Int, Result> {
        val clean = raw.replace(Regex("(?s)<think>.*?</think>"), "")
        val arr = Regex("(?s)\\[.*]").find(clean)?.value ?: return emptyMap()
        val a = runCatching { JSONArray(arr) }.getOrNull() ?: return emptyMap()
        val out = HashMap<Int, Result>()
        for (k in 0 until a.length()) {
            val o = a.optJSONObject(k) ?: continue
            val id = o.optInt("id", -1).takeIf { it >= 0 } ?: continue
            val line = o.optString("line").trim().takeIf { it.isNotEmpty() } ?: continue
            val action = o.optString("action").trim().takeIf { it.isNotEmpty() && it != "null" && it.length <= 24 }
            val pr = when (o.optString("priority").trim().lowercase()) { "urgent", "high" -> URGENT; "low" -> LOW; else -> NORMAL }
            out[id] = Result(line, action, pr)
        }
        return out
    }

    /** One rewrite. [local] is an already-open on-device model (batch mode); cloud otherwise. */
    fun rewrite(i: FeedItem, s: Settings, local: LocalLlm? = null): Result? = when (s.engine) {
        AiEngine.LOCAL -> {
            val llm = local ?: error("Model not loaded")
            val prompt = "${system(s)}\n\n${user(i)}"
            parse(llm.generate(if (s.localModelName.contains("gemma", true)) "<start_of_turn>user\n$prompt<end_of_turn>\n<start_of_turn>model\n" else prompt))
        }
        AiEngine.CLOUD -> chat(s.aiKey, s.aiModel, system(s), user(i), 2048)?.let { parse(it) ?: error("Unreadable answer from ${s.aiModel}") }
        AiEngine.OFF -> null
    }

    /** Gemini API (generativelanguage.googleapis.com). Returns the model's text or throws with a readable message. */
    fun chat(key: String, model: String, system: String, user: String, maxTokens: Int): String? {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
            .put("generationConfig", JSONObject().put("temperature", 0.3).put("maxOutputTokens", maxTokens).put("responseMimeType", "application/json"))
        val c = (URL("$GEMINI${model.trim().removePrefix("models/")}:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 30_000; doOutput = true
            setRequestProperty("x-goog-api-key", key.trim()); setRequestProperty("Content-Type", "application/json")
        }
        try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault(text.take(160))
                throw IllegalStateException(when {
                    code == 400 && msg.contains("API key", true) -> "Key not valid. Copy it again from aistudio.google.com/apikey."
                    code == 403 -> "Key not allowed ($code): $msg"
                    code == 404 -> "Model “$model” not found. Pick another model."
                    code == 429 -> "Rate limited (429). The free tier has a per-minute limit; it will retry next time the screen is off."
                    else -> "HTTP $code: $msg"
                })
            }
            val cand = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)
                ?: error("No answer (the request may have been blocked by safety filters).")
            val parts = cand.optJSONObject("content")?.optJSONArray("parts")
            // Skip "thought" parts some models return; keep the answer text.
            val answer = parts?.let { p -> (0 until p.length()).map { p.getJSONObject(it) }.filter { !it.optBoolean("thought") }
                .joinToString("") { it.optString("text") } }.orEmpty()
            // Thinking models can spend the whole token budget before answering; say so instead of failing silently.
            if (answer.isBlank()) error("Empty answer from $model (finishReason=${cand.optString("finishReason", "?")}). Try Flash-Lite or retry.")
            return answer
        } finally { c.disconnect() }
    }

    fun parse(raw: String): Result? {
        val noThink = raw.replace(Regex("(?s)<think>.*?</think>"), "").replace("<end_of_turn>", "").trim()
        val json = Regex("(?s)\\{.*\\}").find(noThink)?.value ?: return noThink.lineSequence().firstOrNull { it.isNotBlank() }?.take(140)?.let { Result(it, null) }
        return runCatching {
            val o = JSONObject(json)
            val line = o.optString("line").trim().takeIf { it.isNotEmpty() } ?: return null
            val action = o.optString("action").trim().takeIf { it.isNotEmpty() && it != "null" && it.length <= 24 }
            Result(line, action)
        }.getOrNull()
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
