import 'dart:async';

import 'package:flutter/foundation.dart';

import 'talkie_models.dart';
import 'talkie_platform.dart';

/// Config, permissions and the live engine state for the UI.
class TalkieStore extends ChangeNotifier {
  TalkieStore(this._platform);

  final TalkiePlatform _platform;
  StreamSubscription<TalkieState>? _sub;
  bool _disposed = false;

  TalkieConfig config = const TalkieConfig();
  TalkieState state = const TalkieState();
  PlatformStatus status = const PlatformStatus();
  bool loaded = false;

  /// Last problem to tell the user about (from the talk button). Cleared by [takeMessage].
  String? _message;

  Future<void> load() async {
    final results = await Future.wait([_platform.getConfig(), _platform.status()]);
    if (_disposed) return;
    config = results[0] as TalkieConfig;
    status = results[1] as PlatformStatus;
    loaded = true;
    notifyListeners();
  }

  /// Re-checks permissions and settings, for example after returning from a system screen.
  Future<void> refresh() => load();

  void start() {
    _sub ??= _platform.states().listen(_onState);
  }

  void stop() {
    _sub?.cancel();
    _sub = null;
  }

  void _onState(TalkieState s) {
    final wasRunning = state.running;
    state = s;
    notifyListeners();
    // The service stopped itself (notification "Stop" button): pick up the saved listening flag.
    if (wasRunning && !s.running) load();
  }

  /// The message to show once, or null.
  String? takeMessage() {
    final m = _message;
    _message = null;
    return m;
  }

  Future<void> pttDown() => _ptt(true);

  Future<void> pttUp() => _ptt(false);

  Future<void> _ptt(bool down) async {
    final r = await _platform.ptt(down: down);
    if (_disposed) return;
    if (!r.ok && r.error != null) {
      if (r.error == 'no_mic') {
        await _platform.openPermission('mic');
        if (_disposed) return;
      }
      _message = errorText(r.error!);
      notifyListeners();
    }
  }

  Future<void> setChannel(int channel) async {
    if (channel < TalkieConfig.minChannel || channel > TalkieConfig.maxChannel) return;
    config = config.copyWith(channel: channel);
    notifyListeners();
    await _platform.setConfig('channel', channel);
  }

  Future<void> setCode(String code) async {
    final c = sanitizeCode(code);
    config = config.copyWith(code: c);
    notifyListeners();
    await _platform.setConfig('code', c);
  }

  Future<void> setName(String name) async {
    config = config.copyWith(name: name);
    await _platform.setConfig('name', name);
  }

  Future<void> setMode(PttMode mode) async {
    config = config.copyWith(mode: mode);
    notifyListeners();
    await _platform.setConfig('mode', mode.wire);
  }

  Future<void> setVolumeKey(bool v) => _setBool('volumeKey', v, (c) => c.copyWith(volumeKey: v));
  Future<void> setRoger(bool v) => _setBool('roger', v, (c) => c.copyWith(roger: v));
  Future<void> setBroadcast(bool v) => _setBool('broadcast', v, (c) => c.copyWith(broadcast: v));
  Future<void> setSpeaker(bool v) => _setBool('speaker', v, (c) => c.copyWith(speaker: v));
  Future<void> setListening(bool v) => _setBool('listening', v, (c) => c.copyWith(listening: v));

  Future<void> _setBool(String key, bool v, TalkieConfig Function(TalkieConfig) change) async {
    config = change(config);
    notifyListeners();
    await _platform.setConfig(key, v);
  }

  Future<void> openPermission(String name) => _platform.openPermission(name);

  @override
  void dispose() {
    _disposed = true;
    stop();
    super.dispose();
  }
}
