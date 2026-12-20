import 'dart:ui' show FontFeature;
import 'dart:convert';
import 'dart:async';

import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:qr_flutter/qr_flutter.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:file_picker/file_picker.dart';

import '../models/server_model.dart';
import '../models/appearance_preferences.dart';
import '../models/ping_result.dart';
import '../services/app_settings_repository.dart';
import '../services/server_profile_repository.dart';
import '../services/vpn_service.dart';
import '../services/vpn_connection_controller.dart';
import '../services/configuration_parser_service.dart';
import '../services/deep_link_import_service.dart';
import '../services/dns_profile_customizer.dart';
import '../services/routing_profile_customizer.dart';
import '../services/ping_profile_builder.dart';
import '../services/subscription_reconciler.dart';
import '../widgets/panel.dart';
import '../widgets/server_card.dart';
import '../widgets/add_server_dialog.dart';
import 'qr_code_scanner_page.dart';
import '../widgets/server_text_entry_dialog.dart';
import '../widgets/connection_control.dart';
import 'settings_screen.dart';
import '../theme/nexo_design.dart';
import '../utils/session_duration_formatter.dart';
import '../utils/safe_subscription_display.dart';

enum _SubscriptionRefreshRoute { keepTunnelActive, disconnectFirst }

enum _AddConfigurationMethod { clipboard, manual, subscription, qr, file }
enum _ServerSort { custom, name, delay, favorites }

class NexoHomePage extends StatefulWidget {
  const NexoHomePage({
    super.key,
    required this.themePreference,
    required this.hapticsEnabled,
    required this.reduceMotion,
    required this.textScale,
    required this.onThemeChanged,
    required this.onHapticsChanged,
    required this.onReduceMotionChanged,
    required this.onTextScaleChanged,
  });

  final NexoThemePreference themePreference;
  final bool hapticsEnabled;
  final bool reduceMotion;
  final double textScale;
  final Future<void> Function(NexoThemePreference) onThemeChanged;
  final Future<void> Function(bool) onHapticsChanged;
  final Future<void> Function(bool) onReduceMotionChanged;
  final Future<void> Function(double) onTextScaleChanged;

  @override
  State<NexoHomePage> createState() => _NexoHomePageState();
}

class _NexoHomePageState extends State<NexoHomePage> {
  final AppSettingsRepository _settingsRepository = AppSettingsRepository();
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
  String _customDnsEndpoint = '';
  String _customDnsBootstrap = '';
  String _routingRulesText = '';
  List<String> _blockedApps = const [];
  String _subscriptionUserAgent = '';
  final ConfigurationParserService _configurationParser =
      ConfigurationParserService();

  List<ServerModel> _servers = [];
  String? _selectedServerId;
  List<ServerModel> _lastPersistedServers = [];
  String? _lastPersistedSelectedServerId;

  bool _loading = true;
  bool _storageLoadFailed = false;
  bool _refreshingSubscriptions = false;
  bool _pingingAllServers = false;
  final Map<String, PingResult> _pingResults = {};
  final Set<String> _pingingServers = {};

  int _currentTab = 0;
  bool _showSubscriptions = false;
  String _serverSearchQuery = '';
  _ServerSort _serverSort = _ServerSort.custom;
  bool _testingCurrentDelay = false;
  PingResult? _currentConnectionDelay;
  final Map<String, String> _subscriptionStatuses = {};
  StreamSubscription<String>? _deepLinkSubscription;
  final DeepLinkImportQueue _pendingDeepLinks = DeepLinkImportQueue();
  bool _processingDeepLink = false;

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
    _deepLinkSubscription = DeepLinkImportService().links.listen((link) {
      if (!mounted) return;
      if (!_pendingDeepLinks.enqueue(link)) {
        if (!_pendingDeepLinks.contains(link)) {
          _showMessage('Deep-link import queue is full. Open Nexo and try again.');
        }
        return;
      }
      unawaited(_importPendingDeepLink());
    });

