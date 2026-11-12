import 'package:flutter/services.dart';

import 'talkie_models.dart';

/// The native side (`MainActivity.kt`, `TalkieService.kt`). An interface so tests can use a fake.
abstract class TalkiePlatform {
  Future<TalkieConfig> getConfig();
  Future<void> setConfig(String key, Object value);
  Future<PlatformStatus> status();
  Future<void> openPermission(String name);

  /// Press (`down: true`) or release. Hold or toggle behaviour is decided natively.
  Future<PttResult> ptt({required bool down});

  /// Engine snapshots while listened to.
  Stream<TalkieState> states();
}

class MethodChannelTalkiePlatform implements TalkiePlatform {
  static const _control = MethodChannel('com.itsash.talkie/control');
  static const _state = EventChannel('com.itsash.talkie/state');

  @override
  Future<TalkieConfig> getConfig() async {
    final m = await _control.invokeMapMethod<Object?, Object?>('getConfig');
    return TalkieConfig.fromMap(m ?? const {});
  }

  @override
  Future<void> setConfig(String key, Object value) => _control.invokeMethod<void>('setConfig', {'key': key, 'value': value});

  @override
  Future<PlatformStatus> status() async {
    final m = await _control.invokeMapMethod<Object?, Object?>('status');
    return PlatformStatus.fromMap(m ?? const {});
  }

  @override
  Future<void> openPermission(String name) => _control.invokeMethod<void>('openPermission', {'name': name});

  @override
  Future<PttResult> ptt({required bool down}) async {
    final m = await _control.invokeMapMethod<Object?, Object?>('ptt', {'down': down});
    return PttResult.fromMap(m ?? const {});
  }

  @override
  Stream<TalkieState> states() =>
      _state.receiveBroadcastStream().map((e) => TalkieState.fromMap(e as Map<Object?, Object?>));
}
