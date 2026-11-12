package com.itsash.talkie

/** What a press or release of the talk control (button or volume key) should do. Pure Kotlin. */
object Ptt {
    enum class Action { START, STOP, NONE }

    const val MODE_HOLD = "hold"
    const val MODE_TOGGLE = "toggle"

    /**
     * Hold mode: press starts, release stops.
     * Toggle mode: each press flips between talking and not; release does nothing.
     */
    fun action(mode: String, down: Boolean, talking: Boolean): Action = when (mode) {
        MODE_TOGGLE -> if (!down) Action.NONE else if (talking) Action.STOP else Action.START
        else -> if (down && !talking) Action.START else if (!down && talking) Action.STOP else Action.NONE
    }

    /** Names from Settings: trimmed, limited, never empty. */
    fun cleanName(raw: String?, fallback: String): String {
        val n = PacketCodec.truncateUtf8((raw ?: "").trim().replace(Regex("\\s+"), " "), Wire.MAX_NAME_BYTES)
        return n.ifEmpty { fallback }
    }

    fun cleanCode(raw: String?): String = (raw ?: "").trim().take(16)
}
