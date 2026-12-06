package com.pulse.card.feed

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import com.pulse.card.App
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

/**
 * A read-only door for the Avinash Claude app, so its agent can read the inbox for context. Nothing else can use it:
 *  - Only the package [CLIENT], and only when it is signed with the same key as this app, gets an answer.
 *  - Every notification goes through [Mask] before it leaves this app: the raw text never crosses.
 *  - The answer is encrypted to a public key the caller sends (its private half lives in that app's Android Keystore).
 * It can also read what Tommy made of them ("state": open actions, the card, the agent's notes). It cannot change anything here.
 */
class ContextBridge : ContentProvider() {
    companion object {
        const val CLIENT = "ai.avinash.claude"
        const val VERSION = 3
    }

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        val caller = callingPackage
        if (caller != CLIENT || ctx.packageManager.checkSignatures(ctx.packageName, caller) != PackageManager.SIGNATURE_MATCH) throw SecurityException("Not allowed.")
        return when (method) {
            "ping" -> Bundle().apply { putInt("version", VERSION) }
            "notifications" -> {
                val pub = extras?.getByteArray("key") ?: throw IllegalArgumentException("A public key is required.")
                val since = extras.getLong("since", System.currentTimeMillis() - 24 * 3600_000L)
                val limit = extras.getInt("limit", 100).coerceIn(1, 300)
                val skip = extras.getStringArrayList("skip").orEmpty().toSet()
                val app = extras.getString("app").orEmpty(); val q = extras.getString("query").orEmpty()
                val muted = extras.getBoolean("muted", true)
                val out = JSONArray()
                // Filters look at the masked text only, so a search can never be used to guess what was hidden.
                for (a in runBlocking { (ctx.applicationContext as App).db.dao().since(since) }) {
                    if (out.length() >= limit) break
                    if (a.pkg == CLIENT || a.pkg in skip || (!muted && !a.passed)) continue
                    if (app.isNotEmpty() && !a.appName.contains(app, true) && !a.pkg.contains(app, true)) continue
                    val (title, text) = Mask.apply(a.pkg, a.title, a.text) ?: continue
                    if (q.isNotEmpty() && !title.contains(q, true) && !text.contains(q, true)) continue
                    out.put(JSONObject().put("id", a.id).put("pkg", a.pkg).put("app", a.appName).put("title", title).put("text", text)
                        .put("time", a.time).put("priority", a.priority.name).put("shown", a.passed))
                }
                seal(out.toString().toByteArray(), pub).apply { putInt("count", out.length()) }
            }
            // Which apps posted since then, and how many (in total, and in the last day): names and counts only.
            "apps" -> {
                val pub = extras?.getByteArray("key") ?: throw IllegalArgumentException("A public key is required.")
                val day = System.currentTimeMillis() - 24 * 3600_000L
                val out = JSONArray()
                runBlocking { (ctx.applicationContext as App).db.dao().since(extras.getLong("since", day)) }.filter { it.pkg != CLIENT && Mask.apply(it.pkg, "", "") != null }.groupBy { it.pkg }.forEach { (pkg, list) ->
                    out.put(JSONObject().put("pkg", pkg).put("app", list.first().appName).put("n", list.size).put("day", list.count { it.time > day }).put("shown", list.count { it.passed }))
                }
                seal(out.toString().toByteArray(), pub)
            }
            // What Tommy and its agent have made of the notifications: the open to-do list, what the home-screen card shows now, and the agent's notes about the user.
            "state" -> {
                val pub = extras?.getByteArray("key") ?: throw IllegalArgumentException("A public key is required.")
                val app = ctx.applicationContext as App
                val actions = JSONArray()
                runBlocking { app.db.actions().pendingNow() }.filter { it.type != com.pulse.card.tommy.data.ActionType.OTP }.forEach {
                    actions.put(JSONObject().put("id", it.id).put("type", it.type.label).put("title", Mask.text(it.title)).put("detail", Mask.text(it.detail)).put("app", it.appName).put("time", it.time))
                }
                val feed = Feed.items.value.associateBy { it.key }
                val card = JSONArray()
                Slides.build(ctx, app.prefs.now()).filter { (it.id in feed && feed[it.id]?.pkg != CLIENT) || it.id.startsWith("agent:") }.forEach { s ->
                    if (Sensitive.looksLikeCode(s.title, s.text)) return@forEach
                    card.put(JSONObject().put("app", s.eyebrow).put("title", Mask.text(s.title)).put("text", Mask.text(s.text)).put("next_step", s.badge ?: "").put("time", feed[s.id]?.time ?: 0L).put("urgent", s.urgent))
                }
                fun note(name: String) = runCatching { java.io.File(com.pulse.card.agent.Sandbox.workspace(ctx), "memory/$name").readText() }.getOrDefault("").let { Mask.text(it).take(6000) }
                val agent = com.pulse.card.agent.Agent
                seal(JSONObject().put("actions", actions).put("card", card).put("agent_on", agent.active()).put("about_me", note("about-me.md")).put("patterns", note("patterns.md"))
                    .put("instructions", note("instructions.md")).toString().toByteArray(), pub)
            }
            else -> null
        }
    }

    /** AES-256-GCM with a fresh key, the key wrapped with the caller's RSA public key. */
    private fun seal(plain: ByteArray, pub: ByteArray): Bundle {
        val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, aes) }
        val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding").apply {
            init(Cipher.ENCRYPT_MODE, KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(pub)), OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT))
        }
        return Bundle().apply { putByteArray("wrapped", rsa.doFinal(aes.encoded)); putByteArray("iv", c.iv); putByteArray("data", c.doFinal(plain)) }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}

