import 'package:flutter/material.dart';
import 'package:theme/theme.dart';

import '../talkie/talkie_models.dart';
import '../talkie/talkie_store.dart';

class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, required this.store});

  final TalkieStore store;

  @override
  Widget build(BuildContext context) {
    return UiScaffold(
      appBar: const UiAppBar(title: 'Settings'),
      scrollable: true,
      body: ListenableBuilder(
        listenable: store,
        builder: (context, _) {
          if (!store.loaded) return const Center(child: UiSpinner());
          final c = store.config;
          final s = store.status;
          return UiColumn(
            gap: UiSpace.lg,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              UiTextField(
                label: 'Your name',
                hint: 'Shown to the others on the channel',
                helper: 'Up to 32 characters.',
                initialValue: c.name,
                prefixIcon: Icons.badge_outlined,
                textCapitalization: TextCapitalization.words,
                onChanged: store.setName,
              ),
              UiSection(
                title: 'Talk button',
                child: UiSegmentedControl<PttMode>(
                  const [UiSegment(PttMode.hold, label: 'Hold to talk'), UiSegment(PttMode.toggle, label: 'Tap to talk')],
                  value: c.mode,
                  expand: true,
                  onChanged: store.setMode,
                ),
              ),
              UiListGroup(
                header: 'Talking',
                children: [
                  UiSwitchTile(
                    'Volume-down key',
                    subtitle: 'Talk with the volume-down button while Talkie is open.',
                    icon: Icons.volume_down_rounded,
                    value: c.volumeKey,
                    onChanged: store.setVolumeKey,
                  ),
                  UiSwitchTile(
                    'Roger beep',
                    subtitle: 'Everyone hears a short beep when you finish.',
                    icon: Icons.notifications_active_outlined,
                    value: c.roger,
                    onChanged: store.setRoger,
                  ),
                  UiSwitchTile(
                    'Loudspeaker',
                    subtitle: 'Play on the speaker unless headphones are connected.',
                    icon: Icons.volume_up_rounded,
                    value: c.speaker,
                    onChanged: store.setSpeaker,
                  ),
                ],
              ),
              UiListGroup(
                header: 'Listening',
                footer:
                    'Talkie keeps listening in the background with a notification. Everyone must be on the same Wi-Fi, '
                    'or connected to one phone\'s hotspot. No internet is needed.',
                children: [
                  UiSwitchTile(
                    'Listen on this channel',
                    subtitle: c.listening ? 'On. You hear the channel even with the screen off.' : 'Off',
                    icon: Icons.hearing_rounded,
                    status: c.listening ? UiStatus.success : UiStatus.neutral,
                    value: c.listening,
                    onChanged: store.setListening,
                  ),
                  if (!s.mic)
                    UiListTile(
                      'Allow microphone',
                      subtitle: 'Needed to talk.',
                      icon: Icons.mic_off_rounded,
                      iconStatus: UiStatus.warning,
                      chevron: true,
                      onTap: () => store.openPermission('mic'),
                    ),
                  if (!s.notifications)
                    UiListTile(
                      'Allow notifications',
                      subtitle: 'Shows that Talkie is listening.',
                      icon: Icons.notifications_off_rounded,
                      iconStatus: UiStatus.warning,
                      chevron: true,
                      onTap: () => store.openPermission('notifications'),
                    ),
                  if (c.listening && !s.batteryOptimizationsIgnored)
                    UiListTile(
                      'Keep running in the background',
                      subtitle: 'Exclude Talkie from battery optimization so Android does not stop it.',
                      icon: Icons.battery_saver_rounded,
                      iconStatus: UiStatus.warning,
                      chevron: true,
                      onTap: () => store.openPermission('battery'),
                    ),
                ],
              ),
              UiListGroup(
                header: 'Network',
                footer:
                    'Voice goes by multicast. Some routers drop multicast, so Talkie also sends to the whole Wi-Fi '
                    '(broadcast). Turn that off only if the network gets busy.',
                children: [
                  UiSwitchTile(
                    'Also send by broadcast',
                    subtitle: 'More reliable on hotspots and guest Wi-Fi.',
                    icon: Icons.cell_tower_rounded,
                    value: c.broadcast,
                    onChanged: store.setBroadcast,
                  ),
                ],
              ),
              const UiAppearanceSection(),
              const UiUpdateSection(storeId: 'talkie'),
              const UiDeveloperSection(),
            ],
          );
        },
      ),
    );
  }
}
