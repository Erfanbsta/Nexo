import 'dart:convert';
import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_vless/flutter_vless.dart';

/// The real state of the VPN, driven only by events from the VPN engine.
enum VpnPhase { disconnected, connecting, connected, disconnecting }

/// An error whose message is safe to show to the user.
/// It never contains a configuration link or credentials.
class VpnException implements Exception {
  final String message;

  const VpnException(this.message);

  @override
  String toString() => message;
}

/// Public contract consumed by the UI-level connection coordinator.
abstract interface class VpnConnectionPort implements Listenable {
  VpnPhase get phase;
  bool get isConnected;
  bool get isBusy;
  int get uploadSpeed;
  int get downloadSpeed;
  int get uploadBytes;
  int get downloadBytes;
  int get durationSeconds;

  Future<void> initialize();
  Future<String> getCoreVersion();
  Future<VlessCapabilities> getCapabilities();
  Future<void> updateOptions(VlessOptions options);
  Future<QuickTileAddResult> requestAddQuickTile();
  Future<void> connect(String shareLink, {List<String> blockedApps = const []});
  Future<void> disconnect();
  Future<void> resetLocalStateAfterUserConfirmation({required bool userConfirmedVpnIsOff});
  Future<int> testCurrentConnection();
  Future<int> testServerDelay(String config);
  void dispose();
}

/// Engine-neutral connection states. Plugin-specific status enums are mapped
/// at the adapter boundary and never escape into the connection coordinator.
enum VpnEngineConnectionState {
  connected,
  connecting,
  disconnecting,
  disconnected,
  unknown,
}

/// Minimal status snapshot consumed by the app connection coordinator.
class VpnEngineStatus {
  const VpnEngineStatus({
    required this.state,
    this.upload = 0,
    this.download = 0,
    this.uploadSpeed = 0,
    this.downloadSpeed = 0,
    this.duration = 0,
  });

  final VpnEngineConnectionState state;
  final int upload;
  final int download;
  final int uploadSpeed;
  final int downloadSpeed;
  final int duration;
}

typedef VpnEngineStatusCallback = void Function(VpnEngineStatus status);

/// Small seam around the native plugin. It deliberately exposes only
/// operations and status data that Nexo currently uses.
abstract interface class VpnEngine {
  Future<void> initialize();
  Future<String> getCoreVersion();
  Future<VlessCapabilities> getCapabilities();
  Future<QuickTileAddResult> requestAddQuickTile();
  Future<bool> requestPermission();
  Future<void> start({
    required String remark,
    required String config,
    required List<String> blockedApps,
  });
  Future<void> stop();
  Future<int> getServerDelay(String config);
  Future<int> getConnectedServerDelay();
}

typedef VpnEngineFactory = VpnEngine Function(
  VlessOptions options,
  VpnEngineStatusCallback onStatusChanged,
);

class FlutterVlessEngine implements VpnEngine {
  FlutterVlessEngine(
    VlessOptions options,
    VpnEngineStatusCallback onStatusChanged,
  ) : _delegate = FlutterVless(
          options: options,
          onStatusChanged: (status) {
            final state = switch (status.connectionState) {
              VlessConnectionState.connected => VpnEngineConnectionState.connected,
              VlessConnectionState.connecting => VpnEngineConnectionState.connecting,
              VlessConnectionState.disconnecting => VpnEngineConnectionState.disconnecting,
              VlessConnectionState.disconnected => VpnEngineConnectionState.disconnected,
              VlessConnectionState.unknown => VpnEngineConnectionState.unknown,
            };
            onStatusChanged(
              VpnEngineStatus(
                state: state,
                upload: status.upload,
                download: status.download,
                uploadSpeed: status.uploadSpeed,
                downloadSpeed: status.downloadSpeed,
                duration: status.duration,
              ),
            );
          },
        );

  final FlutterVless _delegate;