    // Subscribe to native VPN status as soon as the app starts. This lets the
    // UI recover the live tunnel state after Flutter activity/process recreation.
    _initializeVpn();
    _loadData();
  }

  @override
  void dispose() {
    _deepLinkSubscription?.cancel();
    _connection.removeListener(_handleVpnStateChanged);
    _connection.dispose();
    super.dispose();
  }

  Future<void> _importPendingDeepLink() async {
    if (_processingDeepLink || _loading || !mounted || _pendingDeepLinks.isEmpty) {
      return;
    }
    final link = _pendingDeepLinks.removeNext();
    if (link == null) return;
    if (_storageLoadFailed) {
      _showMessage('Saved configurations could not be loaded. Deep-link import was cancelled to protect your data.');
      return;
    }
    _processingDeepLink = true;
    try {
      final uri = Uri.tryParse(link);
      final protocol = uri?.scheme.toLowerCase() ?? 'unknown';
      if (!DeepLinkImportService.supportedSchemes.contains(protocol)) {
        _showMessage('Unsupported protocol: $protocol');
        return;
      }
      if (!await _confirmDeepLinkImport(uri!, protocol)) return;
      await _importServerText(link, selectImported: false);
    } finally {
      _processingDeepLink = false;
      if (_pendingDeepLinks.isNotEmpty && mounted) {
        unawaited(_importPendingDeepLink());
      }
    }
  }

  Future<bool> _confirmDeepLinkImport(Uri uri, String protocol) async {
    final endpoint = uri.hasAuthority && uri.host.isNotEmpty
        ? uri.hasPort ? '${uri.host}:${uri.port}' : uri.host
        : 'Endpoint hidden in link';
    return await showCupertinoDialog<bool>(
          context: context,
          builder: (dialogContext) => CupertinoAlertDialog(
            title: Text('Import configuration?'),
            content: Text(
              'Nexo received a $protocol link.\n\nName: Incoming configuration\nServer: $endpoint\n\nImport it into your saved profiles? This will not connect automatically.',
            ),
            actions: [
              CupertinoDialogAction(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: Text('Cancel'),
              ),
              CupertinoDialogAction(
                isDefaultAction: true,
                onPressed: () => Navigator.pop(dialogContext, true),
                child: Text('Import'),
              ),
            ],
          ),
        ) ??
        false;
  }

  Future<void> _initializeVpn() async {
    final settings = await _settingsRepository.load();
    final options = settings.vpnOptions;
    final dnsMode = NexoDnsMode.fromStorage(settings.dnsMode);
    final routingRulesText = settings.routingRulesText;
    final blockedApps = settings.blockedApps;
    final subscriptionUserAgent = settings.subscriptionUserAgent;
    final customDnsEndpoint = settings.customDnsEndpoint;
    final customDnsBootstrap = settings.customDnsBootstrap;

    // Initialize the native status listener even if a persisted preference is
    // malformed or the first options reconfiguration fails.
    try {
      await _connection.updateOptions(options);
    } catch (error) {
      // updateOptions restores the previous default options on failure.
      // The unconditional initialize below reattaches the native status listener.
      debugPrint('VPN options could not be applied during startup.');
    }

    VlessCapabilities capabilities;
    try {
      await _connection.initialize();
      capabilities = await _connection.getCapabilities();
    } catch (error) {
      debugPrint('VPN capabilities unavailable during startup.');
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
      _customDnsEndpoint = customDnsEndpoint;
      _customDnsBootstrap = customDnsBootstrap;
    });
    if (settings.readFailed) {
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
      await _settingsRepository.saveVpnOptions(options);
      await _connection.updateOptions(options);
      final capabilities = await _connection.getCapabilities();
      if (!mounted) return;
      setState(() {
        _vpnOptions = options;
        _vpnCapabilities = capabilities;
      });
    } catch (_) {
      await _settingsRepository.saveVpnOptions(previous);
      rethrow;
    }
  }

  Future<QuickTileAddResult> _addQuickTile() =>
      _connection.requestAddQuickTile();

  Future<void> _saveCustomDnsSettings(String endpoint, String bootstrap) async {
    if (_connection.phase != VpnPhase.disconnected) {
      throw const VpnException('Disconnect the VPN before changing DNS settings.');
    }
    final validated = DnsProfileCustomizer.validateCustomResolver(endpoint, bootstrap);
    await _settingsRepository.saveCustomDnsSettings(endpoint.trim(), validated.bootstrap);
    if (!mounted) return;
    setState(() {
      _customDnsEndpoint = endpoint.trim();
      _customDnsBootstrap = validated.bootstrap;
    });
  }

  Future<void> _saveDnsMode(NexoDnsMode mode) async {
    if (_connection.phase != VpnPhase.disconnected) {
      throw const VpnException(
        'Disconnect the VPN before changing DNS settings.',
      );
    }
    await _settingsRepository.saveDnsMode(mode.name);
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
    await _settingsRepository.saveRoutingRules(rulesText);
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
    await _settingsRepository.saveBlockedApps(normalized);
    if (!mounted) return;
    setState(() => _blockedApps = normalized);
  }

  Future<void> _saveSubscriptionUserAgent(String userAgent) async {
    final normalized =
        ConfigurationParserService.normalizeSubscriptionUserAgent(userAgent);
    await _settingsRepository.saveSubscriptionUserAgent(normalized);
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

      final validSelectedId = servers.any((s) => s.id == selectedId)
          ? selectedId
          : null;
      _lastPersistedServers = List<ServerModel>.of(servers);
      _lastPersistedSelectedServerId = validSelectedId;

      setState(() {
        _servers = List<ServerModel>.of(servers);
        _selectedServerId = validSelectedId;
        _loading = false;
      });
      await _offerProfileRecovery();
      if (mounted) unawaited(_importPendingDeepLink());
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
      _pendingDeepLinks.clear();
      _showMessage('Could not load saved configurations. Please restart the app.');
      debugPrint('Configuration loading failed.');
    }
  }

  Future<void> _offerProfileRecovery() async {
    bool backupAvailable;
    try {
      backupAvailable = await _profileRepository.hasRecoveryBackup();
    } catch (_) {
      debugPrint('Could not inspect encrypted profile recovery backup.');
      return;
    }
    if (!backupAvailable || !mounted) return;

    final restore = await showCupertinoDialog<bool>(
      context: context,
      builder: (dialogContext) => CupertinoAlertDialog(
        title: Text('Profile recovery backup available'),
        content: Text(
          'Nexo kept an encrypted copy of profile data that could not be fully read. '
          'Restoring it replaces the current saved profile list. The encrypted backup will be kept.',
        ),
        actions: [
          CupertinoDialogAction(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: Text('Not now'),
          ),
          CupertinoDialogAction(
            isDestructiveAction: true,
            onPressed: () => Navigator.pop(dialogContext, true),
            child: Text('Restore backup'),
          ),
        ],
      ),
    );
    if (restore != true || !mounted) return;

    try {
      final recovered = await _profileRepository.loadRecoveryBackup();
      final selectedId = recovered.any((server) => server.id == _selectedServerId)
          ? _selectedServerId
          : recovered.first.id;
      setState(() {
        _servers = recovered;
        _selectedServerId = selectedId;
      });
      if (!await _saveData()) return;
      _showMessage(
        'Recovered ${recovered.length} readable profile(s). Encrypted backup retained.',
      );
    } catch (_) {
      if (mounted) {
        _showMessage(
          'Could not restore the recovery backup. Your saved profiles were not replaced.',
        );
      }
      debugPrint('Profile recovery backup could not be restored.');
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

  Future<bool> _saveData({bool rollbackUiOnFailure = true}) async {
    // Never overwrite persistent profiles with an empty in-memory list after
    // startup loading failed. The original on-device data may still be intact.
    if (_storageLoadFailed || _loading) {
      _showMessage(
        'Saved configurations are not ready. Changes were not saved.',
      );
      return false;
    }

    final pendingServers = List<ServerModel>.of(_servers);
    final pendingSelectedServerId = _selectedServerId;
    try {
      await _profileRepository.save(
        servers: pendingServers,
        selectedServerId: pendingSelectedServerId,
      );
      _lastPersistedServers = pendingServers;
      _lastPersistedSelectedServerId = pendingSelectedServerId;
      return true;
    } catch (error) {
      // A profile write can fail after the server list was saved but before
      // the selected ID was persisted. Attempt to restore the previous pair.
      try {
        await _profileRepository.save(
          servers: _lastPersistedServers,
          selectedServerId: _lastPersistedSelectedServerId,
        );
      } catch (rollbackError) {
        debugPrint('Profile persistence rollback failed.');
      }
      if (mounted && rollbackUiOnFailure) {
        setState(() {
          _servers = List<ServerModel>.of(_lastPersistedServers);
          _selectedServerId = _lastPersistedSelectedServerId;
        });
      }
      if (mounted) {
        _showMessage(
          rollbackUiOnFailure
              ? 'Could not save changes. Previous profile state was restored.'
              : 'Could not save the selected profile. The active VPN session is unchanged.',
        );
      }
      debugPrint('Profile changes could not be persisted.');
      return false;
    }
  }

  void _showMessage(String message) {
    if (!mounted) return;

    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(
        SnackBar(
          content: Text(
            message,
            style: TextStyle(
              color: Colors.white,
              fontWeight: FontWeight.w600,
            ),
          ),
          behavior: SnackBarBehavior.floating,
          backgroundColor: context.nexoColors.ink,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(15),
          ),
          margin: const EdgeInsets.fromLTRB(16, 0, 16, 15),
        ),
      );
  }

  Future<bool> _confirmInsecureHttpSubscription(Uri url) async {
    return await showCupertinoDialog<bool>(
          context: context,
          builder: (dialogContext) => CupertinoAlertDialog(
            title: Text('Use an unencrypted subscription?'),
            content: Text(
              'This subscription uses HTTP (${safeSubscriptionOrigin(url)}). The URL and response are not encrypted and may be read or modified in transit. Continue only if you trust this provider and network.',
            ),
            actions: [
              CupertinoDialogAction(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: Text('Cancel'),
              ),
              CupertinoDialogAction(
                isDestructiveAction: true,
                onPressed: () => Navigator.pop(dialogContext, true),
                child: Text('Allow HTTP'),
              ),
            ],
          ),
        ) ??
        false;
  }

  Future<bool> _confirmInsecureCertificate(Uri url) async {
    return await showCupertinoDialog<bool>(
          context: context,
          builder: (dialogContext) => CupertinoAlertDialog(
            title: Text('Allow an untrusted certificate?'),
            content: Text(
              'The TLS certificate for ${url.host} could not be verified. Allowing it disables certificate verification for this subscription host and can expose the response to interception.',
            ),
            actions: [
              CupertinoDialogAction(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: Text('Cancel'),
              ),
              CupertinoDialogAction(
                isDestructiveAction: true,
                onPressed: () => Navigator.pop(dialogContext, true),
                child: Text('Allow certificate'),
              ),
            ],
          ),
        ) ??
        false;
  }

  void _selectionHaptic() {
    if (widget.hapticsEnabled) unawaited(HapticFeedback.selectionClick());
  }

  Future<void> _addServer() async {
    if (!_canEditProfiles()) return;
    _selectionHaptic();

    final method = await showCupertinoModalPopup<_AddConfigurationMethod>(
      context: context,
      builder: (sheetContext) => CupertinoActionSheet(
        title: Text('Add configuration'),
        actions: [
          CupertinoActionSheetAction(
            onPressed: () => Navigator.pop(
              sheetContext,
              _AddConfigurationMethod.clipboard,
            ),
            child: Text('Import from clipboard'),
          ),
          CupertinoActionSheetAction(
            onPressed: () => Navigator.pop(
              sheetContext,
              _AddConfigurationMethod.manual,
            ),
            child: Text('Import manually'),
          ),
          CupertinoActionSheetAction(
            onPressed: () => Navigator.pop(
              sheetContext,
              _AddConfigurationMethod.subscription,
            ),
            child: Text('Import sub'),
          ),
          CupertinoActionSheetAction(
            onPressed: () => Navigator.pop(
              sheetContext,
              _AddConfigurationMethod.file,
            ),
            child: Text('Import from file'),
          ),
          CupertinoActionSheetAction(
            onPressed: () => Navigator.pop(
              sheetContext,
              _AddConfigurationMethod.qr,
            ),
            child: Text('QR code scan'),
          ),
        ],
        cancelButton: CupertinoActionSheetAction(
          onPressed: () => Navigator.pop(sheetContext),
          child: Text('Cancel'),
        ),
      ),
    );

    if (!mounted || method == null) return;

    switch (method) {
      case _AddConfigurationMethod.clipboard:
        final clipboard = await Clipboard.getData(Clipboard.kTextPlain);
        if (!mounted) return;
        final value = clipboard?.text?.trim();
        if (value == null || value.isEmpty) {
          _showMessage('Clipboard is empty.');
          return;
        }
        await _importServerText(value);
        return;
      case _AddConfigurationMethod.manual:
        final manualText = await showCupertinoDialog<String>(
          context: context,
          barrierDismissible: true,
          builder: (_) => const AddServerDialog(),
        );
        if (manualText != null && manualText.trim().isNotEmpty && mounted) {
          await _importServerText(manualText);
        }
        return;
      case _AddConfigurationMethod.subscription:
        final subscriptionUrl = await showCupertinoDialog<String>(
          context: context,
          barrierDismissible: true,
          builder: (_) => const SubscriptionUrlDialog(),
        );
        if (subscriptionUrl != null &&
            subscriptionUrl.trim().isNotEmpty &&
            mounted) {
          await _importServerText(subscriptionUrl);
        }
        return;
      case _AddConfigurationMethod.file:
        await _importFromFile();
        return;
      case _AddConfigurationMethod.qr:
        final scannedValue = await Navigator.of(context).push<String>(
          CupertinoPageRoute(
            builder: (_) => const QrCodeScannerPage(),
          ),
        );
        if (scannedValue != null && scannedValue.trim().isNotEmpty && mounted) {
          await _importServerText(scannedValue);
        }
        return;
    }
  }

  Future<void> _importFromFile() async {
    try {
      final result = await FilePicker.pickFiles(
        type: FileType.custom,
        allowedExtensions: const ['txt', 'json', 'yaml', 'yml', 'conf', 'config'],
        allowMultiple: false,
        withData: true,
      );
      if (result == null || result.files.isEmpty || !mounted) return;
      final file = result.files.single;
      const maxImportBytes = 2 * 1024 * 1024;
      if (file.size > maxImportBytes) {
        _showMessage('The selected configuration file is larger than 2 MB.');
        return;
      }
      final bytes = file.bytes;
      if (bytes == null) {
        _showMessage('Could not read the selected configuration file.');
        return;
      }
      final contents = utf8.decode(bytes, allowMalformed: false).trim();
      if (contents.isEmpty) {
        _showMessage('The selected file is empty.');
        return;
      }
      await _importServerText(contents);
    } on FormatException {
      _showMessage('The selected file is not valid UTF-8 text.');
    } catch (error) {
      if (mounted) _showMessage('Could not import the selected file: $error');
    }
  }

  Future<void> _importServerText(String link, {bool selectImported = true}) async {
    if (link.trim().isEmpty || !mounted) return;
    if (!_canEditProfiles()) return;
    link = link.trim();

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
        if (!await _saveData()) return;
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
          if (selectImported) _selectedServerId = imported.first.id;
        });

        if (!await _saveData()) return;
        _showMessage('${imported.length} configuration(s) imported successfully.');
      }
    } on FormatException catch (e) {
      _showMessage(e.message.toString());
    } catch (_) {
      _showMessage('Could not import these configurations. Check the input and try again.');
    }
  }

  Future<void> _refreshSubscriptions({String? onlyUrl}) async {
    if (_refreshingSubscriptions) return;

    final subscriptionUrls = _servers
        .map((server) => server.subscriptionUrl)
        .whereType<String>()
        .toSet();
    if (onlyUrl != null) subscriptionUrls.removeWhere((url) => url != onlyUrl);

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
      final route = await showCupertinoDialog<_SubscriptionRefreshRoute>(
        context: context,
        builder: (dialogContext) => CupertinoAlertDialog(
          title: Text('Refresh subscriptions'),
          content: Text(
            'Choose whether to keep the VPN connected while refreshing subscriptions or disconnect first.',
          ),
          actions: [
            CupertinoDialogAction(
              onPressed: () => Navigator.pop(dialogContext),
              child: Text('Cancel'),
            ),
            CupertinoDialogAction(
              onPressed: () => Navigator.pop(
                dialogContext,
                _SubscriptionRefreshRoute.keepTunnelActive,
              ),
              child: Text('Keep VPN connected'),
            ),
            CupertinoDialogAction(
              isDefaultAction: true,
              onPressed: () => Navigator.pop(
                dialogContext,
                _SubscriptionRefreshRoute.disconnectFirst,
              ),
              child: Text('Disconnect first'),
            ),
          ],
        ),
      );
      if (route == null || !mounted) return;
      if (route == _SubscriptionRefreshRoute.disconnectFirst) {
        try {
          await _connection.disconnect();
        } catch (error) {
          if (mounted) {
            _showMessage('Could not disconnect before refreshing: $error');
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
        if (mounted) setState(() => _subscriptionStatuses[url] = 'Updating');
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
            userAgent: subscriptionServers.map((server) => server.subscriptionUserAgent?.trim() ?? '').firstWhere((value) => value.isNotEmpty, orElse: () => _subscriptionUserAgent),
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
          if (!await _saveData()) {
            failedCount++;
            if (mounted) setState(() => _subscriptionStatuses[url] = 'Failed · save error');
            continue;
          }
          if (mounted) setState(() => _subscriptionStatuses[url] = 'Updated');
          refreshedCount += parsedProfiles.length;
        } on SubscriptionShrinkException {
          failedCount++;
          protectedCount++;
          if (mounted) setState(() => _subscriptionStatuses[url] = 'Protected · fewer profiles returned');
        } catch (error) {
          failedCount++;
          if (mounted) setState(() => _subscriptionStatuses[url] = 'Failed · refresh to retry');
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

    final name = await showCupertinoDialog<String>(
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
    if (!await _saveData()) return;
    _showMessage('Server renamed.');
  }

  Future<void> _duplicateServer(ServerModel server) async {
    if (!_canEditProfiles()) return;

    final duplicate = ServerModel.fromUri(
      server.uri,
      name: '${server.name} copy',
      protocol: server.protocol,
      subscriptionUrl: server.subscriptionUrl,
      subscriptionUserAgent: server.subscriptionUserAgent,
      groupName: server.groupName,
      rawInput: server.rawInput,
      allowInsecureHttp: server.allowInsecureHttp,
      allowInsecureCertificate: server.allowInsecureCertificate,
    );
    setState(() {
      final index = _servers.indexWhere((item) => item.id == server.id);
      _servers.insert(index < 0 ? _servers.length : index + 1, duplicate);
    });
    if (!await _saveData()) return;
    _showMessage('Server duplicated.');
  }

  Future<void> _editSubscriptionUserAgent(String url) async {
    final current = _servers
        .where((server) => server.subscriptionUrl == url)
        .map((server) => server.subscriptionUserAgent?.trim() ?? '')
        .firstWhere((value) => value.isNotEmpty, orElse: () => '');
    final value = await showCupertinoDialog<String>(
      context: context,
      builder: (_) => ServerTextEntryDialog(
        title: 'Subscription User-Agent',
        label: 'User-Agent',
        initialValue: current,
        hint: 'Leave empty to use the global default',
        maxLength: 256,
        allowClear: false,
      ),
    );
    if (value == null || !mounted || !_canEditProfiles()) return;
    final String normalized;
    try {
      normalized = ConfigurationParserService.normalizeSubscriptionUserAgent(value);
    } on FormatException catch (error) {
      _showMessage(error.message.toString());
      return;
    }
    setState(() {
      _servers = _servers.map((server) => server.subscriptionUrl == url
          ? server.copyWith(subscriptionUserAgent: normalized)
          : server).toList();
    });
    await _saveData();
  }

  Future<void> _pingSubscription(String url) async {
    if (_connection.phase != VpnPhase.disconnected) {
      _showMessage('Disconnect the VPN before testing subscription delays.');
      return;
    }
    final profiles = _servers.where((server) => server.subscriptionUrl == url).toList();
    if (profiles.isEmpty) return;
    for (final server in profiles) {
      if (!mounted) return;
      await _pingServer(server);
    }
  }

  Future<void> _toggleFavorite(ServerModel server) async {
    if (!_canEditProfiles()) return;
    setState(() {
      _servers = _servers.map((item) => item.id == server.id
          ? item.copyWith(isFavorite: !item.isFavorite)
          : item).toList();
    });
    await _saveData();
  }

  Future<void> _moveServerToGroup(ServerModel server) async {
    if (!_canEditProfiles()) return;

    final group = await showCupertinoDialog<String> (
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
    if (!await _saveData()) return;
    _showMessage(normalized.isEmpty ? 'Server removed from its group.' : 'Server moved to $normalized.');
  }

  Future<void> _toggleSubscriptionInsecureCertificate(ServerModel server) async {
    final subscriptionUrl = server.subscriptionUrl;
    if (subscriptionUrl == null) return;
    final enable = !server.allowInsecureCertificate;
    if (enable) {
      final confirmed = await showCupertinoDialog<bool>(
        context: context,
        builder: (dialogContext) => CupertinoAlertDialog(
          title: Text('Allow insecure certificate?'),
          content: Text(
            'This applies to every profile from this subscription (${safeSubscriptionOrigin(Uri.tryParse(subscriptionUrl) ?? Uri())}). '
            'Nexo will accept an untrusted TLS certificate for this host during future refreshes.',
          ),
          actions: [
            CupertinoDialogAction(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: Text('Cancel'),
            ),
            CupertinoDialogAction(
              isDestructiveAction: true,
              onPressed: () => Navigator.pop(dialogContext, true),
              child: Text('Allow certificate'),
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
    if (!await _saveData()) return;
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
                style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700),
              ),
              const SizedBox(height: 16),
              QrImageView(
                data: data,
                version: QrVersions.auto,
                size: 240,
                backgroundColor: Colors.white,
              ),
              const SizedBox(height: 12),
              Text(
                'Scan this code with a compatible Nexo client.',
                textAlign: TextAlign.center,
                style: TextStyle(fontSize: 12, color: context.nexoColors.secondary),
              ),
              TextButton(
                onPressed: () => Navigator.pop(dialogContext),
                child: Text('Close'),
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

    final confirmed = await showCupertinoDialog<bool>(
      context: context,
      builder: (dialogContext) => CupertinoAlertDialog(
        title: Text('Delete configuration?'),
        content: Text(
          '“${server.name}” will be removed from this device. This cannot be undone.',
        ),
        actions: [
          CupertinoDialogAction(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: Text('Cancel'),
          ),
          CupertinoDialogAction(
            isDestructiveAction: true,
            onPressed: () => Navigator.pop(dialogContext, true),
            child: Text('Delete'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted || !_canEditProfiles()) return;

    setState(() {
      _servers.removeWhere((s) => s.id == server.id);

      if (_selectedServerId == server.id) {
        _selectedServerId = _servers.isEmpty ? null : _servers.first.id;
      }
    });

    if (!await _saveData()) return;
    _showMessage('Configuration removed.');
  }

  Future<void> _selectServer(ServerModel server) async {
    if (!_canEditProfiles() || server.id == _selectedServerId) return;

    if (_connection.phase == VpnPhase.connecting ||
        _connection.phase == VpnPhase.disconnecting ||
        _connection.isBusy) {
      _showMessage('Wait until the VPN connection state is stable before switching servers.');
      return;
    }

    if (_connection.phase == VpnPhase.connected) {
      final confirmed = await showCupertinoDialog<bool>(
        context: context,
        builder: (dialogContext) => CupertinoAlertDialog(
          title: Text('Switch server?'),
          content: Text(
            'Nexo will stop the current tunnel and connect to "${server.name}".',
          ),
          actions: [
            CupertinoDialogAction(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: Text('Cancel'),
            ),
            CupertinoDialogAction(
              isDefaultAction: true,
              onPressed: () => Navigator.pop(dialogContext, true),
              child: Text('Switch and connect'),
            ),
          ],
        ),
      );
      if (confirmed != true || !mounted || !_canEditProfiles()) return;

      try {
        final dnsProfile = DnsProfileCustomizer.apply(
          server.uri,
          _dnsMode,
          customEndpoint: _customDnsEndpoint,
          customBootstrap: _customDnsBootstrap,
        );
        final profile = RoutingProfileCustomizer.apply(
          dnsProfile,
          _routingRulesText,
        );
        await _connection.connect(profile, blockedApps: _blockedApps);
      } catch (_) {
        if (mounted) {
          _showMessage(
            'Could not switch to ${server.name}. The previous tunnel may have stopped; check VPN status.',
          );
        }
        return;
      }

      if (!mounted) return;
      setState(() {
        _selectedServerId = server.id;
        _currentTab = 0;
      });
      try {
        if (!await _saveData(rollbackUiOnFailure: false)) return;
        if (mounted) _showMessage('Connected to ${server.name}.');
      } catch (_) {
        if (mounted) {
          _showMessage(
            'Connected to ${server.name}, but the selected profile could not be saved.',
          );
        }
      }
      return;
    }

    setState(() {
      _selectedServerId = server.id;
      _currentTab = 0;
    });
    if (!await _saveData()) return;
    _showMessage('Server selected: ${server.name}');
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
      debugPrint('VPN disconnect retry failed.');
    }
  }

  Future<void> _confirmResetConnectionState() async {
    if (_connection.phase != VpnPhase.disconnecting ||
        _connection.isBusy ||
        _refreshingSubscriptions) {
      return;
    }
    final confirmed = await showCupertinoDialog<bool>(
      context: context,
      builder: (dialogContext) => CupertinoAlertDialog(
        title: Text('Reset local VPN state?'),
        content: Text(
          'The current native plugin does not expose a live Android tunnel-status query. '
          'Only continue after checking Android Settings > VPN and confirming that Nexo '
          'is disconnected. This clears Nexo’s local state; it cannot stop an active tunnel.',
        ),
        actions: [
          CupertinoDialogAction(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: Text('Cancel'),
          ),
          CupertinoDialogAction(
            isDestructiveAction: true,
            onPressed: () => Navigator.pop(dialogContext, true),
            child: Text('I confirmed — reset'),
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
      final dnsProfile = DnsProfileCustomizer.apply(server.uri, _dnsMode, customEndpoint: _customDnsEndpoint, customBootstrap: _customDnsBootstrap);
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
        customDnsEndpoint: _customDnsEndpoint,
        customDnsBootstrap: _customDnsBootstrap,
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
    if (_pingingAllServers || _visibleServers.isEmpty) return;
    if (_connection.phase != VpnPhase.disconnected) {
      _showMessage('Disconnect the VPN before testing individual server delays.');
      return;
    }
    setState(() => _pingingAllServers = true);
    try {
      // Probe sequentially: each native probe starts an isolated core runtime.
      for (final server in List<ServerModel>.of(_visibleServers)) {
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
                  decoration: BoxDecoration(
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

  Future<void> _testCurrentConnectionDelay() async {
    if (_testingCurrentDelay || !_connected) return;
    setState(() => _testingCurrentDelay = true);
    try {
      final delay = await _connection.testCurrentConnection();
      if (!mounted) return;
      setState(() => _currentConnectionDelay = PingResult.fromDelay(delay));
    } catch (error) {
      if (!mounted) return;
      setState(() => _currentConnectionDelay = PingResult.fromError(error));
    } finally {
      if (mounted) setState(() => _testingCurrentDelay = false);
    }
  }

  String _formatBytes(int bytes) {
    if (bytes < 1024) return '$bytes B';
    const units = ['KB', 'MB', 'GB', 'TB'];
    var value = bytes / 1024;
    var unit = 0;
    while (value >= 1024 && unit < units.length - 1) {
      value /= 1024;
      unit++;
    }
    return '${value.toStringAsFixed(value >= 100 ? 0 : 1)} ${units[unit]}';
  }

  Widget _subscriptionActionButton(IconData icon, String tooltip, VoidCallback onPressed, {bool busy = false}) {
    return Tooltip(
      message: tooltip,
      child: CupertinoButton(
        padding: const EdgeInsets.all(5),
        minSize: 28,
        onPressed: busy ? null : onPressed,
        child: busy
            ? const SizedBox(width: 15, height: 15, child: CupertinoActivityIndicator())
            : Icon(icon, size: 17, color: context.nexoColors.accent),
      ),
    );
  }

  Widget _buildSubscriptionOverview(BuildContext context) {
    final groups = <String, List<ServerModel>>{};
    for (final server in _servers) {
      final url = server.subscriptionUrl;
      if (url != null) groups.putIfAbsent(url, () => []).add(server);
    }
    if (groups.isEmpty) return const SizedBox.shrink();
    return Container(
      margin: const EdgeInsets.only(top: 12, bottom: 8),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: context.nexoColors.surface,
        borderRadius: BorderRadius.circular(17),
        border: Border.all(color: context.nexoColors.separator),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          Expanded(child: Text('Subscriptions', style: TextStyle(color: context.nexoColors.ink, fontSize: 14, fontWeight: FontWeight.w700))),
          Text('${groups.length} feeds · ${groups.values.fold<int>(0, (sum, items) => sum + items.length)} profiles',
            style: TextStyle(color: context.nexoColors.secondary, fontSize: 11)),
        ]),
        const SizedBox(height: 10),
        ...groups.entries.map((entry) {
          final uri = Uri.tryParse(entry.key);
          final host = uri?.host.isNotEmpty == true ? uri!.host : 'Subscription';
          // createdAt belongs to each profile; it is not the subscription refresh time.
          final status = _subscriptionStatuses[entry.key] ?? 'Profiles available';
          return Padding(
            padding: const EdgeInsets.only(top: 8),
            child: Row(children: [
              Icon(CupertinoIcons.link, color: context.nexoColors.accent, size: 17),
              const SizedBox(width: 9),
              Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(host, maxLines: 1, overflow: TextOverflow.ellipsis,
                  style: TextStyle(color: context.nexoColors.ink, fontSize: 12, fontWeight: FontWeight.w600)),
                Text(status, maxLines: 1, overflow: TextOverflow.ellipsis,
                  style: TextStyle(color: status.startsWith('Failed') || status.startsWith('Protected') ? Colors.orange.shade800 : context.nexoColors.secondary, fontSize: 10)),
              ])),
              Text('${entry.value.length}', style: TextStyle(color: context.nexoColors.secondary, fontSize: 12, fontWeight: FontWeight.w700)),
              const SizedBox(width: 8),
              _subscriptionActionButton(CupertinoIcons.arrow_clockwise, 'Refresh subscription', () => _refreshSubscriptions(onlyUrl: entry.key), busy: _refreshingSubscriptions),
              _subscriptionActionButton(CupertinoIcons.gear, 'Subscription settings', () => _editSubscriptionUserAgent(entry.key)),
              _subscriptionActionButton(CupertinoIcons.speedometer, 'Test real delay', () => _pingSubscription(entry.key)),
            ]),
          );
        }),
      ]),
    );
  }

  Widget _buildTrafficMetric(BuildContext context, String label, String value, IconData icon) {
    return Expanded(
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 13),
        decoration: BoxDecoration(
          color: context.nexoColors.surface,
          borderRadius: BorderRadius.circular(16),
          border: Border.all(color: context.nexoColors.separator),
        ),
        child: Row(children: [
          Icon(icon, color: context.nexoColors.accent, size: 18),
          const SizedBox(width: 8),
          Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(label, style: TextStyle(color: context.nexoColors.secondary, fontSize: 10)),
            const SizedBox(height: 3),
            Text(value, maxLines: 1, overflow: TextOverflow.ellipsis,
              style: TextStyle(color: context.nexoColors.ink, fontSize: 13, fontWeight: FontWeight.w700)),
          ])),
        ]),
      ),
    );
  }

  Widget _buildHome(BuildContext context) {
    final statusColor = _connected ? context.nexoColors.success : (_connecting ? context.nexoColors.accent : context.nexoColors.secondary);
    return ListView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(18, 12, 18, 28),
      children: [
        Row(
          children: [
            const Spacer(),
            Text('Nexo', style: TextStyle(color: context.nexoColors.ink, fontSize: 23, fontWeight: FontWeight.w700, letterSpacing: -.5)),
            const Spacer(),
            Semantics(
            button: true,
            label: 'Add configuration',
            child: Tooltip(
              message: 'Add configuration',
              child: Material(
                color: context.nexoColors.surface,
                shape: CircleBorder(side: BorderSide(color: context.nexoColors.separator)),
                child: InkWell(
                  customBorder: const CircleBorder(),
                  onTap: _addServer,
                  child: const SizedBox(
                    width: 44,
                    height: 44,
                    child: Icon(CupertinoIcons.add, color: context.nexoColors.accent, size: 25),
                  ),
                ),
              ),
            ),
          ),
          ],
        ),
        const SizedBox(height: 28),
        Center(child: Text('CONNECTION TIME', style: TextStyle(color: context.nexoColors.secondary, fontSize: 11, letterSpacing: 1.15, fontWeight: FontWeight.w600))),
        const SizedBox(height: 7),
        Center(child: Text(_connected ? SessionDurationFormatter.format(_connection.durationSeconds) : '00:00:00', style: TextStyle(color: context.nexoColors.ink, fontSize: 27, fontWeight: FontWeight.w500, letterSpacing: -.5, fontFeatures: [FontFeature.tabularFigures()]))),
        const SizedBox(height: 24),
        Center(
          child: ConnectionControl(
            connected: _connected,
            connecting: _connecting,
            reduceMotion: widget.reduceMotion,
            enabled: !_connecting && !_pingingAllServers,
            onPressed: () { _selectionHaptic(); _toggleConnection(); },
          ),
        ),
        const SizedBox(height: 20),
        if (_connected) ...[
          Row(children: [
            _buildTrafficMetric(context, 'Download', '${_formatBytes(_connection.downloadSpeed)}/s', CupertinoIcons.arrow_down),
            const SizedBox(width: 9),
            _buildTrafficMetric(context, 'Upload', '${_formatBytes(_connection.uploadSpeed)}/s', CupertinoIcons.arrow_up),
          ]),
          const SizedBox(height: 9),
          Row(children: [
            _buildTrafficMetric(context, 'Received', _formatBytes(_connection.downloadBytes), Icons.download_rounded),
            const SizedBox(width: 9),
            _buildTrafficMetric(context, 'Sent', _formatBytes(_connection.uploadBytes), Icons.upload_rounded),
          ]),
          const SizedBox(height: 10),
          Align(alignment: Alignment.centerRight, child: TextButton.icon(
            onPressed: _testingCurrentDelay ? null : _testCurrentConnectionDelay,
            icon: _testingCurrentDelay
                ? const SizedBox(width: 14, height: 14, child: CircularProgressIndicator(strokeWidth: 2))
                : Icon(CupertinoIcons.speedometer, size: 17),
            label: Text(_testingCurrentDelay ? 'Testing real delay…' : 'Real Delay: ${_currentConnectionDelay?.label ?? 'Test'}'),
          )),
        ],
        Center(child: Container(padding: const EdgeInsets.symmetric(horizontal: 17, vertical: 10), decoration: BoxDecoration(color: context.nexoColors.surface, borderRadius: BorderRadius.circular(24), border: Border.all(color: context.nexoColors.separator)),
          child: Row(mainAxisSize: MainAxisSize.min, children: [Container(width: 7, height: 7, decoration: BoxDecoration(color: statusColor, shape: BoxShape.circle)), const SizedBox(width: 9),
            Text(_disconnecting ? 'Disconnecting' : _connecting ? 'Connecting' : _connected ? 'Connected · Protected' : 'Not connected', style: TextStyle(color: context.nexoColors.ink, fontSize: 12, fontWeight: FontWeight.w700))]))),
        if (_disconnecting)
          Center(
            child: Wrap(
              alignment: WrapAlignment.center,
              spacing: 8,
              children: [
                TextButton.icon(
                  onPressed: _connection.isBusy ? null : _retryDisconnect,
                  icon: Icon(Icons.refresh_rounded),
                  label: Text('Retry disconnect'),
                ),
                TextButton(
                  onPressed: _connection.isBusy ? null : _confirmResetConnectionState,
                  child: Text('Reset state'),
                ),
              ],
            ),
          ),
        const SizedBox(height: 30),
        Container(
          margin: const EdgeInsets.only(top: 22, bottom: 14),
          padding: const EdgeInsets.all(4),
          decoration: BoxDecoration(color: context.nexoColors.surface, borderRadius: BorderRadius.circular(28), border: Border.all(color: context.nexoColors.separator)),
          child: Row(children: [
            Expanded(child: _profileModeButton(context, 'Local Profiles', !_showSubscriptions, () => setState(() => _showSubscriptions = false))),
            Expanded(child: _profileModeButton(context, 'Subscriptions', _showSubscriptions, () => setState(() => _showSubscriptions = true))),
          ]),
        ),
        if (_showSubscriptions) _buildSubscriptionOverview(context),
        Row(children: [
          Expanded(child: Text(_showSubscriptions ? 'Subscription Profiles' : 'Local Profiles', style: TextStyle(color: context.nexoColors.ink, fontSize: 16, fontWeight: FontWeight.w800))),
          Text('${_visibleServers.length}', style: TextStyle(color: context.nexoColors.secondary, fontSize: 11.5, fontWeight: FontWeight.w700)),
          const SizedBox(width: 8),
          if (_showSubscriptions) ...[
            Tooltip(
              message: 'Refresh subscriptions',
              child: Material(
                color: context.nexoColors.surface,
                shape: const CircleBorder(),
                child: InkWell(
                  customBorder: const CircleBorder(),
                  onTap: _refreshingSubscriptions ? null : _refreshSubscriptions,
                  child: SizedBox(
                    width: 36,
                    height: 36,
                    child: _refreshingSubscriptions
                        ? const Padding(
                            padding: EdgeInsets.all(10),
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : Icon(CupertinoIcons.arrow_clockwise, color: context.nexoColors.accent, size: 19),
                  ),
                ),
              ),
            ),
            const SizedBox(width: 6),
          ],
          Semantics(
            button: true,
            label: 'Test real delay for profiles in the selected section',
            child: Tooltip(message: 'Test real delay through profiles in this section', child: Material(
            color: context.nexoColors.selectedSurface, shape: const CircleBorder(),
            child: InkWell(customBorder: const CircleBorder(), onTap: (_pingingAllServers || _connecting || _disconnecting || _connected) ? null : _pingAllServers,
              child: SizedBox(width: 36, height: 36, child: Center(child: _pingingAllServers
                ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                : Icon(CupertinoIcons.speedometer, color: context.nexoColors.accent, size: 20))),
            ),
          )),
          ),
        ]),
        const SizedBox(height: 10),
        if (!_loading && _servers.isNotEmpty) ...[
          TextField(
            onChanged: (value) => setState(() => _serverSearchQuery = value.trim().toLowerCase()),
            decoration: InputDecoration(
              hintText: 'Search configurations',
              prefixIcon: Icon(CupertinoIcons.search, size: 18),
              isDense: true,
              filled: true,
              fillColor: context.nexoColors.surface,
              contentPadding: const EdgeInsets.symmetric(vertical: 10),
              border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide(color: context.nexoColors.separator)),
              enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide(color: context.nexoColors.separator)),
            ),
          ),
          const SizedBox(height: 8),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(children: [
              _sortChip(context, 'Custom', _ServerSort.custom),
              _sortChip(context, 'Name', _ServerSort.name),
              _sortChip(context, 'Delay', _ServerSort.delay),
              _sortChip(context, 'Favorites', _ServerSort.favorites),
            ]),
          ),
        ],
        if (_loading) _buildServerListSkeleton()
        else if (_visibleServers.isEmpty) Panel(padding: const EdgeInsets.all(22), child: Column(children: [
          Icon(Icons.add_link_rounded, color: context.nexoColors.accent, size: 30), const SizedBox(height: 8),
          Text(_showSubscriptions ? 'No subscriptions yet' : 'No local profiles yet', style: TextStyle(color: context.nexoColors.ink, fontWeight: FontWeight.w800)),
          Text(_showSubscriptions ? 'Tap + to import a subscription source.' : 'Tap + to import a local server profile.', textAlign: TextAlign.center, style: TextStyle(color: context.nexoColors.secondary, fontSize: 12)),
          FilledButton.icon(onPressed: _addServer, icon: Icon(Icons.add_rounded), label: Text('Add configuration')),
        ]))
        else ..._visibleServers.map((item) => Padding(padding: const EdgeInsets.only(bottom: 10), child: ServerCard(
          server: item, selected: item.id == _selectedServerId, onTap: () { _selectionHaptic(); _selectServer(item); },
          pingText: _pingingServers.contains(item.id) ? '…' : _pingResults[item.id]?.label,
          pingTooltip: _pingResults[item.id]?.reason,
          reduceMotion: widget.reduceMotion,
          onToggleFavorite: () { _selectionHaptic(); _toggleFavorite(item); }, onDelete: () => _deleteServer(item), onRename: () => _renameServer(item),
          onDuplicate: () => _duplicateServer(item), onGroup: () => _moveServerToGroup(item),
          allowInsecureCertificate: item.allowInsecureCertificate,
          onToggleInsecureCertificate: item.subscriptionUrl == null
              ? null
              : () => _toggleSubscriptionInsecureCertificate(item),
          onCopyLink: () => _copyServerLink(item),
          onShowQr: () => _showServerQr(item),
        ))),
      ],
    );
  }


  Widget _profileModeButton(BuildContext context, String label, bool selected, VoidCallback onTap) {
    return AnimatedContainer(
      duration: widget.reduceMotion ? Duration.zero : NexoDesign.motionFast,
      decoration: BoxDecoration(color: selected ? context.nexoColors.selectedSurface : Colors.transparent, borderRadius: BorderRadius.circular(24)),
      child: CupertinoButton(
        padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 8),
        onPressed: onTap,
        child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
          Icon(label == 'Local Profiles' ? CupertinoIcons.list_bullet : CupertinoIcons.cloud, size: 16, color: selected ? context.nexoColors.accent : context.nexoColors.secondary),
          const SizedBox(width: 6),
          Flexible(child: Text(label, maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(color: selected ? context.nexoColors.accent : context.nexoColors.secondary, fontSize: 12, fontWeight: FontWeight.w700))),
        ]),
      ),
    );
  }

  List<ServerModel> get _visibleServers {
    final query = _serverSearchQuery;
    final result = _servers.where((server) {
      if (_showSubscriptions != (server.subscriptionUrl != null)) return false;
      if (query.isEmpty) return true;
      return server.name.toLowerCase().contains(query) ||
          server.protocol.toLowerCase().contains(query) ||
          (server.groupName?.toLowerCase().contains(query) ?? false) ||
          (server.subscriptionUrl?.toLowerCase().contains(query) ?? false);
    }).toList();
    switch (_serverSort) {
      case _ServerSort.custom:
        break;
      case _ServerSort.name:
        result.sort((a, b) => a.name.toLowerCase().compareTo(b.name.toLowerCase()));
      case _ServerSort.delay:
        result.sort((a, b) {
          final left = _pingResults[a.id]?.delayMs ?? 1 << 30;
          final right = _pingResults[b.id]?.delayMs ?? 1 << 30;
          return left.compareTo(right);
        });
      case _ServerSort.favorites:
        result.sort((a, b) {
          final favoriteOrder = (b.isFavorite ? 1 : 0).compareTo(a.isFavorite ? 1 : 0);
          return favoriteOrder != 0 ? favoriteOrder : a.name.toLowerCase().compareTo(b.name.toLowerCase());
        });
    }
    return result;
  }

  Widget _sortChip(BuildContext context, String label, _ServerSort value) {
    final selected = _serverSort == value;
    return Padding(
      padding: const EdgeInsets.only(right: 7),
      child: ChoiceChip(
        label: Text(label),
        selected: selected,
        onSelected: (_) => setState(() => _serverSort = value),
        labelStyle: TextStyle(fontSize: 12, color: selected ? Colors.white : context.nexoColors.secondary),
        selectedColor: context.nexoColors.accent,
        backgroundColor: context.nexoColors.surface,
        side: BorderSide(color: selected ? context.nexoColors.accent : context.nexoColors.separator),
        visualDensity: VisualDensity.compact,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    // Keep the active page directly in the Scaffold body. The previous
    // IndexedStack/TickerMode composition could leave the content area blank
    // on some Android builds while the bottom navigation remained visible.
    final Widget activePage = _currentTab == 0
        ? _buildHome(context)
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
            customDnsEndpoint: _customDnsEndpoint,
            customDnsBootstrap: _customDnsBootstrap,
            onSaveCustomDns: _saveCustomDnsSettings,
            routingRulesText: _routingRulesText,
            onSaveRoutingRules: _saveRoutingRules,
            blockedApps: _blockedApps,
            onSaveBlockedApps: _saveBlockedApps,
            subscriptionUserAgent: _subscriptionUserAgent,
            onSaveSubscriptionUserAgent: _saveSubscriptionUserAgent,
            themePreference: widget.themePreference,
            hapticsEnabled: widget.hapticsEnabled,
            reduceMotion: widget.reduceMotion,
            textScale: widget.textScale,
            onThemeChanged: widget.onThemeChanged,
            onHapticsChanged: widget.onHapticsChanged,
            onReduceMotionChanged: widget.onReduceMotionChanged,
            onTextScaleChanged: widget.onTextScaleChanged,
          );

    return Scaffold(
      backgroundColor: context.nexoColors.background,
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
          constraints: const BoxConstraints(maxWidth: 208),
          child: Panel(padding: const EdgeInsets.all(5), radius: 30, color: Colors.white,
            child: Row(children: [
              Expanded(child: _bottomTab(context, CupertinoIcons.house, CupertinoIcons.house_fill, 'Home', 0)),
              Expanded(child: _bottomTab(context, CupertinoIcons.settings, CupertinoIcons.settings_solid, 'Settings', 1)),
            ]),
          ),
        )),
      ),
    );
  }

  Widget _bottomTab(BuildContext context, IconData icon, IconData selectedIcon, String label, int index) {
    final selected = _currentTab == index;
    return InkWell(
      borderRadius: BorderRadius.circular(22),
      onTap: () => setState(() => _currentTab = index),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 220),
        curve: Curves.easeOutCubic,
        padding: const EdgeInsets.symmetric(vertical: 8),
        decoration: BoxDecoration(color: selected ? context.nexoColors.selectedSurface : Colors.transparent, borderRadius: BorderRadius.circular(24)),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Icon(selected ? selectedIcon : icon, color: selected ? context.nexoColors.accent : context.nexoColors.secondary, size: 20),
          const SizedBox(height: 2),
          Text(label, style: TextStyle(color: selected ? context.nexoColors.accent : context.nexoColors.secondary, fontSize: 12, fontWeight: FontWeight.w700)),
        ]),
      ),
    );
  }
}
