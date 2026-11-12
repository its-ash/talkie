/// How the talk button behaves.
enum PttMode {
  hold('hold'),
  toggle('toggle');

  const PttMode(this.wire);
  final String wire;

  static PttMode parse(Object? v) => v == 'toggle' ? PttMode.toggle : PttMode.hold;
}

/// Settings kept natively (shared with the background service). See `TalkiePrefs.kt`.
class TalkieConfig {
  const TalkieConfig({
    this.name = '',
    this.channel = 1,
    this.code = '',
    this.mode = PttMode.hold,
    this.volumeKey = true,
    this.roger = true,
    this.broadcast = true,
    this.speaker = true,
    this.listening = true,
    this.selfId = 0,
  });

  factory TalkieConfig.fromMap(Map<Object?, Object?> m) => TalkieConfig(
    name: m['name'] as String? ?? '',
    channel: ((m['channel'] as num?)?.toInt() ?? 1).clamp(minChannel, maxChannel),
    code: m['code'] as String? ?? '',
    mode: PttMode.parse(m['mode']),
    volumeKey: m['volumeKey'] as bool? ?? true,
    roger: m['roger'] as bool? ?? true,
    broadcast: m['broadcast'] as bool? ?? true,
    speaker: m['speaker'] as bool? ?? true,
    listening: m['listening'] as bool? ?? true,
    selfId: (m['selfId'] as num?)?.toInt() ?? 0,
  );

  static const int minChannel = 1;
  static const int maxChannel = 16;

  final String name;
  final int channel;
  final String code;
  final PttMode mode;
  final bool volumeKey;
  final bool roger;
  final bool broadcast;
  final bool speaker;
  final bool listening;
  final int selfId;

  TalkieConfig copyWith({
    String? name,
    int? channel,
    String? code,
    PttMode? mode,
    bool? volumeKey,
    bool? roger,
    bool? broadcast,
    bool? speaker,
    bool? listening,
  }) => TalkieConfig(
    name: name ?? this.name,
    channel: channel ?? this.channel,
    code: code ?? this.code,
    mode: mode ?? this.mode,
    volumeKey: volumeKey ?? this.volumeKey,
    roger: roger ?? this.roger,
    broadcast: broadcast ?? this.broadcast,
    speaker: speaker ?? this.speaker,
    listening: listening ?? this.listening,
    selfId: selfId,
  );
}

/// Another phone on the channel.
class Peer {
  const Peer({required this.id, required this.name, this.talking = false});

  factory Peer.fromMap(Map<Object?, Object?> m) => Peer(
    id: (m['id'] as num?)?.toInt() ?? 0,
    name: m['name'] as String? ?? '',
    talking: m['talking'] as bool? ?? false,
  );

  final int id;
  final String name;
  final bool talking;
}

/// One snapshot of the engine, pushed by the service about twice a second. See `TalkieEngine.snapshot`.
class TalkieState {
  const TalkieState({
    this.running = false,
    this.channel = 1,
    this.code = '',
    this.selfId = 0,
    this.talking = false,
    this.floorId,
    this.floorName,
    this.network = true,
    this.error,
    this.peers = const [],
  });

  factory TalkieState.fromMap(Map<Object?, Object?> m) => TalkieState(
    running: m['running'] as bool? ?? false,
    channel: (m['channel'] as num?)?.toInt() ?? 1,
    code: m['code'] as String? ?? '',
    selfId: (m['selfId'] as num?)?.toInt() ?? 0,
    talking: m['talking'] as bool? ?? false,
    floorId: (m['floorId'] as num?)?.toInt(),
    floorName: m['floorName'] as String?,
    network: m['network'] as bool? ?? true,
    error: m['error'] as String?,
    peers: [for (final p in (m['peers'] as List?) ?? const []) Peer.fromMap(p as Map<Object?, Object?>)],
  );

  final bool running;
  final int channel;
  final String code;
  final int selfId;

  /// This phone is transmitting.
  final bool talking;

  /// Who holds the floor, if anyone.
  final int? floorId;
  final String? floorName;

  /// The multicast socket is open (connected to a Wi-Fi or hotspot network).
  final bool network;

  /// `no_network`, `audio_in`, `audio_out`, `mic_failed` or null.
  final String? error;
  final List<Peer> peers;

  /// Someone else is talking, so our button is blocked.
  bool get busy => floorId != null && floorId != selfId && !talking;
}

/// What the phone can do and which permissions are missing.
class PlatformStatus {
  const PlatformStatus({this.mic = false, this.notifications = true, this.batteryOptimizationsIgnored = true, this.wifi = true});

  factory PlatformStatus.fromMap(Map<Object?, Object?> m) => PlatformStatus(
    mic: m['mic'] as bool? ?? false,
    notifications: m['notifications'] as bool? ?? true,
    batteryOptimizationsIgnored: m['batteryOptimizationsIgnored'] as bool? ?? true,
    wifi: m['wifi'] as bool? ?? true,
  );

  final bool mic;
  final bool notifications;
  final bool batteryOptimizationsIgnored;
  final bool wifi;
}

/// Answer to a press or release of the talk button.
class PttResult {
  const PttResult({required this.ok, this.error});

  factory PttResult.fromMap(Map<Object?, Object?> m) => PttResult(ok: m['ok'] as bool? ?? false, error: m['error'] as String?);

  final bool ok;

  /// `not_running`, `no_mic`, `no_network`, `busy`, `mic_service` or null.
  final String? error;
}

/// Text shown for a native error code.
String errorText(String code) => switch (code) {
  'no_mic' => 'Allow the microphone to talk.',
  'no_network' => 'Not connected to Wi-Fi. Join the same Wi-Fi as your friends, or turn on a phone hotspot.',
  'busy' => 'The channel is busy. Wait for the other person to finish.',
  'not_running' => 'Listening is off. Turn it on in Settings.',
  'mic_service' => 'Android did not allow the microphone. Open Talkie and try again.',
  'audio_in' => 'The microphone is in use by another app.',
  'mic_failed' => 'The microphone stopped working.',
  'audio_out' => 'Could not open the speaker.',
  _ => 'Something went wrong ($code).',
};

/// The line under the channel name.
String statusLine(TalkieState s) {
  if (!s.running) return 'Not listening';
  if (!s.network) return 'Waiting for Wi-Fi';
  if (s.talking) return 'You are talking';
  if (s.busy) return '${s.floorName ?? 'Someone'} is talking';
  final n = s.peers.length;
  if (n == 0) return 'Nobody else online';
  return n == 1 ? '1 other online' : '$n others online';
}

/// Keeps a private code short and free of stray spaces. Empty means "no code".
String sanitizeCode(String raw) {
  final t = raw.trim();
  return t.length <= 16 ? t : t.substring(0, 16);
}
