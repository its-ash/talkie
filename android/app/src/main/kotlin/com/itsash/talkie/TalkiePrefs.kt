package com.itsash.talkie

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

/** Settings shared by the app and the service (SharedPreferences `talkie_prefs`). */
class TalkiePrefs(context: Context) {
    private val sp: SharedPreferences = context.applicationContext.getSharedPreferences("talkie_prefs", Context.MODE_PRIVATE)

    /** Random, stable id of this phone (never 0). */
    val senderId: Long
        get() {
            val saved = sp.getLong("senderId", 0L)
            if (saved != 0L) return saved
            var id = 0L
            while (id == 0L) id = SecureRandom().nextInt().toLong() and 0xFFFFFFFFL
            sp.edit().putLong("senderId", id).apply()
            return id
        }

    val name: String get() = Ptt.cleanName(sp.getString("name", null), PeerTracker.defaultName(senderId))
    val channel: Int get() = sp.getInt("channel", 1).coerceIn(Wire.MIN_CHANNEL, Wire.MAX_CHANNEL)
    val code: String get() = Ptt.cleanCode(sp.getString("code", ""))
    val mode: String get() = sp.getString("mode", Ptt.MODE_HOLD) ?: Ptt.MODE_HOLD
    val volumeKey: Boolean get() = sp.getBoolean("volumeKey", true)
    val roger: Boolean get() = sp.getBoolean("roger", true)
    val broadcast: Boolean get() = sp.getBoolean("broadcast", true)
    val speaker: Boolean get() = sp.getBoolean("speaker", true)
    val listening: Boolean get() = sp.getBoolean("listening", true)

    fun toMap(): Map<String, Any?> = mapOf(
        "name" to name,
        "channel" to channel,
        "code" to code,
        "mode" to mode,
        "volumeKey" to volumeKey,
        "roger" to roger,
        "broadcast" to broadcast,
        "speaker" to speaker,
        "listening" to listening,
        "selfId" to senderId,
    )

    /** False for an unknown key or a value of the wrong type. */
    fun set(key: String?, value: Any?): Boolean {
        val e = sp.edit()
        when (key) {
            "name" -> e.putString(key, Ptt.cleanName(value as? String, ""))
            "channel" -> {
                val n = (value as? Number)?.toInt() ?: return false
                if (n !in Wire.MIN_CHANNEL..Wire.MAX_CHANNEL) return false
                e.putInt(key, n)
            }
            "code" -> e.putString(key, Ptt.cleanCode(value as? String))
            "mode" -> {
                val m = value as? String ?: return false
                if (m != Ptt.MODE_HOLD && m != Ptt.MODE_TOGGLE) return false
                e.putString(key, m)
            }
            "volumeKey", "roger", "broadcast", "speaker", "listening" -> e.putBoolean(key, value as? Boolean ?: return false)
            else -> return false
        }
        e.apply()
        return true
    }
}