  @override
  Future<void> initialize() => _delegate.initializeVless();
  @override
  Future<String> getCoreVersion() => _delegate.getCoreVersion();
  @override
  Future<VlessCapabilities> getCapabilities() => _delegate.getCapabilities();
  @override
  Future<QuickTileAddResult> requestAddQuickTile() =>
      _delegate.requestAddQuickTile();
  @override
  Future<bool> requestPermission() => _delegate.requestPermission();
  @override
  Future<void> start({
    required String remark,
    required String config,
    required List<String> blockedApps,
  }) =>
      _delegate.startVless(
        remark: remark,
        config: config,
        blockedApps: blockedApps,
      );
  @override
  Future<void> stop() => _delegate.stopVless();
  @override
  Future<int> getServerDelay(String config) =>
      _delegate.getServerDelay(config: config);
  @override
  Future<int> getConnectedServerDelay() =>
      _delegate.getConnectedServerDelay();
}

/// Owns the connection to the VPN engine.
///
/// Rules this class enforces:
///  * "connected" is reported only after the engine itself says CONNECTED.
///  * Only one connect/disconnect operation can run at a time.
///  * Connecting to another server while connected stops the old tunnel first.
///  * Errors are converted to short messages with links removed.
class VpnService extends ChangeNotifier implements VpnConnectionPort {
  VpnService({
    VpnEngineFactory? engineFactory,
    Duration stopTimeout = const Duration(seconds: 8),
  })  : _engineFactory = engineFactory ?? _defaultEngineFactory,
        _stopTimeout = stopTimeout {
    _engine = _engineFactory(_options, _onEngineStatus);
  }

  static VpnEngine _defaultEngineFactory(
    VlessOptions options,
    VpnEngineStatusCallback onStatusChanged,
  ) =>
      FlutterVlessEngine(options, onStatusChanged);

  VlessOptions _options = const VlessOptions(
    notification: NotificationOptions(
      iconResourceType: 'drawable',
      iconResourceName: 'nexo_vpn_notification',
    ),
  );

  final VpnEngineFactory _engineFactory;
  final Duration _stopTimeout;
  static const Duration _connectTimeout = Duration(seconds: 30);

  late VpnEngine _engine;

  Future<void>? _initFuture;
  bool _busy = false;
  bool _delayProbeBusy = false;
  bool _disposed = false;

  VpnPhase _phase = VpnPhase.disconnected;

  // True only after startVless has been requested for the current attempt.
  // Ignore stale DISCONNECTED callbacks during permission/init, but treat an
  // immediate native shutdown after start as a failed connection attempt.
  bool _engineStartRequested = false;

  Completer<void>? _connectWaiter;
  Completer<void>? _stopWaiter;

  int _upload = 0;
  int _download = 0;
  int _uploadSpeed = 0;
  int _downloadSpeed = 0;
  int _durationSeconds = 0;

  @override
  VpnPhase get phase => _phase;
  @override
  bool get isConnected => _phase == VpnPhase.connected;

  /// True while connecting or disconnecting.
  @override
  bool get isBusy =>
      _phase == VpnPhase.connecting || _phase == VpnPhase.disconnecting;

  /// Real counters reported by the engine (bytes / bytes per second / seconds).
  @override
  int get uploadBytes => _upload;
  @override
  int get downloadBytes => _download;
  @override
  int get uploadSpeed => _uploadSpeed;
  @override
  int get downloadSpeed => _downloadSpeed;
  @override
  int get durationSeconds => _durationSeconds;

  @override
  Future<void> initialize() => _ensureInitialized();

  /// Returns the version reported by the loaded native Xray runtime.
  /// This is queried from the runtime rather than inferred from the Dart package.
  @override
  Future<String> getCoreVersion() async {
    await _ensureInitialized();
    return _engine.getCoreVersion();
  }

  @override
  Future<VlessCapabilities> getCapabilities() async {
    await _ensureInitialized();
    return _engine.getCapabilities();
  }

  @override
  Future<QuickTileAddResult> requestAddQuickTile() async {
    await _ensureInitialized();
    return _engine.requestAddQuickTile();
  }

