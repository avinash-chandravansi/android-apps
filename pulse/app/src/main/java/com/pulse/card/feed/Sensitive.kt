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

/**
 * A receipt: money that has already moved (a UPI or card payment you made, money you received). It is a record of something finished,
 * so it never becomes a question, a to-do, a watch card or a slide. A failed or declined payment, a bill that is due, and a request waiting for you are not receipts.
 */
object Receipt {
    private val amount = Regex("""(?i)(?:\brs\.?|\binr|₹)\s?\d[\d,]*""")
    private val moved = Regex("""(?i)\b(?:debit(?:ed|s)?|credit(?:ed|s)?|sent|received|paid|spent|withdrawn|transferred|deposited|txn|transaction|upi)\b""")
    private val open = Regex("""(?i)\b(?:fail(?:ed|ure)?|declined?|unsuccessful|not successful|due|overdue|pending|requests?|requested|reversed|bill|blocked|insufficient|bounced?|remind(?:er)?|expir\w+|autopay|mandate)\b""")
    fun looks(vararg text: String): Boolean = text.joinToString(" ").let { amount.containsMatchIn(it) && moved.containsMatchIn(it) && !open.containsMatchIn(it) }
    fun looks(i: FeedItem) = looks(i.title, i.text)
}
