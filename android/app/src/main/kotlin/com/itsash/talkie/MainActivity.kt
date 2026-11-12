package com.itsash.talkie

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel

/**
 * MethodChannel "com.itsash.talkie/control" (Dart: lib/talkie/talkie_platform.dart):
 *   - getConfig() -> {name, channel, code, mode, volumeKey, roger, broadcast, speaker, listening, selfId}
 *   - setConfig({key, value}): saves one setting and applies it to the running engine; "listening" starts/stops the service.
 *   - status() -> {mic, notifications, batteryOptimizationsIgnored, wifi}
 *   - openPermission({name}): "mic" | "notifications" | "battery".
 *   - ptt({down}) -> {ok, error?}: the talk button. Hold or toggle behaviour is decided in Ptt.action.
 * EventChannel "com.itsash.talkie/state": the engine snapshot (see TalkieEngine.snapshot) about twice a second.
 * Volume-down is also push-to-talk while this screen is open (setting "volumeKey").
 */
class MainActivity : FlutterActivity() {

    private lateinit var prefs: TalkiePrefs

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        prefs = TalkiePrefs(this)
        val messenger = flutterEngine.dartExecutor.binaryMessenger

        MethodChannel(messenger, "com.itsash.talkie/control").setMethodCallHandler { call, result ->
            try {
                when (call.method) {
                    "getConfig" -> result.success(prefs.toMap())
                    "setConfig" -> {
                        val key = call.argument<String>("key")
                        if (!prefs.set(key, call.argument<Any>("value"))) {
                            result.error("bad_setting", "Unknown or invalid setting: $key", null)
                        } else {
                            if (key == "listening") TalkieService.sync(this) else TalkieService.engine?.applyConfig()
                            result.success(null)
                        }
                    }
                    "status" -> result.success(status())
                    "openPermission" -> {
                        openPermission(call.argument<String>("name"))
                        result.success(null)
                    }
                    "ptt" -> result.success(ptt(call.argument<Boolean>("down") == true))
                    else -> result.notImplemented()
                }
            } catch (e: Throwable) {
                result.error("failed", e.message, null)
            }
        }

        EventChannel(messenger, "com.itsash.talkie/state").setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                TalkieHub.listener = { events.success(it) }
                events.success(TalkieService.engine?.snapshot() ?: TalkieService.idleState(this@MainActivity))
            }

            override fun onCancel(arguments: Any?) {
                TalkieHub.listener = null
            }
        })
    }

    override fun onStart() {
        super.onStart()
        // Listening is on by default; start the service whenever the app is opened (it is visible, so this is allowed).
        if (prefs.listening && TalkieService.engine == null) TalkieService.sync(this)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && prefs.volumeKey && TalkieService.engine != null) {
            if (event.repeatCount == 0) ptt(true)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && prefs.volumeKey && TalkieService.engine != null) {
            ptt(false)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun ptt(down: Boolean): Map<String, Any?> {
        val engine = TalkieService.engine ?: return mapOf("ok" to false, "error" to "not_running")
        return when (Ptt.action(prefs.mode, down, engine.isTalking)) {
            Ptt.Action.START -> {
                val err = engine.startTalking()
                mapOf("ok" to (err == null), "error" to err)
            }
            Ptt.Action.STOP -> {
                engine.stopTalking()
                mapOf("ok" to true)
            }
            Ptt.Action.NONE -> mapOf("ok" to true)
        }
    }

    private fun status(): Map<String, Any?> {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val notifications = if (Build.VERSION.SDK_INT >= 33) {
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            nm.areNotificationsEnabled()
        }
        return mapOf(
            "mic" to (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED),
            "notifications" to notifications,
            "batteryOptimizationsIgnored" to pm.isIgnoringBatteryOptimizations(packageName),
            "wifi" to (Net.findLan() != null),
        )
    }

    private fun openPermission(name: String?) {
        when (name) {
            "mic" -> askOrSettings(Manifest.permission.RECORD_AUDIO)
            "notifications" -> {
                if (Build.VERSION.SDK_INT >= 33) askOrSettings(Manifest.permission.POST_NOTIFICATIONS) else appSettings()
            }
            "battery" -> try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    /** The system dialog the first time (and while Android still allows it), then the app settings page. */
    private fun askOrSettings(permission: String) {
        val sp = getSharedPreferences("talkie_perm", Context.MODE_PRIVATE)
        val asked = sp.getBoolean(permission, false)
        if (!asked || shouldShowRequestPermissionRationale(permission)) {
            sp.edit().putBoolean(permission, true).apply()
            requestPermissions(arrayOf(permission), 1)
        } else {
            appSettings()
        }
    }

    private fun appSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }
}
