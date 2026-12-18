import 'package:flutter/material.dart';
import 'package:flutter/semantics.dart';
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

  testWidgets('connection halo animates only while connecting',
      (tester) async {
    Widget buildControl({required bool connecting}) {
      return MaterialApp(
        home: Scaffold(
          body: ConnectionControl(
            connected: false,
            connecting: connecting,
            enabled: true,
            onPressed: () {},
          ),
        ),
      );
    }

    await tester.pumpWidget(buildControl(connecting: false));
    AnimatedBuilder animatedBuilder() =>
        tester.widget<AnimatedBuilder>(
          find.byKey(const ValueKey('connection-halo-animation')));
    expect((animatedBuilder().animation as AnimationController).isAnimating,
        isFalse);

    await tester.pumpWidget(buildControl(connecting: true));
    expect((animatedBuilder().animation as AnimationController).isAnimating,
        isTrue);

    await tester.pumpWidget(buildControl(connecting: false));
    expect((animatedBuilder().animation as AnimationController).isAnimating,
        isFalse);
  });

  testWidgets('connection control exposes one actionable semantics node',
      (tester) async {
    final semantics = tester.ensureSemantics();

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
    expect(node.getSemanticsData().hasAction(SemanticsAction.tap), isTrue);
    expect(node.label, 'Connect VPN');
    semantics.dispose();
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
