package com.itsash.talkie

import java.util.TreeMap

/**
 * Re-orders incoming audio frames and hides jitter.
 *
 * `push` stores a frame by sequence number. `pop` is called once per 20 ms by the playback loop:
 * it waits until [prefill] frames are queued (the jitter delay, 4 frames = 80 ms), then returns
 * frames in order. A frame that never arrived while later ones did is reported as [Out.Lost]
 * (the player writes silence). When the queue runs dry it goes back to buffering.
 * Pure Kotlin, single-threaded use or externally synchronized.
 */
class JitterBuffer(private val prefill: Int = 4, private val maxDepth: Int = 40) {

    sealed class Out {
        class Frame(val data: ByteArray) : Out()
        object Lost : Out()
        object Waiting : Out()
    }

    private val frames = TreeMap<Long, ByteArray>()
    private var next = 0L
    private var started = false
    private var anchored = false
    private var highest = 0L

    var lostCount = 0
        private set
    var lateCount = 0
        private set

    val size: Int get() = frames.size
    val isPlaying: Boolean get() = started

    /** False when the frame was too late or a duplicate. */
    fun push(seq: Int, data: ByteArray): Boolean {
        val ext = unwrap(seq)
        if (!anchored) {
            anchored = true
            highest = ext
        }
        if (ext > highest) highest = ext
        if (started && ext < next) {
            lateCount++
            return false
        }
        if (frames.containsKey(ext)) return false
        frames[ext] = data
        while (frames.size > maxDepth) {
            frames.pollFirstEntry()
            if (started) next = frames.firstKey()
        }
        if (!started && frames.size >= prefill) begin()
        return true
    }

    /** End of a transmission: play what is queued even if it is less than the prefill. */
    fun flush() {
        if (!started && frames.isNotEmpty()) begin()
    }

    fun pop(): Out {
        if (!started) return Out.Waiting
        if (frames.isEmpty()) {
            started = false
            return Out.Waiting
        }
        val f = frames.remove(next)
        if (f != null) {
            next++
            return Out.Frame(f)
        }
        // Gap: later frames are already here, so waiting would only add delay.
        next++
        lostCount++
        return Out.Lost
    }

    fun reset() {
        frames.clear()
        started = false
        anchored = false
        next = 0
        highest = 0
        lostCount = 0
        lateCount = 0
    }

    private fun begin() {
        started = true
        next = frames.firstKey()
    }

    /** Maps a 16-bit wrapping sequence number to a monotonically growing one near [highest]. */
    private fun unwrap(seq: Int): Long {
        if (!anchored) return seq.toLong()
        val delta = ((seq - (highest and 0xFFFF).toInt() + 32768) and 0xFFFF) - 32768
        return highest + delta
    }
}
