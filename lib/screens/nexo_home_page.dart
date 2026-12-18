import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:qr_flutter/qr_flutter.dart';
import 'package:flutter_vless/flutter_vless.dart';

import '../models/server_model.dart';
import '../models/ping_result.dart';
import '../services/storage_service.dart';
import '../services/server_profile_repository.dart';
import '../services/vpn_service.dart';
import '../services/vpn_connection_controller.dart';
import '../services/configuration_parser_service.dart';
import '../services/dns_profile_customizer.dart';
import '../services/routing_profile_customizer.dart';
import '../services/ping_profile_builder.dart';
import '../services/subscription_reconciler.dart';
import '../widgets/nexo_logo.dart';
import '../widgets/panel.dart';
import '../widgets/server_card.dart';
import '../widgets/add_server_dialog.dart';
import '../widgets/server_text_entry_dialog.dart';
import 'settings_screen.dart';
import '../theme/app_colors.dart';

enum _SubscriptionRefreshRoute { viaVpn, disconnectAndDirect }

class NexoHomePage extends StatefulWidget {
  const NexoHomePage({super.key});

  @override
  State<NexoHomePage> createState() => _NexoHomePageState();
}

class _NexoHomePageState extends State<NexoHomePage> {
  final StorageService _storage = StorageService();
  final ServerProfileRepository _profileRepository = ServerProfileRepository();
  final VpnConnectionController _connection = VpnConnectionController();
  VlessOptions _vpnOptions = const VlessOptions(
    notification: NotificationOptions(
      iconResourceType: 'drawable',
      iconResourceName: 'nexo_vpn_notification',
    ),
  );
  VlessCapabilities _vpnCapabilities = const VlessCapabilities();
  NexoDnsMode _dnsMode = NexoDnsMode.profile;
  String _routingRulesText = '';
  List<String> _blockedApps = const [];
  String _subscriptionUserAgent = '';
  final ConfigurationParserService _configurationParser =
      ConfigurationParserService();

  List<ServerModel> _servers = [];
  String? _selectedServerId;

  bool _loading = true;
  bool _storageLoadFailed = false;
  bool _refreshingSubscriptions = false;
  bool _pingingAllServers = false;
  final Map<String, PingResult> _pingResults = {};
  final Set<String> _pingingServers = {};

  int _currentTab = 0;

  ServerModel? get _selectedServer {
    for (final server in _servers) {
      if (server.id == _selectedServerId) return server;
    }
    return null;
  }

  bool get _connected => _connection.phase == VpnPhase.connected;
  bool get _connecting => _connection.phase == VpnPhase.connecting ||
      _connection.phase == VpnPhase.disconnecting;
  bool get _disconnecting => _connection.phase == VpnPhase.disconnecting;

  @override
  void initState() {
    super.initState();

    _connection.addListener(_handleVpnStateChanged);
    _handleVpnStateChanged();

    // Subscribe to native VPN status as soon as the app starts. This lets the
    // UI recover the live tunnel state after Flutter activity/process recreation.
    _initializeVpn();
    _loadData();
  }

  Future<void> _initializeVpn() async {
    var storageReadFailed = false;

    Future<T> readOrDefault<T>(
      Future<T> future,
      T fallback,
      String key,
    ) async {
      try {
        return await future;
      } catch (error) {
        storageReadFailed = true;
        debugPrint('Could not load $key; using its default: $error');
        return fallback;
      }
    }

    const defaultOptions = VlessOptions(
      notification: NotificationOptions(
        iconResourceType: 'drawable',
        iconResourceName: 'nexo_vpn_notification',
      ),
    );

    final values = await Future.wait<Object?>([
      readOrDefault(_storage.loadVpnOptions(), defaultOptions, 'VPN options'),
      readOrDefault<String?>(_storage.loadDnsMode(), null, 'DNS mode'),
      readOrDefault<String?>(_storage.loadRoutingRules(), null, 'routing rules'),
      readOrDefault<List<String>>(_storage.loadBlockedApps(), const [], 'split-tunnelling apps'),
      readOrDefault<String?>(_storage.loadSubscriptionUserAgent(), null, 'subscription User-Agent'),
    ]);

    final options = values[0] as VlessOptions;
    final dnsMode = NexoDnsMode.fromStorage(values[1] as String?);
    final routingRulesText = values[2] as String? ?? '';
    final blockedApps = values[3] as List<String>;
    final subscriptionUserAgent = values[4] as String? ?? '';

    // Initialize the native status listener even if a persisted preference is
    // malformed or the first options reconfiguration fails.
    try {
      await _connection.updateOptions(options);
    } catch (error) {
      // updateOptions restores the previous default options on failure.
      // The unconditional initialize below reattaches the native status listener.
      debugPrint('VPN options could not be applied during startup: $error');
    }

    VlessCapabilities capabilities;
    try {
      await _connection.initialize();
      capabilities = await _connection.getCapabilities();
    } catch (error) {
      debugPrint('VPN capabilities unavailable during startup: $error');
      capabilities = const VlessCapabilities();
    }

    if (!mounted) return;
    setState(() {
      _vpnOptions = options;
      _vpnCapabilities = capabilities;
      _dnsMode = dnsMode;
      _routingRulesText = routingRulesText;
      _blockedApps = blockedApps;
      _subscriptionUserAgent = subscriptionUserAgent;
    });
    if (storageReadFailed) {
      _showMessage('Some saved settings could not be read. Safe defaults were loaded.');
    }
  }

