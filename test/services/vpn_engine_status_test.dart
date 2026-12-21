import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/vpn_service.dart';

void main() {
  group('VpnEngineStatus', () {
    test('defaults optional traffic counters to zero', () {
      const status = VpnEngineStatus(
        state: VpnEngineConnectionState.disconnected,
      );

      expect(status.state, VpnEngineConnectionState.disconnected);
      expect(status.upload, 0);
      expect(status.download, 0);
      expect(status.uploadSpeed, 0);
      expect(status.downloadSpeed, 0);
      expect(status.duration, 0);
    });

    test('keeps the engine state and traffic snapshot intact', () {
      const status = VpnEngineStatus(
        state: VpnEngineConnectionState.connected,
        upload: 1200,
        download: 3400,
        uploadSpeed: 12,
        downloadSpeed: 34,
        duration: 56,
      );

      expect(status.state, VpnEngineConnectionState.connected);
      expect(status.upload, 1200);
      expect(status.download, 3400);
      expect(status.uploadSpeed, 12);
      expect(status.downloadSpeed, 34);
      expect(status.duration, 56);
    });
  });
}
