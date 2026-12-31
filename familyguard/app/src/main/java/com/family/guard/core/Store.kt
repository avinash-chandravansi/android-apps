package com.family.guard.core

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Settings, the master password and the last control-page result. The master password lives only on
 * this phone (as a salted hash, never the password itself) and works with no internet.
 */
class Store(ctx: Context) {
    private val app: Context = ctx.applicationContext
    private val p: SharedPreferences = app.getSharedPreferences("guard", Context.MODE_PRIVATE)

    /** The schedule trusts the clock, so it only counts while the phone sets its time automatically. */
    val clockTrusted get() = runCatching { android.provider.Settings.Global.getInt(app.contentResolver, android.provider.Settings.Global.AUTO_TIME, 1) == 1 }.getOrDefault(true)

    // ---- one-time codes: the parent reads a code from their authenticator app to pause blocking ----
    val otpSecret get() = p.getString("otp_secret", "") ?: ""
    fun newOtpSecret(): String = Totp.newSecret().also { p.edit().putString("otp_secret", it).putLong("otp_last", 0).apply() }
    fun setOtpSecret(base32: String) = p.edit().putString("otp_secret", base32).putLong("otp_last", 0).apply()
    fun clearOtp() = p.edit().remove("otp_secret").remove("otp_last").apply()
    var otpMinutes: Int get() = p.getInt("otp_minutes", 30); set(v) = p.edit().putInt("otp_minutes", v).apply()
    fun otpLockedOutMs(now: Long = System.currentTimeMillis()) = (p.getLong("otp_retry_at", 0) - now).coerceAtLeast(0)
    /** Right code: pauses blocking for [otpMinutes] and burns the code. Wrong: counted; 5 in a row means a minute's wait. */
    fun useOtp(typed: String, now: Long = System.currentTimeMillis()): Boolean {
        if (otpLockedOutMs(now) > 0) return false
        val step = Totp.verify(otpSecret, typed, now, p.getLong("otp_last", 0))
        val fails = if (step != null) 0 else p.getInt("otp_fails", 0) + 1
        p.edit().apply { putInt("otp_fails", fails); putLong("otp_retry_at", if (fails >= 5) now + 60_000 else 0)
            if (step != null) { putLong("otp_last", step); putLong("pause", now + otpMinutes * 60_000L) } }.apply()
        return step != null
    }

