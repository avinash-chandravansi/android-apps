package com.family.guard.core

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Check-in: tells the parent's GitHub repository that this phone is set up and still protected.
 * One issue per phone ("Family Guard device: name"), whose text is replaced on each check-in.
 * It sends the device name and the guard's own status only: never which apps were opened.
 */
object Report {
    const val TITLE = "Family Guard device: "

    fun deviceName(store: Store) = store.deviceName.ifBlank { ControlPage.cleanName(Build.MODEL.replace(' ', '-')).ifBlank { "phone" } }

    /** The check-in text. [blockingService] / [uninstallLock] are the two things a parent needs to know are still on. */
    fun body(name: String, policy: Policy, fromPage: Boolean, masterOff: Boolean, blockingService: Boolean, uninstallLock: Boolean, now: Long, minute: Int = Rules.minuteOfDay(now)): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(now))
        return listOf(
            "device: $name", "seen: $iso",
            "blocking_service: ${if (blockingService) "on" else "OFF"}",
            "uninstall_lock: ${if (uninstallLock) "on" else "OFF"}",
            "emergency_off: ${if (masterOff) "ON" else "no"}",
            "mode: ${policy.mode} ${Rules.fmt(policy.startMin)}-${Rules.fmt(policy.endMin)} (${if (fromPage) "control page" else "phone settings"})",
            "now: ${if (blockingService && Rules.blockingNow(policy, now, minute)) "blocking" else "not blocking"}",
        ).joinToString("\n")
    }

    /** @return null on success or a short reason. Blocking call. */
    fun send(ctx: Context, blockingService: Boolean, uninstallLock: Boolean): String? {
        val store = Store(ctx); val repo = store.reportRepo; val token = store.reportToken
        if (repo.isBlank() || token.isBlank()) return "Check-in not set up"
        if (!Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repo)) return "Check-in repository must look like user/repository"
        val name = deviceName(store); val now = System.currentTimeMillis()
        val text = body(name, store.policy(), store.followingPage, store.masterOff, blockingService, uninstallLock, now)
        return try {
            val base = "https://api.github.com/repos/$repo/issues"
            var number = store.reportIssue
            if (number == 0) {   // find this phone's issue, or open one
                val list = JSONArray(call("GET", "$base?state=open&per_page=100", token, null))
                number = (0 until list.length()).map { list.getJSONObject(it) }.firstOrNull { it.optString("title").equals(TITLE + name, true) && !it.has("pull_request") }?.getInt("number") ?: 0
                if (number == 0) number = JSONObject(call("POST", base, token, JSONObject().put("title", TITLE + name).put("body", text))).getInt("number")
                store.reportIssue = number
            }
            call("PATCH", "$base/$number", token, JSONObject().put("title", TITLE + name).put("body", text).put("state", "open"))
            store.reportResult(now, null); null
        } catch (e: Exception) {
            if (e.message?.startsWith("404") == true) store.reportIssue = 0     // issue deleted or repo changed: look again next time
            (e.message ?: e.javaClass.simpleName).also { store.reportResult(now, it) }
        }
    }

    private fun call(method: String, url: String, token: String, json: JSONObject?): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 10000; readTimeout = 15000
            setRequestProperty("Authorization", "Bearer $token"); setRequestProperty("Accept", "application/vnd.github+json"); setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            if (json != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            if (json != null) c.outputStream.use { it.write(json.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) error(when (code) {
                401 -> "401: GitHub rejected the check-in token"
                403 -> "403: the check-in token needs Issues: Read and write on that repository"
                404 -> "404: check-in repository not found (or the token can't see it)"
                410 -> "410: Issues are switched off in that repository"
                else -> "$code from GitHub"
            })
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }
}
