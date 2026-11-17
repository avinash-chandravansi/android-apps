package com.pulse.card.tommy.classify

import com.pulse.card.tommy.data.Priority

/** Zero-cost keyword/package heuristics. Confident only on clear signals. */
class RulesClassifier {
    private val urgentText = Regex(
        "(?i)\\b(fraud|unauthori[sz]ed|suspicious|debited|credited|transaction|emergency|" +
            "security alert|account (blocked|locked)|payment (failed|due today)|fire|accident)\\b")
    private val importantText = Regex(
        "(?i)\\b(low battery|battery (is )?low|meeting|reminder|invoice|statement|delivered|arriving|your order|ride)\\b")
    private val lowText = Regex(
        "(?i)\\b(newsletter|digest|weekly|recommended|trending|new follower|liked your|suggested|breaking news|score|offer)\\b")
    private val silentText = Regex(
        "(?i)(saving screenshot|downloading|uploading|syncing|charging|usb debugging|running in background|backing up)")

    private val messaging = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.google.android.apps.messaging",
        "com.android.mms", "com.samsung.android.messaging", "org.thoughtcrime.securesms",
    )
    private val calls = setOf("com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer")
    private val social = setOf(
        "com.instagram.android", "com.snapchat.android", "com.facebook.katana", "com.twitter.android",
        "com.google.android.youtube", "com.reddit.frontpage", "com.linkedin.android",
    )
    private val systemNoise = setOf("com.android.systemui", "com.google.android.apps.photos")

    fun classify(n: Incoming): Verdict {
        val body = "${n.title}\n${n.text}"
        return when {
            silentText.containsMatchIn(body) -> Verdict(Priority.SILENT, "Transient status message.", true)
            urgentText.containsMatchIn(body) -> Verdict(Priority.URGENT, "Financial or safety keyword.", true)
            n.category == "call" || n.category == "alarm" || n.pkg in calls ->
                Verdict(Priority.URGENT, "Call or alarm.", true)
            n.isConversation -> Verdict(Priority.IMPORTANT, "Android marked this as a conversation.", true)
            n.category == "msg" || n.pkg in messaging ->
                Verdict(Priority.IMPORTANT, "Direct personal message.", true)
            n.category == "email" ->
                if (lowText.containsMatchIn(body)) Verdict(Priority.LOW, "Looks like a newsletter.", true)
                else Verdict(Priority.IMPORTANT, "Email.", false)
            importantText.containsMatchIn(body) || n.category == "reminder" || n.category == "event" ->
                Verdict(Priority.IMPORTANT, "Reminder or order status.", true)
            lowText.containsMatchIn(body) || n.category == "promo" || n.category == "social" || n.pkg in social ->
                Verdict(Priority.LOW, "Promo, social or news update.", true)
            n.sysImportance in 0..1 -> Verdict(Priority.SILENT, "Android channel is minimal/silent.", true)
            n.sysImportance == 2 && !importantText.containsMatchIn(body) ->
                Verdict(Priority.LOW, "Android channel importance is low.", true)
            n.pkg in systemNoise -> Verdict(Priority.SILENT, "System/housekeeping notification.", true)
            n.sysImportance >= 4 -> Verdict(Priority.IMPORTANT, "App set high-importance channel.", false)
            else -> Verdict(Priority.LOW, "No strong signal; defaulted to low.", false)
        }
    }
}
