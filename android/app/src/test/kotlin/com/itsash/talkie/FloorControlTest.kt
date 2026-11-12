package com.itsash.talkie

import com.itsash.talkie.FloorControl.Remote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FloorControlTest {
    private val me = 100L

    @Test
    fun freeFloorIsGranted() {
        val f = FloorControl(me)
        assertNull(f.holder(0))
        assertTrue(f.requestSelf(0))
        assertTrue(f.isSelfTalking(10))
    }

    @Test
    fun busyWhileSomeoneElseTalks() {
        val f = FloorControl(me)
        assertEquals(Remote.ACCEPTED, f.onRemote(200, 0))
        assertFalse(f.requestSelf(100))
        assertEquals(200L, f.holder(100))
    }

    @Test
    fun otherTalkerIsRejectedWhileHolderIsActive() {
        val f = FloorControl(me)
        f.onRemote(200, 0)
        assertEquals(Remote.REJECTED, f.onRemote(300, 100))
        assertEquals(Remote.ACCEPTED, f.onRemote(200, 200))
        assertEquals(200L, f.holder(300))
    }

    @Test
    fun floorExpiresWhenTheHolderGoesSilent() {
        val f = FloorControl(me, timeoutMs = 800)
        f.onRemote(200, 0)
        assertEquals(200L, f.holder(800))
        assertNull(f.holder(801))
        assertEquals(Remote.ACCEPTED, f.onRemote(300, 900))
        assertEquals(300L, f.holder(900))
    }

    @Test
    fun releaseFreesTheFloor() {
        val f = FloorControl(me)
        f.onRemote(200, 0)
        f.releaseRemote(300) // not the holder: ignored
        assertEquals(200L, f.holder(10))
        f.releaseRemote(200)
        assertNull(f.holder(10))
        assertTrue(f.requestSelf(10))
        f.releaseSelf()
        assertNull(f.holder(20))
    }

    @Test
    fun collisionLowerIdWins() {
        val f = FloorControl(me)
        assertTrue(f.requestSelf(0))
        assertEquals(Remote.REJECTED, f.onRemote(200, 10)) // higher id: we keep the floor
        assertTrue(f.isSelfTalking(20))

        val g = FloorControl(me)
        assertTrue(g.requestSelf(0))
        assertEquals(Remote.YIELD, g.onRemote(50, 10)) // lower id: we give way
        assertEquals(50L, g.holder(20))
        assertFalse(g.isSelfTalking(20))
    }

    @Test
    fun ownFramesKeepTheFloorAlive() {
        val f = FloorControl(me, timeoutMs = 800)
        f.requestSelf(0)
        for (t in 20..2000 step 20) f.touchSelf(t.toLong())
        assertTrue(f.isSelfTalking(2000))
        assertNull(f.holder(3000))
    }

    @Test
    fun ignoresItself() {
        val f = FloorControl(me)
        assertEquals(Remote.REJECTED, f.onRemote(me, 0))
        assertNull(f.holder(0))
    }

    @Test
    fun resetClears() {
        val f = FloorControl(me)
        f.onRemote(200, 0)
        f.reset()
        assertNull(f.holder(1))
    }
}
