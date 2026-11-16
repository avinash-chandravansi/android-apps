package com.pulse.card

import com.pulse.card.feed.Feed
import com.pulse.card.feed.FeedItem
import com.pulse.card.feed.Kind
import org.junit.Assert.*
import org.junit.Test

class FeedTest {
    @Test fun tappedSlideLeavesTheCard() {
        Feed.items.value = emptyList()
        Feed.upsert(FeedItem("a", "com.whatsapp", "WhatsApp", Kind.MESSAGE, "Priya", "hi there, dinner?", 1))
        Feed.upsert(FeedItem("b", "com.slack", "Slack", Kind.MESSAGE, "#team", "standup in 5", 2))
        Feed.remove("a")
        assertEquals(listOf("b"), Feed.items.value.map { it.key })
    }
    @Test fun tappedEventIsHidden() {
        Feed.remove("event:42:1000")
        assertTrue("event:42:1000" in Feed.hidden.value)
    }
}
