package com.pulse.card.tommy.classify

import com.pulse.card.tommy.data.ActionEntity
import com.pulse.card.tommy.data.ActionType

/** Pulls actionable items out of a notification, no AI needed. */
object ActionExtractor {
    private val otp = Regex("(?i)\\b(?:otp|code|password|passcode)\\b[^0-9]{0,30}?(\\d{4,8})\\b|\\b(\\d{4,8})\\b[^0-9]{0,20}(?:is your|is the)\\s+(?:otp|code)")
    private val delivery = Regex("(?i)\\b(out for delivery|arriving today|will be delivered|has been shipped|delivered|package|parcel|tracking)\\b")
    private val trackingId = Regex("\\b([A-Z0-9]{10,20})\\b")
    private val payment = Regex("(?i)\\b(due (on|by|today|tomorrow)|payment due|bill (of|for)|pay (now|by)|statement generated|minimum due|emi due)\\b")
    private val amount = Regex("(?i)(?:₹|rs\\.?|inr|\\$|usd)\\s?([\\d,]+(?:\\.\\d+)?)")
    private val meeting = Regex("(?i)\\b(meeting|invite|invitation|starts in|starting soon|appointment)\\b")
    private val timeHint = Regex("(?i)\\b(\\d{1,2}(?::\\d{2})?\\s?(?:am|pm)|today|tomorrow|in \\d+ min)")
    private val missedCall = Regex("(?i)missed call")
    private val followUp = Regex("(?i)\\b(please (reply|respond|confirm)|can you|could you|let me know|reminder:|don't forget|action required)\\b")

    fun extract(alertId: Long, n: Incoming, time: Long): List<ActionEntity> {
        val body = "${n.title} ${n.text}"
        val out = mutableListOf<ActionEntity>()
        fun add(t: ActionType, title: String, detail: String, payload: String = "") =
            out.add(ActionEntity(alertId = alertId, type = t, title = title, detail = detail, appName = n.appName, time = time, payload = payload))

        otp.find(body)?.let { m ->
            val code = m.groupValues[1].ifEmpty { m.groupValues[2] }
            if (code.isNotEmpty()) add(ActionType.OTP, "Code $code", "${n.appName} · tap to copy", code)
            return out   // an OTP notification is just an OTP
        }
        if (missedCall.containsMatchIn(body)) { add(ActionType.CALL, "Call back ${n.title.take(40)}", n.text.take(100)); return out }
        if (payment.containsMatchIn(body)) {
            val amt = amount.find(body)?.groupValues?.get(1)
            add(ActionType.PAYMENT, if (amt != null) "Pay ₹$amt" else "Payment due", "${n.title.take(40)} · ${n.text.take(80)}", amt.orEmpty())
        }
        if (delivery.containsMatchIn(body)) {
            val id = trackingId.find(n.text)?.groupValues?.get(1).orEmpty()
            add(ActionType.DELIVERY, delivery.find(body)!!.value.replaceFirstChar { it.uppercase() }, "${n.appName} · ${n.text.take(80)}", id)
        }
        // Real reminders only (calendar events), not chat messages that happen to mention a meeting and a time.
        if (meeting.containsMatchIn(body) && timeHint.containsMatchIn(body) && (n.category == "event" || n.category == "reminder")) {
            add(ActionType.MEETING, n.title.take(50), n.text.take(100), timeHint.find(body)?.value.orEmpty())
        }
        // Someone asked you something directly. Group and channel chatter ("Team: Priya") is not a to-do.
        if (out.isEmpty() && followUp.containsMatchIn(body) && (n.category == "msg" || n.category == "email" || n.isConversation) && !n.title.contains(": ")) {
            add(ActionType.TODO, "Reply to ${n.title.take(40)}", n.text.take(100))
        }
        return out
    }
}
