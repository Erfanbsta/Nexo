import 'package:flutter/foundation.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:nexo_vpn/services/vpn_connection_controller.dart';
import 'package:nexo_vpn/services/vpn_service.dart';

class FakeVpnConnectionPort extends ChangeNotifier
    implements VpnConnectionPort {
  VpnPhase currentPhase = VpnPhase.disconnected;
  String? lastConnectedLink;
  List<String> lastBlockedApps = const [];
  int connectCalls = 0;
  int disconnectCalls = 0;
  int initializeCalls = 0;
  int delayProbeCalls = 0;
  int resetCalls = 0;
  String? lastDelayConfig;
  bool wasDisposed = false;

  @override
  VpnPhase get phase => currentPhase;

  @override
  bool get isConnected => currentPhase == VpnPhase.connected;

  @override
  bool get isBusy =>
      currentPhase == VpnPhase.connecting ||
      currentPhase == VpnPhase.disconnecting;

  @override
  int uploadSpeed = 0;

  @override
  int downloadSpeed = 0;

  @override
  int uploadBytes = 0;

  @override
  int downloadBytes = 0;

  @override
  int durationSeconds = 0;

  @override
  void dispose() {
    wasDisposed = true;
    super.dispose();
  }

  @override
  Future<void> initialize() async {
    initializeCalls++;
  }

  @override
  Future<String> getCoreVersion() async => 'Xray 26.11.9';

  @override
  Future<VlessCapabilities> getCapabilities() async => const VlessCapabilities(
        quickAccessSurfaces: [QuickAccessSurface.quickTile],
        requestAddQuickTile: true,
        killSwitch: true,
      );

  @override
  Future<void> updateOptions(VlessOptions options) async {}

  @override
  Future<QuickTileAddResult> requestAddQuickTile() async =>
      QuickTileAddResult.added;

  @override
  Future<void> connect(String shareLink, {List<String> blockedApps = const []}) async {
    connectCalls++;
    lastConnectedLink = shareLink;
    lastBlockedApps = List<String>.of(blockedApps);
    currentPhase = VpnPhase.connected;
    notifyListeners();
  }

  @override
  Future<int> testCurrentConnection() async => 0;

  @override
  Future<int> testServerDelay(String config) async {
    delayProbeCalls++;
    lastDelayConfig = config;
    return 42;
  }

  @override
  Future<void> resetLocalStateAfterUserConfirmation({
    required bool userConfirmedVpnIsOff,
  }) async {
    resetCalls++;
    if (!userConfirmedVpnIsOff) throw StateError('confirmation required');
    currentPhase = VpnPhase.disconnected;
    notifyListeners();
  }

  @override
  Future<void> disconnect() async {
    disconnectCalls++;
    currentPhase = VpnPhase.disconnected;
    notifyListeners();
  }
}

void main() {
  group('VpnConnectionController', () {
    test('forwards connection state and metrics from the service', () {
      final service = FakeVpnConnectionPort();
      final controller = VpnConnectionController(service: service);
      var notifications = 0;
      controller.addListener(() => notifications++);

      service.currentPhase = VpnPhase.disconnecting;
      service.notifyListeners();
      expect(controller.phase, VpnPhase.disconnecting);
      expect(controller.isBusy, isTrue);
      expect(notifications, 1);

      service.currentPhase = VpnPhase.connected;
      service.uploadSpeed = 120;
      service.downloadSpeed = 450;
      service.durationSeconds = 30;
      service.uploadBytes = 2048;
      service.downloadBytes = 4096;
      service.notifyListeners();

      expect(controller.phase, VpnPhase.connected);
      expect(controller.isConnected, isTrue);
      expect(controller.isBusy, isFalse);
      expect(controller.uploadSpeed, 120);
      expect(controller.downloadSpeed, 450);
      expect(controller.durationSeconds, 30);
      expect(controller.uploadBytes, 2048);
      expect(controller.downloadBytes, 4096);
      expect(notifications, 2);

      controller.dispose();
      expect(service.wasDisposed, isFalse);
    });

    test('delegates initialization, connect, and disconnect', () async {
      final service = FakeVpnConnectionPort();
      final controller = VpnConnectionController(service: service);

      await controller.initialize();
      expect(await controller.getCoreVersion(), 'Xray 26.11.9');
      expect((await controller.getCapabilities()).killSwitch, isTrue);
      await controller.updateOptions(const VlessOptions());
      expect(await controller.requestAddQuickTile(), QuickTileAddResult.added);
      await controller.connect('vless://example', blockedApps: const ['com.example.video']);
      expect(controller.isConnected, isTrue);
      await controller.disconnect();
      final delay = await controller.testServerDelay('{"outbounds":[]}');

      expect(delay, 42);
      expect(service.delayProbeCalls, 1);
      expect(service.lastDelayConfig, '{"outbounds":[]}');
      expect(service.initializeCalls, 1);
      expect(service.connectCalls, 1);
      expect(service.lastConnectedLink, 'vless://example');
      expect(service.lastBlockedApps, ['com.example.video']);
      expect(service.disconnectCalls, 1);
      expect(controller.phase, VpnPhase.disconnected);

      controller.dispose();
      expect(service.wasDisposed, isFalse);
    });

    test('forwards a confirmed reset after a timed-out disconnect', () async {
      final service = FakeVpnConnectionPort()
        ..currentPhase = VpnPhase.disconnecting;
      final controller = VpnConnectionController(service: service);

      await controller.resetLocalStateAfterUserConfirmation(
        userConfirmedVpnIsOff: true,
      );

      expect(service.resetCalls, 1);
      expect(controller.phase, VpnPhase.disconnected);
      controller.dispose();
    });

    test('stops forwarding notifications after disposal', () {
      final service = FakeVpnConnectionPort();
      final controller = VpnConnectionController(service: service);
      var notifications = 0;
      controller.addListener(() => notifications++);

      controller.dispose();
      service.currentPhase = VpnPhase.connected;
      service.notifyListeners();

      expect(notifications, 0);
    });
  });
}
