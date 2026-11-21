package com.pulse.card.tommy.classify

import com.pulse.card.tommy.data.Priority

/** Zero-cost keyword/package heuristics. Confident only on clear signals. */
class RulesClassifier {
    private val urgentText = Regex(
        "(?i)\\b(fraud|unauthori[sz]ed|suspicious|emergency|security alert|account (blocked|locked|suspended)|payment failed|fire|accident)\\b")
    private val importantText = Regex(
        "(?i)\\b(low battery|battery (is )?low|meeting|reminder|invoice|statement|delivered|arriving|your order|ride|debited|credited|transaction|payment due)\\b")
    private val meetingText = Regex("(?i)\\b(meeting|reminder|starts (at|in)|appointment)\\b")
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

    // ---- Learned from your notification export (Nov 2026): what kept buzzing you for nothing, and what must still get through. ----
    private val chatter = Regex("""(?i)checking for new (messages|calls)|is typing|background activity|to save battery|running in background|backing up""")
    private val callText = Regex("""(?i)missed (voice |video )?call|incoming call|calling you""")
    private val asksYou = Regex("""(?i)needs? (your )?approval|\bapprove\b|waiting (for you|at (the )?gate)|requested to enter|visitor .{0,40}waiting|action required""")
    private val socialShare = Regex("""(?i)sent (their|you an?) (reel|post|story)|shared (an?|their) (reel|post|story)|\breacted\b|liked (your|you)|new follower|started following|is live|went live|new match|super ?like""")
    private val snap = Regex("""(?i)sent you a snap|sent a snap|new snap""")
    private val gateLog = Regex("""(?i)has entered the society|checked out from gate|has left the society|exited (the )?society""")
    private val meetingBot = Regex("""(?i)that.s a wrap|i.ll take notes|agenda from the|meeting has started|meeting (has )?ended|meeting recap|recording has started""")
    private val ownPayment = Regex("""(?i)\bsent rs|you have (sent|paid)|thank you for (availing|paying|your payment)|payment (successful|received)|placed an? (order|request)|order (placed|confirmed)|you have done a""")
    private val promo = Regex("""(?i)(^|\W)(get |offer|% off|cashback|refer (friends|and)|\bsale\b|\bdeal|recharge pack|making it fresh|coupon|discount|free delivery|limited time|shop now|order now)|\bloan\b.{0,40}\b(offer|eligible|approved|available|information|limit)|credit card (offer|limit|upgrade)""")
    private val arrival = Regex("""(?i)arrived|arriving|out for delivery|delivered|at your (door|gate)|reached your""")
    private val shopping = setOf("com.zeptoconsumerapp", "com.swishapp", "in.amazon.mShop.android.shopping", "com.milkbasket.app", "com.grofers.customerapp",
        "in.swiggy.android", "com.application.zomato", "com.flipkart.android", "com.myntra.android", "com.bigbasket.mobileapp", "com.jio.jiogames")
    /** Your own automation (Claude routines, Muse, the Prometheus/Ashford bots on Slack): routine reports go to the digest, approvals still alert. */
    private val agentApps = setOf("com.anthropic.claude", "com.facebook.aura")
    private val agentNames = Regex("""(?i)\b(prometheus|ashford)\b""")

    /** Indian business SMS sender IDs, e.g. AX-HDFCBK-S: -P promotional, -S service, -T transactional, -G government. 37 of your 63 SMS. */
    private val smsApps = setOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms")
    private val businessSender = Regex("""^[A-Z]{2}-[A-Za-z0-9]{3,9}(-[A-Z])?$""")
    /**
     * Brand senders in SMS/RCS that do not use an AX-XXXXXX-S style ID (RCS business chats such as "JioDeals", "Jio Value", "JioIndia").
     * Android marks them as conversations and Google Messages gives no bot or contact flag, so recognise them by name.
     */
    private val brandSender = Regex("""(?i)^(jio|airtel|vi\b|vodafone|bsnl|amazon|flipkart|swiggy|zomato|myntra|meesho|ajio|hdfc|icici|sbi|axis|kotak|yes ?bank|idfc|indusind|paytm|phonepe|blinkit|zepto|bigbasket|dominos|kfc|mcdonald|uber|ola\b|rapido|makemytrip|irctc|indigo|tata|reliance|croma|nykaa|lenskart|cred\b|groww|zerodha|upstox|policybazaar|bajaj|lic\b|dmart|jiomart)""")
    private val brandWords = Regex("""(?i)\b(deals?|offers?|value|india|official|rewards?|store|shop|care|club|news|updates?|promo|sale)\b""")
    private val camelBrand = Regex("""^[A-Z][a-z]+[A-Z][A-Za-z]+$""")   // "JioDeals", "JioIndia"
    private val worthIt = Regex("""(?i)\b(debited|credited|transaction|statement|payment due|delivered|arriving|out for delivery|order|booking|ticket|pnr|bill)\b""")
    private val delivered = Regex("""(?i)\b(delivered|has been delivered|was delivered)\b""")

