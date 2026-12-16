import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/scanner_service.dart';

void main() {
  group('ScannerService', () {
    test('reports TCP reachability and distinguishes a non-TLS endpoint', () async {
      final server = await ServerSocket.bind(InternetAddress.loopbackIPv4, 0);
      final subscription = server.listen((socket) {
        socket.destroy();
      });

      try {
        final result = await ScannerService().scan(
          host: InternetAddress.loopbackIPv4.address,
          port: server.port,
          timeout: const Duration(seconds: 2),
        );

        expect(result.tcpReachable, isTrue);
        expect(result.tlsReachable, isFalse);
        expect(result.host, InternetAddress.loopbackIPv4.address);
        expect(result.port, server.port);
        expect(result.elapsed, isA<Duration>());
      } finally {
        await subscription.cancel();
        await server.close();
      }
    });

    test('returns an unreachable result when the port is closed', () async {
      final server = await ServerSocket.bind(InternetAddress.loopbackIPv4, 0);
      final port = server.port;
      await server.close();

      final result = await ScannerService().scan(
        host: InternetAddress.loopbackIPv4.address,
        port: port,
        timeout: const Duration(seconds: 1),
      );

      expect(result.tcpReachable, isFalse);
      expect(result.tlsReachable, isFalse);
      expect(result.error, isNotNull);
    });
  });
}
