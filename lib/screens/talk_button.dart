import 'package:flutter/material.dart';
import 'package:theme/theme.dart';

import '../talkie/talkie_models.dart';

/// The big push-to-talk button. It only reports presses and releases; the native side decides what
/// they mean (hold: press starts and release stops; toggle: each press flips).
class TalkButton extends StatelessWidget {
  const TalkButton({super.key, required this.state, required this.mode, required this.onDown, required this.onUp});

  final TalkieState state;
  final PttMode mode;
  final VoidCallback onDown;
  final VoidCallback onUp;

  static const double diameter = 188;

  @override
  Widget build(BuildContext context) {
    final c = context.colors;
    final talking = state.talking;
    final blocked = state.busy;
    final bg = talking ? c.danger : (blocked ? c.surfaceMuted : c.accent);
    final fg = talking ? c.onDanger : (blocked ? c.textDisabled : c.onAccent);
    final label = talking
        ? (mode == PttMode.toggle ? 'TAP TO STOP' : 'RELEASE TO SEND')
        : blocked
        ? 'CHANNEL BUSY'
        : (mode == PttMode.toggle ? 'TAP TO TALK' : 'HOLD TO TALK');

    return Semantics(
      button: true,
      label: label.toLowerCase(),
      child: Listener(
        onPointerDown: (_) => onDown(),
        onPointerUp: (_) => onUp(),
        onPointerCancel: (_) => onUp(),
        child: AnimatedContainer(
          duration: UiMotion.fast,
          width: diameter,
          height: diameter,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: bg,
            border: Border.all(color: talking ? c.onDanger.withValues(alpha: 0.35) : c.borderStrong, width: talking ? 8 : 2),
          ),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Icon(talking ? Icons.graphic_eq_rounded : Icons.mic_rounded, size: 56, color: fg),
              const SizedBox(height: UiSpace.sm),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: UiSpace.xl),
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Text(label, style: context.text.labelLarge?.copyWith(color: fg, fontWeight: FontWeight.w700)),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