  Future<void> _saveVpnOptions(VlessOptions options) async {
    if (_connection.phase != VpnPhase.disconnected) {
      throw const VpnException(
        'Disconnect the VPN before changing engine settings.',
      );
    }
    final previous = _vpnOptions;
    try {
      await _storage.saveVpnOptions(options);
      await _connection.updateOptions(options);
      final capabilities = await _connection.getCapabilities();
      if (!mounted) return;
      setState(() {
        _vpnOptions = options;
        _vpnCapabilities = capabilities;
      });
    } catch (_) {
      await _storage.saveVpnOptions(previous);
      rethrow;
    }
  }

  Future<QuickTileAddResult> _addQuickTile() =>
      _connection.requestAddQuickTile();

  Future<void> _saveDnsMode(NexoDnsMode mode) async {
    if (_connection.phase != VpnPhase.disconnected) {
      throw const VpnException(
        'Disconnect the VPN before changing DNS settings.',
      );
    }
    await _storage.saveDnsMode(mode.name);
    if (!mounted) return;
    setState(() => _dnsMode = mode);
  }

  Future<void> _saveRoutingRules(String rulesText) async {
    if (_connection.phase != VpnPhase.disconnected) {
      throw const VpnException(
        'Disconnect the VPN before changing routing rules.',
      );
    }
    NexoRoutingRule.parseText(rulesText);
    await _storage.saveRoutingRules(rulesText);
    if (!mounted) return;
    setState(() => _routingRulesText = rulesText);
  }

  Future<void> _saveBlockedApps(List<String> packageNames) async {
    if (_connection.phase != VpnPhase.disconnected) {
      throw const VpnException(
        'Disconnect the VPN before changing split-tunneling apps.',
      );
    }
    final normalized = packageNames
        .map((item) => item.trim())
        .where((item) => item.isNotEmpty && item != 'com.nexo.nexo_vpn')
        .toSet()
        .toList()
      ..sort();
    await _storage.saveBlockedApps(normalized);
    if (!mounted) return;
    setState(() => _blockedApps = normalized);
  }

  Future<void> _saveSubscriptionUserAgent(String userAgent) async {
    final normalized =
        ConfigurationParserService.normalizeSubscriptionUserAgent(userAgent);
    await _storage.saveSubscriptionUserAgent(normalized);
    if (!mounted) return;
    setState(() => _subscriptionUserAgent = normalized);
  }

  void _handleVpnStateChanged() {
    if (!mounted) return;
    // Connection and loading indicators are derived from the controller phase.
    setState(() {});
  }

  Future<void> _loadData() async {
    try {
      final snapshot = await _profileRepository.load();
      final servers = snapshot.servers;
      final selectedId = snapshot.selectedServerId;

      if (!mounted) return;

      setState(() {
        _servers = servers;
        _selectedServerId = servers.any((s) => s.id == selectedId)
            ? selectedId
            : null;
        _loading = false;
      });
    } catch (error) {
      if (!mounted) return;

      // A storage/platform exception must not leave the whole app stuck
      // forever on its initial loading screen.
      setState(() {
        _servers = [];
        _selectedServerId = null;
        _storageLoadFailed = true;
        _loading = false;
      });
      _showMessage('Could not load saved configurations. Please restart the app.');
      debugPrint('Configuration loading failed: $error');
    }
  }

  bool _canEditProfiles() {
    if (_loading) {
      _showMessage('Please wait while saved configurations are loading.');
      return false;
    }
    if (_storageLoadFailed) {
      _showMessage(
        'Saved configurations could not be loaded. Changes are disabled to protect your data.',
      );
      return false;
    }
    return true;
  }

  Future<void> _saveData() async {
    // Never overwrite persistent profiles with an empty in-memory list after
    // startup loading failed. The original on-device data may still be intact.
    if (_storageLoadFailed || _loading) {
      _showMessage(
        'Saved configurations are not ready. Changes were not saved.',
      );
      return;
    }

    await _profileRepository.save(
      servers: _servers,
      selectedServerId: _selectedServerId,
    );
  }

