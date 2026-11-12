# Talkie (package: talkie / com.itsash.talkie)

Push-to-talk walkie-talkie for phones on the same Wi-Fi (or one phone's hotspot). No internet, no account.
Native Kotlin does audio, sockets and the foreground service; Flutter is the UI (home, settings).
Wi-Fi Direct is out of scope for v1.

## Code layout

- `android/app/src/main/kotlin/com/itsash/talkie/`
  - Pure Kotlin (no Android types, JVM tests in `android/app/src/test/`):
    - `Packet.kt`: `Wire` constants, `Packet`, `PacketCodec`, `Room` (multicast group `239.255.77.<channel>`, code hash).
    - `JitterBuffer.kt`: reorders by 16-bit seq, 4-frame (80 ms) prefill, `Lost` for gaps, rebuffers when dry, `flush()` at end of talk.
    - `FloorControl.kt`: floor holder expires after 800 ms of silence; collision: lower sender id wins, the other yields.
    - `PeerTracker.kt`: presence list (7 s timeout) and `NotificationText`.
    - `Ptt.kt`: hold vs toggle decision, name/code cleaning. `Tone.kt`: roger and busy beeps as PCM.
  - `TalkieEngine.kt`: `MulticastSocket` on the Wi-Fi interface (`Net.kt` picks wlan/ap/swlan with a private IPv4),
    receive / playback / housekeeping threads, `AudioRecord` capture thread while talking, Wi-Fi multicast + wifi + wake locks.
  - `TalkieService.kt`: foreground service (`connectedDevice` while listening, `microphone` added only while transmitting)
    and `TalkieHub` (latest state for Flutter). `TalkiePrefs.kt`: SharedPreferences `talkie_prefs`.
  - `MainActivity.kt`: channels (below), volume-down as push-to-talk while the activity is in front.
- `lib/talkie/`: models (`talkie_models.dart`, mirrors the Kotlin maps), `talkie_platform.dart` (interface for fakes), `talkie_store.dart`.
- `lib/screens/`: `home_screen`, `talk_button`, `settings_screen` (ends with `UiAppearanceSection`, `UiUpdateSection(storeId: 'talkie')`, `UiDeveloperSection`).
- `android/app/src/main/res/drawable/ic_stat_talkie.xml`: white notification icon.

## Wire format (v1, big endian, 14-byte header)

`u16 magic 0x544B | u8 version=1 | u8 type (1 audio, 2 presence, 3 talk start, 4 talk end) | u8 channel 1..16 |
u8 flags (1 talking, 2 roger) | u16 room (hash of private code, 0 = none) | u32 sender | u16 seq`.
Audio payload = 640 bytes PCM16 mono 16 kHz (20 ms). Presence payload = UTF-8 name (max 32 bytes), every 2 s.
Audio, start and end share one seq counter; presence has its own. Everything goes to the channel's multicast group
on UDP 47770, and (setting "broadcast", default on) also to the subnet broadcast address; the receiver drops duplicates
via the jitter buffer. Packets from another channel or room, or from itself, are ignored. The code is a separator, not encryption.

## Foreground service types (Android 14)

- Listening: `connectedDevice` (a live link to other devices on the local network). Its prerequisite permission here is
  `CHANGE_WIFI_MULTICAST_STATE`. `mediaPlayback` fits poorly (nothing plays until someone talks).
- Transmitting: `microphone` is added by calling `startForeground` again while the app is visible (the only time the user can
  press talk), and dropped when the transmission ends. Android 14 forbids starting a microphone service from the background.
- The service is `START_NOT_STICKY`; if it cannot start the foreground state it stops itself.

## Channel contract

MethodChannel `com.itsash.talkie/control` (`lib/talkie/talkie_platform.dart`):
- `getConfig()` -> `{name, channel, code, mode (hold|toggle), volumeKey, roger, broadcast, speaker, listening, selfId}`
- `setConfig({key, value})`: same keys except `selfId`; `listening` starts/stops the service, others apply live.
- `status()` -> `{mic, notifications, batteryOptimizationsIgnored, wifi}`
- `openPermission({name})`: `mic` | `notifications` | `battery`.
- `ptt({down})` -> `{ok, error?}` with `not_running | no_mic | no_network | busy | mic_service`.

EventChannel `com.itsash.talkie/state`: about twice a second `{running, channel, code, selfId, talking, floorId?, floorName?,
network, error?, lost, peers: [{id, name, talking}]}`. Keep the Kotlin maps and the Dart models in sync.

## Commands

- `make run`, `make build`, `make test` (analyze + Dart tests), `make test-native` (Kotlin JVM tests, needs one `make build` first), `make clean`.
- Icon: `assets/icon/*.svg` → `rsvg-convert -w 1024 -h 1024` to `*-1024.png`, then `dart run flutter_launcher_icons`.

## Conventions

- minSdk 26. UI only from `../theme` (read `../theme/COMPONENTS.md`). The talk button is app-specific, built from theme colors.
- Audio never leaves the LAN. The only internet use is `UiUpdateSection` in Settings. No analytics.
- Not verified without two devices: real multicast delivery, latency, echo, background behaviour per vendor. See README notes.

## Release (Ash Store)

- `store.json` (id `talkie`, repo its-ash/talkie), `store.mk`, `index.html` + `CNAME` (`talkie.itsash.in`).
  See `../ash-store/store-kit/STORE.md`.
- `make deploy` = bump version → build → commit, tag `vX.Y.Z`, push → GitHub release with `talkie.apk` → topics, homepage, Pages.
  Never create releases, tags or asset names by hand.
- Do not edit `store.mk` here. Edit `../ash-store/store-kit/store.mk`, then run `make store-sync` at the workspace root.
