import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:nexo_vpn/widgets/connection_control.dart';

void main() {
  testWidgets('connection control is tappable and exposes connection semantics',
      (tester) async {
    var taps = 0;
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: Center(
            child: ConnectionControl(
              connected: false,
              connecting: false,
              enabled: true,
              onPressed: () => taps++,
            ),
          ),
        ),
      ),
    );
    await tester.pump(const Duration(milliseconds: 50));

    expect(find.byIcon(Icons.power_settings_new_rounded), findsOneWidget);
    expect(find.bySemanticsLabel('Connect VPN'), findsOneWidget);

    await tester.tap(find.byIcon(Icons.power_settings_new_rounded));
    expect(taps, 1);
    await tester.pump(const Duration(milliseconds: 50));
  });

  testWidgets('connection control exposes one actionable semantics node',
      (tester) async {
    final semantics = tester.ensureSemantics();
    addTearDown(semantics.dispose);

    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: ConnectionControl(
            connected: false,
            connecting: false,
            enabled: true,
            onPressed: () {},
          ),
        ),
      ),
    );

    final node = tester.getSemantics(find.bySemanticsLabel('Connect VPN'));
    expect(node.hasAction(SemanticsAction.tap), isTrue);
    expect(node.label, 'Connect VPN');
  });

  testWidgets('connection control disables taps while connection is busy',
      (tester) async {
    var taps = 0;
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: Center(
            child: ConnectionControl(
              connected: false,
              connecting: true,
              enabled: false,
              onPressed: () => taps++,
            ),
          ),
        ),
      ),
    );
    await tester.pump(const Duration(milliseconds: 50));

    await tester.tap(find.byType(ConnectionControl));
    expect(taps, 0);
    expect(find.bySemanticsLabel('VPN connection in progress'), findsOneWidget);
    await tester.pump(const Duration(milliseconds: 50));
  });
}