  /// Recreates the native bridge with persisted options. This is intentionally
  /// restricted to a fully disconnected session so live tunnel state is never
  /// disrupted by a Settings change.
  @override
  /// FlutterVless exposes no per-instance dispose/close method. Its
  /// Android method-channel adapter owns one status subscription and cancels
  /// the previous subscription when a new engine is initialized. Reuse the
  /// current wrapper for identical options; replace it only for real changes.
  Future<void> updateOptions(VlessOptions options) async {
    final unchanged =
        jsonEncode(_options.toMap()) == jsonEncode(options.toMap());
    if (unchanged) {
      if (_phase == VpnPhase.disconnected && !_busy && !_delayProbeBusy) {
        await _ensureInitialized();
      }
      return;
    }
    options.validate();
    if (_phase != VpnPhase.disconnected || _busy || _delayProbeBusy) {
      throw const VpnException(
        'Disconnect the VPN before changing engine settings.',
      );
    }
    final previous = _options;
    _options = options;
    _engine = _engineFactory(options, _onEngineStatus);
    _initFuture = null;
    try {
      await _ensureInitialized();
    } catch (_) {
      _options = previous;
      _engine = _engineFactory(previous, _onEngineStatus);
      _initFuture = null;
      try {
        await _ensureInitialized();
      } catch (_) {
        // Preserve the original initialization failure for the caller.
      }
      rethrow;
    }
  }

  Future<void> _ensureInitialized() async {
    final existing = _initFuture;
    if (existing != null) return existing;

    final future = _engine.initialize();
    _initFuture = future;

    try {
      await future;
    } catch (_) {
      _initFuture = null;
      rethrow;
    }
  }

  // ---------------------------------------------------------------------------
  // Engine events
  // ---------------------------------------------------------------------------

  void _onEngineStatus(VpnEngineStatus status) {
    if (_disposed) return;

    switch (status.state) {
      case VpnEngineConnectionState.connected:
        // Ignore late "connected" events while we are tearing the tunnel down.
        if (_phase == VpnPhase.disconnecting) return;

        _upload = status.upload;
        _download = status.download;
        _uploadSpeed = status.uploadSpeed;
        _downloadSpeed = status.downloadSpeed;
        _durationSeconds = status.duration;
        _phase = VpnPhase.connected;

        final waiter = _connectWaiter;
        if (waiter != null && !waiter.isCompleted) waiter.complete();
        _notify();
        break;

      case VpnEngineConnectionState.connecting:
        if (_phase == VpnPhase.disconnecting) return;
        _engineStartRequested = true;
        _phase = VpnPhase.connecting;
        _notify();
        break;

      case VpnEngineConnectionState.disconnecting:
        // A connection attempt that immediately enters DISCONNECTING has
        // already failed. Complete the pending connect future now instead of
        // making the UI wait for the full connection timeout.
        final earlyConnectWaiter = _connectWaiter;
        if (_phase == VpnPhase.connecting &&
            earlyConnectWaiter != null &&
            !earlyConnectWaiter.isCompleted) {
          earlyConnectWaiter.completeError(
            const VpnException(
              'The VPN engine stopped while connecting. '
              'Check the server settings and try again.',
            ),
          );
        }
        _phase = VpnPhase.disconnecting;
        _notify();
        break;

      case VpnEngineConnectionState.disconnected:
        if (_phase == VpnPhase.connecting && !_engineStartRequested) {
          // Stale event from before this attempt started.
          return;
        }

        final wasConnecting = _phase == VpnPhase.connecting;
        _engineStartRequested = false;
        _resetStats();
        _phase = VpnPhase.disconnected;

        final connectWaiter = _connectWaiter;
        if (wasConnecting &&
            connectWaiter != null &&
            !connectWaiter.isCompleted) {
          connectWaiter.completeError(
            const VpnException(
              'The VPN engine stopped while connecting. '
              'Check the server settings and try again.',
            ),
          );
        }

        final stopWaiter = _stopWaiter;
        if (stopWaiter != null && !stopWaiter.isCompleted) {
          stopWaiter.complete();
        }
        _notify();
        break;

      case VpnEngineConnectionState.unknown:
        break;
    }
  }

  // ---------------------------------------------------------------------------
  // Public actions
  // ---------------------------------------------------------------------------

