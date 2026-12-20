import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/theme/nexo_design.dart';
import 'package:nexo_vpn/theme/ios_tokens.dart';

void main() {
  test('legacy iOS tokens resolve from the active immutable theme extension', () {
    final light = NexoColors.light;
    final dark = NexoColors.dark;

    expect(light.background.computeLuminance(), greaterThan(.8));
    expect(dark.background.computeLuminance(), lessThan(.01));
    expect(light.surface, Colors.white);
    expect(dark.surface, const Color(0xFF1C1C1E));
    expect(light.ink, isNot(light.surface));
    expect(dark.ink, isNot(dark.surface));
    expect(_contrast(light.ink, light.surface), greaterThanOrEqualTo(4.5));
    expect(_contrast(light.secondary, light.surface), greaterThanOrEqualTo(4.5));
    expect(_contrast(dark.ink, dark.surface), greaterThanOrEqualTo(4.5));
    expect(_contrast(dark.secondary, dark.surface), greaterThanOrEqualTo(4.5));
    expect(_contrast(light.accent, light.surface), greaterThanOrEqualTo(4.5));
    expect(_contrast(light.onAccent, light.accent), greaterThanOrEqualTo(4.5));
    expect(_contrast(dark.accent, dark.surface), greaterThanOrEqualTo(4.5));
    expect(_contrast(dark.onAccent, dark.accent), greaterThanOrEqualTo(4.5));
    expect(iosBlue, light.accent);
    expect(iosGreen, light.success);
  });

  test('theme tokens interpolate and copy without shared mutable state', () {
    final copied = NexoColors.dark.copyWith(accent: Colors.purple);
    final midpoint = NexoColors.light.lerp(NexoColors.dark, .5);

    expect(copied.accent, Colors.purple);
    expect(NexoColors.dark.accent, const Color(0xFF3895FF));
    expect(NexoColors.dark.onAccent, const Color(0xFF1C1C1E));
    expect(midpoint, isA<NexoColors>());
    expect(NexoDesign.controlHeight, 48);
    expect(NexoDesign.motionStandard.inMilliseconds, lessThan(300));
  });

  testWidgets('BuildContext resolves tokens from MaterialApp theme', (tester) async {
    late NexoColors resolved;
    await tester.pumpWidget(MaterialApp(
      theme: ThemeData(extensions: const <ThemeExtension<dynamic>>[NexoColors.light]),
      home: Builder(builder: (context) {
        resolved = context.nexoColors;
        expect(context.iosBackground, NexoColors.light.background);
        return const SizedBox.shrink();
      }),
    ));
    expect(resolved, NexoColors.light);
  });
}


double _contrast(Color foreground, Color background) {
  final first = foreground.computeLuminance();
  final second = background.computeLuminance();
  final lighter = first > second ? first : second;
  final darker = first > second ? second : first;
  return (lighter + .05) / (darker + .05);
}
