import 'package:flutter/foundation.dart';
import 'package:flutter_vless/flutter_vless.dart';

import 'storage_service.dart';

/// Owns persistence for the legacy flutter_vless engine options only.
/// This adapter is intentionally outside the domain settings contract so the
/// native Xray engine can replace it without changing app preference models.
class VpnEngineOptionsRepository {
  VpnEngineOptionsRepository({StorageService? storage})
      : _storage = storage ?? StorageService();

  final StorageService _storage;

  Future<VpnEngineOptionsSnapshot> load() async {
    try {
      return VpnEngineOptionsSnapshot(
        options: await _storage.loadVpnOptions(),
        readFailed: false,
      );
    } catch (_) {
      debugPrint('Could not load VPN engine options; using safe defaults.');
      return const VpnEngineOptionsSnapshot(
        options: VlessOptions(
          notification: NotificationOptions(
            iconResourceType: 'drawable',
            iconResourceName: 'nexo_vpn_notification',
          ),
        ),
        readFailed: true,
      );
    }
  }

  Future<void> save(VlessOptions options) => _storage.saveVpnOptions(options);
}

class VpnEngineOptionsSnapshot {
  const VpnEngineOptionsSnapshot({
    required this.options,
    required this.readFailed,
  });

  final VlessOptions options;
  final bool readFailed;
}
