import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_vless/flutter_vless.dart';

import 'package:nexo_vpn/screens/settings_screen.dart';
import 'package:nexo_vpn/services/vpn_service.dart';
import 'package:nexo_vpn/services/dns_profile_customizer.dart';

void main() {
  testWidgets('long native Core version does not collapse the Settings row', (tester) async {
    tester.view.physicalSize = const Size(1080, 2400);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: SizedBox(
            width: 360,
            child: SettingsScreen(
              servers: const [],
              phase: VpnPhase.disconnected,
              loadCoreVersion: () async =>
                  'Xray 26.11.9 (Xray, Penetrates Everything.) v26.11.9 (go1.xx linux/arm64)',
              vpnOptions: const VlessOptions(),
              capabilities: const VlessCapabilities(),
              onSaveVpnOptions: (_) async {},
              onAddQuickTile: () async => QuickTileAddResult.unsupported,
              dnsMode: NexoDnsMode.profile,
              onSaveDnsMode: (_) async {},
              routingRulesText: '',
              onSaveRoutingRules: (_) async {},
              blockedApps: const [],
              onSaveBlockedApps: (_) async {},
              subscriptionUserAgent: '',
              onSaveSubscriptionUserAgent: (_) async {},
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    final core = find.text('Core');
    expect(core, findsOneWidget);
    final titleColumn = find.ancestor(of: core, matching: find.byType(Column)).first;
    expect(tester.getSize(titleColumn).width, greaterThan(40));
    expect(tester.takeException(), isNull);
  });
}
