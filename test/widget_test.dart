import 'package:flutter_test/flutter_test.dart';
import 'package:talkie/main.dart';
import 'package:talkie/screens/talk_button.dart';
import 'package:talkie/talkie/talkie_models.dart';
import 'package:talkie/talkie/talkie_store.dart';
import 'package:theme/theme.dart';

import 'fake_platform.dart';

void main() {
  testWidgets('home shows the channel, the online people and the talk button', (tester) async {
    final p = FakePlatform()..status0 = const PlatformStatus(mic: true);
    final store = TalkieStore(p);
    await tester.pumpWidget(TalkieApp(store: store));
    await tester.pump();
    p.push(const TalkieState(running: true, peers: [Peer(id: 2, name: 'Amy'), Peer(id: 3, name: 'Ben', talking: true)]));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));

    expect(find.text('Talkie'), findsOneWidget);
    expect(find.text('2 others online'), findsOneWidget);
    expect(find.text('Amy'), findsOneWidget);
    expect(find.text('Ben'), findsOneWidget);
    expect(find.text('HOLD TO TALK'), findsOneWidget);
    expect(find.text('Microphone is off'), findsNothing);
    store.dispose();
  });

  testWidgets('pressing and releasing the button reports down and up', (tester) async {
    final p = FakePlatform()..status0 = const PlatformStatus(mic: true);
    final store = TalkieStore(p);
    await tester.pumpWidget(TalkieApp(store: store));
    await tester.pump();

    final gesture = await tester.startGesture(tester.getCenter(find.byType(TalkButton)));
    await tester.pump();
    await gesture.up();
    await tester.pump();
    expect(p.calls, containsAllInOrder(['ptt down', 'ptt up']));
    store.dispose();
  });

  testWidgets('a busy channel blocks the button and says who talks', (tester) async {
    final p = FakePlatform()..status0 = const PlatformStatus(mic: true);
    final store = TalkieStore(p);
    await tester.pumpWidget(TalkieApp(store: store));
    await tester.pump();
    p.push(const TalkieState(running: true, selfId: 1, floorId: 2, floorName: 'Amy', peers: [Peer(id: 2, name: 'Amy', talking: true)]));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));
    expect(find.text('Amy is talking'), findsOneWidget);
    expect(find.text('CHANNEL BUSY'), findsOneWidget);
    store.dispose();
  });

  testWidgets('missing microphone shows the allow banner', (tester) async {
    final p = FakePlatform();
    final store = TalkieStore(p);
    await tester.pumpWidget(TalkieApp(store: store));
    await tester.pump();
    expect(find.text('Microphone is off'), findsOneWidget);
    await tester.tap(find.text('Allow microphone'));
    expect(p.calls, contains('permission mic'));
    store.dispose();
  });

  testWidgets('settings ends with appearance, updates, developer', (tester) async {
    final p = FakePlatform()..status0 = const PlatformStatus(mic: true);
    final store = TalkieStore(p);
    await tester.pumpWidget(TalkieApp(store: store));
    await tester.pump();
    await tester.tap(find.byTooltip('Settings'));
    await tester.pump(const Duration(milliseconds: 400));
    await tester.pump(const Duration(milliseconds: 400));

    double y(Type t) => tester.getTopLeft(find.byType(t, skipOffstage: false)).dy;
    expect(find.text('Settings'), findsOneWidget);
    expect(y(UiAppearanceSection) < y(UiUpdateSection), isTrue);
    expect(y(UiUpdateSection) < y(UiDeveloperSection), isTrue);
    store.dispose();
  });
}
