import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/widgets/ios_settings.dart';
import 'package:nexo_vpn/theme/nexo_design.dart';

void main() {
  testWidgets('IosTile keeps long values within a narrow phone width', (tester) async {
    tester.view.physicalSize = const Size(960, 2400);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: SizedBox(
            width: 320,
            child: IosTile(
              title: 'Core runtime',
              value: 'Xray 26.11.9 (Xray, Penetrates Everything.) v26.11.9',
              showChevron: false,
            ),
          ),
        ),
      ),
    );

    expect(tester.takeException(), isNull);
    expect(tester.getSize(find.byType(IosTile)).width, 320);
  });

  testWidgets('legacy settings widgets use the active theme accent', (tester) async {
    for (final colors in [NexoColors.light, NexoColors.dark]) {
      await tester.pumpWidget(
        MaterialApp(
          theme: ThemeData(extensions: [colors]),
          home: Scaffold(
            body: IosTile(icon: Icons.wifi, title: 'Wi-Fi'),
          ),
        ),
      );
      // MaterialApp animates Theme changes through AnimatedTheme. Settle that
      // transition before asserting the extension color used by the widget.
      await tester.pumpAndSettle();

      final iconContainer = tester.widget<Container>(
        find.ancestor(
          of: find.byIcon(Icons.wifi),
          matching: find.byType(Container),
        ).first,
      );
      final decoration = iconContainer.decoration as BoxDecoration;
      expect(decoration.color, colors.accent.withValues(alpha: .96));
      expect(tester.takeException(), isNull);
    }
  });

  testWidgets('legacy settings switch and back button use semantic theme colors', (tester) async {
    const colors = NexoColors.dark;
    await tester.pumpWidget(
      MaterialApp(
        theme: ThemeData(extensions: const [colors]),
        home: Scaffold(
          body: IosSwitchTile(
            title: 'Haptics',
            value: true,
            onChanged: (_) {},
          ),
        ),
      ),
    );

    expect(tester.widget<CupertinoSwitch>(find.byType(CupertinoSwitch)).activeTrackColor, colors.success);

    await tester.pumpWidget(
      MaterialApp(
        theme: ThemeData(extensions: const [colors]),
        home: IosPage(
          title: 'Settings',
          showBackButton: true,
          slivers: const [SliverToBoxAdapter(child: Text('Content'))],
        ),
      ),
    );
    expect(tester.widget<Icon>(find.byIcon(CupertinoIcons.back)).color, colors.accent);
    expect(tester.takeException(), isNull);
  });
}
