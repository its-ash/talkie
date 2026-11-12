package com.itsash.talkie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerTrackerTest {
    @Test
    fun listsOnlinePeersSortedByName() {
        val t = PeerTracker(1)
        t.seen(3, "zed", 0)
        t.seen(2, "Amy", 0)
        assertEquals(listOf("Amy", "zed"), t.online(100).map { it.name })
    }

    @Test
    fun ignoresSelfAndDropsStalePeers() {
        val t = PeerTracker(1, timeoutMs = 7000)
        t.seen(1, "me", 0)
        t.seen(2, "Amy", 0)
        assertEquals(1, t.online(7000).size)
        assertEquals(0, t.online(7001).size)
    }

    @Test
    fun audioBeforePresenceUsesADefaultName() {
        val t = PeerTracker(1)
        t.seen(0xABCD, null, 0, true)
        assertEquals("Talkie-ABCD", t.nameOf(0xABCD))
        t.seen(0xABCD, "Ben", 10)
        assertEquals("Ben", t.nameOf(0xABCD))
        assertTrue(t.online(20).single().talking)
        t.talkEnded(0xABCD)
        assertFalse(t.online(20).single().talking)
    }

    @Test
    fun notificationText() {
        assertEquals("Channel 3 - nobody else online", NotificationText.listening(3, 0, null))
        assertEquals("Channel 3 - 1 other online", NotificationText.listening(3, 1, null))
        assertEquals("Channel 3 - 4 others online", NotificationText.listening(3, 4, null))
        assertEquals("Channel 3 - Amy is talking", NotificationText.listening(3, 4, "Amy"))
    }
}

class PttTest {
    @Test
    fun holdMode() {
        assertEquals(Ptt.Action.START, Ptt.action(Ptt.MODE_HOLD, true, false))
        assertEquals(Ptt.Action.NONE, Ptt.action(Ptt.MODE_HOLD, true, true))
        assertEquals(Ptt.Action.STOP, Ptt.action(Ptt.MODE_HOLD, false, true))
        assertEquals(Ptt.Action.NONE, Ptt.action(Ptt.MODE_HOLD, false, false))
    }

    @Test
    fun toggleMode() {
        assertEquals(Ptt.Action.START, Ptt.action(Ptt.MODE_TOGGLE, true, false))
        assertEquals(Ptt.Action.STOP, Ptt.action(Ptt.MODE_TOGGLE, true, true))
        assertEquals(Ptt.Action.NONE, Ptt.action(Ptt.MODE_TOGGLE, false, true))
        assertEquals(Ptt.Action.NONE, Ptt.action(Ptt.MODE_TOGGLE, false, false))
    }

    @Test
    fun namesAndCodesAreCleaned() {
        assertEquals("Ann Lee", Ptt.cleanName("  Ann    Lee ", "x"))
        assertEquals("fallback", Ptt.cleanName("   ", "fallback"))
        assertEquals("fallback", Ptt.cleanName(null, "fallback"))
        assertEquals(Wire.MAX_NAME_BYTES, Ptt.cleanName("a".repeat(100), "x").length)
        assertEquals("abc", Ptt.cleanCode(" abc "))
        assertEquals(16, Ptt.cleanCode("x".repeat(50)).length)
    }
}

class ToneTest {
    @Test
    fun rogerLengthAndRange() {
        val pcm = Tone.roger()
        assertEquals(Wire.SAMPLE_RATE * 70 / 1000 * 2 * 2, pcm.size)
        val s = Tone.samples(pcm)
        assertTrue(s.any { it > 1000 })
        assertTrue(s.all { it in -Short.MAX_VALUE..Short.MAX_VALUE })
        assertEquals(0, s.first().toInt())
    }

    @Test
    fun busyIsOneTone() {
        assertEquals(Wire.SAMPLE_RATE * 150 / 1000 * 2, Tone.busy().size)
    }

    @Test
    fun emptyNameFallbackIsNull() {
        assertNull(PeerTracker(1).nameOf(5))
    }
}
