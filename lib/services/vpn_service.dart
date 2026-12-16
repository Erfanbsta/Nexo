
import 'package:flutter_vless/flutter_vless.dart';

class VpnService {
  late final FlutterVless _engine;

  bool _initialized = false;

  String status = 'Disconnected';

  void Function(String status)? onStatusChanged;

  VpnService() {
    _engine = FlutterVless(
      onStatusChanged: (value) {
        status = value.state.toString();
        onStatusChanged?.call(status);
      },
    );
  }

  Future<void> initialize() async {
    if (_initialized) return;

    await _engine.initializeVless();

    _initialized = true;
  }

  Future<void> connect(String shareLink) async {
    final link = shareLink.trim();

    if (link.isEmpty) {
      throw Exception('Server link is empty.');
    }

    final parsed = FlutterVless.parse(link);
    final config = parsed.getFullConfiguration();

    await initialize();

    final permissionGranted = await _engine.requestPermission();

    if (!permissionGranted) {
      throw Exception('VPN permission was not granted.');
    }

    await _engine.startVless(
      remark: parsed.remark,
      config: config,
    );
  }

  Future<void> disconnect() async {
    if (!_initialized) return;

    await _engine.stopVless();
  }

  Future<int> testCurrentConnection() async {
    if (!_initialized) {
      throw Exception('VPN engine is not initialized.');
    }

    return await _engine.getConnectedServerDelay();
  }
}
