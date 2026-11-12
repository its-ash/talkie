# Talkie

Push-to-talk walkie-talkie between phones on the same Wi-Fi. No internet, no account.

**[Website](https://talkie.itsash.in)** · **[Download APK](https://github.com/its-ash/talkie/releases/latest/download/talkie.apk)** · Get it in **[Ash Store](https://store.itsash.in)**

## Features

- **16 channels** plus an optional **private channel code**. Everyone on the same Wi-Fi and the same channel
  (and code) hears each other.
- **Who is online**: each phone shows its name (set in Settings) and the others see it within a couple of seconds.
- **Big talk button**: hold to talk, or switch to tap-to-talk. The volume-down key also talks while the app is open.
- **One talker at a time**: you see who is talking, and the button is blocked until they finish. If two people
  start at the same instant, one of them yields automatically.
- **Roger beep** when someone finishes (optional).
- **Keeps listening in the background** with a notification, even with the screen off.
- **Works on a phone hotspot**: turn the hotspot on in one phone and connect the others to it. No internet needed.
- **Private**: voice never leaves your local network. The only call off the LAN is the update check in Settings.

## Install

- **Ash Store**: install [Ash Store](https://store.itsash.in) once, then install and update Talkie from it.
- **APK**: download the [latest APK](https://github.com/its-ash/talkie/releases/latest/download/talkie.apk) on your phone and open it. Allow your browser to install unknown apps if Android asks.

Requires Android 8.0 (API 26) or later. Allow the microphone (to talk) and notifications (Android 13+). For reliable
background listening, set Talkie to "Unrestricted" or "Don't optimize" in battery settings.

Some routers block device-to-device traffic ("client isolation", common on guest Wi-Fi) or drop multicast. Talkie
also sends by broadcast to improve the odds; if the phones still do not see each other, use a hotspot.

## Develop

Needs Flutter ≥ 3.44 and the shared theme package at `../theme`.

```bash
make run           # run on a connected device
make test          # flutter analyze + flutter test
make test-native   # JVM tests for the Kotlin packet format, jitter buffer and floor control
make build         # release APK
make deploy        # bump version, build, tag, push, GitHub release (see store.mk)
```

## Release

`make deploy` follows the Ash Store kit (`store.mk`, `store.json`): it bumps the
version in `pubspec.yaml`, builds, commits, tags `vX.Y.Z`, pushes, and publishes
a GitHub release with `talkie.apk`. Ash Store and the website pick up the new
version from that release.

## Project layout

```
lib/
├── main.dart
├── talkie/
│   ├── talkie_models.dart        # config, engine state, peers, texts (mirrors the Kotlin maps)
│   ├── talkie_platform.dart      # MethodChannel + EventChannel to MainActivity.kt
│   └── talkie_store.dart         # config, permissions, live state for the UI
└── screens/
    ├── home_screen.dart          # channel, code, online list, talk button
    ├── talk_button.dart
    └── settings_screen.dart
android/app/src/main/kotlin/com/itsash/talkie/
├── Packet.kt                     # wire format, rooms and multicast groups (pure)
├── JitterBuffer.kt               # reorder + loss concealment (pure)
├── FloorControl.kt               # one talker at a time (pure)
├── PeerTracker.kt                # who is online (pure)
├── Ptt.kt, Tone.kt               # hold/toggle logic, beeps (pure)
├── TalkieEngine.kt               # sockets, AudioRecord, AudioTrack, threads
├── TalkieService.kt              # foreground service + state hub
├── TalkiePrefs.kt, Net.kt        # settings, Wi-Fi interface lookup
└── MainActivity.kt               # channels, volume key
android/app/src/test/…            # PacketTest, JitterBufferTest, FloorControlTest, PeerAndPttTest
```

See `CLAUDE.md` for details.

## License

No license file is included yet.

Built by [itsash.in](https://itsash.in).
