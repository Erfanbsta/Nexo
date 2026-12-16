
import 'package:flutter/material.dart';

import 'models/server_model.dart';
import 'services/storage_service.dart';
import 'services/vpn_service.dart';
import 'services/scanner_service.dart';
import 'services/configuration_parser_service.dart';
import 'services/subscription_reconciler.dart';
import 'widgets/nexo_logo.dart';
import 'widgets/server_card.dart';
import 'widgets/connect_slider.dart';
import 'widgets/liquid_glass.dart';

const Color bg = Color(0xFF081321);
const Color surface = Color(0xCC172A43);
const Color ink = Color(0xFFF2F7FF);
const Color muted = Color(0xFF9AAEC5);
const Color blue = Color(0xFF62A5FF);
const Color green = Color(0xFF39D6A2);
const Color line = Color(0x24FFFFFF);
const Color paleBlue = Color(0x332F83E6);

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const NexoApp());
}

class NexoApp extends StatelessWidget {
  const NexoApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Nexo VPN',
      theme: ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: bg,
        colorScheme: ColorScheme.fromSeed(
          seedColor: blue,
          brightness: Brightness.dark,
        ),
        useMaterial3: true,
        fontFamily: null,
        dialogTheme: DialogThemeData(
          backgroundColor: surface,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(24),
            side: const BorderSide(color: line),
          ),
          titleTextStyle: const TextStyle(
            color: ink,
            fontSize: 17,
            fontWeight: FontWeight.w800,
          ),
          contentTextStyle: const TextStyle(
            color: muted,
            fontSize: 12,
            height: 1.5,
          ),
        ),
        appBarTheme: const AppBarTheme(
          backgroundColor: bg,
          foregroundColor: ink,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          centerTitle: false,
        ),
        navigationBarTheme: const NavigationBarThemeData(
          backgroundColor: Colors.transparent,
          indicatorColor: paleBlue,
          elevation: 0,
          height: 68,
          labelTextStyle: WidgetStatePropertyAll(
            TextStyle(
              fontSize: 10,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
      ),
      home: const NexoHomePage(),
    );
  }
}

class NexoHomePage extends StatefulWidget {
  const NexoHomePage({super.key});

  @override
  State<NexoHomePage> createState() => _NexoHomePageState();
}

class _NexoHomePageState extends State<NexoHomePage> {
  final StorageService _storage = StorageService();
  final VpnService _vpn = VpnService();
  final ScannerService _scanner = ScannerService();
  final ConfigurationParserService _configurationParser =
      ConfigurationParserService();

  final TextEditingController _hostController = TextEditingController();
  final TextEditingController _portController =
      TextEditingController(text: '443');
  final TextEditingController _serverSearchController = TextEditingController();

  List<ServerModel> _servers = [];
  String? _selectedServerId;
  String _selectedGroupFilter = 'All';
  String? _scanResult;

  bool _connected = false;
  bool _loading = true;
  bool _connecting = false;
  bool _scanning = false;
  bool _refreshingSubscriptions = false;

  int _currentTab = 0;

  ServerModel? get _selectedServer {
    for (final server in _servers) {
      if (server.id == _selectedServerId) return server;
    }
    return null;
  }

  bool get _disconnecting => _vpn.phase == VpnPhase.disconnecting;

  @override
  void initState() {
    super.initState();

    _vpn.addListener(_handleVpnStateChanged);
    _handleVpnStateChanged();

    // Subscribe to native VPN status as soon as the app starts. This lets the
    // UI recover the live tunnel state after Flutter activity/process recreation.
    _initializeVpn();
    _loadData();
  }

  Future<void> _initializeVpn() async {
    try {
      await _vpn.initialize();
    } catch (_) {
      if (mounted) {
        _showMessage(
          'The VPN service could not initialize. Restart the app and try again.',
        );
      }
    }
  }

  @override
  void dispose() {
    _vpn.removeListener(_handleVpnStateChanged);
    _vpn.dispose();
    _hostController.dispose();
    _portController.dispose();
    _serverSearchController.dispose();
    super.dispose();
  }

  void _handleVpnStateChanged() {
    if (!mounted) return;

    final phase = _vpn.phase;
    setState(() {
      _connected = phase == VpnPhase.connected;
      _connecting = phase == VpnPhase.connecting ||
          phase == VpnPhase.disconnecting;
    });
  }

  Future<void> _loadData() async {
    final servers = await _storage.loadServers();
    final selectedId = await _storage.loadSelectedServer();

    if (!mounted) return;

    setState(() {
      _servers = servers;
      _selectedServerId = servers.any((s) => s.id == selectedId)
          ? selectedId
          : null;
      _loading = false;
    });
  }

