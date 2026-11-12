package com.itsash.talkie

/**
 * Who may talk. One talker at a time per channel, decided locally by every phone from what it hears.
 *
 * The holder keeps the floor while its audio or presence-with-talking packets keep arriving
 * (at most [timeoutMs] apart). Anyone else is rejected until the holder ends or goes silent.
 * If two phones start at the same moment, the one with the lower sender id keeps the floor and the
 * other yields. Time is passed in, so this is testable without a clock. Pure Kotlin.
 */
class FloorControl(private val selfId: Long, private val timeoutMs: Long = 800) {

    enum class Remote { ACCEPTED, REJECTED, YIELD }

    private var holder: Long? = null
    private var lastActive = 0L

    /** Id of the current talker, or null when the floor is free. */
    fun holder(now: Long): Long? {
        val h = holder ?: return null
        if (now - lastActive > timeoutMs) {
            holder = null
            return null
        }
        return h
    }

    fun isSelfTalking(now: Long) = holder(now) == selfId

    /** Local push-to-talk pressed. False when someone else holds the floor. */
    fun requestSelf(now: Long): Boolean {
        val h = holder(now)
        if (h != null && h != selfId) return false
        holder = selfId
        lastActive = now
        return true
    }

    /** Called for every frame we send. */
    fun touchSelf(now: Long) {
        if (holder == selfId) lastActive = now
    }

    fun releaseSelf() {
        if (holder == selfId) holder = null
    }

    /** Audio, talk start or a talking presence beacon from another phone. */
    fun onRemote(sender: Long, now: Long): Remote {
        if (sender == selfId) return Remote.REJECTED
        return when (val h = holder(now)) {
            null, sender -> {
                holder = sender
                lastActive = now
                Remote.ACCEPTED
            }
            selfId -> if (sender < selfId) {
                holder = sender
                lastActive = now
                Remote.YIELD
            } else {
                Remote.REJECTED
            }
            else -> if (h != sender) Remote.REJECTED else Remote.ACCEPTED
        }
    }

    /** The remote talker said it is done. */
    fun releaseRemote(sender: Long) {
        if (holder == sender) holder = null
    }

    fun reset() {
        holder = null
    }
}