    // ---- password ----
    val hasPassword get() = p.contains("pw_hash")
    fun setPassword(pw: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p.edit().putString("pw_salt", b64(salt)).putString("pw_hash", b64(hash(pw, salt))).putInt("pw_fails", 0).apply()
    }
    /** Wrong tries are counted; after 5, each further try must wait a minute. */
    fun lockedOutMs(now: Long = System.currentTimeMillis()) = (p.getLong("pw_retry_at", 0) - now).coerceAtLeast(0)
    fun checkPassword(pw: String, now: Long = System.currentTimeMillis()): Boolean {
        if (lockedOutMs(now) > 0) return false
        val salt = Base64.decode(p.getString("pw_salt", "") ?: "", Base64.NO_WRAP)
        val ok = java.security.MessageDigest.isEqual(hash(pw, salt), Base64.decode(p.getString("pw_hash", "") ?: "", Base64.NO_WRAP))
        val fails = if (ok) 0 else p.getInt("pw_fails", 0) + 1
        p.edit().putInt("pw_fails", fails).putLong("pw_retry_at", if (fails >= 5) now + 60_000 else 0).apply()
        return ok
    }
    private fun hash(pw: String, salt: ByteArray) =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw.toCharArray(), salt, 120_000, 256)).encoded
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    // ---- local settings (changed only after the password) ----
    var setupDone: Boolean get() = p.getBoolean("setup", false); set(v) = p.edit().putBoolean("setup", v).apply()
    var apps: Set<String> get() = p.getStringSet("apps", null) ?: Rules.DEFAULT_ON; set(v) = p.edit().putStringSet("apps", v).apply()
    var localMode: Mode get() = runCatching { Mode.valueOf(p.getString("mode", "SCHEDULE")!!) }.getOrDefault(Mode.SCHEDULE); set(v) = p.edit().putString("mode", v.name).apply()
    var startMin: Int get() = p.getInt("start", 15 * 60); set(v) = p.edit().putInt("start", v).apply()
    var endMin: Int get() = p.getInt("end", 21 * 60); set(v) = p.edit().putInt("end", v).apply()
    var controlUrl: String get() = p.getString("url", "") ?: ""; set(v) = p.edit().putString("url", v.trim()).remove("r_mode").remove("r_start").remove("r_end").remove("r_at").apply()
    /** This phone's name on the control page ("DEVICE: name" sections). */
    var deviceName: String get() = p.getString("device", "") ?: ""; set(v) = p.edit().putString("device", ControlPage.cleanName(v)).putInt("rep_issue", 0).apply()
    val remoteMatchedDevice get() = p.getBoolean("r_dev", false)
    /** Emergency off, set with the master password on this phone: nothing is blocked, whatever the control page says. */
    var masterOff: Boolean get() = p.getBoolean("master_off", false); set(v) = p.edit().putBoolean("master_off", v).apply()
    var pauseUntil: Long get() = p.getLong("pause", 0); set(v) = p.edit().putLong("pause", v).apply()
    /** After the password is entered, the app's own settings pages stay reachable until this time. */
    var parentUntil: Long get() = p.getLong("parent", 0); set(v) = p.edit().putLong("parent", v).apply()

    /** With Device Owner: also block factory reset from Settings (heavy). Safe-boot block is always on. */
    var blockReset: Boolean get() = p.getBoolean("block_reset", false); set(v) = p.edit().putBoolean("block_reset", v).apply()
    /** Strong lock: any Settings screen needs the master password or a code first. Brand- and language-proof. */
    var lockSettings: Boolean get() = p.getBoolean("lock_settings", false); set(v) = p.edit().putBoolean("lock_settings", v).apply()
    /** When the blocking service last saw anything: proves it is alive. */
    var serviceSeenAt: Long get() = p.getLong("svc_at", 0); set(v) { if (v - p.getLong("svc_at", 0) > 15_000) p.edit().putLong("svc_at", v).apply() }
    /** Last few settings screens the guard looked at, newest first. Screen names and match reasons only: no personal content. */
    fun diag(line: String) { val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        p.edit().putString("diag", (listOf("$t $line") + diagLines()).take(25).joinToString("\n")).apply() }
    fun diagLines(): List<String> = (p.getString("diag", "") ?: "").split("\n").filter { it.isNotBlank() }

    // ---- check-in (optional): where this phone reports that it is still protected ----
    var reportRepo: String get() = p.getString("rep_repo", "") ?: ""; set(v) = p.edit().putString("rep_repo", v.trim().removePrefix("https://github.com/").trim('/')).putInt("rep_issue", 0).apply()
    var reportToken: String get() = p.getString("rep_token", "") ?: ""; set(v) = p.edit().putString("rep_token", v.trim()).apply()
    var reportIssue: Int get() = p.getInt("rep_issue", 0); set(v) = p.edit().putInt("rep_issue", v).apply()
    val reportAt get() = p.getLong("rep_at", 0)
    val reportError get() = p.getString("rep_err", null)
    fun reportResult(now: Long, err: String?) = p.edit().apply { if (err == null) { putLong("rep_at", now); remove("rep_err") } else putString("rep_err", err) }.apply()

    // ---- what the control page last said ----
    val remoteAt get() = p.getLong("r_at", 0)
    val remoteError get() = p.getString("r_err", null)
    fun saveRemote(r: Remote, now: Long) = p.edit().apply {
        if (r.mode != null) putString("r_mode", r.mode.name) else remove("r_mode")
        if (r.startMin != null && r.endMin != null) { putInt("r_start", r.startMin); putInt("r_end", r.endMin) } else { remove("r_start"); remove("r_end") }
        putLong("r_at", now); putBoolean("r_dev", r.matchedDevice); remove("r_err")
    }.apply()
    fun saveRemoteError(msg: String) = p.edit().putString("r_err", msg).apply()

    /** The page wins when one is set and has answered; otherwise the phone's own settings apply. */
    fun policy(): Policy {
        if (masterOff) return Policy(Mode.ALLOW, startMin, endMin, apps, pauseUntil)
        val useRemote = controlUrl.isNotBlank() && remoteAt > 0
        val rm = if (useRemote) p.getString("r_mode", null)?.let { runCatching { Mode.valueOf(it) }.getOrNull() } else null
        val hasHours = useRemote && p.contains("r_start")
        val mode = (rm ?: localMode).let { if (it == Mode.SCHEDULE && !clockTrusted) Mode.BLOCK else it }   // clock changed by hand: don't trust the schedule
        return Policy(mode, if (hasHours) p.getInt("r_start", startMin) else startMin, if (hasHours) p.getInt("r_end", endMin) else endMin, apps, pauseUntil)
    }
    val followingPage get() = controlUrl.isNotBlank() && remoteAt > 0 && p.contains("r_mode")
}