  Future<void> _saveData() async {
    await _storage.saveServers(_servers);
    await _storage.saveSelectedServer(_selectedServerId);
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

  Future<void> _addServer() async {
    final controller = TextEditingController();

    final link = await showDialog<String>(
      context: context,
      barrierDismissible: true,
      builder: (dialogContext) {
        return Dialog(
          backgroundColor: surface,
          elevation: 0,
          insetPadding: const EdgeInsets.symmetric(horizontal: 22),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(28),
            side: const BorderSide(color: line),
          ),
          child: Padding(
            padding: const EdgeInsets.all(22),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Container(
                      width: 46,
                      height: 46,
                      decoration: BoxDecoration(
                        color: paleBlue,
                        borderRadius: BorderRadius.circular(15),
                      ),
                      child: const Icon(
                        Icons.add_link_rounded,
                        color: blue,
                        size: 23,
                      ),
                    ),
                    const SizedBox(width: 13),
                    const Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            'Add configuration',
                            style: TextStyle(
                              color: ink,
                              fontSize: 17,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                          SizedBox(height: 3),
                          Text(
                            'Import links, subscriptions, JSON or YAML',
                            style: TextStyle(
                              color: muted,
                              fontSize: 10,
                            ),
                          ),
                        ],
                      ),
                    ),
                    IconButton(
                      onPressed: () => Navigator.pop(dialogContext),
                      icon: const Icon(
                        Icons.close_rounded,
                        color: muted,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 23),
                const Text(
                  'CONFIGURATION LINK',
                  style: TextStyle(
                    color: muted,
                    fontSize: 10,
                    letterSpacing: 1.2,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: controller,
                  autofocus: true,
                  minLines: 4,
                  maxLines: 6,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 12,
                  ),
                  decoration: InputDecoration(
                    hintText: 'Paste a link, subscription URL, base64, Xray JSON, Clash YAML or sing-box JSON. WireGuard profiles are imported through Clash or sing-box formats.',
                    hintStyle: const TextStyle(
                      color: muted,
                      fontSize: 11,
                    ),
                    filled: true,
                    fillColor: bg,
                    contentPadding: const EdgeInsets.all(16),
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(17),
                      borderSide: const BorderSide(color: line),
                    ),
                    enabledBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(17),
                      borderSide: const BorderSide(color: line),
                    ),
                    focusedBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(17),
                      borderSide: const BorderSide(
                        color: blue,
                        width: 1.4,
                      ),
                    ),
                  ),
                ),
                const SizedBox(height: 19),
                SizedBox(
                  width: double.infinity,
                  height: 49,
                  child: FilledButton.icon(
                    onPressed: () {
                      Navigator.pop(
                        dialogContext,
                        controller.text.trim(),
                      );
                    },
                    icon: const Icon(Icons.download_rounded, size: 19),
                    label: const Text(
                      'IMPORT CONFIGURATION',
                      style: TextStyle(
                        fontSize: 11,
                        fontWeight: FontWeight.w800,
                        letterSpacing: 0.6,
                      ),
                    ),
                    style: FilledButton.styleFrom(
                      backgroundColor: blue,
                      foregroundColor: Colors.white,
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(15),
                      ),
                    ),
                  ),
                ),
                const SizedBox(height: 9),
                const Center(
                  child: Text(
                    'Links · Subscriptions · Xray JSON · Clash YAML · sing-box JSON · WireGuard*',
                    style: TextStyle(
                      color: muted,
                      fontSize: 10,
                    ),
                  ),
                ),
              ],
            ),
          ),
        );
      },
    );

    controller.dispose();

    if (link == null || link.isEmpty) return;

    try {
      final inputUri = Uri.tryParse(link);
      final isSubscriptionUrl = inputUri != null &&
          inputUri.scheme.toLowerCase() == 'https' &&
          inputUri.host.isNotEmpty &&
          !link.contains(RegExp(r'\s'));

      final parsedProfiles = isSubscriptionUrl
          ? await _configurationParser.fetchSubscription(inputUri)
          : _configurationParser.parseMany(link);

      final imported = parsedProfiles.map((parsed) {
        return ServerModel.fromUri(
          parsed.uri,
          name: parsed.name,
          protocol: parsed.protocol,
          subscriptionUrl: parsed.subscriptionUrl,
        );
      }).toList();

      if (imported.isEmpty) {
        _showMessage('No supported configurations were found.');
        return;
      }

      setState(() {
        _servers.addAll(imported);
        _selectedServerId = imported.first.id;
      });

      await _saveData();
      _showMessage('${imported.length} configuration(s) imported successfully.');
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

    if (_vpn.isConnected || _vpn.isBusy) {
      _showMessage('Disconnect and wait for the VPN to stop before refreshing subscriptions.');
      return;
    }

    setState(() => _refreshingSubscriptions = true);

    try {
      var refreshedCount = 0;
      var failedCount = 0;
      var protectedCount = 0;

      for (final url in subscriptionUrls) {
        try {
          final parsedProfiles =
              await _configurationParser.fetchSubscription(Uri.parse(url));
          if (!mounted) return;

          // Read the latest state after the network request so edits made
          // during download are not overwritten by an old snapshot.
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
    final controller = TextEditingController(text: server.name);
    final name = await showDialog<String>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Rename server'),
        content: TextField(
          controller: controller,
          autofocus: true,
          maxLength: 48,
          decoration: const InputDecoration(labelText: 'Server name'),
          onSubmitted: (value) => Navigator.pop(dialogContext, value.trim()),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, controller.text.trim()),
            child: const Text('Save'),
          ),
        ],
      ),
    );
    controller.dispose();
    if (name == null || name.trim().isEmpty || name.trim() == server.name) return;
    setState(() {
      _servers = _servers
          .map((item) => item.id == server.id ? item.copyWith(name: name.trim()) : item)
          .toList();
    });
    await _saveData();
    _showMessage('Server renamed.');
  }

  Future<void> _duplicateServer(ServerModel server) async {
    final duplicate = ServerModel.fromUri(
      server.uri,
      name: '${server.name} copy',
      protocol: server.protocol,
      subscriptionUrl: server.subscriptionUrl,
      groupName: server.groupName,
    );
    setState(() {
      final index = _servers.indexWhere((item) => item.id == server.id);
      _servers.insert(index < 0 ? _servers.length : index + 1, duplicate);
    });
    await _saveData();
    _showMessage('Server duplicated.');
  }

  Future<void> _moveServerToGroup(ServerModel server) async {
    final controller = TextEditingController(text: server.groupName ?? '');
    final group = await showDialog<String>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Move to group'),
        content: TextField(
          controller: controller,
          autofocus: true,
          maxLength: 32,
          decoration: const InputDecoration(
            labelText: 'Group name',
            hintText: 'e.g. Europe, Work, Favorites',
          ),
          onSubmitted: (value) => Navigator.pop(dialogContext, value.trim()),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, ''),
            child: const Text('Remove group'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, controller.text.trim()),
            child: const Text('Save'),
          ),
        ],
      ),
    );
    controller.dispose();
    if (group == null) return;
    final normalized = group.trim();
    setState(() {
      _servers = _servers.map((item) {
        if (item.id != server.id) return item;
        return item.copyWith(
          groupName: normalized.isEmpty ? null : normalized,
          clearGroupName: normalized.isEmpty,
        );
      }).toList();
      if (_selectedGroupFilter != 'All' &&
          _selectedGroupFilter != 'Ungrouped' &&
          !_servers.any((item) => item.groupName == _selectedGroupFilter)) {
        _selectedGroupFilter = 'All';
      }
    });
    await _saveData();
    _showMessage(normalized.isEmpty ? 'Server removed from its group.' : 'Server moved to $normalized.');
  }

  Future<void> _deleteServer(ServerModel server) async {
    if (_vpn.phase != VpnPhase.disconnected &&
        server.id == _selectedServerId) {
      _showMessage('Disconnect or wait for the VPN tunnel to stop before deleting the active server.');
      return;
    }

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
    if (_vpn.phase != VpnPhase.disconnected) {
      _showMessage('Disconnect or wait for the VPN tunnel to stop before changing servers.');
      return;
    }

    setState(() => _selectedServerId = server.id);
    await _saveData();

    _showMessage('Server selected: ${server.name}');
    setState(() => _currentTab = 0);
  }

  Future<void> _toggleConnection() async {
    if (_refreshingSubscriptions) {
      _showMessage('Wait until subscription refresh finishes.');
      return;
    }
    if (_connecting) return;

    if (_connected) {
      setState(() {
        _connecting = true;
      });

      try {
        await _vpn.disconnect();

        if (!mounted) return;

        setState(() {
          _connected = false;
        });

        _showMessage('VPN disconnected.');
      } catch (e) {
        _showMessage('Disconnect failed: $e');
      } finally {
        if (mounted) setState(() => _connecting = false);
      }

      return;
    }

    final server = _selectedServer;

    if (server == null) {
      _showMessage('Please import a configuration first.');
      setState(() => _currentTab = 1);
      return;
    }

    setState(() {
      _connecting = true;
    });

    try {
      await _vpn.connect(server.uri);

      if (!mounted) return;

      setState(() {
        _connected = true;
      });

      _showMessage('Secure connection established.');
    } catch (e) {
      if (!mounted) return;

      setState(() {
        _connected = false;
      });

      _showMessage('Connection failed: $e');
    } finally {
      if (mounted) setState(() => _connecting = false);
    }
  }

  Future<void> _scanServer() async {
    final host = _hostController.text.trim();
    final port = int.tryParse(_portController.text.trim());

    if (host.isEmpty || port == null || port < 1 || port > 65535) {
      _showMessage('Enter a valid host and port.');
      return;
    }

    FocusScope.of(context).unfocus();

    setState(() {
      _scanning = true;
      _scanResult = null;
    });

    try {
      final result = await _scanner.scan(host: host, port: port);

      if (!mounted) return;

      setState(() {
        _scanResult = '''
Host: ${result.host}
Port: ${result.port}
TCP: ${result.tcpReachable ? 'Reachable' : 'Failed'}
TLS: ${result.tlsReachable ? 'Reachable' : 'Failed'}
Time: ${result.elapsed.inMilliseconds} ms
${result.error ?? ''}
''';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _scanResult = 'Scan failed: $e');
    } finally {
      if (mounted) setState(() => _scanning = false);
    }
  }

  // Shared visual components

  Widget _panel({
    required Widget child,
    EdgeInsets padding = const EdgeInsets.all(18),
    Color color = surface,
  }) {
    return GlassPanel(
      padding: padding,
      color: color,
      border: Border.all(color: line),
      child: child,
    );
  }

  Widget _sectionLabel(String text) {
    return Text(
      text.toUpperCase(),
      style: const TextStyle(
        color: muted,
        fontSize: 10,
        letterSpacing: 1.5,
        fontWeight: FontWeight.w800,
      ),
    );
  }

  Widget _pageIntro(
    String title,
    String subtitle, {
    IconData? icon,
  }) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 23),
      child: Row(
        children: [
          if (icon != null) ...[
            Container(
              width: 48,
              height: 48,
              decoration: BoxDecoration(
                color: paleBlue,
                borderRadius: BorderRadius.circular(16),
              ),
              child: Icon(icon, color: blue, size: 24),
            ),
            const SizedBox(width: 13),
          ],
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 22,
                    fontWeight: FontWeight.w800,
                    letterSpacing: -0.5,
                  ),
                ),
                const SizedBox(height: 5),
                Text(
                  subtitle,
                  style: const TextStyle(
                    color: muted,
                    fontSize: 11,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  // Home screen

  Widget _buildHome() {
    final server = _selectedServer;

    final statusColor = _disconnecting || _connected
        ? green
        : _connecting
            ? blue
            : muted;

    return SingleChildScrollView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(21, 12, 21, 28),
      child: Column(
        children: [
          _buildHomeHeader(),
          const SizedBox(height: 25),

          // Main connection card
          _panel(
            padding: const EdgeInsets.fromLTRB(19, 25, 19, 21),
            child: Column(
              children: [
                Row(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    AnimatedContainer(
                      duration: const Duration(milliseconds: 250),
                      width: 8,
                      height: 8,
                      decoration: BoxDecoration(
                        color: statusColor,
                        shape: BoxShape.circle,
                        boxShadow: [
                          BoxShadow(
                            color: statusColor.withValues(alpha: 0.25),
                            blurRadius: 8,
                            spreadRadius: 2,
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(width: 9),
                    Text(
                      _disconnecting
                          ? 'CLOSING SECURE TUNNEL'
                          : _connecting
                          ? 'ESTABLISHING CONNECTION'
                          : _connected
                              ? 'CONNECTION SECURED'
                              : 'YOU ARE NOT PROTECTED',
                      style: TextStyle(
                        color: statusColor,
                        fontSize: 9,
                        letterSpacing: 1.3,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 27),

                // Animated connection core
                ConnectionOrb(
                  connected: _connected,
                  connecting: _connecting,
                  disconnecting: _disconnecting,
                ),
                const SizedBox(height: 22),
                Text(
                  _disconnecting
                      ? 'Disconnecting'
                      : _connecting
                      ? 'Connecting'
                      : _connected
                          ? 'You are protected'
                          : 'Stay private. Stay secure.',
                  textAlign: TextAlign.center,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 21,
                    fontWeight: FontWeight.w800,
                    letterSpacing: -0.6,
                  ),
                ),
                const SizedBox(height: 8),
                Text(
                  _disconnecting
                      ? 'Please wait while your secure tunnel closes.'
                      : _connecting
                      ? 'Please wait while your secure tunnel starts.'
                      : _connected
                          ? 'Your connection is routed securely.'
                          : 'Connect to protect your internet traffic.',
                  textAlign: TextAlign.center,
                  style: const TextStyle(
                    color: muted,
                    fontSize: 11,
                    height: 1.5,
                  ),
                ),
                const SizedBox(height: 25),
                ConnectSlider(
                  connected: _connected,
                  loading: _connecting,
                  disconnecting: _disconnecting,
                  onComplete: _toggleConnection,
                ),
                const SizedBox(height: 13),
                Text(
                  _disconnecting
                      ? 'DISCONNECTING...'
                      : _connecting
                      ? 'PLEASE WAIT'
                      : _connected
                          ? 'SLIDE TO DISCONNECT'
                          : 'SLIDE TO START SECURE CONNECTION',
                  style: const TextStyle(
                    color: muted,
                    fontSize: 9,
                    letterSpacing: 1.1,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                if (_connected) ...[
                  const SizedBox(height: 22),
                  Container(
                    height: 1,
                    color: Colors.white.withValues(alpha: 0.09),
                  ),
                  const SizedBox(height: 16),
                  Row(
                    children: [
                      Expanded(
                        child: _liveMetric(
                          Icons.south_rounded,
                          'DOWNLOAD',
                          _formatTrafficRate(_vpn.downloadSpeed),
                          blue,
                        ),
                      ),
                      Expanded(
                        child: _liveMetric(
                          Icons.north_rounded,
                          'UPLOAD',
                          _formatTrafficRate(_vpn.uploadSpeed),
                          green,
                        ),
                      ),
                      Expanded(
                        child: _liveMetric(
                          Icons.timer_outlined,
                          'SESSION',
                          _formatDuration(_vpn.durationSeconds),
                          const Color(0xFFC5A6FF),
                        ),
                      ),
                    ],
                  ),
                ],
              ],
            ),
          ),

          const SizedBox(height: 23),

          // Selected server heading
          Row(
            children: [
              Expanded(child: _sectionLabel('Selected server')),
              TextButton(
                onPressed: () {
                  setState(() => _currentTab = 1);
                },
                child: const Text(
                  'View all',
                  style: TextStyle(
                    color: blue,
                    fontSize: 11,
                    fontWeight: FontWeight.w800,
                  ),
                ),
              ),
            ],
          ),

          // Selected server card
          Material(
            color: Colors.transparent,
            borderRadius: BorderRadius.circular(23),
            child: InkWell(
              borderRadius: BorderRadius.circular(23),
              onTap: () {
                if (_vpn.phase != VpnPhase.disconnected) {
                  _showMessage('Disconnect or wait for the VPN tunnel to stop before changing servers.');
                  return;
                }
                setState(() => _currentTab = 1);
              },
              child: _panel(
                padding: const EdgeInsets.all(15),
                child: Row(
                  children: [
                    Container(
                      width: 49,
                      height: 49,
                      decoration: BoxDecoration(
                        gradient: const LinearGradient(
                          colors: [
                            Color(0xFF294765),
                            Color(0xFF1A3049),
                          ],
                          begin: Alignment.topLeft,
                          end: Alignment.bottomRight,
                        ),
                        borderRadius: BorderRadius.circular(16),
                      ),
                      child: const Icon(
                        Icons.public_rounded,
                        color: blue,
                        size: 26,
                      ),
                    ),
                    const SizedBox(width: 13),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            server?.name ?? 'Select a server',
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              color: ink,
                              fontSize: 13,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                          const SizedBox(height: 6),
                          Row(
                            children: [
                              Container(
                                width: 6,
                                height: 6,
                                decoration: BoxDecoration(
                                  color: server == null ? muted : green,
                                  shape: BoxShape.circle,
                                ),
                              ),
                              const SizedBox(width: 6),
                              Text(
                                server?.protocol.toUpperCase() ??
                                    'NO CONFIGURATION',
                                style: const TextStyle(
                                  color: muted,
                                  fontSize: 9,
                                  letterSpacing: 1,
                                  fontWeight: FontWeight.w700,
                                ),
                              ),
                            ],
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(width: 7),
                    Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 9,
                        vertical: 8,
                      ),
                      decoration: BoxDecoration(
                        color: paleBlue,
                        borderRadius: BorderRadius.circular(12),
                      ),
                      child: const Row(
                        children: [
                          Text(
                            'CHANGE',
                            style: TextStyle(
                              color: blue,
                              fontSize: 9,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                          Icon(
                            Icons.chevron_right_rounded,
                            color: blue,
                            size: 16,
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),

          const SizedBox(height: 15),

          // Quick information
          Row(
            children: [
              Expanded(
                child: _smallInfo(
                  Icons.shield_outlined,
                  'Protection',
                  _connected ? 'Active' : 'Inactive',
                  _connected ? green : muted,
                ),
              ),
              const SizedBox(width: 11),
              Expanded(
                child: _smallInfo(
                  Icons.dns_outlined,
                  'Configurations',
                  '${_servers.length} saved',
                  blue,
                ),
              ),
            ],
          ),

          const SizedBox(height: 22),

          _panel(
            padding: const EdgeInsets.symmetric(
              horizontal: 16,
              vertical: 15,
            ),
            child: Row(
              children: [
                Container(
                  width: 38,
                  height: 38,
                  decoration: BoxDecoration(
                    color: paleBlue,
                    borderRadius: BorderRadius.circular(13),
                  ),
                  child: const Icon(
                    Icons.bolt_rounded,
                    color: blue,
                  ),
                ),
                const SizedBox(width: 12),
                const Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Nexo VPN',
                        style: TextStyle(
                          color: ink,
                          fontSize: 12,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                      SizedBox(height: 4),
                      Text(
                        'Faster. More Secure. Better Experience.',
                        style: TextStyle(
                          color: muted,
                          fontSize: 9,
                        ),
                      ),
                    ],
                  ),
                ),
                const Icon(
                  Icons.verified_user_outlined,
                  color: blue,
                  size: 21,
                ),
              ],
            ),
          ),

          const SizedBox(height: 22),
          const Text(
            'Secured via Xray-core · System Tunnel',
            style: TextStyle(
              color: muted,
              fontSize: 10,
              letterSpacing: 0.2,
            ),
          ),
        ],
      ),
    );
  }

  Widget _liveMetric(
    IconData icon,
    String label,
    String value,
    Color color,
  ) {
    return Column(
      children: [
        Icon(icon, color: color, size: 17),
        const SizedBox(height: 7),
        Text(
          value,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(
            color: ink,
            fontSize: 11,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 4),
        Text(
          label,
          style: const TextStyle(
            color: muted,
            fontSize: 8,
            fontWeight: FontWeight.w800,
            letterSpacing: 0.8,
          ),
        ),
      ],
    );
  }

  String _formatTrafficRate(int bytesPerSecond) {
    if (bytesPerSecond < 1024) return '$bytesPerSecond B/s';
    final kilobytes = bytesPerSecond / 1024;
    if (kilobytes < 1024) return '${kilobytes.toStringAsFixed(1)} KB/s';
    return '${(kilobytes / 1024).toStringAsFixed(1)} MB/s';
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

  Widget _buildHomeHeader() {
    return Row(
      children: [
        const NexoLogo(size: 45),
        const SizedBox(width: 12),
        const Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'Nexo VPN',
                style: TextStyle(
                  color: ink,
                  fontSize: 20,
                  fontWeight: FontWeight.w900,
                  letterSpacing: -0.6,
                ),
              ),
              SizedBox(height: 3),
              Text(
                'SECURE. PRIVATE. CONNECTED.',
                style: TextStyle(
                  color: muted,
                  fontSize: 8,
                  letterSpacing: 1.1,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
          ),
        ),
        Container(
          padding: const EdgeInsets.symmetric(
            horizontal: 10,
            vertical: 7,
          ),
          decoration: BoxDecoration(
            color: surface,
            borderRadius: BorderRadius.circular(20),
            border: Border.all(color: line),
          ),
          child: const Text(
            'NEXO',
            style: TextStyle(
              color: blue,
              fontSize: 10,
              fontWeight: FontWeight.w800,
            ),
          ),
        ),
        const SizedBox(width: 5),
        IconButton(
          tooltip: 'Settings',
          onPressed: () => setState(() => _currentTab = 3),
          icon: const Icon(
            Icons.tune_rounded,
            color: ink,
            size: 22,
          ),
        ),
      ],
    );
  }

  Widget _smallInfo(
    IconData icon,
    String title,
    String value,
    Color color,
  ) {
    return _panel(
      padding: const EdgeInsets.all(15),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(icon, color: color, size: 21),
          const SizedBox(height: 12),
          Text(
            title,
            style: const TextStyle(
              color: muted,
              fontSize: 10,
            ),
          ),
          const SizedBox(height: 5),
          Text(
            value,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(
              color: ink,
              fontSize: 13,
              fontWeight: FontWeight.w800,
            ),
          ),
        ],
      ),
    );
  }

  // Configurations screen

  Widget _buildServers() {
    if (_loading) {
      return const Center(
        child: CircularProgressIndicator(color: blue),
      );
    }

    final query = _serverSearchController.text.trim().toLowerCase();
    final groupNames = _servers
        .map((server) => server.groupName)
        .whereType<String>()
        .where((name) => name.trim().isNotEmpty)
        .toSet()
        .toList()
      ..sort((a, b) => a.toLowerCase().compareTo(b.toLowerCase()));
    final subscriptionCount = _servers
        .map((server) => server.subscriptionUrl)
        .whereType<String>()
        .toSet()
        .length;
    final visibleServers = _servers.where((server) {
      final matchesQuery = query.isEmpty ||
          server.name.toLowerCase().contains(query) ||
          server.protocol.toLowerCase().contains(query) ||
          (server.groupName?.toLowerCase().contains(query) ?? false) ||
          server.uri.toLowerCase().contains(query);
      final matchesGroup = _selectedGroupFilter == 'All' ||
          (_selectedGroupFilter == 'Ungrouped'
              ? server.groupName == null || server.groupName!.isEmpty
              : server.groupName == _selectedGroupFilter);
      return matchesQuery && matchesGroup;
    }).toList();

    return ListView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(21, 23, 21, 28),
      children: [
        _pageIntro(
          'Configurations',
          'Manage and select your VPN servers.',
          icon: Icons.dns_rounded,
        ),

        GlassPanel(
          padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 4),
          radius: 19,
          blur: 22,
          child: TextField(
            controller: _serverSearchController,
            onChanged: (_) => setState(() {}),
            style: const TextStyle(color: ink, fontSize: 12),
            decoration: InputDecoration(
              hintText: 'Search name, protocol, group or host',
              hintStyle: const TextStyle(color: muted, fontSize: 11),
              prefixIcon: const Icon(Icons.search_rounded, color: blue),
              suffixIcon: _serverSearchController.text.isEmpty
                  ? null
                  : IconButton(
                      tooltip: 'Clear search',
                      onPressed: () {
                        _serverSearchController.clear();
                        setState(() {});
                      },
                      icon: const Icon(Icons.close_rounded, color: muted),
                    ),
              filled: true,
              fillColor: Colors.transparent,
              contentPadding: const EdgeInsets.symmetric(vertical: 14),
              border: InputBorder.none,
              enabledBorder: InputBorder.none,
              focusedBorder: InputBorder.none,
            ),
          ),
        ),
        const SizedBox(height: 12),
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          child: Row(
            children: [
              'All',
              'Ungrouped',
              ...groupNames,
            ].map((group) {
              final selected = _selectedGroupFilter == group;
              final count = group == 'All'
                  ? _servers.length
                  : group == 'Ungrouped'
                      ? _servers.where((server) => server.groupName == null || server.groupName!.isEmpty).length
                      : _servers.where((server) => server.groupName == group).length;
              return Padding(
                padding: const EdgeInsets.only(right: 8),
                child: ChoiceChip(
                  label: Text('$group ($count)'),
                  selected: selected,
                  onSelected: (_) => setState(() => _selectedGroupFilter = group),
                  selectedColor: paleBlue,
                  backgroundColor: surface,
                  side: BorderSide(color: selected ? blue : line),
                  labelStyle: TextStyle(
                    color: selected ? blue : muted,
                    fontSize: 11,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              );
            }).toList(),
          ),
        ),

        const SizedBox(height: 16),

        if (_servers.any((server) => server.subscriptionUrl != null)) ...[
          GlassPanel(
            padding: const EdgeInsets.all(6),
            radius: 18,
            blur: 20,
            child: SizedBox(
              width: double.infinity,
              height: 43,
              child: OutlinedButton.icon(
                onPressed:
                    _refreshingSubscriptions ? null : _refreshSubscriptions,
                icon: _refreshingSubscriptions
                    ? const SizedBox(
                        width: 15,
                        height: 15,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.sync_rounded, size: 17),
                label: Text(
                  _refreshingSubscriptions
                      ? 'UPDATING SUBSCRIPTIONS...'
                      : 'REFRESH ALL SUBSCRIPTIONS',
                  style: const TextStyle(
                    fontSize: 10,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 0.45,
                  ),
                ),
                style: OutlinedButton.styleFrom(
                  foregroundColor: blue,
                  side: BorderSide(color: blue.withValues(alpha: 0.28)),
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(13),
                  ),
                ),
              ),
            ),
          ),
          const SizedBox(height: 12),
        ],

        _panel(
          padding: const EdgeInsets.all(16),
          child: Row(
            children: [
              Container(
                width: 43,
                height: 43,
                decoration: BoxDecoration(
                  color: paleBlue,
                  borderRadius: BorderRadius.circular(14),
                ),
                child: const Icon(
                  Icons.storage_rounded,
                  color: blue,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'Saved servers',
                      style: TextStyle(
                        color: muted,
                        fontSize: 10,
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      '${_servers.length} configurations',
                      style: const TextStyle(
                        color: ink,
                        fontSize: 15,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      '${groupNames.length} groups  ·  $subscriptionCount subscriptions',
                      style: const TextStyle(
                        color: muted,
                        fontSize: 9,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ),
              Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 11,
                  vertical: 7,
                ),
                decoration: BoxDecoration(
                  color: paleBlue,
                  borderRadius: BorderRadius.circular(12),
                ),
                child: const Text(
                  'LOCAL',
                  style: TextStyle(
                    color: blue,
                    fontSize: 9,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 0.8,
                  ),
                ),
              ),
            ],
          ),
        ),

        const SizedBox(height: 24),

        Row(
          children: [
            Expanded(child: _sectionLabel('Your server list')),
            Text(
              '${visibleServers.length} / ${_servers.length} TOTAL',
              style: const TextStyle(
                color: muted,
                fontSize: 9,
                fontWeight: FontWeight.w800,
                letterSpacing: 0.8,
              ),
            ),
          ],
        ),

        const SizedBox(height: 13),

        if (_servers.isEmpty)
          _buildEmptyServers()
        else if (visibleServers.isEmpty)
          _panel(
            padding: const EdgeInsets.fromLTRB(20, 24, 20, 24),
            child: Column(
              children: [
                const Icon(Icons.search_off_rounded, color: muted, size: 30),
                const SizedBox(height: 10),
                const Text(
                  'No matching configurations',
                  style: TextStyle(
                    color: ink,
                    fontSize: 13,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 5),
                const Text(
                  'Try another search or show all groups.',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: muted, fontSize: 10),
                ),
                const SizedBox(height: 13),
                TextButton.icon(
                  onPressed: () {
                    _serverSearchController.clear();
                    setState(() => _selectedGroupFilter = 'All');
                  },
                  icon: const Icon(Icons.refresh_rounded, size: 16),
                  label: const Text('Reset filters'),
                ),
              ],
            ),
          )
        else
          ...visibleServers.map(
            (server) {
              final selected = server.id == _selectedServerId;

              return TweenAnimationBuilder<double>(
                key: ValueKey(server.id),
                tween: Tween(begin: 0, end: 1),
                duration: const Duration(milliseconds: 360),
                curve: Curves.easeOutCubic,
                builder: (context, progress, child) => Opacity(
                  opacity: progress,
                  child: Transform.translate(
                    offset: Offset(0, 12 * (1 - progress)),
                    child: child,
                  ),
                ),
                child: Padding(
                  padding: const EdgeInsets.only(bottom: 11),
                  child: ServerCard(
                    server: server,
                    selected: selected,
                    onTap: () => _selectServer(server),
                    onDelete: () => _deleteServer(server),
                    onRename: () => _renameServer(server),
                    onDuplicate: () => _duplicateServer(server),
                    onGroup: () => _moveServerToGroup(server),
                  ),
                ),
              );
            },
          ),

        const SizedBox(height: 10),

        SizedBox(
          height: 53,
          child: OutlinedButton.icon(
            onPressed: _addServer,
            icon: const Icon(Icons.add_rounded),
            label: const Text(
              'ADD CONFIGURATION',
              style: TextStyle(
                fontSize: 11,
                fontWeight: FontWeight.w800,
                letterSpacing: 0.5,
              ),
            ),
            style: OutlinedButton.styleFrom(
              foregroundColor: blue,
              side: const BorderSide(color: blue, width: 1.1),
              shape: RoundedRectangleBorder(
                borderRadius: BorderRadius.circular(17),
              ),
            ),
          ),
        ),

        const SizedBox(height: 18),

        const Center(
          child: Text(
            'VLESS · VMess · Trojan · Shadowsocks · SOCKS · Hysteria2 · WireGuard*',
            style: TextStyle(
              color: muted,
              fontSize: 10,
              letterSpacing: 0.8,
            ),
          ),
        ),
        const SizedBox(height: 5),
        const Center(
          child: Text(
            '*WireGuard profiles: import via Clash YAML or sing-box JSON',
            textAlign: TextAlign.center,
            style: TextStyle(color: muted, fontSize: 9),
          ),
        ),
      ],
    );
  }

  Widget _buildEmptyServers() {
    return _panel(
      padding: const EdgeInsets.fromLTRB(22, 30, 22, 30),
      child: Column(
        children: [
          Container(
            width: 75,
            height: 75,
            decoration: BoxDecoration(
              color: paleBlue,
              borderRadius: BorderRadius.circular(24),
            ),
            child: const Icon(
              Icons.dns_outlined,
              color: blue,
              size: 37,
            ),
          ),
          const SizedBox(height: 17),
          const Text(
            'No configurations yet',
            style: TextStyle(
              color: ink,
              fontSize: 16,
              fontWeight: FontWeight.w800,
            ),
          ),
          const SizedBox(height: 7),
          const Text(
            'Import your first server link to get started.',
            textAlign: TextAlign.center,
            style: TextStyle(
              color: muted,
              fontSize: 11,
              height: 1.5,
            ),
          ),
          const SizedBox(height: 19),
          FilledButton.icon(
            onPressed: _addServer,
            icon: const Icon(Icons.add_rounded),
            label: const Text('Import server'),
          ),
        ],
      ),
    );
  }

  // Scanner screen

  Widget _buildScanner() {
    return SingleChildScrollView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(21, 23, 21, 30),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _pageIntro(
            'Server Scanner',
            'Test TCP and TLS connectivity to a host.',
            icon: Icons.radar_rounded,
          ),

          _panel(
            padding: const EdgeInsets.all(19),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _sectionLabel('Target information'),
                const SizedBox(height: 17),

                TextField(
                  controller: _hostController,
                  keyboardType: TextInputType.url,
                  textInputAction: TextInputAction.next,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 13,
                  ),
                  decoration: _inputDecoration(
                    'Host / IP Address',
                    Icons.language_rounded,
                    hint: 'example.com',
                  ),
                ),

                const SizedBox(height: 14),

                TextField(
                  controller: _portController,
                  keyboardType: TextInputType.number,
                  textInputAction: TextInputAction.done,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 13,
                  ),
                  decoration: _inputDecoration(
                    'Port',
                    Icons.numbers_rounded,
                    hint: '443',
                  ),
                  onSubmitted: (_) {
                    if (!_scanning) _scanServer();
                  },
                ),

                const SizedBox(height: 20),

                SizedBox(
                  width: double.infinity,
                  height: 51,
                  child: FilledButton.icon(
                    onPressed: _scanning ? null : _scanServer,
                    icon: _scanning
                        ? const SizedBox(
                            width: 17,
                            height: 17,
                            child: CircularProgressIndicator(
                              color: Colors.white,
                              strokeWidth: 2,
                            ),
                          )
                        : const Icon(Icons.radar_rounded, size: 19),
                    label: Text(
                      _scanning ? 'SCANNING...' : 'START SCAN',
                      style: const TextStyle(
                        fontSize: 11,
                        fontWeight: FontWeight.w800,
                        letterSpacing: 0.8,
                      ),
                    ),
                    style: FilledButton.styleFrom(
                      backgroundColor: blue,
                      foregroundColor: Colors.white,
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(15),
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ),

          const SizedBox(height: 22),

          if (_scanning)
            _panel(
              child: const Column(
                children: [
                  CircularProgressIndicator(color: blue),
                  SizedBox(height: 14),
                  Text(
                    'Testing server connectivity...',
                    style: TextStyle(
                      color: ink,
                      fontSize: 12,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  SizedBox(height: 5),
                  Text(
                    'Please wait for the scan to finish.',
                    style: TextStyle(
                      color: muted,
                      fontSize: 10,
                    ),
                  ),
                ],
              ),
            ),

          if (_scanResult != null && !_scanning)
            _buildScanResult(),

          if (_scanResult == null && !_scanning)
            _panel(
              padding: const EdgeInsets.all(18),
              child: const Row(
                children: [
                  Icon(
                    Icons.info_outline_rounded,
                    color: blue,
                    size: 22,
                  ),
                  SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      'Enter a host and port to test its TCP and TLS connectivity.',
                      style: TextStyle(
                        color: muted,
                        fontSize: 11,
                        height: 1.5,
                      ),
                    ),
                  ),
                ],
              ),
            ),

          const SizedBox(height: 20),

          const Center(
            child: Text(
              'TCP / TLS CONNECTIVITY TEST',
              style: TextStyle(
                color: muted,
                fontSize: 9,
                letterSpacing: 1.1,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildScanResult() {
    final tcpReachable = _scanResult!.contains('TCP: Reachable');
    final tlsReachable = _scanResult!.contains('TLS: Reachable');
    final scanPassed = tcpReachable && tlsReachable;

    Widget statusPill(String label, bool passed) {
      final color = passed ? green : const Color(0xFFFF8A8A);
      return Expanded(
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
          decoration: BoxDecoration(
            color: color.withValues(alpha: 0.09),
            borderRadius: BorderRadius.circular(15),
            border: Border.all(color: color.withValues(alpha: 0.24)),
          ),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Icon(
                passed ? Icons.check_circle_rounded : Icons.cancel_rounded,
                color: color,
                size: 15,
              ),
              const SizedBox(width: 7),
              Text(
                label + (passed ? '  OK' : '  FAILED'),
                style: TextStyle(
                  color: color,
                  fontSize: 10,
                  fontWeight: FontWeight.w800,
                  letterSpacing: 0.4,
                ),
              ),
            ],
          ),
        ),
      );
    }

    return _panel(
      padding: const EdgeInsets.all(18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  color: (scanPassed ? green : blue).withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(14),
                ),
                child: Icon(
                  scanPassed ? Icons.verified_rounded : Icons.fact_check_outlined,
                  color: scanPassed ? green : blue,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'Diagnostic report',
                      style: TextStyle(
                        color: ink,
                        fontSize: 15,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      scanPassed ? 'Secure endpoint is reachable' : 'One or more checks failed',
                      style: TextStyle(
                        color: scanPassed ? green : muted,
                        fontSize: 10,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ),
              IconButton(
                tooltip: 'Clear results',
                onPressed: () => setState(() => _scanResult = null),
                icon: const Icon(Icons.close_rounded, color: muted, size: 20),
              ),
            ],
          ),
          const SizedBox(height: 15),
          Row(
            children: [
              statusPill('TCP', tcpReachable),
              const SizedBox(width: 9),
              statusPill('TLS', tlsReachable),
            ],
          ),
          const SizedBox(height: 15),
          Container(
            width: double.infinity,
            padding: const EdgeInsets.all(14),
            decoration: BoxDecoration(
              color: bg.withValues(alpha: 0.68),
              borderRadius: BorderRadius.circular(15),
              border: Border.all(color: line),
            ),
            child: SelectableText(
              _scanResult!,
              style: const TextStyle(
                color: muted,
                fontSize: 11,
                height: 1.85,
                fontFamily: 'monospace',
              ),
            ),
          ),
        ],
      ),
    );
  }

  InputDecoration _inputDecoration(
    String label,
    IconData icon, {
    String? hint,
  }) {
    return InputDecoration(
      labelText: label,
      hintText: hint,
      labelStyle: const TextStyle(
        color: muted,
        fontSize: 12,
      ),
      hintStyle: const TextStyle(
        color: Color(0xFFB4BECC),
        fontSize: 12,
      ),
      prefixIcon: Icon(icon, color: blue, size: 20),
      filled: true,
      fillColor: bg,
      contentPadding: const EdgeInsets.symmetric(
        horizontal: 14,
        vertical: 16,
      ),
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(15),
        borderSide: BorderSide.none,
      ),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(15),
        borderSide: const BorderSide(color: line),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(15),
        borderSide: const BorderSide(
          color: blue,
          width: 1.2,
        ),
      ),
    );
  }

  // Settings screen

  Widget _buildSettings() {
    final subscriptionCount = _servers
        .where((server) => server.subscriptionUrl != null)
        .map((server) => server.subscriptionUrl)
        .toSet()
        .length;
    final connectionLabel = _connected
        ? 'Protected'
        : _disconnecting
            ? 'Disconnecting'
            : _connecting
                ? 'Connecting'
            : 'Disconnected';
    final connectionColor = _connected ? green : blue;

    return ListView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(21, 23, 21, 30),
      children: [
        _pageIntro(
          'Settings',
          'Your Nexo workspace and application details.',
          icon: Icons.settings_rounded,
        ),
        GlassPanel(
          padding: const EdgeInsets.all(21),
          radius: 28,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  const NexoLogo(size: 62),
                  const SizedBox(width: 15),
                  const Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Nexo VPN',
                          style: TextStyle(
                            color: ink,
                            fontSize: 22,
                            fontWeight: FontWeight.w900,
                            letterSpacing: -0.7,
                          ),
                        ),
                        SizedBox(height: 5),
                        Text(
                          'SECURE CONNECTION CLIENT',
                          style: TextStyle(
                            color: muted,
                            fontSize: 8,
                            fontWeight: FontWeight.w800,
                            letterSpacing: 1.15,
                          ),
                        ),
                      ],
                    ),
                  ),
                  Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 11,
                      vertical: 7,
                    ),
                    decoration: BoxDecoration(
                      color: paleBlue,
                      borderRadius: BorderRadius.circular(20),
                      border: Border.all(color: blue.withValues(alpha: 0.2)),
                    ),
                    child: const Text(
                      '2.0.2',
                      style: TextStyle(
                        color: blue,
                        fontSize: 10,
                        fontWeight: FontWeight.w900,
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 21),
              Container(height: 1, color: line),
              const SizedBox(height: 17),
              Row(
                children: [
                  Expanded(
                    child: _settingsMetric(
                      Icons.dns_rounded,
                      'CONFIGS',
                      _servers.length.toString(),
                      blue,
                    ),
                  ),
                  Container(width: 1, height: 38, color: line),
                  Expanded(
                    child: _settingsMetric(
                      Icons.rss_feed_rounded,
                      'SUBSCRIPTIONS',
                      subscriptionCount.toString(),
                      const Color(0xFFC5A6FF),
                    ),
                  ),
                  Container(width: 1, height: 38, color: line),
                  Expanded(
                    child: _settingsMetric(
                      Icons.shield_rounded,
                      'TUNNEL',
                      connectionLabel,
                      connectionColor,
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: 25),
        _sectionLabel('Application'),
        const SizedBox(height: 13),
        _settingTile(
          Icons.info_outline_rounded,
          'App Version',
          '2.0.2',
          'Current installed application version',
        ),
        _settingTile(
          Icons.security_rounded,
          'VPN Engine',
          'Xray Core',
          'Secure system tunnel',
        ),
        _settingTile(
          Icons.storage_rounded,
          'Storage',
          'On device',
          'Your configurations stay locally stored',
        ),
        _settingTile(
          Icons.palette_outlined,
          'Interface',
          'Liquid Glass',
          'Dark translucent visual style',
        ),
        const SizedBox(height: 14),
        GlassPanel(
          padding: const EdgeInsets.all(17),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  color: green.withValues(alpha: 0.11),
                  borderRadius: BorderRadius.circular(14),
                ),
                child: const Icon(
                  Icons.verified_user_rounded,
                  color: green,
                  size: 21,
                ),
              ),
              const SizedBox(width: 12),
              const Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Privacy by design',
                      style: TextStyle(
                        color: ink,
                        fontSize: 12,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    SizedBox(height: 5),
                    Text(
                      'Server profiles are stored on this device. Nexo does not require an account to manage your configurations.',
                      style: TextStyle(
                        color: muted,
                        fontSize: 10,
                        height: 1.55,
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 23),
        const Center(
          child: Text(
            'MADE FOR A MORE PRIVATE INTERNET',
            style: TextStyle(
              color: muted,
              fontSize: 8,
              letterSpacing: 1.15,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
      ],
    );
  }

  Widget _settingsMetric(
    IconData icon,
    String label,
    String value,
    Color color,
  ) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 5),
      child: Column(
        children: [
          Icon(icon, color: color, size: 17),
          const SizedBox(height: 8),
          Text(
            value,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(
              color: ink,
              fontSize: 11,
              fontWeight: FontWeight.w900,
            ),
          ),
          const SizedBox(height: 4),
          Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(
              color: muted,
              fontSize: 7,
              fontWeight: FontWeight.w800,
              letterSpacing: 0.55,
            ),
          ),
        ],
      ),
    );
  }

  Widget _settingTile(
    IconData icon,
    String title,
    String value,
    String subtitle,
  ) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 11),
      child: _panel(
        padding: const EdgeInsets.all(15),
        child: Row(
          children: [
            Container(
              width: 42,
              height: 42,
              decoration: BoxDecoration(
                color: paleBlue,
                borderRadius: BorderRadius.circular(14),
              ),
              child: Icon(
                icon,
                color: blue,
                size: 21,
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: const TextStyle(
                      color: ink,
                      fontSize: 12,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    subtitle,
                    style: const TextStyle(
                      color: muted,
                      fontSize: 9,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 8),
            Text(
              value,
              style: const TextStyle(
                color: blue,
                fontSize: 10,
                fontWeight: FontWeight.w800,
              ),
            ),
          ],
        ),
      ),
    );
  }

  // Main navigation

  String get _currentTitle {
    switch (_currentTab) {
      case 1:
        return 'Configurations';
      case 2:
        return 'Scanner';
      case 3:
        return 'Settings';
      default:
        return 'Nexo VPN';
    }
  }

  @override
  Widget build(BuildContext context) {
    final pages = [
      _buildHome(),
      _buildServers(),
      _buildScanner(),
      _buildSettings(),
    ];

    return Scaffold(
      backgroundColor: bg,
      appBar: _currentTab == 0
          ? null
          : AppBar(
              backgroundColor: Colors.transparent,
              surfaceTintColor: Colors.transparent,
              titleSpacing: 21,
              title: Text(
                _currentTitle,
                style: const TextStyle(
                  color: ink,
                  fontSize: 19,
                  fontWeight: FontWeight.w800,
                  letterSpacing: -0.4,
                ),
              ),
              actions: [
                if (_currentTab == 1)
                  Padding(
                    padding: const EdgeInsets.only(right: 12),
                    child: IconButton(
                      onPressed: _addServer,
                      style: IconButton.styleFrom(
                        backgroundColor: surface,
                        foregroundColor: blue,
                      ),
                      icon: const Icon(Icons.add_rounded),
                    ),
                  ),
              ],
            ),
      body: Stack(
        fit: StackFit.expand,
        children: [
          const DecoratedBox(
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [
                  Color(0xFF0D2035),
                  Color(0xFF081321),
                  Color(0xFF0A1728),
                ],
                stops: [0, 0.52, 1],
              ),
            ),
          ),
          Positioned(
            top: -100,
            right: -90,
            child: Container(
              width: 260,
              height: 260,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: [
                    blue.withValues(alpha: 0.15),
                    blue.withValues(alpha: 0),
                  ],
                ),
              ),
            ),
          ),
          Positioned(
            bottom: 30,
            left: -130,
            child: Container(
              width: 300,
              height: 300,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: [
                    green.withValues(alpha: 0.08),
                    green.withValues(alpha: 0),
                  ],
                ),
              ),
            ),
          ),
          SafeArea(
            top: _currentTab == 0,
            bottom: false,
            child: Stack(
              fit: StackFit.expand,
              children: [
                for (var index = 0; index < pages.length; index++)
                  Positioned.fill(
                    child: TickerMode(
                      enabled: index == _currentTab,
                      child: IgnorePointer(
                        ignoring: index != _currentTab,
                        child: AnimatedOpacity(
                          opacity: index == _currentTab ? 1 : 0,
                          duration: const Duration(milliseconds: 260),
                          curve: Curves.easeInOutCubic,
                          child: AnimatedSlide(
                            offset: index == _currentTab
                                ? Offset.zero
                                : const Offset(0, 0.012),
                            duration: const Duration(milliseconds: 300),
                            curve: Curves.easeOutCubic,
                            child: pages[index],
                          ),
                        ),
                      ),
                    ),
                  ),
              ],
            ),
          ),
        ],
      ),
      bottomNavigationBar: Padding(
        padding: const EdgeInsets.fromLTRB(12, 4, 12, 8),
        child: GlassPanel(
          padding: EdgeInsets.zero,
          radius: 25,
          color: const Color(0xCC102238),
          child: NavigationBar(
            backgroundColor: Colors.transparent,
            surfaceTintColor: Colors.transparent,
            indicatorColor: paleBlue,
            elevation: 0,
            height: 70,
            selectedIndex: _currentTab,
            onDestinationSelected: (index) {
              setState(() => _currentTab = index);
            },
            destinations: const [
              NavigationDestination(
                icon: Icon(Icons.home_outlined),
                selectedIcon: Icon(Icons.home_rounded, color: blue),
                label: 'Home',
              ),
              NavigationDestination(
                icon: Icon(Icons.dns_outlined),
                selectedIcon: Icon(Icons.dns_rounded, color: blue),
                label: 'Configs',
              ),
              NavigationDestination(
                icon: Icon(Icons.radar_rounded),
                selectedIcon: Icon(Icons.radar_rounded, color: blue),
                label: 'Scanner',
              ),
              NavigationDestination(
                icon: Icon(Icons.settings_outlined),
                selectedIcon: Icon(Icons.settings_rounded, color: blue),
                label: 'Settings',
              ),
            ],
          ),
        ),
      ),
    );
  }
}
