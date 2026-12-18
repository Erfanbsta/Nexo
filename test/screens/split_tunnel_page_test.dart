import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:nexo_vpn/screens/settings/split_tunnel_page.dart';
import 'package:nexo_vpn/widgets/ios_settings.dart';

void main() {
  testWidgets('split tunnelling search filters the loaded app names', (tester) async {
    await tester.pumpWidget(
      MaterialApp(
        home: SplitTunnelPage(
          selectedPackages: const [],
          enabled: true,
          onSave: (_) async {},
          loadApps: () async => const [
            InstalledAppItem(
              name: 'Signal',
              packageName: 'org.thoughtcrime.securesms',
              isSystemApp: false,
            ),
            InstalledAppItem(
              name: 'Chrome',
              packageName: 'com.android.chrome',
              isSystemApp: true,
            ),
            InstalledAppItem(
              name: 'Telegram',
              packageName: 'org.telegram.messenger',
              isSystemApp: false,
            ),
          ],
          loadIcon: (_) async => null,
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.descendant(of: find.byType(IosSwitchTile), matching: find.text('Signal')), findsOneWidget);
    expect(find.descendant(of: find.byType(IosSwitchTile), matching: find.text('Telegram')), findsOneWidget);
    expect(find.descendant(of: find.byType(IosSwitchTile), matching: find.text('Chrome')), findsNothing);

    await tester.enterText(find.byType(CupertinoSearchTextField), 'Signal');
    await tester.pumpAndSettle();

    expect(find.descendant(of: find.byType(IosSwitchTile), matching: find.text('Signal')), findsOneWidget);
    expect(find.descendant(of: find.byType(IosSwitchTile), matching: find.text('Telegram')), findsNothing);
  });
}
