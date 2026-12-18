import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_vless/flutter_vless.dart';

import 'package:nexo_vpn/screens/settings_screen.dart';
import 'package:nexo_vpn/screens/settings/dns_page.dart';
import 'package:nexo_vpn/services/dns_profile_customizer.dart';
import 'package:nexo_vpn/services/vpn_service.dart';

void main() {
  testWidgets('DNS page saves and selects the tapped resolver', (tester) async {
    NexoDnsMode? saved;
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: TextButton(
              onPressed: () => Navigator.of(context).push<NexoDnsMode>(
                CupertinoPageRoute<NexoDnsMode>(
                  builder: (_) => DnsPage(
                    selectedMode: NexoDnsMode.profile,
                    onSave: (mode) async => saved = mode,
                  ),
                ),
              ),
              child: const Text('Open DNS'),
            ),
          ),
        ),
      ),
    );

    await tester.tap(find.text('Open DNS'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Cloudflare').first);
    await tester.pumpAndSettle();

    expect(saved, NexoDnsMode.cloudflare);
    expect(find.text('Open DNS'), findsOneWidget);
  });

  testWidgets('engine switch rolls back when autosave fails', (tester) async {
    const options = VlessOptions();
    final initialValue = options.reconnect.enabled;
    await tester.pumpWidget(
      MaterialApp(
        home: SettingsScreen(
          servers: const [],
          phase: VpnPhase.disconnected,
          loadCoreVersion: () async => 'Xray 26.11.9',
          vpnOptions: options,
          capabilities: const VlessCapabilities(),
          onSaveVpnOptions: (_) async => throw Exception('storage unavailable'),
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
    );
    await tester.pumpAndSettle();

    final firstSwitch = find.byType(CupertinoSwitch).first;
    await tester.tap(firstSwitch);
    await tester.pump();
    await tester.pumpAndSettle();

    expect(tester.widget<CupertinoSwitch>(firstSwitch).value, initialValue);
    expect(find.textContaining('Could not save VPN settings'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
