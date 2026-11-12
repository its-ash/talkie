import 'dart:async';

import 'package:talkie/talkie/talkie_models.dart';
import 'package:talkie/talkie/talkie_platform.dart';

class FakePlatform implements TalkiePlatform {
  final controller = StreamController<TalkieState>.broadcast();
  final calls = <String>[];
  TalkieConfig config = const TalkieConfig(name: 'Me', selfId: 1);
  PlatformStatus status0 = const PlatformStatus();
  PttResult pttResult = const PttResult(ok: true);

  void push(TalkieState s) => controller.add(s);

  @override
  Future<TalkieConfig> getConfig() async => config;

  @override
  Future<void> setConfig(String key, Object value) async {
    calls.add('set $key=$value');
  }

  @override
  Future<PlatformStatus> status() async => status0;

  @override
  Future<void> openPermission(String name) async => calls.add('permission $name');

  @override
  Future<PttResult> ptt({required bool down}) async {
    calls.add(down ? 'ptt down' : 'ptt up');
    return pttResult;
  }

  @override
  Stream<TalkieState> states() => controller.stream;
}
