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
    @Test fun defaultListIsFacebookInstagramYouTubeSnapchatAndNeverWhatsApp() {
        val d = Policy(apps = Rules.DEFAULT_ON)
        for (pkg in listOf("com.facebook.katana", "com.instagram.android", "com.google.android.youtube", "com.snapchat.android")) assertTrue(pkg, Rules.isBlocked(d, pkg, 0, at(16)))
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b", "com.twitter.android", "org.telegram.messenger")) assertFalse(pkg, Rules.isBlocked(d, pkg, 0, at(16)))
        assertFalse("WhatsApp can't even be ticked", Rules.KNOWN_APPS.keys.any { "whatsapp" in it })
        assertNull("WhatsApp Web stays open", Rules.siteApp(d, "web.whatsapp.com"))
        assertNotNull(Rules.siteApp(d, "m.youtube.com")); assertNull(Rules.siteApp(d, "x.com"))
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
    // RFC 6238 Appendix B test vectors (SHA-1, secret "12345678901234567890"), truncated to 6 digits.
    private val rfcSecret = "12345678901234567890".toByteArray()
    @Test fun totpMatchesTheStandard() {
        assertEquals("287082", Totp.code(rfcSecret, 59 / 30))
        assertEquals("081804", Totp.code(rfcSecret, 1111111109L / 30))
        assertEquals("005924", Totp.code(rfcSecret, 1234567890L / 30))
        assertEquals("279037", Totp.code(rfcSecret, 2000000000L / 30))
    }
    @Test fun base32RoundTrip() {
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Totp.base32(rfcSecret))
        assertArrayEquals(rfcSecret, Totp.unbase32("gezd gnbv gy3t qojq gezd gnbv gy3t qojq"))
        assertEquals(32, Totp.newSecret().length)
    }
    @Test fun codeWorksOnceAndAllowsSmallClockDrift() {
        val key = Totp.base32(rfcSecret); val now = 1234567890_000L; val c = Totp.counter(now)
        assertEquals(c, Totp.verify(key, "005924", now, 0))                       // current step
        assertEquals(c, Totp.verify(key, "005 924", now + 30_000, 0))             // typed 30 s late, with a space
        assertNull("already used", Totp.verify(key, "005924", now, c))
        assertNull("too old", Totp.verify(key, "005924", now + 120_000, 0))
        assertNull("wrong", Totp.verify(key, "123456", now, 0))
        assertNull("not 6 digits", Totp.verify(key, "5924", now, 0))
        assertNull("no key set", Totp.verify("", "005924", now, 0))
    }
    @Test fun samePhraseGivesTheSameKeyOnEveryPhone() {
        val a = Totp.secretFromPhrase("blue mango river 42"); val b = Totp.secretFromPhrase("  Blue  Mango River 42 ")
        assertEquals(a, b); assertEquals(32, a.length)
        assertNotEquals(a, Totp.secretFromPhrase("blue mango river 43"))
        // A code made from the phrase on the parent's side is accepted by a phone that typed the same phrase.
        val now = 1_800_000_000_000L
        assertNotNull(Totp.verify(b, Totp.code(Totp.unbase32(a), Totp.counter(now)), now, 0))
    }
    @Test fun authenticatorLink() {
        assertEquals("otpauth://totp/Family%20Guard:riya?secret=ABC&issuer=Family%20Guard&algorithm=SHA1&digits=6&period=30", Totp.uri("ABC", "riya"))
    }
    @Test fun describe() {
        assertEquals("Social apps are blocked until 9:00 PM", Rules.describe(p, 0, at(16)))
        assertEquals("Social apps are allowed. Blocked 3:00 PM – 9:00 PM", Rules.describe(p, 0, at(10)))
    }
}
