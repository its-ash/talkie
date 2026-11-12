package com.itsash.talkie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class JitterBufferTest {
    private fun frame(n: Int) = ByteArray(Wire.FRAME_BYTES) { n.toByte() }

    private fun JitterBuffer.popFrameValue(): Int? = (pop() as? JitterBuffer.Out.Frame)?.data?.get(0)?.toInt()

    @Test
    fun waitsForPrefillThenPlaysInOrder() {
        val jb = JitterBuffer(prefill = 3)
        jb.push(10, frame(10))
        jb.push(11, frame(11))
        assertSame(JitterBuffer.Out.Waiting, jb.pop())
        jb.push(12, frame(12))
        assertEquals(10, jb.popFrameValue())
        assertEquals(11, jb.popFrameValue())
        assertEquals(12, jb.popFrameValue())
        assertSame(JitterBuffer.Out.Waiting, jb.pop())
    }

    @Test
    fun reordersPackets() {
        val jb = JitterBuffer(prefill = 3)
        jb.push(2, frame(2))
        jb.push(0, frame(0))
        jb.push(1, frame(1))
        assertEquals(0, jb.popFrameValue())
        assertEquals(1, jb.popFrameValue())
        assertEquals(2, jb.popFrameValue())
    }

    @Test
    fun reportsLossWhenLaterFramesArrived() {
        val jb = JitterBuffer(prefill = 3)
        jb.push(0, frame(0))
        jb.push(2, frame(2))
        jb.push(3, frame(3))
        assertEquals(0, jb.popFrameValue())
        assertSame(JitterBuffer.Out.Lost, jb.pop())
        assertEquals(2, jb.popFrameValue())
        assertEquals(3, jb.popFrameValue())
        assertEquals(1, jb.lostCount)
    }

    @Test
    fun dropsLateAndDuplicateFrames() {
        val jb = JitterBuffer(prefill = 2)
        jb.push(0, frame(0))
        jb.push(1, frame(1))
        assertFalse(jb.push(1, frame(1))) // duplicate
        assertEquals(0, jb.popFrameValue())
        assertEquals(1, jb.popFrameValue())
        assertFalse(jb.push(0, frame(0))) // late
        assertEquals(1, jb.lateCount)
    }

    @Test
    fun sequenceNumberWrapsAround() {
        val jb = JitterBuffer(prefill = 3)
        jb.push(65534, frame(1))
        jb.push(65535, frame(2))
        jb.push(0, frame(3))
        jb.push(1, frame(4))
        assertEquals(1, jb.popFrameValue())
        assertEquals(2, jb.popFrameValue())
        assertEquals(3, jb.popFrameValue())
        assertEquals(4, jb.popFrameValue())
    }

    @Test
    fun rebuffersAfterRunningDry() {
        val jb = JitterBuffer(prefill = 2)
        jb.push(0, frame(0))
        jb.push(1, frame(1))
        jb.popFrameValue()
        jb.popFrameValue()
        assertSame(JitterBuffer.Out.Waiting, jb.pop())
        assertFalse(jb.isPlaying)
        jb.push(2, frame(2))
        assertSame(JitterBuffer.Out.Waiting, jb.pop()) // one frame is below the prefill
        jb.push(3, frame(3))
        assertEquals(2, jb.popFrameValue())
        assertEquals(3, jb.popFrameValue())
    }

    @Test
    fun flushPlaysAShortTransmission() {
        val jb = JitterBuffer(prefill = 4)
        jb.push(5, frame(5))
        jb.push(6, frame(6))
        assertSame(JitterBuffer.Out.Waiting, jb.pop())
        jb.flush()
        assertEquals(5, jb.popFrameValue())
        assertEquals(6, jb.popFrameValue())
    }

    @Test
    fun boundsTheQueue() {
        val jb = JitterBuffer(prefill = 2, maxDepth = 5)
        for (i in 0 until 20) jb.push(i, frame(i))
        assertTrue(jb.size <= 5)
        assertEquals(15, jb.popFrameValue()) // oldest frames were dropped
    }

    @Test
    fun resetForgetsEverything() {
        val jb = JitterBuffer(prefill = 1)
        jb.push(0, frame(0))
        jb.reset()
        assertEquals(0, jb.size)
        assertSame(JitterBuffer.Out.Waiting, jb.pop())
        jb.push(500, frame(7)) // a new talker with an unrelated sequence
        assertEquals(7, jb.popFrameValue())
    }
}
