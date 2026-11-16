package com.pulse.card

import com.pulse.card.data.Settings
import com.pulse.card.feed.Slide
import com.pulse.card.widget.PulseWidget
import org.junit.Assert.*
import org.junit.Test

class SignatureTest {
    private fun slide(text: String) = Slide("1", "message", "WhatsApp", "com.whatsapp", 0, "1:31 PM", "Priya", text, "Reply", null)

    @Test fun sameContentSameSignature() {
        val s = Settings()
        assertEquals(PulseWidget.signature(s, listOf(slide("hi")), 2.2f, true), PulseWidget.signature(s, listOf(slide("hi")), 2.2f, true))
    }
    @Test fun changedTextOrSettingsChangesSignature() {
        val s = Settings(); val base = PulseWidget.signature(s, listOf(slide("hi")), 2.2f, true)
        assertNotEquals(base, PulseWidget.signature(s, listOf(slide("hello")), 2.2f, true))
        assertNotEquals(base, PulseWidget.signature(s.copy(intervalSec = 10), listOf(slide("hi")), 2.2f, true))
        assertNotEquals(base, PulseWidget.signature(s, listOf(slide("hi")), 2.7f, true))
    }
}
