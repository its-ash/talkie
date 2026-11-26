package com.itsash.talkie

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * Sockets, audio and threads of the walkie-talkie. Owned by [TalkieService].
 *
 * Threads while running: receive (UDP), playback (jitter buffer -> AudioTrack, one frame per 20 ms),
 * housekeeping (presence beacon every 2 s, network check every 3 s, state publish every 0.5 s).
 * While talking: a capture thread (AudioRecord -> UDP, 20 ms frames).
 * The pure parts (packets, jitter buffer, floor control, peers) are in their own files and unit tested.
 */
class TalkieEngine(
    context: Context,
    private val prefs: TalkiePrefs,
    /** Called after any change so the service can refresh its notification and publish state. */
    private val onChange: () -> Unit,
    /** Asks the service to add (true) or drop (false) the microphone foreground-service type. */
    private val microphoneType: (Boolean) -> Boolean,
) {
    private val ctx = context.applicationContext
    private val selfId = prefs.senderId
    private val lock = Any()
    private val floor = FloorControl(selfId)
    private val peers = PeerTracker(selfId)
    private val jitter = JitterBuffer()
    private var jitterOwner = 0L
    private val tones = ConcurrentLinkedQueue<ByteArray>()
    private val audioSeq = AtomicInteger(0)
    private val ctrlSeq = AtomicInteger(0)
    private val talkGen = AtomicInteger(0)

    @Volatile private var running = false
    @Volatile private var talking = false
    @Volatile private var micThread: Thread? = null
    @Volatile private var playTrack: AudioTrack? = null
    @Volatile private var rx: MulticastSocket? = null
    @Volatile private var lan: Lan? = null
    @Volatile private var error: String? = null
    @Volatile private var channel = prefs.channel
    @Volatile private var room = Room.codeHash(prefs.code)
    @Volatile private var name = prefs.name
    private var lastTalkStart = 0L

    private var multicastLock: WifiManager.MulticastLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val threads = mutableListOf<Thread>()

    private fun now() = SystemClock.elapsedRealtime()

    fun start() {
        if (running) return
        running = true
        error = null
        acquireLocks()
        applyConfig()
        threads += Thread(::receiveLoop, "talkie-rx").also { it.start() }
        threads += Thread(::playbackLoop, "talkie-play").also { it.start() }
        threads += Thread(::housekeepingLoop, "talkie-tick").also { it.start() }
    }

    fun stop() {
        if (!running) return
        stopTalking()
        running = false
        closeRx()
        val mic = micThread
        micThread = null
        mic?.interrupt()
        threads.forEach { it.interrupt() }
        if (mic != null && mic !== Thread.currentThread()) runCatching { mic.join(800) }
        threads.forEach { runCatching { it.join(800) } }
        threads.clear()
        releaseLocks()
        synchronized(lock) {
            peers.clear()
            floor.reset()
            jitter.reset()
        }
    }

    /** Re-reads channel, code and name from the settings. Rejoins the multicast group. */
    fun applyConfig() {
        val changed = channel != prefs.channel || room != Room.codeHash(prefs.code)
        name = prefs.name
        playTrack?.let(::applyOutputRoute)
        if (changed) {
            stopTalking()
            channel = prefs.channel
            room = Room.codeHash(prefs.code)
            synchronized(lock) {
                peers.clear()
                floor.reset()
                jitter.reset()
            }
            closeRx() // the receive loop reopens it on the new group
        }
        onChange()
    }

    // ---- state for the UI and the notification -------------------------------------------------

    fun snapshot(): Map<String, Any?> {
        val t = now()
        synchronized(lock) {
            val holder = floor.holder(t)
            val list = peers.online(t)
            return mapOf(
                "running" to running,
                "channel" to channel,
                "code" to prefs.code,
                "selfId" to selfId,
                "talking" to talking,
                "floorId" to holder,
                "floorName" to when (holder) {
                    null -> null
                    selfId -> name
                    else -> peers.nameOf(holder) ?: PeerTracker.defaultName(holder)
                },
                "network" to (rx != null),
                "error" to error,
                "lost" to jitter.lostCount,
                "peers" to list.map { mapOf("id" to it.id, "name" to it.name, "talking" to it.talking) },
            )
        }
    }

    fun notificationText(): String {
        val t = now()
        synchronized(lock) {
            val holder = floor.holder(t)
            val who = when (holder) {
                null -> null
                selfId -> "You"
                else -> peers.nameOf(holder) ?: PeerTracker.defaultName(holder)
            }
            return NotificationText.listening(channel, peers.online(t).size, who)
        }
    }

    val isTalking: Boolean get() = talking

    // ---- talking -------------------------------------------------------------------------------

    /** Null when the transmission started, else an error code: not_running, no_mic, no_network, busy, mic_service, audio_in. */
    fun startTalking(): String? {
        if (!running) return "not_running"
        if (talking) return null
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return "no_mic"
        if (rx == null) return "no_network"
        micThread?.let { if (it.isAlive && it !== Thread.currentThread()) runCatching { it.join(300) } }
        synchronized(lock) {
            if (!floor.requestSelf(now())) {
                tones.add(Tone.busy())
                return "busy"
            }
            jitter.reset()
        }
        if (!microphoneType(true)) {
            synchronized(lock) { floor.releaseSelf() }
            return "mic_service"
        }
        val myGen = talkGen.incrementAndGet()
        talking = true
        error = null
        lastTalkStart = now()
        val t = Thread({ captureLoop(myGen) }, "talkie-mic")
        micThread = t
        t.start()
        onChange()
        return null
    }

    fun stopTalking() {
        if (!talking) return
        talking = false // the capture loop ends, sends TALK_END and releases the microphone type
    }

    private fun captureLoop(myGen: Int) {
        val minBuf = AudioRecord.getMinBufferSize(Wire.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        var rec: AudioRecord? = null
        var aec: AcousticEchoCanceler? = null
        var ns: NoiseSuppressor? = null
        var agc: AutomaticGainControl? = null
        val roger = prefs.roger
        val ch = channel
        val rm = room
        try {
            rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                Wire.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, Wire.FRAME_BYTES * 4),
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("audio_in")
            val sid = rec.audioSessionId
            if (AcousticEchoCanceler.isAvailable()) aec = AcousticEchoCanceler.create(sid)?.also { it.enabled = true }
            if (NoiseSuppressor.isAvailable()) ns = NoiseSuppressor.create(sid)?.also { it.enabled = true }
            if (AutomaticGainControl.isAvailable()) agc = AutomaticGainControl.create(sid)?.also { it.enabled = true }
            rec.startRecording()
            repeat(2) { send(PacketCodec.talkStart(ch, rm, selfId, audioSeq.getAndIncrement() and 0xFFFF)) }
            val frame = ByteArray(Wire.FRAME_BYTES)
            while (talking && running && talkGen.get() == myGen && now() - lastTalkStart < MAX_TALK_MS) {
                var got = 0
                while (got < frame.size && talking && talkGen.get() == myGen) {
                    val n = rec.read(frame, got, frame.size - got)
                    if (n <= 0) throw IOException("audio_in")
                    got += n
                }
                if (got < frame.size) break
                send(PacketCodec.audio(ch, rm, selfId, audioSeq.getAndIncrement() and 0xFFFF, frame.copyOf()))
                synchronized(lock) { floor.touchSelf(now()) }
            }
        } catch (e: Exception) {
            if (talkGen.get() == myGen) error = if (e.message == "audio_in") "audio_in" else "mic_failed"
        } finally {
            runCatching { rec?.stop() }
            aec?.release()
            ns?.release()
            agc?.release()
            rec?.release()
            repeat(3) { send(PacketCodec.talkEnd(ch, rm, selfId, audioSeq.getAndIncrement() and 0xFFFF, roger)) }
            if (roger) tones.add(Tone.roger())
            if (talkGen.get() == myGen) {
                talking = false
                synchronized(lock) { floor.releaseSelf() }
                if (running) microphoneType(false)
            }
            if (micThread === Thread.currentThread()) micThread = null
            onChange()
        }
    }

    // ---- network -------------------------------------------------------------------------------

    private fun send(p: Packet): Boolean {
        val s = rx ?: return false
        val l = lan ?: return false
        val data = PacketCodec.encode(p)
        return try {
            s.send(DatagramPacket(data, data.size, InetAddress.getByName(Room.groupAddress(p.channel)), Wire.PORT))
            if (prefs.broadcast) s.send(DatagramPacket(data, data.size, l.broadcast, Wire.PORT))
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun openRx(): MulticastSocket? {
        val l = Net.findLan() ?: return null
        var s: MulticastSocket? = null
        return try {
            s = MulticastSocket(null as java.net.SocketAddress?)
            s.reuseAddress = true
            s.bind(InetSocketAddress(Wire.PORT))
            s.soTimeout = 500
            s.broadcast = true
            s.networkInterface = l.iface
            s.timeToLive = 1
            s.joinGroup(InetSocketAddress(InetAddress.getByName(Room.groupAddress(channel)), Wire.PORT), l.iface)
            lan = l
            rx = s
            s
        } catch (_: Exception) {
            runCatching { s?.close() }
            null
        }
    }

    private fun closeRx() {
        val s = rx
        rx = null
        runCatching { s?.close() }
    }

    private fun receiveLoop() {
        val buf = ByteArray(2048)
        while (running) {
            var s = rx
            if (s == null) {
                s = openRx()
                if (s == null) {
                    if (error == null) error = "no_network"
                    onChange()
                    sleepQuiet(1000)
                    continue
                }
                if (error == "no_network") error = null
                sendPresence()
                onChange()
            }
            try {
                val dp = DatagramPacket(buf, buf.size)
                s.receive(dp)
                val p = PacketCodec.decode(buf, dp.length) ?: continue
                handle(p)
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
                if (rx === s) closeRx()
            }
        }
    }

    private fun handle(p: Packet) {
        if (p.sender == selfId || p.channel != channel || p.room != room) return
        val t = now()
        var yield = false
        synchronized(lock) {
            when (p.type) {
                Wire.TYPE_PRESENCE -> {
                    peers.seen(p.sender, PacketCodec.nameOf(p), t, p.talking)
                    if (p.talking) yield = claim(p.sender, t)
                }
                Wire.TYPE_TALK_START -> {
                    peers.seen(p.sender, null, t, true)
                    yield = claim(p.sender, t)
                }
                Wire.TYPE_AUDIO -> {
                    peers.seen(p.sender, null, t, true)
                    val before = jitterOwner
                    val res = floor.onRemote(p.sender, t)
                    if (res != FloorControl.Remote.REJECTED) {
                        if (before != p.sender) {
                            jitter.reset()
                            jitterOwner = p.sender
                        }
                        jitter.push(p.seq, p.payload)
                        yield = res == FloorControl.Remote.YIELD
                    }
                }
                Wire.TYPE_TALK_END -> {
                    peers.seen(p.sender, null, t, false)
                    if (floor.holder(t) == p.sender) {
                        floor.releaseRemote(p.sender)
                        if (jitterOwner == p.sender) jitter.flush()
                        if (p.roger) tones.add(Tone.roger())
                    }
                }
            }
        }
        if (yield) stopTalking()
    }

    /** Returns true when we must stop talking because the other phone wins the tie. */
    private fun claim(sender: Long, t: Long): Boolean {
        val res = floor.onRemote(sender, t)
        if (res != FloorControl.Remote.REJECTED && jitterOwner != sender) {
            jitter.reset()
            jitterOwner = sender
        }
        return res == FloorControl.Remote.YIELD
    }

    private fun sendPresence() {
        send(PacketCodec.presence(channel, room, selfId, ctrlSeq.getAndIncrement() and 0xFFFF, name, talking))
    }

    private fun housekeepingLoop() {
        var lastBeacon = 0L
        var lastNet = 0L
        while (running) {
            if (!sleepQuiet(500)) break
            val t = now()
            if (t - lastNet >= 3000) {
                lastNet = t
                val cur = Net.findLan()
                if (cur?.key != lan?.key) closeRx() // joined another network or started a hotspot: rebind
            }
            if (t - lastBeacon >= 2000) {
                lastBeacon = t
                sendPresence()
            }
            onChange()
        }
    }

    // ---- playback ------------------------------------------------------------------------------

    private fun buildTrack(): AudioTrack? = try {
        val min = AudioTrack.getMinBufferSize(Wire.SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(Wire.SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(min, Wire.FRAME_BYTES * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        applyOutputRoute(track)
        track
    } catch (_: Exception) {
        null
    }

    private fun applyOutputRoute(track: AudioTrack) {
        runCatching {
            if (prefs.speaker) preferSpeaker(track) else track.setPreferredDevice(null)
        }
    }

    /** Use the loudspeaker unless a headset or Bluetooth device is connected. */
    private fun preferSpeaker(track: AudioTrack) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val external = outs.any {
            when (it.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                -> true
                else -> false
            }
        }
        if (external) {
            track.setPreferredDevice(null)
            return
        }
        outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { track.setPreferredDevice(it) }
    }

    private fun playbackLoop() {
        val track = buildTrack()
        if (track == null) {
            error = "audio_out"
            onChange()
            return
        }
        playTrack = track
        val silence = ByteArray(Wire.FRAME_BYTES)
        try {
            track.play()
            var due = now()
            while (running) {
                val wait = due - now()
                if (wait > 0 && !sleepQuiet(wait)) break
                due += Wire.FRAME_MS
                if (due < now() - 200) due = now() + Wire.FRAME_MS // fell behind: do not burst
                val out = synchronized(lock) { jitter.pop() }
                when (out) {
                    is JitterBuffer.Out.Frame -> track.write(out.data, 0, out.data.size)
                    JitterBuffer.Out.Lost -> track.write(silence, 0, silence.size)
                    JitterBuffer.Out.Waiting -> {
                        val tone = tones.poll()
                        if (tone != null) {
                            track.write(tone, 0, tone.size) // blocks roughly as long as the tone
                            due = now()
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            playTrack = null
            runCatching { track.stop() }
            track.release()
        }
    }

    // ---- locks ---------------------------------------------------------------------------------

    private fun acquireLocks() {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicastLock = wm.createMulticastLock("talkie:multicast").apply {
            setReferenceCounted(false)
            acquire()
        }
        @Suppress("DEPRECATION")
        val mode = if (android.os.Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = wm.createWifiLock(mode, "talkie:wifi").apply {
            setReferenceCounted(false)
            acquire()
        }
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "talkie:listen").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseLocks() {
        runCatching { multicastLock?.takeIf { it.isHeld }?.release() }
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        multicastLock = null
        wifiLock = null
        wakeLock = null
    }

    /** False when interrupted. */
    private fun sleepQuiet(ms: Long): Boolean = try {
        Thread.sleep(ms)
        true
    } catch (_: InterruptedException) {
        false
    }

    companion object {
        /** Safety limit for one transmission. */
        const val MAX_TALK_MS = 120_000L
    }
}
