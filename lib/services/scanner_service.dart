
import 'dart:io';

class ScanResult {
  final String host;
  final int port;
  final bool tcpReachable;
  final bool tlsReachable;
  final Duration elapsed;
  final String? error;

  const ScanResult({
    required this.host,
    required this.port,
    required this.tcpReachable,
    required this.tlsReachable,
    required this.elapsed,
    this.error,
  });
}

class ScannerService {
  Future<ScanResult> scan({
    required String host,
    required int port,
    Duration timeout = const Duration(seconds: 5),
  }) async {
    final stopwatch = Stopwatch()..start();

    Socket? socket;
    SecureSocket? secureSocket;

    var tcp = false;
    var tls = false;
    String? error;

    try {
      socket = await Socket.connect(
        host,
        port,
        timeout: timeout,
      );
      tcp = true;
    } catch (e) {
      error = e.toString();
    } finally {
      socket?.destroy();
    }

    if (tcp) {
      try {
        secureSocket = await SecureSocket.connect(
          host,
          port,
          timeout: timeout,
        );
        tls = true;
      } catch (e) {
        error = e.toString();
      } finally {
        secureSocket?.destroy();
      }
    }

    stopwatch.stop();

    return ScanResult(
      host: host,
      port: port,
      tcpReachable: tcp,
      tlsReachable: tls,
      elapsed: stopwatch.elapsed,
      error: error,
    );
  }
}
