package com.pulse.card.feed

import com.pulse.card.data.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Rewrites a notification into a glanceable card line with NVIDIA Nemotron
 * (build.nvidia.com, OpenAI-compatible). Results are cached per notification text, so each
 * message is sent at most once. Never sends OTP-looking content.
 */
object Ai {
    data class Result(val line: String, val action: String?)

    private const val URL_CHAT = "https://integrate.api.nvidia.com/v1/chat/completions"
    private val cache = ConcurrentHashMap<String, Result>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val pool = Executors.newFixedThreadPool(2)
    @Volatile var lastError: String? = null; private set
    /** Bumps whenever a new rewrite lands, so the in-app preview recomposes. */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    private val otp = Regex("(?i)(otp|one[- ]?time|verification code|passcode|\\bpin\\b|cvv)|\\b\\d{4,8}\\b.*\\b(code|otp)\\b")

    fun eligible(i: FeedItem, s: Settings) = s.aiReady && i.kind != Kind.MEDIA && i.text.length >= 12 &&
        !(s.hideText && i.kind == Kind.MESSAGE) && !otp.containsMatchIn(i.title + " " + i.text)

    private fun key(i: FeedItem, s: Settings) = sha("${s.aiModel}|${s.aiStyle}|${i.app}|${i.title}|${i.text}")
    /** For screenshots/tests. */
    fun prime(i: FeedItem, s: Settings, r: Result) { cache[key(i, s)] = r }
    fun cached(i: FeedItem, s: Settings): Result? = if (eligible(i, s)) cache[key(i, s)] else null

    /** Queue rewrites for items without one; [onDone] fires (once per result) so the card redraws. */
    fun prefetch(items: List<FeedItem>, s: Settings, onDone: () -> Unit) {
        items.filter { eligible(it, s) }.forEach { i ->
            val k = key(i, s)
            if (cache.containsKey(k) || !inFlight.add(k)) return@forEach
            if (System.currentTimeMillis() - (failedAt[k] ?: 0) < 10 * 60_000) { inFlight.remove(k); return@forEach }
            pool.execute {
                try { rewrite(i, s)?.let { cache[k] = it; lastError = null; version.value++; onDone() } ?: failedAt.put(k, System.currentTimeMillis()) }
                catch (e: Exception) { failedAt[k] = System.currentTimeMillis(); lastError = e.message }
                finally { inFlight.remove(k) }
            }
        }
    }

    private fun system(s: Settings) = """
        You turn one phone notification into a home-screen card. Reply with JSON only:
        {"line": "...", "action": "..."}
        - line: what matters, max 16 words, plain text, no emoji spam. Keep names, amounts, times, places and numbers exactly as given. Never invent facts.
        - action: what the user would most likely do next, 1 to 3 words (e.g. "Reply", "Pay ₹4,200", "Track order", "Join call"), or null.
        ${s.aiStyle.prompt}
    """.trimIndent()

    fun rewrite(i: FeedItem, s: Settings): Result? {
        val user = "App: ${i.app}\nType: ${i.kind.name.lowercase()}\nFrom/subject: ${i.title}\nText: ${i.text.take(600)}" +
            if (i.count > 1) "\nUnread in this chat: ${i.count}" else ""
        val content = chat(s.aiKey, s.aiModel, system(s), user, 300) ?: return null
        return parse(content)
    }

    /** Raw call; also used by the "Test" button. Returns the model's text or throws with a readable message. */
    fun chat(key: String, model: String, system: String, user: String, maxTokens: Int): String? {
        val body = JSONObject().put("model", model).put("temperature", 0.3).put("max_tokens", maxTokens).put("stream", false)
            .put("messages", JSONArray().put(JSONObject().put("role", "system").put("content", system)).put(JSONObject().put("role", "user").put("content", user)))
        val c = (URL(URL_CHAT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 25_000; doOutput = true
            setRequestProperty("Authorization", "Bearer ${key.trim()}"); setRequestProperty("Content-Type", "application/json"); setRequestProperty("Accept", "application/json")
        }
        try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) throw IllegalStateException(when (code) {
                401, 403 -> "Key rejected ($code). Check the key on build.nvidia.com."
                404 -> "Model not found ($code). Pick another model."
                429 -> "Rate limited (429). Free tier allows a limited number of requests per minute."
                else -> "HTTP $code: ${text.take(160)}"
            })
            val msg = JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
            return msg.optString("content").takeIf { it.isNotBlank() && it != "null" }
        } finally { c.disconnect() }
    }

    fun parse(raw: String): Result? {
        val noThink = raw.replace(Regex("(?s)<think>.*?</think>"), "").trim()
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
