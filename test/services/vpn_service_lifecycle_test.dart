import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:nexo_vpn/services/vpn_service.dart';

const testLink =
    'vless://00000000-0000-4000-8000-000000000000@example.com:443?encryption=none&type=tcp#Lifecycle';

class LifecycleFakeEngine implements VpnEngine {
  LifecycleFakeEngine(this.emit);
  final VpnEngineStatusCallback emit;
  bool permissionGranted = true;
  bool disconnectDuringPermission = false;
  bool failStart = false;
  bool disconnectImmediatelyOnStart = false;
  bool confirmStop = true;
  bool emitConnectedDuringStop = false;
  int startCalls = 0;
  int stopCalls = 0;

  @override
  Future<void> initialize() async {}
  @override
  Future<String> getCoreVersion() async => 'fake';
  @override
  Future<VlessCapabilities> getCapabilities() async => const VlessCapabilities();
  @override
  Future<QuickTileAddResult> requestAddQuickTile() async =>
      QuickTileAddResult.unsupported;
  @override
  Future<bool> requestPermission() async {
    if (disconnectDuringPermission) {
      emit(
        const VpnEngineStatus(
          state: VpnEngineConnectionState.disconnected,
        ),
      );
    }
    return permissionGranted;
  }
  @override
  Future<void> start({
    required String remark,
    required String config,
    required List<String> blockedApps,
  }) async {
    startCalls++;
    if (failStart) throw Exception('native start failed');
    if (disconnectImmediatelyOnStart) {
      emit(
        const VpnEngineStatus(
          state: VpnEngineConnectionState.disconnected,
        ),
      );
      return;
    }
    emit(
      const VpnEngineStatus(
        state: VpnEngineConnectionState.connecting,
      ),
    );
    emit(const VpnEngineStatus(
      state: VpnEngineConnectionState.connected,
      upload: 100,
      download: 200,
      uploadSpeed: 11,
      downloadSpeed: 22,
      duration: 7,
    ));
  }
  @override
  Future<void> stop() async {
    stopCalls++;
    if (emitConnectedDuringStop) {
      emit(
        const VpnEngineStatus(
          state: VpnEngineConnectionState.connected,
        ),
      );
    }
    if (confirmStop) {
      emit(
        const VpnEngineStatus(
          state: VpnEngineConnectionState.disconnected,
        ),
      );
    }
  }
  @override
  Future<int> getServerDelay(String config) async => 35;
  @override
  Future<int> getConnectedServerDelay() async => 28;
}

void main() {
  group('VpnService lifecycle', () {
    late LifecycleFakeEngine engine;
    late VpnService service;

    setUp(() {
      service = VpnService(
        engineFactory: (_, callback) => engine = LifecycleFakeEngine(callback),
        stopTimeout: const Duration(milliseconds: 10),
      );
    });

    tearDown(() => service.dispose());

    test('connect reports connected only after engine status and exposes metrics',
        () async {
      await service.connect(testLink);
      expect(service.phase, VpnPhase.connected);
      expect(service.isConnected, isTrue);
      expect(service.uploadBytes, 100);
      expect(service.downloadBytes, 200);
      expect(service.uploadSpeed, 11);
      expect(service.downloadSpeed, 22);
      expect(service.durationSeconds, 7);
      expect(engine.startCalls, 1);
    });

    test('switching while connected stops the old tunnel before starting the new one',
        () async {
      const nextLink =
          'vless://00000000-0000-4000-8000-000000000001@next.example:443?encryption=none&type=tcp#Next';

      await service.connect(testLink);
      expect(service.phase, VpnPhase.connected);
      expect(engine.startCalls, 1);

      await service.connect(nextLink);

      expect(engine.stopCalls, 1);
      expect(engine.startCalls, 2);
      expect(service.phase, VpnPhase.connected);
      expect(service.isConnected, isTrue);
    });

    test('denied VPN permission never starts engine and returns disconnected',
        () async {
      engine.permissionGranted = false;
      await expectLater(service.connect(testLink), throwsA(isA<VpnException>()));
      expect(engine.startCalls, 0);
      expect(service.phase, VpnPhase.disconnected);
      expect(service.isBusy, isFalse);
    });

    test('native start failure is sanitized and leaves service recoverable',
        () async {
      engine.failStart = true;
      await expectLater(service.connect(testLink), throwsA(isA<VpnException>()));
      expect(service.phase, VpnPhase.disconnected);
      expect(service.isBusy, isFalse);
      expect(engine.stopCalls, 1);
    });

    test(
      'immediate DISCONNECTED after native start fails without waiting for timeout',
      () async {
      engine.disconnectImmediatelyOnStart = true;

      await expectLater(
        service.connect(testLink),
        throwsA(
          isA<VpnException>().having(
            (error) => error.message,
            'message',
            contains('engine stopped while connecting'),
          ),
        ),
      );

      expect(service.phase, VpnPhase.disconnected);
      expect(service.isBusy, isFalse);
      expect(engine.startCalls, 1);
    });

    test('stale DISCONNECTED during VPN permission does not cancel connect',
        () async {
      engine.disconnectDuringPermission = true;

      await service.connect(testLink);

      expect(service.phase, VpnPhase.connected);
      expect(engine.startCalls, 1);
    });

    test('late CONNECTED event cannot resurrect a stopping session', () async {
      await service.connect(testLink);
      engine.emitConnectedDuringStop = true;

      await service.disconnect();

      expect(service.phase, VpnPhase.disconnected);
      expect(service.isConnected, isFalse);
    });

    test('confirmed disconnect clears session counters', () async {
      await service.connect(testLink);
      await service.disconnect();
      expect(service.phase, VpnPhase.disconnected);
      expect(service.isConnected, isFalse);
      expect(service.uploadBytes, 0);
      expect(service.downloadBytes, 0);
      expect(service.uploadSpeed, 0);
      expect(service.downloadSpeed, 0);
      expect(service.durationSeconds, 0);
    });

    test('unconfirmed disconnect stays disconnecting and blocks reconnect',
        () async {
      await service.connect(testLink);
      engine.confirmStop = false;
      await expectLater(service.disconnect(), throwsA(isA<VpnException>()));
      expect(service.phase, VpnPhase.disconnecting);
      await expectLater(service.connect(testLink), throwsA(isA<VpnException>()));
      expect(engine.startCalls, 1);
    });
  });
}
