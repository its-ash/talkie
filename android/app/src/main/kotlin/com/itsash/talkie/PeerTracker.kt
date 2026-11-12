package com.itsash.talkie

/** Who is online on the channel, from presence beacons. Pure Kotlin. */
class PeerTracker(private val selfId: Long, private val timeoutMs: Long = 7000) {

    class Peer(val id: Long, var name: String, var lastSeen: Long, var talking: Boolean)

    private val peers = HashMap<Long, Peer>()

    fun seen(id: Long, name: String?, now: Long, talking: Boolean? = null) {
        if (id == selfId) return
        val p = peers.getOrPut(id) { Peer(id, defaultName(id), now, false) }
        p.lastSeen = now
        if (!name.isNullOrBlank()) p.name = name
        if (talking != null) p.talking = talking
    }

    fun talkEnded(id: Long) {
        peers[id]?.talking = false
    }

    /** Peers heard within the timeout, sorted by name. Drops the rest. */
    fun online(now: Long): List<Peer> {
        peers.values.removeAll { now - it.lastSeen > timeoutMs }
        return peers.values.sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
    }

    fun nameOf(id: Long): String? = peers[id]?.name

    fun clear() = peers.clear()

    companion object {
        /** Name shown before a phone has told us its own: "Talkie-4F2A". */
        fun defaultName(id: Long): String = "Talkie-%04X".format(id and 0xFFFF)
    }
}

object NotificationText {
    fun listening(channel: Int, online: Int, talker: String?): String = when {
        talker != null -> "Channel $channel - $talker is talking"
        online == 0 -> "Channel $channel - nobody else online"
        online == 1 -> "Channel $channel - 1 other online"
        else -> "Channel $channel - $online others online"
    }
}
