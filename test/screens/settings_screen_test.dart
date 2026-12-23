import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_vless/flutter_vless.dart';

import 'package:nexo_vpn/screens/settings_screen.dart';
import 'package:nexo_vpn/services/vpn_service.dart';
import 'package:nexo_vpn/services/dns_profile_customizer.dart';
import 'package:nexo_vpn/widgets/ios_settings.dart';

void main() {
  testWidgets('migration export requires explicit sensitive-data confirmation', (tester) async {
    // The confirmation dialog contains a long security warning; give it enough
    // vertical room so the action buttons remain inside the test viewport.
    tester.view.physicalSize = const Size(1080, 3000);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    var exportCount = 0;
    await tester.pumpWidget(
      MaterialApp(
        home: SettingsScreen(
          servers: const [],
          phase: VpnPhase.disconnected,
          loadCoreVersion: () async => 'Xray 26.11.9',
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
          onExportMigrationSnapshot: () async { exportCount++; },
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Export migration snapshot'));
    await tester.pumpAndSettle();
    expect(find.text('Export migration snapshot?'), findsOneWidget);
    expect(find.textContaining('credentials, subscription URLs, DNS/routing rules'), findsOneWidget);
    expect(exportCount, 0);

    await tester.tap(find.text('Export JSON'));
    await tester.pumpAndSettle();
    expect(exportCount, 1);
    expect(tester.takeException(), isNull);
  });

  testWidgets('long native Core version remains contained on the About page', (tester) async {
    tester.view.physicalSize = const Size(1080, 2400);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      MaterialApp(
        home: SizedBox(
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
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Nexo').first);
    await tester.pumpAndSettle();

    final core = find.text('Core');
    expect(core, findsOneWidget);
    final tile = find.ancestor(of: core, matching: find.byType(IosTile)).first;
    expect(tester.getSize(tile).width, greaterThan(40));
    expect(tester.takeException(), isNull);
  });
}
