package com.itsash.talkie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** Latest engine state for the Flutter side. Posts to the main thread. */
object TalkieHub {
    private val main = Handler(Looper.getMainLooper())

    @Volatile var last: Map<String, Any?> = mapOf("running" to false)
        private set

    @Volatile var listener: ((Map<String, Any?>) -> Unit)? = null

    fun publish(state: Map<String, Any?>) {
        last = state
        main.post { listener?.invoke(state) }
    }
}

/**
 * Keeps the walkie-talkie listening while the app is closed or the screen is off.
 *
 * Foreground service types (Android 14 requires them):
 * - `connectedDevice` while listening: it is a live link to other devices on the local network.
 *   It needs one of the prerequisite permissions; we hold CHANGE_WIFI_MULTICAST_STATE for the multicast lock.
 *   (`mediaPlayback` would be wrong: nothing plays until someone talks. `specialUse` is not needed.)
 * - `microphone` only while the user is transmitting. Android 14 allows starting it only while the app is
 *   visible, which is always the case: push-to-talk is a button / volume key in the open app. The type is
 *   dropped again as soon as the transmission ends.
 */
class TalkieService : Service() {

    private var lastText = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = TalkiePrefs(this)
        if (intent?.action == ACTION_STOP) {
            prefs.set("listening", false)
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        try {
            startForegroundWith(notification("Starting..."), false)
        } catch (_: Exception) {
            // Started from the background (not allowed on Android 12+) or type not permitted.
            stopSelf()
            return START_NOT_STICKY
        }
        if (engine == null) {
            engine = TalkieEngine(this, prefs, ::onEngineChange, ::setMicrophoneType).also { it.start() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        engine?.stop()
        engine = null
        TalkieHub.publish(idleState(this))
        super.onDestroy()
    }

    private fun onEngineChange() {
        val e = engine ?: return
        TalkieHub.publish(e.snapshot())
        val text = e.notificationText()
        if (text != lastText) {
            lastText = text
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, notification(text))
        }
    }

    /** Adds or drops the microphone type. False when Android refuses it. */
    private fun setMicrophoneType(on: Boolean): Boolean = try {
        startForegroundWith(notification(lastText.ifEmpty { "Talkie" }), on)
        true
    } catch (_: Exception) {
        false
    }

    private fun startForegroundWith(n: Notification, microphone: Boolean) {
        when {
            Build.VERSION.SDK_INT >= 30 -> {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                if (microphone) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                startForeground(NOTIF_ID, n, type)
            }
            Build.VERSION.SDK_INT >= 29 -> startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else -> startForeground(NOTIF_ID, n)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Listening", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while Talkie listens on a channel."
                    setShowBadge(false)
                },
            )
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, packageManager.getLaunchIntentForPackage(packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, TalkieService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_talkie)
            .setContentTitle("Talkie is listening")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "talkie_listening"
        private const val NOTIF_ID = 1
        const val ACTION_STOP = "com.itsash.talkie.STOP"

        /** The running engine, or null when Talkie is not listening. */
        @Volatile var engine: TalkieEngine? = null

        fun idleState(ctx: Context): Map<String, Any?> {
            val p = TalkiePrefs(ctx)
            return mapOf("running" to false, "channel" to p.channel, "code" to p.code, "selfId" to p.senderId, "peers" to emptyList<Any>())
        }

        /** Starts or stops the service to match the "listening" setting. Call while the app is visible. */
        fun sync(ctx: Context) {
            val intent = Intent(ctx, TalkieService::class.java)
            if (TalkiePrefs(ctx).listening) ctx.startForegroundService(intent) else ctx.stopService(intent)
        }
    }
}