  /// Connects to [shareLink]. If a tunnel is already up it is stopped first.
  /// Completes only after the engine confirms CONNECTED, otherwise throws a
  /// [VpnException].
  @override
  Future<void> connect(String shareLink, {List<String> blockedApps = const []}) async {
    if (_busy || _delayProbeBusy) {
      throw const VpnException(
        'Another VPN operation is still in progress. Please wait.',
      );
    }

    _busy = true;

    try {
      final prepared = _prepare(shareLink);

      if (_phase != VpnPhase.disconnected) {
        await _stopAndWait();
      }

      // Show "connecting" immediately, including while the system VPN
      // permission dialog is open.
      _engineStartRequested = false;
      _phase = VpnPhase.connecting;
      _notify();

      await _ensureInitialized();

      final granted = await _engine.requestPermission();
      if (!granted) {
        throw const VpnException('VPN permission was not granted.');
      }

      final waiter = Completer<void>();
      // Avoid an "unhandled error" if the engine fails before we start waiting.
      waiter.future.ignore();
      _connectWaiter = waiter;

      try {
        // From this point, DISCONNECTED belongs to the active start attempt
        // even if the engine never emitted CONNECTING first.
        _engineStartRequested = true;
        await _engine.start(
          remark: prepared.remark,
          config: prepared.config,
          blockedApps: List<String>.unmodifiable(blockedApps),
        );
        await waiter.future.timeout(_connectTimeout);
      } on TimeoutException {
        await _forceStop();
        throw const VpnException(
          'The connection timed out. The server may be offline or blocked.',
        );
      } on VpnException {
        await _forceStop();
        rethrow;
      } catch (e) {
        await _forceStop();
        throw VpnException(_friendly(e, 'Connection failed'));
      } finally {
        _connectWaiter = null;
        _engineStartRequested = false;
      }
    } on VpnException {
      rethrow;
    } catch (e) {
      throw VpnException(_friendly(e, 'Connection failed'));
    } finally {
      // If we failed before the engine was started, leave "connecting".
      if (_phase == VpnPhase.connecting && _connectWaiter == null) {
        _phase = VpnPhase.disconnected;
        _notify();
      }
      _busy = false;
    }
  }

  @override
  Future<void> disconnect() async {
    if (_busy || _delayProbeBusy) {
      throw const VpnException(
        'Another VPN operation is still in progress. Please wait.',
      );
    }

    _busy = true;

    try {
      await _stopAndWait();
    } on VpnException {
      rethrow;
    } catch (e) {
      throw VpnException(_friendly(e, 'Disconnect failed'));
    } finally {
      _busy = false;
    }
  }

  /// Measures delay through the active tunnel. Returns milliseconds, or a
  /// negative value if the probe failed.
  @override
  Future<void> resetLocalStateAfterUserConfirmation({
    required bool userConfirmedVpnIsOff,
  }) async {
    if (!userConfirmedVpnIsOff) {
      throw const VpnException(
        'Confirm that Android reports Nexo as disconnected before resetting.',
      );
    }
    if (_phase != VpnPhase.disconnecting || _busy) {
      throw const VpnException('There is no timed-out disconnect to reset.');
    }

    // flutter_vless does not expose a synchronous Android active-tunnel query.
    // This action therefore requires an explicit user confirmation in the UI.
    _stopWaiter = null;
    _phase = VpnPhase.disconnected;
    _resetStats();
    _engineStartRequested = false;
    _notify();
  }

  @override
  Future<int> testCurrentConnection() async {
    if (!isConnected) {
      throw const VpnException('Connect first to test the connection.');
    }

    return _engine.getConnectedServerDelay();
  }

  /// Measures real proxy delay using the supplied saved Xray profile without
  /// establishing the device VPN tunnel. The native engine runs an isolated
  /// profile probe and returns the HTTP probe latency in milliseconds.
  @override
  Future<int> testServerDelay(String config) async {
    // Per-profile probes start a separate native runtime. Never run one while
    // the device VPN tunnel is active; this avoids competing with its core.
    if (_phase != VpnPhase.disconnected) {
      throw const VpnException(
        'Disconnect the VPN before testing an individual server delay.',
      );
    }
    if (_busy || isBusy) {
      throw const VpnException(
        'Wait until the VPN connection operation has finished.',
      );
    }
    if (_delayProbeBusy) {
      throw const VpnException('A delay test is already running.');
    }
    final profile = config.trim();
    if (profile.isEmpty) {
      throw const VpnException('The server configuration is empty.');
    }

    _delayProbeBusy = true;
    try {
      await _ensureInitialized();
      return await _engine.getServerDelay(profile);
    } catch (e) {
      if (e is VpnException) rethrow;
      throw VpnException(_friendly(e, 'Delay test failed'));
    } finally {
      _delayProbeBusy = false;
    }
  }

