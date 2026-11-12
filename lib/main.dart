import 'package:flutter/material.dart';
import 'package:theme/theme.dart';

import 'screens/home_screen.dart';
import 'talkie/talkie_platform.dart';
import 'talkie/talkie_store.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(TalkieApp(store: TalkieStore(MethodChannelTalkiePlatform())));
}

class TalkieApp extends StatelessWidget {
  const TalkieApp({super.key, required this.store});

  final TalkieStore store;

  @override
  Widget build(BuildContext context) {
    return UiApp(
      title: 'Talkie',
      home: HomeScreen(store: store),
    );
  }
}