    private fun learned(n: Incoming, body: String): Verdict? = when {
        chatter.containsMatchIn(body) -> Verdict(Priority.SILENT, "Background status (sync, typing, battery).", true)
        urgentText.containsMatchIn(body) -> Verdict(Priority.URGENT, "Security or safety alert.", true)
        callText.containsMatchIn(body) -> Verdict(Priority.URGENT, "Call.", true)
        com.pulse.card.feed.Sensitive.looksLikeCode(n.title, n.text) -> Verdict(Priority.IMPORTANT, "Verification code.", true)
        asksYou.containsMatchIn(body) -> Verdict(Priority.IMPORTANT, "Needs you: approval, visitor or action.", true)
        n.pkg in agentApps || (n.pkg == "com.Slack" && agentNames.containsMatchIn(body)) -> Verdict(Priority.LOW, "Your agent's routine report (in the digest).", true)
        n.pkg in shopping -> when {
            delivered.containsMatchIn(body) -> Verdict(Priority.IMPORTANT, "Delivered (can wait).", true, deferrable = true)
            arrival.containsMatchIn(body) -> Verdict(Priority.IMPORTANT, "Delivery arriving.", true)
            else -> Verdict(Priority.LOW, "Shopping app offer or status.", true)
        }
        n.pkg in smsApps && !businessSender.matches(n.title.trim()) &&
            (brandSender.containsMatchIn(n.title.trim()) || camelBrand.matches(n.title.trim()) || brandWords.containsMatchIn(n.title)) ->
            if (worthIt.containsMatchIn(body)) Verdict(Priority.IMPORTANT, "Business message (can wait).", true, deferrable = true)
            else Verdict(Priority.LOW, "Promotion from a business (RCS/SMS).", true)
        n.pkg in smsApps && businessSender.matches(n.title.trim()) ->
            if (n.title.trim().endsWith("-P")) Verdict(Priority.LOW, "Promotional SMS.", true)
            else Verdict(Priority.IMPORTANT, "Business SMS (can wait).", true, deferrable = true)
        delivered.containsMatchIn(body) && !arrival.containsMatchIn(body.replace(delivered, "")) -> Verdict(Priority.IMPORTANT, "Delivered (can wait).", true, deferrable = true)
        snap.containsMatchIn(body) -> Verdict(Priority.LOW, "Snap.", true)
        gateLog.containsMatchIn(body) -> Verdict(Priority.LOW, "Society gate log.", true)
        socialShare.containsMatchIn(body) -> Verdict(Priority.LOW, "Social share, like or follow.", true)
        meetingBot.containsMatchIn(body) -> Verdict(Priority.LOW, "Meeting bot message.", true)
        ownPayment.containsMatchIn(body) -> Verdict(Priority.LOW, "Your own payment or order.", true)
        promo.containsMatchIn(body) -> Verdict(Priority.LOW, "Promotion.", true)
        else -> null
    }

    fun classify(n: Incoming): Verdict {
        val body = "${n.title}\n${n.text}"
        learned(n, body)?.let { return it }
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
                else Verdict(Priority.IMPORTANT, "Email (can wait).", false, deferrable = true)
            meetingText.containsMatchIn(body) || n.category == "reminder" || n.category == "event" ->
                Verdict(Priority.IMPORTANT, "Meeting or reminder.", true)
            importantText.containsMatchIn(body) -> Verdict(Priority.IMPORTANT, "Order, bank or account update (can wait).", true, deferrable = true)
            lowText.containsMatchIn(body) || n.category == "promo" || n.category == "social" || n.pkg in social ->
                Verdict(Priority.LOW, "Promo, social or news update.", true)
            n.sysImportance in 0..1 -> Verdict(Priority.SILENT, "Android channel is minimal/silent.", true)
            n.sysImportance == 2 && !importantText.containsMatchIn(body) ->
                Verdict(Priority.LOW, "Android channel importance is low.", true)
            n.pkg in systemNoise -> Verdict(Priority.SILENT, "System/housekeeping notification.", true)
            n.sysImportance >= 4 -> Verdict(Priority.IMPORTANT, "App marks it high priority (can wait).", false, deferrable = true)
            else -> Verdict(Priority.LOW, "No strong signal; defaulted to low.", false)
        }
    }
}
