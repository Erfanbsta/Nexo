import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../../models/appearance_preferences.dart';
import '../../theme/ios_tokens.dart';
import '../../widgets/ios_settings.dart';

class AppearancePage extends StatelessWidget {
  const AppearancePage({
    super.key,
    required this.themePreference,
    required this.hapticsEnabled,
    required this.reduceMotion,
    required this.textScale,
    required this.onThemeChanged,
    required this.onHapticsChanged,
    required this.onReduceMotionChanged,
    required this.onTextScaleChanged,
  });

  final NexoThemePreference themePreference;
  final bool hapticsEnabled;
  final bool reduceMotion;
  final double textScale;
  final Future<void> Function(NexoThemePreference) onThemeChanged;
  final Future<void> Function(bool) onHapticsChanged;
  final Future<void> Function(bool) onReduceMotionChanged;
  final Future<void> Function(double) onTextScaleChanged;

  @override
  Widget build(BuildContext context) {
    return IosPage(
      title: 'Appearance',
      showBackButton: true,
      slivers: [
        SliverPadding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              header: 'Theme',
              footer: 'System follows your Android appearance setting.',
              children: [
                Padding(
                  padding: const EdgeInsets.all(12),
                  child: CupertinoSlidingSegmentedControl<NexoThemePreference>(
                    groupValue: themePreference,
                    children: const {
                      NexoThemePreference.system: Padding(
                        padding: EdgeInsets.symmetric(horizontal: 9, vertical: 8),
                        child: Text('System'),
                      ),
                      NexoThemePreference.light: Padding(
                        padding: EdgeInsets.symmetric(horizontal: 9, vertical: 8),
                        child: Text('Light'),
                      ),
                      NexoThemePreference.dark: Padding(
                        padding: EdgeInsets.symmetric(horizontal: 9, vertical: 8),
                        child: Text('Dark'),
                      ),
                    },
                    onValueChanged: (value) {
                      if (value != null) onThemeChanged(value);
                    },
                  ),
                ),
              ],
            ),
          ),
        ),
        SliverPadding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              header: 'Interaction',
              children: [
                IosSwitchTile(
                  icon: Icons.vibration,
                  title: 'Haptic feedback',
                  subtitle: 'Subtle feedback for important actions.',
                  value: hapticsEnabled,
                  onChanged: onHapticsChanged,
                ),
                IosSwitchTile(
                  icon: Icons.motion_photos_off,
                  title: 'Reduce motion',
                  subtitle: 'Reduce animated transitions and connection effects.',
                  value: reduceMotion,
                  onChanged: onReduceMotionChanged,
                ),
              ],
            ),
          ),
        ),
        SliverPadding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              header: 'Display',
              footer: 'Text scaling applies across the app and respects the selected accessibility size.',
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 14, 16, 18),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(children: [
                        const Expanded(child: Text('Text size')),
                        Text('${(textScale * 100).round()}%',
                          style: TextStyle(color: context.iosSecondary, fontWeight: FontWeight.w600)),
                      ]),
                      Slider(
                        min: .9,
                        max: 1.3,
                        divisions: 8,
                        value: textScale.clamp(.9, 1.3).toDouble(),
                        onChanged: (value) => onTextScaleChanged(value),
                      ),
                      const Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [Text('Small', style: TextStyle(fontSize: 11)), Text('Large', style: TextStyle(fontSize: 11))],
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
