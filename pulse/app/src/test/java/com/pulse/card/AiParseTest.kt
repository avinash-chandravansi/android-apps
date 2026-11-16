package com.pulse.card

import com.pulse.card.feed.Ai
import org.junit.Assert.*
import org.junit.Test

class AiParseTest {
    @Test fun plainJson() {
        val r = Ai.parse("""{"line": "Dinner at 8:30, still on?", "action": "Reply"}""")!!
        assertEquals("Dinner at 8:30, still on?", r.line); assertEquals("Reply", r.action)
    }
    @Test fun thinkBlockAndFence() {
        val r = Ai.parse("<think>The user wants...{\"line\":\"wrong\"}</think>\n```json\n{\"line\": \"Pay ₹4,200 by Friday\", \"action\": null}\n```")!!
        assertEquals("Pay ₹4,200 by Friday", r.line); assertNull(r.action)
    }
    @Test fun proseFallback() { assertEquals("Package arrives tomorrow", Ai.parse("Package arrives tomorrow\n")!!.line) }
    @Test fun emptyLineRejected() { assertNull(Ai.parse("""{"line": "", "action": "Reply"}""")) }
    @Test fun longActionDropped() { assertNull(Ai.parse("""{"line": "x y z", "action": "Open the app and then do a very long thing"}""")!!.action) }
}