/** What is taken out of a notification before another app may read it. */
object Mask {
    /** Apps whose notifications are secrets by nature: left out entirely. */
    private val secretApps = Regex("(?i)authenticator|authy|aegis|\\botp|bitwarden|1password|lastpass|keepass|dashlane|enpass|proton\\.pass|passwordmanager")
    private val url = Regex("""(?i)\b((?:https?://|www\.)[^\s/?#]+)[/?#]\S*""")
    private val email = Regex("""[\w.+-]+@([\w-]+(?:\.[\w-]+)+)""")
    private val secret = Regex("""(?i)\b(password|passwd|pwd|passcode|pin|cvv|secret|token|api key|key)\b(\s*(?:is|:|=|-)\s*)(\S+)""")
    /** Five or more digits, spaces and dashes allowed between them: card, account, phone, order and reference numbers. Amounts with a currency stay. */
    private val number = Regex("""(?i)((?:₹|\$|€|£|\brs\.?|\binr|\busd|\beur|\baed)\s?)?(\+?\d(?:[ -]?\d){4,})""")
    private val date = Regex("""\d{4}-\d{1,2}-\d{1,2}|\d{1,2}-\d{1,2}-\d{2,4}""")

    fun text(s: String): String {
        var t = url.replace(s) { it.groupValues[1] + "/…" }
        t = email.replace(t) { "•••@" + it.groupValues[1] }
        t = secret.replace(t) { it.groupValues[1] + it.groupValues[2] + "•••" }
        return number.replace(t) { m ->
            if (m.groupValues[1].isNotEmpty() || date.matches(m.groupValues[2])) m.value else "•••" + m.groupValues[2].filter(Char::isDigit).takeLast(2)
        }
    }

    /** Title and text as another app may see them, or null when the notification is not shared at all. */
    fun apply(pkg: String, title: String, text: String): Pair<String, String>? {
        if (secretApps.containsMatchIn(pkg)) return null
        if (Sensitive.looksLikeCode(title, text)) return text(title).take(120) to "[verification code, hidden]"
        return text(title).take(160) to text(text).take(500)
    }
}
