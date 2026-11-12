package com.itsash.talkie

import kotlin.math.PI
import kotlin.math.sin

/** Generated PCM16 mono tones for the roger beep and the "channel busy" cue. Pure Kotlin. */
object Tone {
    /** Sine tones back to back, little-endian PCM16 at 16 kHz, with a 5 ms fade in and out per tone. */
    fun pcm(freqsHz: List<Int>, msEach: Int, amplitude: Double = 0.35): ByteArray {
        val n = Wire.SAMPLE_RATE * msEach / 1000
        val fade = Wire.SAMPLE_RATE * 5 / 1000
        val out = ByteArray(n * freqsHz.size * 2)
        var o = 0
        for (f in freqsHz) {
            for (i in 0 until n) {
                val env = when {
                    i < fade -> i.toDouble() / fade
                    i >= n - fade -> (n - 1 - i).toDouble() / fade
                    else -> 1.0
                }
                val v = (sin(2 * PI * f * i / Wire.SAMPLE_RATE) * amplitude * env * Short.MAX_VALUE).toInt()
                out[o++] = (v and 0xFF).toByte()
                out[o++] = ((v shr 8) and 0xFF).toByte()
            }
        }
        return out
    }

    /** Two quick rising tones, like a walkie-talkie "over". */
    fun roger(): ByteArray = pcm(listOf(1000, 1500), 70)

    /** One low tone: the channel is busy. */
    fun busy(): ByteArray = pcm(listOf(400), 150)

    /** Little-endian PCM16 to samples. */
    fun samples(pcm: ByteArray): ShortArray = ShortArray(pcm.size / 2) {
        ((pcm[it * 2].toInt() and 0xFF) or (pcm[it * 2 + 1].toInt() shl 8)).toShort()
    }
}
