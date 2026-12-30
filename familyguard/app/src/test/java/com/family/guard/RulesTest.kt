package com.family.guard

import com.family.guard.core.*
import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val p = Policy(apps = setOf("com.instagram.android", "com.google.android.youtube"))
    private fun at(h: Int, m: Int = 0) = h * 60 + m

    @Test fun defaultScheduleBlocks3pmTo9pm() {
        assertFalse(Rules.blockingNow(p, 0, at(14, 59)))
        assertTrue(Rules.blockingNow(p, 0, at(15, 0)))
        assertTrue(Rules.blockingNow(p, 0, at(20, 59)))
        assertFalse(Rules.blockingNow(p, 0, at(21, 0)))
    }
    @Test fun modesOverrideTheClock() {
        assertTrue(Rules.blockingNow(p.copy(mode = Mode.BLOCK), 0, at(8)))
        assertFalse(Rules.blockingNow(p.copy(mode = Mode.ALLOW), 0, at(16)))
    }
    @Test fun overnightWindow() {
        val n = p.copy(startMin = at(22), endMin = at(6))
        assertTrue(Rules.blockingNow(n, 0, at(23))); assertTrue(Rules.blockingNow(n, 0, at(5, 59))); assertFalse(Rules.blockingNow(n, 0, at(12)))
    }
    @Test fun parentPauseWinsEvenInBlockMode() { assertFalse(Rules.blockingNow(p.copy(mode = Mode.BLOCK, pauseUntil = 1000), 999, at(16))) ; assertTrue(Rules.blockingNow(p.copy(mode = Mode.BLOCK, pauseUntil = 1000), 1000, at(16))) }
    @Test fun onlyListedAppsAreBlocked() {
        assertTrue(Rules.isBlocked(p, "com.instagram.android", 0, at(16)))
        assertFalse(Rules.isBlocked(p, "com.whatsapp", 0, at(16)))
    }
    @Test fun browserSites() {
        assertEquals("com.instagram.android", Rules.siteApp(p, "https://www.instagram.com/reels/"))
        assertEquals("com.google.android.youtube", Rules.siteApp(p, "m.youtube.com/watch?v=1"))
        assertNull(Rules.siteApp(p, "notinstagram.com"))           // not a subdomain
        assertNull(Rules.siteApp(p, "facebook.com"))               // Facebook isn't on this phone's list
        assertNull(Rules.siteApp(p, "how to quit instagram.com"))  // a search, not an address
    }
    @Test fun controlPagePlain() {
        val r = ControlPage.parse("MODE: BLOCK\nHOURS: 15:00-21:00")
        assertEquals(Mode.BLOCK, r.mode); assertEquals(at(15), r.startMin); assertEquals(at(21), r.endMin)
    }
    @Test fun controlPageInsideHtml() {
        val r = ControlPage.parse("<!doctype html><html><!-- MODE: BLOCK in a comment is ignored --><body><h1>Kids</h1><p><b>mode</b> = allow</p><p>Hours: 16-20:30</p></body></html>")
        assertEquals(Mode.ALLOW, r.mode); assertEquals(at(16), r.startMin); assertEquals(at(20, 30), r.endMin)
    }
    @Test fun controlPageWithoutSettings() { val r = ControlPage.parse("<html><body>hello</body></html>"); assertNull(r.mode); assertNull(r.startMin) }
    @Test fun badHoursIgnoredModeKept() { val r = ControlPage.parse("MODE: SCHEDULE HOURS: 25:00-99:99"); assertEquals(Mode.SCHEDULE, r.mode); assertNull(r.startMin) }
    private val family = """
        MODE: SCHEDULE
        HOURS: 15:00-21:00
        DEVICE: riya
        MODE: BLOCK
        DEVICE: Papa
        MODE: ALLOW
        DEVICE: aman
        HOURS: 17-19
    """
    @Test fun perDeviceSectionOverridesTheTop() {
        val riya = ControlPage.parse(family, "Riya")
        assertEquals(Mode.BLOCK, riya.mode); assertEquals(at(15), riya.startMin); assertTrue(riya.matchedDevice)
        assertEquals(Mode.ALLOW, ControlPage.parse(family, "papa").mode)
    }
    @Test fun deviceCanChangeOnlyTheHours() {
        val a = ControlPage.parse(family, "aman")
        assertEquals(Mode.SCHEDULE, a.mode); assertEquals(at(17), a.startMin); assertEquals(at(19), a.endMin)
    }
    @Test fun unknownDeviceGetsTheTopOfThePage() {
        val x = ControlPage.parse(family, "guest")
        assertEquals(Mode.SCHEDULE, x.mode); assertEquals(at(21), x.endMin); assertFalse(x.matchedDevice)
        assertEquals(Mode.SCHEDULE, ControlPage.parse(family).mode)
    }
    @Test fun oneDevicesLinesDoNotLeakIntoAnother() {
        // riya has no HOURS of her own: she must not pick up aman's 17-19.
        assertEquals(at(21), ControlPage.parse(family, "riya").endMin)
    }
    @Test fun checkInSaysWhatAParentNeeds() {
        val b = Report.body("riya", p, fromPage = true, masterOff = false, blockingService = true, uninstallLock = false, now = 0, minute = at(16))
        assertTrue(b.contains("device: riya")); assertTrue(b.contains("seen: 1970-01-01T00:00:00Z"))
        assertTrue(b.contains("blocking_service: on")); assertTrue(b.contains("uninstall_lock: OFF"))
        assertTrue(b.contains("now: blocking")); assertTrue(b.contains("(control page)"))
        assertFalse("never reports apps", b.contains("instagram"))
    }
    @Test fun checkInIsHonestWhenTheServiceIsOff() {
        assertTrue(Report.body("riya", p, false, false, blockingService = false, uninstallLock = true, now = 0, minute = at(16)).contains("now: not blocking"))
    }
    @Test fun describe() {
        assertEquals("Social apps are blocked until 9:00 PM", Rules.describe(p, 0, at(16)))
        assertEquals("Social apps are allowed. Blocked 3:00 PM – 9:00 PM", Rules.describe(p, 0, at(10)))
    }
}
