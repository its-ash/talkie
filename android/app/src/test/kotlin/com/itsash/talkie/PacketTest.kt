package com.itsash.talkie

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketTest {
    private fun pcm() = ByteArray(Wire.FRAME_BYTES) { (it % 251).toByte() }

    @Test
    fun audioRoundTrip() {
        val p = PacketCodec.audio(7, 0xBEEF, 0xDEADBEEFL, 65535, pcm())
        val bytes = PacketCodec.encode(p)
        assertEquals(Wire.HEADER_SIZE + Wire.FRAME_BYTES, bytes.size)
        val q = PacketCodec.decode(bytes)!!
        assertEquals(Wire.TYPE_AUDIO, q.type)
        assertEquals(7, q.channel)
        assertEquals(0xBEEF, q.room)
        assertEquals(0xDEADBEEFL, q.sender)
        assertEquals(65535, q.seq)
        assertArrayEquals(pcm(), q.payload)
    }

    @Test
    fun headerLayoutIsBigEndian() {
        val bytes = PacketCodec.encode(PacketCodec.talkStart(3, 0x1234, 0x01020304L, 0x0A0B))
        assertEquals(0x54.toByte(), bytes[0])
        assertEquals(0x4B.toByte(), bytes[1])
        assertEquals(Wire.VERSION.toByte(), bytes[2])
        assertEquals(Wire.TYPE_TALK_START.toByte(), bytes[3])
        assertEquals(3.toByte(), bytes[4])
        assertEquals(0x12.toByte(), bytes[6])
        assertEquals(0x34.toByte(), bytes[7])
        assertEquals(0x01.toByte(), bytes[8])
        assertEquals(0x04.toByte(), bytes[11])
        assertEquals(0x0A.toByte(), bytes[12])
        assertEquals(0x0B.toByte(), bytes[13])
        assertEquals(Wire.HEADER_SIZE, bytes.size)
    }

    @Test
    fun presenceCarriesNameAndTalkingFlag() {
        val q = PacketCodec.decode(PacketCodec.encode(PacketCodec.presence(1, 0, 5L, 9, "  Ashvini  ", true)))!!
        assertEquals("Ashvini", PacketCodec.nameOf(q))
        assertTrue(q.talking)
        assertFalse(q.roger)
    }

    @Test
    fun talkEndCarriesRogerFlag() {
        assertTrue(PacketCodec.decode(PacketCodec.encode(PacketCodec.talkEnd(1, 0, 5L, 9, true)))!!.roger)
        assertFalse(PacketCodec.decode(PacketCodec.encode(PacketCodec.talkEnd(1, 0, 5L, 9, false)))!!.roger)
    }

    @Test
    fun longNamesAreCutOnACharacterBoundary() {
        val name = "é".repeat(40) // 2 bytes each
        val q = PacketCodec.decode(PacketCodec.encode(PacketCodec.presence(1, 0, 5L, 0, name, false)))!!
        assertEquals(Wire.MAX_NAME_BYTES, q.payload.size)
        assertEquals("é".repeat(16), PacketCodec.nameOf(q))
        assertEquals("a", PacketCodec.truncateUtf8("a😀", 3)) // the emoji needs 4 bytes
    }

    @Test
    fun rejectsGarbage() {
        val good = PacketCodec.encode(PacketCodec.audio(1, 0, 1L, 0, pcm()))
        assertNull(PacketCodec.decode(ByteArray(3)))
        assertNull(PacketCodec.decode(good, 10))
        assertNull(PacketCodec.decode(good.copyOf().also { it[0] = 0 })) // magic
        assertNull(PacketCodec.decode(good.copyOf().also { it[2] = 2 })) // version
        assertNull(PacketCodec.decode(good.copyOf().also { it[3] = 9 })) // type
        assertNull(PacketCodec.decode(good.copyOf().also { it[4] = 0 })) // channel
        assertNull(PacketCodec.decode(good.copyOf().also { it[4] = 17 }))
        assertNull(PacketCodec.decode(good.copyOf(good.size - 1))) // short audio payload
        assertNotNull(PacketCodec.decode(good))
    }

    @Test
    fun decodeUsesOnlyTheReceivedLength() {
        val bytes = PacketCodec.encode(PacketCodec.presence(2, 0, 3L, 1, "Bo", false))
        val buf = bytes.copyOf(2048)
        assertEquals("Bo", PacketCodec.nameOf(PacketCodec.decode(buf, bytes.size)!!))
    }

    @Test
    fun groupPerChannel() {
        assertEquals("239.255.77.1", Room.groupAddress(1))
        assertEquals("239.255.77.16", Room.groupAddress(16))
        assertEquals("239.255.77.16", Room.groupAddress(99))
    }

    @Test
    fun codeHashSeparatesRooms() {
        assertEquals(0, Room.codeHash(""))
        assertEquals(0, Room.codeHash("   "))
        assertNotEquals(0, Room.codeHash("family"))
        assertEquals(Room.codeHash("Family"), Room.codeHash("  family "))
        assertNotEquals(Room.codeHash("family"), Room.codeHash("friends"))
        assertTrue(Room.codeHash("family") in 1..0xFFFF)
    }
}
