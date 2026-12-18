import 'package:flutter/foundation.dart';
import 'package:flutter_vless/flutter_vless.dart';

import 'vpn_service.dart';

/// Coordinates VPN lifecycle access for presentation code.
///
/// The native engine and its state machine remain encapsulated by [VpnService].
/// This controller forwards state changes and exposes only the operations and
/// metrics needed by the app UI.
class VpnConnectionController extends ChangeNotifier {
  VpnConnectionController({VpnConnectionPort? service})
      : _ownsService = service == null,
        _service = service ?? VpnService() {
    _service.addListener(_handleServiceChanged);
  }

  final VpnConnectionPort _service;
  final bool _ownsService;
  bool _disposed = false;

  VpnPhase get phase => _service.phase;
  bool get isConnected => _service.isConnected;
  bool get isBusy => _service.isBusy;
  int get uploadSpeed => _service.uploadSpeed;
  int get downloadSpeed => _service.downloadSpeed;
  int get uploadBytes => _service.uploadBytes;
  int get downloadBytes => _service.downloadBytes;
  int get durationSeconds => _service.durationSeconds;

  Future<void> initialize() => _service.initialize();

  Future<String> getCoreVersion() => _service.getCoreVersion();

  Future<VlessCapabilities> getCapabilities() => _service.getCapabilities();

  Future<void> updateOptions(VlessOptions options) =>
      _service.updateOptions(options);

  Future<QuickTileAddResult> requestAddQuickTile() =>
      _service.requestAddQuickTile();

  Future<void> connect(String shareLink, {List<String> blockedApps = const []}) =>
      _service.connect(shareLink, blockedApps: blockedApps);

  Future<void> disconnect() => _service.disconnect();

  Future<void> resetLocalStateAfterUserConfirmation({
    required bool userConfirmedVpnIsOff,
  }) =>
      _service.resetLocalStateAfterUserConfirmation(
        userConfirmedVpnIsOff: userConfirmedVpnIsOff,
      );

  Future<int> testCurrentConnection() => _service.testCurrentConnection();

  Future<int> testServerDelay(String config) => _service.testServerDelay(config);

  void _handleServiceChanged() {
    if (!_disposed) notifyListeners();
  }

  @override
  void dispose() {
    _disposed = true;
    _service.removeListener(_handleServiceChanged);
    if (_ownsService) {
      _service.dispose();
    }
    super.dispose();
  }
}
