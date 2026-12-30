package com.family.guard.core

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Time-based one-time codes (RFC 6238: HMAC-SHA1, 30-second steps, 6 digits), the same kind every
 * authenticator app shows. The parent's authenticator and this phone share a secret; no network.
 */
object Totp {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    const val STEP_SECONDS = 30L

    fun newSecret(): String { val b = ByteArray(20); SecureRandom().nextBytes(b); return base32(b) }

    const val MIN_PHRASE = 12
    /**
     * The same key on every phone: derived from a phrase the parent types on each one, so a single
     * authenticator entry works everywhere. Spaces at the ends and letter case don't matter. The
     * derivation is deliberately slow, which makes guessing the phrase from codes impractical;
     * a long phrase (several words) still matters.
     */
    fun secretFromPhrase(phrase: String): String {
        val norm = phrase.trim().lowercase().replace(Regex("\\s+"), " ")
        val spec = javax.crypto.spec.PBEKeySpec(norm.toCharArray(), "family-guard-totp-v1".toByteArray(), 200_000, 160)
        return base32(javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
    }

    fun base32(data: ByteArray): String {
        val sb = StringBuilder(); var buffer = 0; var bits = 0
        for (byte in data) { buffer = (buffer shl 8) or (byte.toInt() and 0xff); bits += 8
            while (bits >= 5) { sb.append(ALPHABET[(buffer shr (bits - 5)) and 31]); bits -= 5 } }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    fun unbase32(s: String): ByteArray {
        val out = ArrayList<Byte>(); var buffer = 0; var bits = 0
        for (ch in s.uppercase()) { val v = ALPHABET.indexOf(ch); if (v < 0) continue
            buffer = (buffer shl 5) or v; bits += 5
            if (bits >= 8) { out.add(((buffer shr (bits - 8)) and 0xff).toByte()); bits -= 8 } }
        return out.toByteArray()
    }

    fun counter(nowMs: Long) = nowMs / 1000 / STEP_SECONDS

    fun code(secret: ByteArray, counter: Long): String {
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(secret, "HmacSHA1")) }
        val h = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        val o = h[h.size - 1].toInt() and 0x0f
        val bin = ((h[o].toInt() and 0x7f) shl 24) or ((h[o + 1].toInt() and 0xff) shl 16) or ((h[o + 2].toInt() and 0xff) shl 8) or (h[o + 3].toInt() and 0xff)
        return (bin % 1_000_000).toString().padStart(6, '0')
    }

    /**
     * Checks a typed code against the current 30-second step and one step either side (clocks drift,
     * and reading a code aloud takes time). A step that was already used, or any earlier one, is
     * refused, so a code works once.
     * @return the step that matched (store it as the new "last used"), or null.
     */
    fun verify(secretBase32: String, typed: String, nowMs: Long, lastUsedCounter: Long): Long? {
        val code = typed.filter { it.isDigit() }
        if (code.length != 6 || secretBase32.isBlank()) return null
        val secret = unbase32(secretBase32); val c = counter(nowMs)
        for (step in longArrayOf(c, c - 1, c + 1)) {
            if (step <= lastUsedCounter) continue
            if (java.security.MessageDigest.isEqual(code(secret, step).toByteArray(), code.toByteArray())) return step
        }
        return null
    }

    /** What an authenticator app scans. */
    fun uri(secretBase32: String, device: String) =
        "otpauth://totp/Family%20Guard:${java.net.URLEncoder.encode(device.ifBlank { "phone" }, "UTF-8")}?secret=$secretBase32&issuer=Family%20Guard&algorithm=SHA1&digits=6&period=30"
}
