import 'package:flutter_test/flutter_test.dart';
import 'package:talkie/talkie/talkie_models.dart';
import 'package:talkie/talkie/talkie_store.dart';

import 'fake_platform.dart';

void main() {
  group('models', () {
    test('config from native map, with clamping and defaults', () {
      final c = TalkieConfig.fromMap({'name': 'Ann', 'channel': 99, 'mode': 'toggle', 'selfId': 4294967295, 'roger': false});
      expect(c.name, 'Ann');
      expect(c.channel, 16);
      expect(c.mode, PttMode.toggle);
      expect(c.selfId, 4294967295);
      expect(c.roger, isFalse);
      expect(c.broadcast, isTrue);
      expect(TalkieConfig.fromMap(const {}).mode, PttMode.hold);
    });

    test('state from native map', () {
      final s = TalkieState.fromMap({
        'running': true,
        'channel': 3,
        'selfId': 1,
        'floorId': 2,
        'floorName': 'Amy',
        'network': true,
        'peers': [
          {'id': 2, 'name': 'Amy', 'talking': true},
        ],
      });
      expect(s.peers.single.name, 'Amy');
      expect(s.busy, isTrue);
      expect(statusLine(s), 'Amy is talking');
    });

    test('status lines', () {
      expect(statusLine(const TalkieState()), 'Not listening');
      expect(statusLine(const TalkieState(running: true, network: false)), 'Waiting for Wi-Fi');
      expect(statusLine(const TalkieState(running: true, talking: true, selfId: 1, floorId: 1)), 'You are talking');
      expect(statusLine(const TalkieState(running: true)), 'Nobody else online');
      expect(statusLine(const TalkieState(running: true, peers: [Peer(id: 2, name: 'A')])), '1 other online');
    });

    test('own floor is not busy', () {
      expect(const TalkieState(running: true, selfId: 1, floorId: 1).busy, isFalse);
      expect(const TalkieState(running: true, selfId: 1).busy, isFalse);
    });

    test('sanitizeCode trims and limits', () {
      expect(sanitizeCode('  family '), 'family');
      expect(sanitizeCode('x' * 40).length, 16);
      expect(sanitizeCode('   '), '');
    });

    test('error texts', () {
      expect(errorText('busy'), contains('busy'));
      expect(errorText('weird'), contains('weird'));
    });
  });

  group('TalkieStore', () {
    test('load reads config and status', () async {
      final p = FakePlatform()..status0 = const PlatformStatus(mic: true);
      final s = TalkieStore(p);
      expect(s.loaded, isFalse);
      await s.load();
      expect(s.loaded, isTrue);
      expect(s.config.name, 'Me');
      expect(s.status.mic, isTrue);
    });

    test('settings are saved natively and updated locally', () async {
      final p = FakePlatform();
      final s = TalkieStore(p);
      await s.load();
      await s.setChannel(5);
      await s.setCode('  family ');
      await s.setMode(PttMode.toggle);
      await s.setRoger(false);
      await s.setChannel(17); // ignored
      expect(s.config.channel, 5);
      expect(s.config.code, 'family');
      expect(s.config.mode, PttMode.toggle);
      expect(s.config.roger, isFalse);
      expect(p.calls, ['set channel=5', 'set code=family', 'set mode=toggle', 'set roger=false']);
    });

    test('subscribes to engine state only while started', () async {
      final p = FakePlatform();
      final s = TalkieStore(p);
      expect(p.controller.hasListener, isFalse);
      s.start();
      expect(p.controller.hasListener, isTrue);
      p.push(const TalkieState(running: true, channel: 4));
      await Future<void>.delayed(Duration.zero);
      expect(s.state.channel, 4);
      s.stop();
      expect(p.controller.hasListener, isFalse);
    });

    test('a refused press queues one message; no_mic opens the permission', () async {
      final p = FakePlatform()..pttResult = const PttResult(ok: false, error: 'no_mic');
      final s = TalkieStore(p);
      await s.pttDown();
      expect(s.takeMessage(), errorText('no_mic'));
      expect(s.takeMessage(), isNull);
      expect(p.calls, contains('permission mic'));

      p.pttResult = const PttResult(ok: false, error: 'busy');
      await s.pttDown();
      expect(s.takeMessage(), errorText('busy'));
    });

    test('reloads the config when the service stops itself', () async {
      final p = FakePlatform();
      final s = TalkieStore(p);
      s.start();
      p.push(const TalkieState(running: true));
      await Future<void>.delayed(Duration.zero);
      p.config = p.config.copyWith(listening: false);
      p.push(const TalkieState());
      await Future<void>.delayed(Duration.zero);
      await Future<void>.delayed(Duration.zero);
      expect(s.config.listening, isFalse);
    });
  });
}