  void _showMessage(String message) {
    if (!mounted) return;

    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(
        SnackBar(
          content: Text(
            message,
            style: const TextStyle(
              color: Colors.white,
              fontWeight: FontWeight.w600,
            ),
          ),
          behavior: SnackBarBehavior.floating,
          backgroundColor: ink,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(15),
          ),
          margin: const EdgeInsets.fromLTRB(16, 0, 16, 15),
        ),
      );
  }

  Future<bool> _confirmInsecureHttpSubscription(Uri url) async {
    return await showDialog<bool>(
          context: context,
          builder: (dialogContext) => AlertDialog(
            title: const Text('Use an unencrypted subscription?'),
            content: Text(
              'This subscription uses HTTP ($url). The URL and response are not encrypted and may be read or modified in transit. Continue only if you trust this provider and network.',
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: const Text('Cancel'),
              ),
              FilledButton(
                onPressed: () => Navigator.pop(dialogContext, true),
                child: const Text('Allow HTTP'),
              ),
            ],
          ),
        ) ??
        false;
  }

  Future<bool> _confirmInsecureCertificate(Uri url) async {
    return await showDialog<bool>(
          context: context,
          builder: (dialogContext) => AlertDialog(
            title: const Text('Allow an untrusted certificate?'),
            content: Text(
              'The TLS certificate for ${url.host} could not be verified. Allowing it disables certificate verification for this subscription host and can expose the response to interception.',
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: const Text('Cancel'),
              ),
              FilledButton(
                onPressed: () => Navigator.pop(dialogContext, true),
                child: const Text('Allow certificate'),
              ),
            ],
          ),
        ) ??
        false;
  }

  Future<void> _addServer() async {
    if (!_canEditProfiles()) return;

    final link = await showDialog<String>(
      context: context,
      barrierDismissible: true,
      builder: (_) => const AddServerDialog(),
    );

    if (link == null || link.isEmpty || !mounted) return;
    if (!_canEditProfiles()) return;

    try {
      final inputUri = Uri.tryParse(link);
      final isSubscriptionUrl = inputUri != null &&
          (inputUri.scheme.toLowerCase() == 'https' ||
              inputUri.scheme.toLowerCase() == 'http') &&
          inputUri.host.isNotEmpty &&
          !link.contains(RegExp(r'\s'));

      List<ParsedServerLink> parsedProfiles;
      if (!isSubscriptionUrl) {
        parsedProfiles = _configurationParser.parseMany(link);
      } else {
        final subscriptionUri = inputUri;
        final allowHttp = subscriptionUri.scheme.toLowerCase() == 'http';
        if (allowHttp &&
            !await _confirmInsecureHttpSubscription(subscriptionUri)) {
          return;
        }
        try {
          parsedProfiles = await _configurationParser.fetchSubscription(
            subscriptionUri,
            userAgent: _subscriptionUserAgent,
            allowInsecureHttp: allowHttp,
          );
        } on SubscriptionCertificateException {
          if (!mounted ||
              !await _confirmInsecureCertificate(subscriptionUri)) {
            return;
          }
          parsedProfiles = await _configurationParser.fetchSubscription(
            subscriptionUri,
            userAgent: _subscriptionUserAgent,
            allowInsecureHttp: allowHttp,
            allowInsecureCertificate: true,
          );
        }
      }

      if (!mounted) return;

      if (parsedProfiles.isEmpty) {
        _showMessage('No supported configurations were found.');
        return;
      }

      final subscriptionUrl = parsedProfiles.first.subscriptionUrl;
      final isSingleSubscription = subscriptionUrl != null &&
          parsedProfiles.every(
            (profile) => profile.subscriptionUrl == subscriptionUrl,
          );

      if (isSingleSubscription) {
        final result = SubscriptionReconciler.reconcile(
          allServers: _servers,
          subscriptionUrl: subscriptionUrl,
          fetchedProfiles: parsedProfiles,
          selectedServerId: _selectedServerId,
        );

        setState(() {
          _servers = result.servers;
          _selectedServerId = result.selectedServerId;
        });
        await _saveData();
        _showMessage(
          'Subscription imported: ${result.added} added, '
          '${result.updated} updated, ${result.removed} removed.',
        );
      } else {
        final imported = parsedProfiles.map((parsed) {
          return ServerModel.fromUri(
            parsed.uri,
            name: parsed.name,
            protocol: parsed.protocol,
            subscriptionUrl: parsed.subscriptionUrl,
            rawInput: parsed.rawInput,
            allowInsecureHttp: parsed.allowInsecureHttp,
            allowInsecureCertificate: parsed.allowInsecureCertificate,
          );
        }).toList();

        setState(() {
          _servers.addAll(imported);
          _selectedServerId = imported.first.id;
        });

        await _saveData();
        _showMessage('${imported.length} configuration(s) imported successfully.');
      }
    } on FormatException catch (e) {
      _showMessage(e.message.toString());
    } catch (_) {
      _showMessage('Could not import these configurations. Check the input and try again.');
    }
  }

  Future<void> _refreshSubscriptions() async {
    if (_refreshingSubscriptions) return;

    final subscriptionUrls = _servers
        .map((server) => server.subscriptionUrl)
        .whereType<String>()
        .toSet();

    if (subscriptionUrls.isEmpty) {
      _showMessage('No subscriptions to refresh.');
      return;
    }

    if (_connection.phase == VpnPhase.connecting ||
        _connection.phase == VpnPhase.disconnecting ||
        _connection.isBusy) {
      _showMessage('Wait until the VPN connection state is stable before refreshing.');
      return;
    }

    if (_connection.phase == VpnPhase.connected) {
      final route = await showDialog<_SubscriptionRefreshRoute>(
        context: context,
        builder: (dialogContext) => AlertDialog(
          title: const Text('Refresh subscriptions'),
          content: const Text(
            'Choose how Nexo should download subscription updates. '
            'Updating via VPN keeps the current tunnel active. Updating directly disconnects first.',
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext),
              child: const Text('Cancel'),
            ),
            TextButton(
              onPressed: () => Navigator.pop(
                dialogContext,
                _SubscriptionRefreshRoute.viaVpn,
              ),
              child: const Text('Update via VPN'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(
                dialogContext,
                _SubscriptionRefreshRoute.disconnectAndDirect,
              ),
              child: const Text('Disconnect and update directly'),
            ),
          ],
        ),
      );
      if (route == null || !mounted) return;
      if (route == _SubscriptionRefreshRoute.disconnectAndDirect) {
        try {
          await _connection.disconnect();
        } catch (error) {
          if (mounted) {
            _showMessage('Could not disconnect for a direct refresh: $error');
          }
          return;
        }
      }
    }

    setState(() => _refreshingSubscriptions = true);

    try {
      var refreshedCount = 0;
      var failedCount = 0;
      var protectedCount = 0;

      for (final url in subscriptionUrls) {
        try {
          final subscriptionServers = _servers
              .where((server) => server.subscriptionUrl == url)
              .toList(growable: false);
          final allowHttp =
              subscriptionServers.any((server) => server.allowInsecureHttp);
          final allowInsecureCertificate = subscriptionServers
              .any((server) => server.allowInsecureCertificate);
          final parsedProfiles = await _configurationParser.fetchSubscription(
            Uri.parse(url),
            userAgent: _subscriptionUserAgent,
            allowInsecureHttp: allowHttp,
            allowInsecureCertificate: allowInsecureCertificate,
          );
          if (!mounted) return;

          final result = SubscriptionReconciler.reconcile(
            allServers: _servers,
            subscriptionUrl: url,
            fetchedProfiles: parsedProfiles,
            selectedServerId: _selectedServerId,
          );

          setState(() {
            _servers = result.servers;
            _selectedServerId = result.selectedServerId;
          });
          await _saveData();
          refreshedCount += parsedProfiles.length;
        } on SubscriptionShrinkException {
          failedCount++;
          protectedCount++;
        } catch (_) {
          failedCount++;
        }
      }

      if (!mounted) return;

      if (failedCount == 0) {
        _showMessage('Subscriptions refreshed: $refreshedCount server(s).');
      } else if (protectedCount > 0) {
        _showMessage(
          'Updated $refreshedCount server(s); $failedCount subscription(s) failed. '
          'Existing profiles were kept when a subscription returned an unusually small list.',
        );
      } else {
        _showMessage(
          'Updated $refreshedCount server(s); $failedCount subscription(s) failed.',
        );
      }
    } finally {
      if (mounted) {
        setState(() => _refreshingSubscriptions = false);
      }
    }
  }

  Future<void> _renameServer(ServerModel server) async {
    if (!_canEditProfiles()) return;

    final name = await showDialog<String>(
      context: context,
      builder: (_) => ServerTextEntryDialog(
        title: 'Rename server',
        label: 'Server name',
        initialValue: server.name,
        maxLength: 48,
      ),
    );
    if (name == null || name.trim().isEmpty || name.trim() == server.name ||
        !mounted || !_canEditProfiles()) return;
    setState(() {
      _servers = _servers
          .map((item) => item.id == server.id ? item.copyWith(name: name.trim()) : item)
          .toList();
    });
    await _saveData();
    _showMessage('Server renamed.');
  }

  Future<void> _duplicateServer(ServerModel server) async {
    if (!_canEditProfiles()) return;

    final duplicate = ServerModel.fromUri(
      server.uri,
      name: '${server.name} copy',
      protocol: server.protocol,
      subscriptionUrl: server.subscriptionUrl,
      groupName: server.groupName,
      rawInput: server.rawInput,
      allowInsecureHttp: server.allowInsecureHttp,
      allowInsecureCertificate: server.allowInsecureCertificate,
    );
    setState(() {
      final index = _servers.indexWhere((item) => item.id == server.id);
      _servers.insert(index < 0 ? _servers.length : index + 1, duplicate);
    });
    await _saveData();
    _showMessage('Server duplicated.');
  }

  Future<void> _moveServerToGroup(ServerModel server) async {
    if (!_canEditProfiles()) return;

    final group = await showDialog<String>(
      context: context,
      builder: (_) => ServerTextEntryDialog(
        title: 'Move to group',
        label: 'Group name',
        initialValue: server.groupName ?? '',
        hint: 'e.g. Europe, Work, Favorites',
        maxLength: 32,
        allowClear: true,
      ),
    );
    if (group == null || !mounted || !_canEditProfiles()) return;
    final normalized = group.trim();
    setState(() {
      _servers = _servers.map((item) {
        if (item.id != server.id) return item;
        return item.copyWith(
          groupName: normalized.isEmpty ? null : normalized,
          clearGroupName: normalized.isEmpty,
        );
      }).toList();
    });
    await _saveData();
    _showMessage(normalized.isEmpty ? 'Server removed from its group.' : 'Server moved to $normalized.');
  }

  Future<void> _toggleSubscriptionInsecureCertificate(ServerModel server) async {
    final subscriptionUrl = server.subscriptionUrl;
    if (subscriptionUrl == null) return;
    final enable = !server.allowInsecureCertificate;
    if (enable) {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (dialogContext) => AlertDialog(
          title: const Text('Allow insecure certificate?'),
          content: Text(
            'This applies to every profile from this subscription ($subscriptionUrl). '
            'Nexo will accept an untrusted TLS certificate for this host during future refreshes.',
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(dialogContext, true),
              child: const Text('Allow certificate'),
            ),
          ],
        ),
      );
      if (confirmed != true || !mounted) return;
    }

    setState(() {
      _servers = _servers.map((item) {
        if (item.subscriptionUrl != subscriptionUrl) return item;
        return item.copyWith(allowInsecureCertificate: enable);
      }).toList();
    });
    await _saveData();
    _showMessage(
      enable
          ? 'Insecure certificate allowed for this subscription.'
          : 'Certificate verification restored for this subscription.',
    );
  }

  Future<void> _copyServerLink(ServerModel server) async {
    final original = server.rawInput?.trim();
    final data = original == null || original.isEmpty ? server.uri : original;
    await Clipboard.setData(ClipboardData(text: data));
    if (!mounted) return;
    _showMessage(
      original == null || original.isEmpty
          ? 'Generated configuration copied. Original share link was not stored.'
          : 'Original configuration link copied.',
    );
  }

  Future<void> _showServerQr(ServerModel server) async {
    final original = server.rawInput?.trim();
    final data = original == null || original.isEmpty ? server.uri : original;
    if (data.codeUnits.length > 2000) {
      _showMessage('This configuration is too large for a QR code. Use Copy original link.');
      return;
    }
    await showDialog<void>(
      context: context,
      builder: (dialogContext) => Dialog(
        backgroundColor: Colors.white,
        child: Padding(
          padding: const EdgeInsets.all(20),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                server.name,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700),
              ),
              const SizedBox(height: 16),
              QrImageView(
                data: data,
                version: QrVersions.auto,
                size: 240,
                backgroundColor: Colors.white,
              ),
              const SizedBox(height: 12),
              const Text(
                'Scan this code with a compatible Nexo client.',
                textAlign: TextAlign.center,
                style: TextStyle(fontSize: 12, color: muted),
              ),
              TextButton(
                onPressed: () => Navigator.pop(dialogContext),
                child: const Text('Close'),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Future<void> _deleteServer(ServerModel server) async {
    if (!_canEditProfiles()) return;

    if (_connection.phase != VpnPhase.disconnected &&
        server.id == _selectedServerId) {
      _showMessage('Disconnect or wait for the VPN tunnel to stop before deleting the active server.');
      return;
    }

    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Delete configuration?'),
        content: Text(
          '“${server.name}” will be removed from this device. This cannot be undone.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: Colors.red,
              foregroundColor: Colors.white,
            ),
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Delete'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted || !_canEditProfiles()) return;

    setState(() {
      _servers.removeWhere((s) => s.id == server.id);

      if (_selectedServerId == server.id) {
        _selectedServerId =
            _servers.isEmpty ? null : _servers.first.id;
      }
    });

    await _saveData();
    _showMessage('Configuration removed.');
  }

  Future<void> _selectServer(ServerModel server) async {
    if (!_canEditProfiles()) return;

    if (_connection.phase != VpnPhase.disconnected) {
      _showMessage('Disconnect or wait for the VPN tunnel to stop before changing servers.');
      return;
    }

    setState(() => _selectedServerId = server.id);
    await _saveData();

    _showMessage('Server selected: ${server.name}');
    setState(() => _currentTab = 0);
  }

  Future<void> _retryDisconnect() async {
    if (_refreshingSubscriptions || _connection.phase != VpnPhase.disconnecting) {
      return;
    }

    try {
      await _connection.disconnect();
      if (!mounted) return;
      _showMessage('VPN disconnected.');
    } catch (e) {
      if (!mounted) return;
      _showMessage('Could not confirm VPN shutdown. Check Android VPN status and retry.');
      debugPrint('VPN disconnect retry failed: $e');
    }
  }

  Future<void> _confirmResetConnectionState() async {
    if (_connection.phase != VpnPhase.disconnecting ||
        _connection.isBusy ||
        _refreshingSubscriptions) {
      return;
    }
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Reset local VPN state?'),
        content: const Text(
          'The current native plugin does not expose a live Android tunnel-status query. '
          'Only continue after checking Android Settings > VPN and confirming that Nexo '
          'is disconnected. This clears Nexo’s local state; it cannot stop an active tunnel.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('I confirmed — reset'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    try {
      await _connection.resetLocalStateAfterUserConfirmation(
        userConfirmedVpnIsOff: true,
      );
      if (mounted) _showMessage('Local VPN state reset. Check Android VPN status before reconnecting.');
    } catch (error) {
      if (mounted) _showMessage('Could not reset VPN state: $error');
    }
  }

  Future<void> _toggleConnection() async {
    if (_refreshingSubscriptions) {
      _showMessage('Wait until subscription refresh finishes.');
      return;
    }
    if (_connecting) return;

    if (_connected) {
      try {
        await _connection.disconnect();

        if (!mounted) return;

        _showMessage('VPN disconnected.');
      } catch (e) {
        _showMessage('Disconnect failed: $e');
      }

      return;
    }

    final server = _selectedServer;

    if (server == null) {
      _showMessage('Please import a configuration first.');
      await _addServer();
      return;
    }

    try {
      final dnsProfile = DnsProfileCustomizer.apply(server.uri, _dnsMode);
      final profile = RoutingProfileCustomizer.apply(dnsProfile, _routingRulesText);
      await _connection.connect(profile, blockedApps: _blockedApps);

      if (!mounted) return;

      _showMessage('Secure connection established.');
    } catch (e) {
      if (!mounted) return;

      _showMessage('Connection failed: $e');
    }
  }

  // Shared visual components

  // Home screen

  Future<void> _pingServer(ServerModel server) async {
    if (_pingingServers.contains(server.id) || !mounted) return;
    if (_connection.phase != VpnPhase.disconnected) {
      _showMessage('Disconnect the VPN before testing individual server delays.');
      return;
    }

    setState(() => _pingingServers.add(server.id));
    PingResult result;
    try {
      final profile = PingProfileBuilder.build(
        source: server.uri,
        dnsMode: _dnsMode,
        routingRules: _routingRulesText,
      );
      final delay = await _connection.testServerDelay(profile);
      result = PingResult.fromDelay(delay);
    } catch (error) {
      result = PingResult.fromError(error);
    } finally {
      if (mounted) {
        setState(() => _pingingServers.remove(server.id));
      }
    }
    if (mounted) setState(() => _pingResults[server.id] = result);
  }

  Future<void> _pingAllServers() async {
    if (_pingingAllServers || _servers.isEmpty) return;
    if (_connection.phase != VpnPhase.disconnected) {
      _showMessage('Disconnect the VPN before testing individual server delays.');
      return;
    }
    setState(() => _pingingAllServers = true);
    try {
      // Probe sequentially: each native probe starts an isolated core runtime.
      for (final server in List<ServerModel>.of(_servers)) {
        if (!mounted) return;
        await _pingServer(server);
      }
    } finally {
      if (mounted) setState(() => _pingingAllServers = false);
    }
  }

  Widget _buildServerListSkeleton() {
    const placeholder = Color(0xFFE9EEF5);
    return Column(
      children: List.generate(
        3,
        (index) => Padding(
          padding: const EdgeInsets.only(bottom: 10),
          child: Panel(
            radius: 16,
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 13),
            child: Row(
              children: [
                Container(
                  width: 36,
                  height: 36,
                  decoration: const BoxDecoration(
                    color: placeholder,
                    shape: BoxShape.circle,
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Container(
                        width: index == 1 ? 112 : 148,
                        height: 12,
                        decoration: BoxDecoration(
                          color: placeholder,
                          borderRadius: BorderRadius.circular(6),
                        ),
                      ),
                      const SizedBox(height: 8),
                      Container(
                        width: 78,
                        height: 10,
                        decoration: BoxDecoration(
                          color: placeholder,
                          borderRadius: BorderRadius.circular(5),
                        ),
                      ),
                    ],
                  ),
                ),
                Container(
                  width: 40,
                  height: 10,
                  decoration: BoxDecoration(
                    color: placeholder,
                    borderRadius: BorderRadius.circular(5),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildHome() {
    final statusColor = _connected ? green : (_connecting ? blue : muted);
    return ListView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(20, 10, 20, 24),
      children: [
        Row(children: [
          const NexoLogo(size: 42), const SizedBox(width: 10),
          const Expanded(child: Text('Nexo', style: TextStyle(color: ink, fontSize: 22, fontWeight: FontWeight.w900))),
          PopupMenuButton<String>(
            tooltip: 'Add configuration',
            onSelected: (v) { if (v == 'import') _addServer(); if (v == 'refresh') _refreshSubscriptions(); },
            shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18)),
            itemBuilder: (_) => const [
              PopupMenuItem(value: 'import', child: ListTile(leading: Icon(Icons.link_rounded, color: blue), title: Text('Import configuration'), subtitle: Text('Link, clipboard or config text'))),
              PopupMenuItem(value: 'refresh', child: ListTile(leading: Icon(Icons.sync_rounded, color: blue), title: Text('Refresh subscriptions'))),
            ],
            child: Container(width: 44, height: 44, decoration: BoxDecoration(color: surface, shape: BoxShape.circle, border: Border.all(color: line)), child: const Icon(Icons.add_rounded, color: blue, size: 27)),
          ),
        ]),
        const SizedBox(height: 24),
        const Center(child: Text('CONNECTION TIME', style: TextStyle(color: muted, fontSize: 12, letterSpacing: 1.2, fontWeight: FontWeight.w700))),
        const SizedBox(height: 7),
        Center(child: Text(_connected ? _formatDuration(_connection.durationSeconds) : '00:00:00', style: const TextStyle(color: ink, fontSize: 25))),
        const SizedBox(height: 24),
        Center(child: Semantics(
          button: true,
          label: _connected ? 'Disconnect VPN' : (_connecting ? 'VPN connection in progress' : 'Connect VPN'),
          enabled: !_connecting && !_pingingAllServers,
          child: GestureDetector(
          onTap: (_connecting || _pingingAllServers) ? null : _toggleConnection,
          child: AnimatedContainer(duration: const Duration(milliseconds: 400), curve: Curves.easeOutCubic,
            width: 116, height: 116,
            decoration: BoxDecoration(shape: BoxShape.circle, color: _connected ? const Color(0xFFE5F8EF) : const Color(0xFFEAF2FF),
              boxShadow: [BoxShadow(color: (_connected ? green : blue).withValues(alpha: .18), blurRadius: _connecting ? 32 : 22, spreadRadius: _connecting ? 7 : 2)]),
            child: Center(child: AnimatedContainer(duration: const Duration(milliseconds: 350), width: 82, height: 82,
              decoration: BoxDecoration(shape: BoxShape.circle, gradient: LinearGradient(colors: _connected ? const [Color(0xFF36C98A), Color(0xFF19A96D)] : const [Color(0xFF4598FF), Color(0xFF1672E8)])),
              child: Icon(_connecting ? Icons.hourglass_top_rounded : Icons.power_settings_new_rounded, color: Colors.white, size: 43)),
        ))))),
        const SizedBox(height: 20),
        Center(child: Container(padding: const EdgeInsets.symmetric(horizontal: 17, vertical: 10), decoration: BoxDecoration(color: surface, borderRadius: BorderRadius.circular(24), border: Border.all(color: line)),
          child: Row(mainAxisSize: MainAxisSize.min, children: [Container(width: 7, height: 7, decoration: BoxDecoration(color: statusColor, shape: BoxShape.circle)), const SizedBox(width: 9),
            Text(_disconnecting ? 'Disconnecting' : _connecting ? 'Connecting' : _connected ? 'Connected · Protected' : 'Not connected', style: const TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w700))]))),
        if (_disconnecting)
          Center(
            child: Wrap(
              alignment: WrapAlignment.center,
              spacing: 8,
              children: [
                TextButton.icon(
                  onPressed: _connection.isBusy ? null : _retryDisconnect,
                  icon: const Icon(Icons.refresh_rounded),
                  label: const Text('Retry disconnect'),
                ),
                TextButton(
                  onPressed: _connection.isBusy ? null : _confirmResetConnectionState,
                  child: const Text('Reset state'),
                ),
              ],
            ),
          ),
        const SizedBox(height: 27),
        Row(children: [
          const Expanded(child: Text('Configurations', style: TextStyle(color: ink, fontSize: 16, fontWeight: FontWeight.w800))),
          Text('${_servers.length}', style: const TextStyle(color: muted, fontSize: 12, fontWeight: FontWeight.w700)),
          const SizedBox(width: 9),
          Semantics(
            button: true,
            label: 'Test real delay for all configurations',
            child: Tooltip(message: 'Test real delay through each server', child: Material(
            color: paleBlue, shape: const CircleBorder(),
            child: InkWell(customBorder: const CircleBorder(), onTap: (_pingingAllServers || _connecting || _disconnecting || _connected) ? null : _pingAllServers,
              child: SizedBox(width: 36, height: 36, child: Center(child: _pingingAllServers
                ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                : const Icon(Icons.speed_rounded, color: blue, size: 21))),
            ),
          )),
          ),
        ]),
        const SizedBox(height: 10),
        if (_loading) _buildServerListSkeleton()
        else if (_servers.isEmpty) Panel(padding: const EdgeInsets.all(22), child: Column(children: [
          const Icon(Icons.add_link_rounded, color: blue, size: 30), const SizedBox(height: 8),
          const Text('No configurations yet', style: TextStyle(color: ink, fontWeight: FontWeight.w800)),
          const Text('Tap + to import a server or subscription.', textAlign: TextAlign.center, style: TextStyle(color: muted, fontSize: 12)),
          FilledButton.icon(onPressed: _addServer, icon: const Icon(Icons.add_rounded), label: const Text('Add configuration')),
        ]))
        else ..._servers.map((item) => Padding(padding: const EdgeInsets.only(bottom: 10), child: ServerCard(
          server: item, selected: item.id == _selectedServerId, onTap: () => _selectServer(item),
          pingText: _pingingServers.contains(item.id) ? '…' : _pingResults[item.id]?.label,
          pingTooltip: _pingResults[item.id]?.reason,
          onDelete: () => _deleteServer(item), onRename: () => _renameServer(item),
          onDuplicate: () => _duplicateServer(item), onGroup: () => _moveServerToGroup(item),
          allowInsecureCertificate: item.allowInsecureCertificate,
          onToggleInsecureCertificate: item.subscriptionUrl == null
              ? null
              : () => _toggleSubscriptionInsecureCertificate(item),
          onCopyLink: () => _copyServerLink(item),
          onShowQr: () => _showServerQr(item),
        ))),
        if (_refreshingSubscriptions) const Center(child: Padding(padding: EdgeInsets.all(8), child: CircularProgressIndicator())),
      ],
    );
  }

  String _formatDuration(int totalSeconds) {
    final hours = totalSeconds ~/ 3600;
    final minutes = (totalSeconds % 3600) ~/ 60;
    final seconds = totalSeconds % 60;
    if (hours > 0) {
      return '${hours.toString().padLeft(2, '0')}:${minutes.toString().padLeft(2, '0')}';
    }
    return '${minutes.toString().padLeft(2, '0')}:${seconds.toString().padLeft(2, '0')}';
  }

  @override
  Widget build(BuildContext context) {
    // Keep the active page directly in the Scaffold body. The previous
    // IndexedStack/TickerMode composition could leave the content area blank
    // on some Android builds while the bottom navigation remained visible.
    final Widget activePage = _currentTab == 0
        ? _buildHome()
        : SettingsScreen(
            servers: _servers,
            phase: _connection.phase,
            loadCoreVersion: _connection.getCoreVersion,
            vpnOptions: _vpnOptions,
            capabilities: _vpnCapabilities,
            onSaveVpnOptions: _saveVpnOptions,
            onAddQuickTile: _addQuickTile,
            dnsMode: _dnsMode,
            onSaveDnsMode: _saveDnsMode,
            routingRulesText: _routingRulesText,
            onSaveRoutingRules: _saveRoutingRules,
            blockedApps: _blockedApps,
            onSaveBlockedApps: _saveBlockedApps,
            subscriptionUserAgent: _subscriptionUserAgent,
            onSaveSubscriptionUserAgent: _saveSubscriptionUserAgent,
          );

    return Scaffold(
      backgroundColor: bg,
      body: SafeArea(
        bottom: false,
        child: SizedBox.expand(child: activePage),
      ),
      bottomNavigationBar: SafeArea(
        top: false,
        minimum: const EdgeInsets.only(bottom: 8),
        child: Center(
          heightFactor: 1,
          child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 190),
          child: Panel(padding: const EdgeInsets.all(4), radius: 28, color: Colors.white,
            child: Row(children: [
              Expanded(child: _bottomTab(Icons.home_outlined, Icons.home_rounded, 'Home', 0)),
              Expanded(child: _bottomTab(Icons.settings_outlined, Icons.settings_rounded, 'Settings', 1)),
            ]),
          ),
        )),
      ),
    );
  }

  Widget _bottomTab(IconData icon, IconData selectedIcon, String label, int index) {
    final selected = _currentTab == index;
    return InkWell(
      borderRadius: BorderRadius.circular(22),
      onTap: () => setState(() => _currentTab = index),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 220),
        curve: Curves.easeOutCubic,
        padding: const EdgeInsets.symmetric(vertical: 7),
        decoration: BoxDecoration(color: selected ? paleBlue : Colors.transparent, borderRadius: BorderRadius.circular(22)),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Icon(selected ? selectedIcon : icon, color: selected ? blue : muted, size: 20),
          const SizedBox(height: 2),
          Text(label, style: TextStyle(color: selected ? blue : muted, fontSize: 12, fontWeight: FontWeight.w700)),
        ]),
      ),
    );
  }
}
