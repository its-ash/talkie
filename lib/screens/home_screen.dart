import 'package:flutter/material.dart';
import 'package:theme/theme.dart';

import '../talkie/talkie_models.dart';
import '../talkie/talkie_store.dart';
import 'settings_screen.dart';
import 'talk_button.dart';

/// Channel, who is online, and the big talk button.
class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.store});

  final TalkieStore store;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  late final AppLifecycleListener _lifecycle;

  TalkieStore get store => widget.store;

  @override
  void initState() {
    super.initState();
    store.addListener(_onStore);
    store.load();
    store.start();
    // Back from a system permission screen: re-check.
    _lifecycle = AppLifecycleListener(onResume: store.refresh);
  }

  @override
  void dispose() {
    _lifecycle.dispose();
    store.removeListener(_onStore);
    store.stop();
    super.dispose();
  }

  void _onStore() {
    final message = store.takeMessage();
    if (message != null && mounted) context.showToast(message, status: UiStatus.warning);
  }

  Future<void> _openSettings() async {
    await Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => SettingsScreen(store: store)));
    if (!mounted) return;
    store.refresh();
  }

  Future<void> _editCode() async {
    final code = await UiDialog.prompt(
      context,
      title: 'Private channel code',
      message: 'Only phones on the same channel with the same code hear each other. Leave empty for the open channel.',
      label: 'Code',
      hint: 'for example: family',
      initialValue: store.config.code,
    );
    if (code != null) await store.setCode(code);
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: store,
      builder: (context, _) {
        final config = store.config;
        final state = store.state;
        final status = store.status;
        return UiScaffold(
          appBar: UiAppBar(
            title: 'Talkie',
            actions: [UiIconButton(Icons.settings_rounded, tooltip: 'Settings', onPressed: _openSettings)],
          ),
          padding: const EdgeInsets.fromLTRB(UiSpace.lg, UiSpace.lg, UiSpace.lg, UiSpace.xl),
          body: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                child: SingleChildScrollView(
                  child: UiColumn(
                    gap: UiSpace.lg,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      if (store.loaded && !status.mic)
                        UiAlert(
                          'Talkie needs the microphone to send your voice. You can still listen without it.',
                          title: 'Microphone is off',
                          status: UiStatus.warning,
                          action: UiButton(
                            'Allow microphone',
                            size: UiSize.sm,
                            variant: UiButtonVariant.secondary,
                            onPressed: () => store.openPermission('mic'),
                          ),
                        ),
                      if (!config.listening)
                        UiAlert(
                          'Turn listening on to hear others and talk.',
                          title: 'Listening is off',
                          status: UiStatus.neutral,
                          action: UiButton(
                            'Turn on',
                            size: UiSize.sm,
                            variant: UiButtonVariant.secondary,
                            onPressed: () => store.setListening(true),
                          ),
                        )
                      else if (state.running && !state.network)
                        const UiAlert(
                          'Join the same Wi-Fi as the people you want to talk to, or turn on a phone hotspot on one phone and connect the others to it.',
                          title: 'Not on Wi-Fi',
                          status: UiStatus.warning,
                        ),
                      UiSection(
                        title: 'Channel',
                        child: UiChoiceChips<int>(
                          options: [
                            for (var i = TalkieConfig.minChannel; i <= TalkieConfig.maxChannel; i++) UiChoice(i, '$i'),
                          ],
                          value: config.channel,
                          size: UiSize.sm,
                          onChanged: store.setChannel,
                        ),
                      ),
                      UiListGroup(
                        children: [
                          UiListTile(
                            'Private code',
                            subtitle: config.code.isEmpty ? 'Open channel' : 'Only people with this code hear you',
                            icon: Icons.lock_outline_rounded,
                            value: config.code.isEmpty ? 'None' : config.code,
                            chevron: true,
                            onTap: _editCode,
                          ),
                        ],
                      ),
                      UiCard(
                        child: Row(
                          children: [
                            UiAvatar(
                              icon: state.talking ? Icons.mic_rounded : Icons.headphones_rounded,
                              status: state.running && state.network ? UiStatus.success : UiStatus.neutral,
                            ),
                            const SizedBox(width: UiSpace.md),
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text('Channel ${config.channel}', style: context.text.titleMedium),
                                  Text(
                                    statusLine(state),
                                    style: context.text.bodyMedium?.copyWith(color: context.colors.textMuted),
                                  ),
                                ],
                              ),
                            ),
                            if (state.talking)
                              const UiStatusPill('On air', status: UiStatus.danger, pulse: true)
                            else if (state.busy)
                              const UiStatusPill('Receiving', status: UiStatus.accent, pulse: true),
                          ],
                        ),
                      ),
                      if (state.peers.isNotEmpty)
                        UiListGroup(
                          header: 'Online now',
                          children: [
                            for (final p in state.peers)
                              UiListTile(
                                p.name,
                                leading: UiAvatar(name: p.name, status: UiStatus.success, size: UiSize.sm),
                                trailing: p.talking ? const UiStatusPill('Talking', status: UiStatus.accent, pulse: true) : null,
                              ),
                          ],
                        ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: UiSpace.lg),
              Center(
                child: TalkButton(state: state, mode: config.mode, onDown: store.pttDown, onUp: store.pttUp),
              ),
              if (config.volumeKey && state.running)
                Padding(
                  padding: const EdgeInsets.only(top: UiSpace.md),
                  child: Text(
                    'Volume down also talks while Talkie is open.',
                    textAlign: TextAlign.center,
                    style: context.text.bodySmall?.copyWith(color: context.colors.textMuted),
                  ),
                ),
            ],
          ),
        );
      },
    );
  }
}
