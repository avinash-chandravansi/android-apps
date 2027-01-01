package com.pulse.card.tommy

import com.pulse.card.tommy.classify.Incoming
import com.pulse.card.tommy.classify.RulesClassifier
import com.pulse.card.tommy.data.Priority
import org.junit.Assert.assertEquals
import org.junit.Test

/** What shows now, what waits for the next batch, what is dropped. */
class HoldRulesTest {
    private val r = RulesClassifier()
    private fun v(pkg: String, title: String, text: String, category: String? = null, conversation: Boolean = false, importance: Int = -1) =
        r.classify(Incoming(pkg, pkg, title, text, category, importance, conversation))
    private val sms = "com.google.android.apps.messaging"

    @Test fun businessSms() {
        assertEquals(Priority.LOW, v(sms, "VM-HDFCBK-P", "Congratulations! You are eligible for a credit card upgrade").priority)
        v(sms, "AX-HDFCBK-S", "Your statement for card xx1234 is ready", conversation = true).let { assertEquals(Priority.IMPORTANT, it.priority); assertEquals(true, it.deferrable) }
        assertEquals(Priority.URGENT, v(sms, "AX-HDFCBK-T", "Unauthorized transaction of Rs 4,000 on your card").priority)
        v(sms, "Priya", "are you coming tonight?", conversation = true).let { assertEquals(Priority.IMPORTANT, it.priority); assertEquals(false, it.deferrable) }
    }

    @Test fun brandSendersInMessages() {
        listOf("JioDeals", "Jio Value", "JioIndia", "Airtel Thanks", "Swiggy Offers").forEach { name ->
            assertEquals(name, Priority.LOW, v(sms, name, "Image", conversation = true).priority)
        }
        assertEquals(true, v(sms, "HDFC Bank", "Rs 2,000 debited from your account", conversation = true).deferrable)
        assertEquals(Priority.IMPORTANT, v(sms, "Jio Value", "Your OTP is 482913").priority)        // codes still get through
        assertEquals(Priority.IMPORTANT, v(sms, "Rahul Sharma", "Image", conversation = true).priority) // a person's photo is not a promo
        assertEquals(Priority.IMPORTANT, v(sms, "Mom", "call me when free", conversation = true).priority)
    }

    @Test fun deliveries() {
        assertEquals(true, v("com.whatsapp", "Amazon", "Delivered: Your Amazon package with 1 item").deferrable)
        assertEquals(false, v("com.zeptoconsumerapp", "Zepto", "Our delivery partner has arrived at your door").deferrable)
        assertEquals(Priority.LOW, v("com.zeptoconsumerapp", "Zepto", "Get Nescafe Caramel Latte at 20% off").priority)
    }

    @Test fun emailAndMeetings() {
        assertEquals(true, v("com.microsoft.office.outlook", "Re: n-gen hub", "Please find the update attached", category = "email").deferrable)
        assertEquals(false, v("com.google.android.calendar", "Budget review", "Meeting starts at 4:30").deferrable)
        assertEquals(true, v("com.indigo.app", "IndiGo", "Guaranteed ride with free cancellation", importance = 4).deferrable)
    }
}
