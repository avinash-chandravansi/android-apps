package com.pulse.card.feed

/**
 * Verification codes (OTPs, PINs, login codes) are never shown on the widget or the watch, never sent to Gemini, and never put on the lock screen.
 * They still reach Tommy's own Actions tab on the phone, which can copy them.
 */
object Sensitive {
    private const val WORDS = """otp|one[- ]?time|verification|verify|passcode|pin|cvv|security code|login code|sign[- ]?in code|auth(?:entication)? code|2fa|two[- ]factor|code"""
    private val code = Regex("""(?i)\b(?:$WORDS)\b.{0,60}?\b\d{4,8}\b|\b\d{4,8}\b.{0,60}?\b(?:$WORDS)\b""", RegexOption.DOT_MATCHES_ALL)

    fun looksLikeCode(title: String, text: String) = code.containsMatchIn("$title $text")
    fun looksLikeCode(i: FeedItem) = looksLikeCode(i.title, i.text)
}