  // ---------------------------------------------------------------------------
  // Internals
  // ---------------------------------------------------------------------------

  ({String remark, String config}) _prepare(String shareLink) {
    final link = shareLink.trim();

    if (link.isEmpty) {
      throw const VpnException('Server link is empty.');
    }

    try {
      final parsed = FlutterVless.parse(link);
      return (remark: parsed.remark, config: parsed.getFullConfiguration());
    } catch (_) {
      throw const VpnException(
        'This configuration could not be read. '
        'Make sure the link is complete and valid.',
      );
    }
  }

  Future<void> _stopAndWait() async {
    if (_phase == VpnPhase.disconnected) return;

    final previous = _phase;
    final waiter = Completer<void>();
    _stopWaiter = waiter;

    _phase = VpnPhase.disconnecting;
    _notify();

    try {
      await _engine.stop();
    } catch (e) {
      _stopWaiter = null;

      // The native callback is authoritative. If DISCONNECTED arrived before
      // stopVless reported an error, do not resurrect the previous state.
      if (_phase == VpnPhase.disconnected) return;

      if (_phase == VpnPhase.disconnecting) {
        _phase = previous;
        _notify();
      }
      throw VpnException(_friendly(e, 'Disconnect failed'));
    }

    try {
      await waiter.future.timeout(_stopTimeout);
    } on TimeoutException {
      // A completed stop command is not proof that the native VPN tunnel has
      // stopped. Keep the state as disconnecting until the engine confirms it.
      throw const VpnException(
        'Could not confirm that the VPN tunnel disconnected. '
        'Check the system VPN status and try again.',
      );
    } finally {
      _stopWaiter = null;
    }

    // The DISCONNECTED event is the only place that marks the tunnel stopped
    // and clears traffic counters.
  }

  Future<void> _forceStop() async {
    if (_phase == VpnPhase.disconnected) return;

    // A stop command is only a request. Keep the UI in DISCONNECTING until
    // the native engine confirms DISCONNECTED through its status callback.
    final waiter = Completer<void>();
    _stopWaiter = waiter;
    _phase = VpnPhase.disconnecting;
    _notify();

    try {
      await _engine.stop();
      await waiter.future.timeout(_stopTimeout);
    } on TimeoutException {
      // A timeout means the engine did not confirm shutdown. Do not report
      // DISCONNECTED or clear traffic/session data: Android may still have
      // an active tunnel. Keep DISCONNECTING so the UI blocks a new connection
      // until a later engine event or explicit retry confirms the stop.
      debugPrint('VPN cleanup stop was not confirmed by the engine.');
    } catch (e) {
      // stopVless throwing is also not evidence that the tunnel has stopped.
      // Preserve DISCONNECTING and metrics; allow the user to retry disconnect.
      debugPrint('VPN cleanup stop failed: ${_sanitize(e.toString())}');
    } finally {
      _stopWaiter = null;
    }
  }

  void _resetStats() {
    _upload = 0;
    _download = 0;
    _uploadSpeed = 0;
    _downloadSpeed = 0;
    _durationSeconds = 0;
  }

  void _notify() {
    if (!_disposed) notifyListeners();
  }

  static final RegExp _linkPattern = RegExp(r'[A-Za-z][A-Za-z0-9+.\-]*://\S+');

  static String _sanitize(String text) =>
      text.replaceAll(_linkPattern, '<link>');

  static String _friendly(Object error, String prefix) {
    var text = _sanitize(error.toString()).trim();

    if (text.startsWith('Exception: ')) {
      text = text.substring('Exception: '.length);
    }

    if (text.length > 200) {
      text = '${text.substring(0, 200)}...';
    }

    return text.isEmpty ? prefix : '$prefix: $text';
  }

  @override
  void dispose() {
    _disposed = true;
    super.dispose();
  }
}
