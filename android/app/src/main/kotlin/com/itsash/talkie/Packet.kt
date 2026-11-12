package com.itsash.talkie

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Constants shared by sender and receiver. Pure Kotlin, no Android types. */
object Wire {
    const val MAGIC = 0x544B // "TK"
    const val VERSION = 1
    const val HEADER_SIZE = 14
    const val PORT = 47770

    const val TYPE_AUDIO = 1
    const val TYPE_PRESENCE = 2
    const val TYPE_TALK_START = 3
    const val TYPE_TALK_END = 4

    /** Sender is transmitting right now (set on presence packets). */
    const val FLAG_TALKING = 1

    /** Play a roger beep after this transmission (set on TALK_END). */
    const val FLAG_ROGER = 2

    const val SAMPLE_RATE = 16000
    const val FRAME_MS = 20
    const val FRAME_SAMPLES = SAMPLE_RATE * FRAME_MS / 1000 // 320
    const val FRAME_BYTES = FRAME_SAMPLES * 2 // 16-bit mono PCM

    const val MAX_NAME_BYTES = 32
    const val MIN_CHANNEL = 1
    const val MAX_CHANNEL = 16
}

/**
 * One datagram.
 *
 * Header, big endian, 14 bytes:
 * ```
 * 0  u16 magic 0x544B
 * 2  u8  version
 * 3  u8  type      1 audio, 2 presence, 3 talk start, 4 talk end
 * 4  u8  channel   1..16
 * 5  u8  flags     bit0 talking, bit1 roger
 * 6  u16 room      hash of the private channel code (0 = none)
 * 8  u32 sender    random id of the phone
 * 12 u16 seq       per sender, wraps
 * ```
 * Payload: audio = 640 bytes PCM16 mono 16 kHz (20 ms); presence = display name in UTF-8; start/end = empty.
 */
class Packet(
    val type: Int,
    val channel: Int,
    val flags: Int,
    val room: Int,
    val sender: Long,
    val seq: Int,
    val payload: ByteArray = ByteArray(0),
) {
    val talking: Boolean get() = flags and Wire.FLAG_TALKING != 0
    val roger: Boolean get() = flags and Wire.FLAG_ROGER != 0
}

object PacketCodec {
    fun encode(p: Packet): ByteArray {
        val buf = ByteBuffer.allocate(Wire.HEADER_SIZE + p.payload.size).order(ByteOrder.BIG_ENDIAN)
        buf.putShort(Wire.MAGIC.toShort())
        buf.put(Wire.VERSION.toByte())
        buf.put(p.type.toByte())
        buf.put(p.channel.toByte())
        buf.put(p.flags.toByte())
        buf.putShort(p.room.toShort())
        buf.putInt(p.sender.toInt())
        buf.putShort(p.seq.toShort())
        buf.put(p.payload)
        return buf.array()
    }

    /** Null for anything that is not a valid Talkie v1 packet. */
    fun decode(data: ByteArray, length: Int = data.size): Packet? {
        if (length < Wire.HEADER_SIZE || length > data.size) return null
        val buf = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
        if (buf.short.toInt() and 0xFFFF != Wire.MAGIC) return null
        if (buf.get().toInt() and 0xFF != Wire.VERSION) return null
        val type = buf.get().toInt() and 0xFF
        if (type < Wire.TYPE_AUDIO || type > Wire.TYPE_TALK_END) return null
        val channel = buf.get().toInt() and 0xFF
        if (channel < Wire.MIN_CHANNEL || channel > Wire.MAX_CHANNEL) return null
        val flags = buf.get().toInt() and 0xFF
        val room = buf.short.toInt() and 0xFFFF
        val sender = buf.int.toLong() and 0xFFFFFFFFL
        val seq = buf.short.toInt() and 0xFFFF
        val payload = ByteArray(length - Wire.HEADER_SIZE)
        buf.get(payload)
        if (type == Wire.TYPE_AUDIO && payload.size != Wire.FRAME_BYTES) return null
        return Packet(type, channel, flags, room, sender, seq, payload)
    }

    fun audio(channel: Int, room: Int, sender: Long, seq: Int, pcm: ByteArray) =
        Packet(Wire.TYPE_AUDIO, channel, 0, room, sender, seq, pcm)

    fun presence(channel: Int, room: Int, sender: Long, seq: Int, name: String, talking: Boolean) =
        Packet(
            Wire.TYPE_PRESENCE, channel, if (talking) Wire.FLAG_TALKING else 0, room, sender, seq,
            truncateUtf8(name.trim(), Wire.MAX_NAME_BYTES).toByteArray(Charsets.UTF_8),
        )

    fun talkStart(channel: Int, room: Int, sender: Long, seq: Int) =
        Packet(Wire.TYPE_TALK_START, channel, Wire.FLAG_TALKING, room, sender, seq)

    fun talkEnd(channel: Int, room: Int, sender: Long, seq: Int, roger: Boolean) =
        Packet(Wire.TYPE_TALK_END, channel, if (roger) Wire.FLAG_ROGER else 0, room, sender, seq)

    fun nameOf(p: Packet): String = String(p.payload, Charsets.UTF_8).trim()

    /** Cuts at a character boundary so the bytes stay valid UTF-8. */
    fun truncateUtf8(s: String, maxBytes: Int): String {
        var bytes = 0
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val n = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
            if (bytes + n > maxBytes) break
            bytes += n
            out.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return out.toString()
    }
}

/** Which multicast group and room a channel maps to. */
object Room {
    /** One group per channel: 239.255.77.<channel>. */
    fun groupAddress(channel: Int): String = "239.255.77.${channel.coerceIn(Wire.MIN_CHANNEL, Wire.MAX_CHANNEL)}"

    /** 16-bit FNV-1a fold of the trimmed, lower-cased code. 0 means "no code". Separates rooms, not a secret. */
    fun codeHash(code: String): Int {
        val c = code.trim().lowercase()
        if (c.isEmpty()) return 0
        var h = 0x811C9DC5.toInt()
        for (b in c.toByteArray(Charsets.UTF_8)) {
            h = (h xor (b.toInt() and 0xFF)) * 0x01000193
        }
        val folded = (h ushr 16) xor (h and 0xFFFF)
        return if (folded == 0) 1 else folded
    }
}
