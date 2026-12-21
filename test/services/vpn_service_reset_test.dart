import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:nexo_vpn/services/vpn_service.dart';

class NeverDisconnectingEngine implements VpnEngine {
  NeverDisconnectingEngine(this.onStatusChanged);

  final VpnEngineStatusCallback onStatusChanged;

  @override
  Future<void> initialize() async {}

  @override
  Future<String> getCoreVersion() async => 'Xray test';

  @override
  Future<VlessCapabilities> getCapabilities() async => const VlessCapabilities();

  @override
  Future<QuickTileAddResult> requestAddQuickTile() async =>
      QuickTileAddResult.unsupported;

  @override
  Future<bool> requestPermission() async => true;

  @override
  Future<void> start({
    required String remark,
    required String config,
    required List<String> blockedApps,
  }) async {
    onStatusChanged(const VpnEngineStatus(
      state: VpnEngineConnectionState.connecting,
    ));
    onStatusChanged(const VpnEngineStatus(
      state: VpnEngineConnectionState.connected,
    ));
  }

  @override
  Future<void> stop() async {
    // Deliberately never emits DISCONNECTED to simulate a stuck native service.
  }

  @override
  Future<int> getServerDelay(String config) async => 0;

  @override
  Future<int> getConnectedServerDelay() async => 0;
}

void main() {
  test('a confirmed local reset recovers from a stop timeout', () async {
    final service = VpnService(
      engineFactory: (_, onStatusChanged) =>
          NeverDisconnectingEngine(onStatusChanged),
      stopTimeout: const Duration(milliseconds: 5),
    );

    await service.connect(
      'vless://00000000-0000-4000-8000-000000000000@example.com:443?encryption=none&type=tcp#Test',
    );
    expect(service.phase, VpnPhase.connected);

    await expectLater(service.disconnect(), throwsA(isA<VpnException>()));
    expect(service.phase, VpnPhase.disconnecting);

    await service.resetLocalStateAfterUserConfirmation(
      userConfirmedVpnIsOff: true,
    );
    expect(service.phase, VpnPhase.disconnected);
    expect(service.isConnected, isFalse);

    service.dispose();
  });

  test('reuses the engine when VPN options are unchanged', () async {
    var factoryCalls = 0;
    final service = VpnService(
      engineFactory: (_, onStatusChanged) {
        factoryCalls++;
        return NeverDisconnectingEngine(onStatusChanged);
      },
    );
    const sameOptions = VlessOptions(
      notification: NotificationOptions(
        iconResourceType: 'drawable',
        iconResourceName: 'nexo_vpn_notification',
      ),
    );

    await service.updateOptions(sameOptions);
    expect(factoryCalls, 1);

    const changedOptions = VlessOptions(
      notification: NotificationOptions(
        iconResourceType: 'drawable',
        iconResourceName: 'nexo_vpn_notification_alt',
      ),
    );
    await service.updateOptions(changedOptions);
    expect(factoryCalls, 2);

    service.dispose();
  });

  test('local reset cannot run without explicit user confirmation', () async {
    final service = VpnService(
      engineFactory: (_, onStatusChanged) =>
          NeverDisconnectingEngine(onStatusChanged),
      stopTimeout: const Duration(milliseconds: 5),
    );

    await service.connect(
      'vless://00000000-0000-4000-8000-000000000000@example.com:443?encryption=none&type=tcp#Test',
    );
    await expectLater(service.disconnect(), throwsA(isA<VpnException>()));

    await expectLater(
      service.resetLocalStateAfterUserConfirmation(
        userConfirmedVpnIsOff: false,
      ),
      throwsA(isA<VpnException>()),
    );
    expect(service.phase, VpnPhase.disconnecting);

    service.dispose();
  });
}
