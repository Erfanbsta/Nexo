
import 'package:flutter/material.dart';

import 'models/server_model.dart';
import 'services/storage_service.dart';
import 'services/vpn_service.dart';
import 'services/scanner_service.dart';
import 'widgets/nexo_logo.dart';
import 'widgets/server_card.dart';
import 'widgets/connect_slider.dart';

const Color bg = Color(0xFFF4F7FB);
const Color surface = Color(0xFFFFFFFF);
const Color ink = Color(0xFF18263B);
const Color muted = Color(0xFF8794A7);
const Color blue = Color(0xFF477CE8);
const Color green = Color(0xFF20B58A);
const Color line = Color(0xFFE8EDF4);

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
        brightness: Brightness.light,
        scaffoldBackgroundColor: bg,
        colorScheme: ColorScheme.fromSeed(
          seedColor: blue,
          brightness: Brightness.light,
        ),
        useMaterial3: true,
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

  final TextEditingController _hostController = TextEditingController();
  final TextEditingController _portController =
      TextEditingController(text: '443');

  List<ServerModel> _servers = [];
  String? _selectedServerId;
  String _vpnStatus = 'Disconnected';
  String? _scanResult;

  bool _connected = false;
  bool _loading = true;
  bool _connecting = false;
  bool _scanning = false;

  int _currentTab = 0;

  ServerModel? get _selectedServer {
    for (final server in _servers) {
      if (server.id == _selectedServerId) return server;
    }
    return null;
  }

  @override
  void initState() {
    super.initState();

    _vpn.onStatusChanged = (status) {
      if (!mounted) return;
      setState(() => _vpnStatus = status);
    };

    _loadData();
  }

  @override
  void dispose() {
    _hostController.dispose();
    _portController.dispose();
    super.dispose();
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

    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(message),
        behavior: SnackBarBehavior.floating,
        backgroundColor: ink,
      ),
    );
  }

  Future<void> _addServer() async {
    final controller = TextEditingController();

    final link = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        backgroundColor: surface,
        title: const Text(
          'Add configuration',
          style: TextStyle(color: ink, fontWeight: FontWeight.bold),
        ),
        content: TextField(
          controller: controller,
          autofocus: true,
          maxLines: 3,
          style: const TextStyle(color: ink),
          decoration: InputDecoration(
            hintText: 'Paste VLESS / VMess / Trojan link',
            hintStyle: const TextStyle(color: muted),
            filled: true,
            fillColor: bg,
            border: OutlineInputBorder(
              borderRadius: BorderRadius.circular(14),
              borderSide: BorderSide.none,
            ),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, controller.text.trim()),
            child: const Text('Import'),
          ),
        ],
      ),
    );

    controller.dispose();

    if (link == null || link.isEmpty) return;

    try {
      final parsed = ServerModel.fromUri(link);
      final protocol = parsed.protocol.toLowerCase();

      if (!['vless', 'vmess', 'trojan'].contains(protocol)) {
        _showMessage('This protocol is not supported.');
        return;
      }

      setState(() {
        _servers.add(parsed);
        _selectedServerId = parsed.id;
      });

      await _saveData();
      _showMessage('Configuration imported.');
    } catch (e) {
      _showMessage('Could not import configuration: $e');
    }
  }

  Future<void> _deleteServer(ServerModel server) async {
    if (_connected && server.id == _selectedServerId) {
      _showMessage('Disconnect before deleting the active server.');
      return;
    }

    setState(() {
      _servers.removeWhere((s) => s.id == server.id);
      if (_selectedServerId == server.id) {
        _selectedServerId = _servers.isEmpty ? null : _servers.first.id;
      }
    });

    await _saveData();
  }

  Future<void> _selectServer(ServerModel server) async {
    if (_connected) {
      _showMessage('Disconnect before changing servers.');
      return;
    }

    setState(() => _selectedServerId = server.id);
    await _saveData();
  }

  Future<void> _toggleConnection() async {
    if (_connecting) return;

    if (_connected) {
      setState(() => _connecting = true);

      try {
        await _vpn.disconnect();
        if (!mounted) return;

        setState(() {
          _connected = false;
          _vpnStatus = 'Disconnected';
        });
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
      return;
    }

    setState(() {
      _connecting = true;
      _vpnStatus = 'Connecting';
    });

    try {
      await _vpn.connect(server.uri);
      if (!mounted) return;

      setState(() {
        _connected = true;
        _vpnStatus = 'Connected';
      });
    } catch (e) {
      if (!mounted) return;

      setState(() {
        _connected = false;
        _vpnStatus = 'Disconnected';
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

  Widget _panel({
    required Widget child,
    EdgeInsets padding = const EdgeInsets.all(18),
  }) {
    return Container(
      width: double.infinity,
      padding: padding,
      decoration: BoxDecoration(
        color: surface,
        borderRadius: BorderRadius.circular(24),
        border: Border.all(color: line),
        boxShadow: [
          BoxShadow(
            color: const Color(0xFF243B5A).withValues(alpha: 0.045),
            blurRadius: 24,
            offset: const Offset(0, 9),
          ),
        ],
      ),
      child: child,
    );
  }

  Widget _buildHome() {
    final server = _selectedServer;
    final statusColor = _connecting
        ? blue
        : _connected
            ? green
            : muted;

    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(22, 12, 22, 28),
      child: Column(
        children: [
          Row(
            children: [
              const NexoLogo(size: 42),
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
                        fontWeight: FontWeight.w800,
                        letterSpacing: -0.5,
                      ),
                    ),
                    Text(
                      'PRIVATE CONNECTION',
                      style: TextStyle(
                        color: muted,
                        fontSize: 9,
                        letterSpacing: 1.7,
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
                  color: surface,
                  borderRadius: BorderRadius.circular(20),
                  border: Border.all(color: line),
                ),
                child: const Text(
                  'v2.0',
                  style: TextStyle(
                    color: muted,
                    fontSize: 11,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
              const SizedBox(width: 8),
              IconButton(
                onPressed: () => _showMessage('No new notifications.'),
                icon: const Icon(
                  Icons.notifications_none_rounded,
                  color: ink,
                ),
              ),
            ],
          ),
          const SizedBox(height: 28),
          _panel(
            padding: const EdgeInsets.fromLTRB(20, 27, 20, 22),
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
                            blurRadius: 7,
                            spreadRadius: 2,
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(width: 9),
                    Text(
                      _connecting
                          ? 'ESTABLISHING CONNECTION'
                          : _connected
                              ? 'CONNECTION SECURED'
                              : 'YOU ARE NOT PROTECTED',
                      style: TextStyle(
                        color: statusColor,
                        fontSize: 10,
                        letterSpacing: 1.4,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 28),
                AnimatedContainer(
                  duration: const Duration(milliseconds: 300),
                  width: 94,
                  height: 94,
                  decoration: BoxDecoration(
                    color: _connected
                        ? const Color(0xFFE9F8F3)
                        : const Color(0xFFEDF3FF),
                    borderRadius: BorderRadius.circular(30),
                    border: Border.all(
                      color: _connected
                          ? green.withValues(alpha: 0.22)
                          : blue.withValues(alpha: 0.16),
                    ),
                    boxShadow: [
                      BoxShadow(
                        color: (_connected ? green : blue)
                            .withValues(alpha: 0.10),
                        blurRadius: 25,
                        offset: const Offset(0, 8),
                      ),
                    ],
                  ),
                  child: Center(
                    child: _connecting
                        ? const SizedBox(
                            width: 29,
                            height: 29,
                            child: CircularProgressIndicator(
                              strokeWidth: 2.5,
                              color: blue,
                            ),
                          )
                        : Icon(
                            Icons.shield_rounded,
                            size: 49,
                            color: _connected ? green : blue,
                          ),
                  ),
                ),
                const SizedBox(height: 21),
                Text(
                  _connecting
                      ? 'Connecting'
                      : _connected
                          ? 'You are protected'
                          : 'Stay private. Stay secure.',
                  textAlign: TextAlign.center,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 22,
                    fontWeight: FontWeight.w800,
                    letterSpacing: -0.5,
                  ),
                ),
                const SizedBox(height: 8),
                Text(
                  _connecting
                      ? 'Please wait while we establish your tunnel.'
                      : _connected
                          ? 'Your internet traffic is routed securely.'
                          : 'Your connection is currently unprotected.',
                  textAlign: TextAlign.center,
                  style: const TextStyle(
                    color: muted,
                    fontSize: 11,
                    height: 1.5,
                  ),
                ),
                const SizedBox(height: 27),
                ConnectSlider(
                  connected: _connected,
                  loading: _connecting,
                  onComplete: _toggleConnection,
                ),
                const SizedBox(height: 13),
                Text(
                  _connected
                      ? 'SLIDE TO DISCONNECT'
                      : 'SLIDE TO START SECURE CONNECTION',
                  style: const TextStyle(
                    color: muted,
                    fontSize: 9,
                    letterSpacing: 1.1,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 22),
          Row(
            children: [
              const Expanded(
                child: Text(
                  'YOUR SERVER',
                  style: TextStyle(
                    color: muted,
                    fontSize: 10,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.5,
                  ),
                ),
              ),
              TextButton(
                onPressed: () => setState(() => _currentTab = 1),
                child: const Text(
                  'Change',
                  style: TextStyle(
                    color: blue,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ],
          ),
          Material(
            color: Colors.transparent,
            borderRadius: BorderRadius.circular(24),
            child: InkWell(
              borderRadius: BorderRadius.circular(24),
              onTap: () {
                if (_connected) {
                  _showMessage('Disconnect before changing servers.');
                  return;
                }
                setState(() => _currentTab = 1);
              },
              child: _panel(
                padding: const EdgeInsets.all(15),
                child: Row(
                  children: [
                    Container(
                      width: 48,
                      height: 48,
                      decoration: BoxDecoration(
                        gradient: const LinearGradient(
                          colors: [
                            Color(0xFFEAF1FF),
                            Color(0xFFF4F7FF),
                          ],
                          begin: Alignment.topLeft,
                          end: Alignment.bottomRight,
                        ),
                        borderRadius: BorderRadius.circular(16),
                      ),
                      child: const Icon(
                        Icons.public_rounded,
                        color: blue,
                        size: 25,
                      ),
                    ),
                    const SizedBox(width: 14),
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
                              fontSize: 14,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                          const SizedBox(height: 5),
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
                    const SizedBox(width: 8),
                    Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 10,
                        vertical: 8,
                      ),
                      decoration: BoxDecoration(
                        color: const Color(0xFFEDF3FF),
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
                              letterSpacing: 0.7,
                            ),
                          ),
                          SizedBox(width: 3),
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
          const SizedBox(height: 18),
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
              const SizedBox(width: 12),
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
          const Text(
            'Secured via Xray-core · System Tunnel',
            style: TextStyle(color: muted, fontSize: 10),
          ),
        ],
      ),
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
          Text(title, style: const TextStyle(color: muted, fontSize: 11)),
          const SizedBox(height: 4),
          Text(
            value,
            style: const TextStyle(
              color: ink,
              fontSize: 14,
              fontWeight: FontWeight.w800,
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildServers() {
    if (_loading) {
      return const Center(child: CircularProgressIndicator(color: blue));
    }

    if (_servers.isEmpty) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(30),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              const Icon(Icons.dns_outlined, size: 58, color: muted),
              const SizedBox(height: 18),
              const Text(
                'No configurations yet',
                style: TextStyle(
                  color: ink,
                  fontWeight: FontWeight.w800,
                  fontSize: 18,
                ),
              ),
              const SizedBox(height: 8),
              const Text(
                'Import a server link to get started.',
                textAlign: TextAlign.center,
                style: TextStyle(color: muted),
              ),
              const SizedBox(height: 20),
              FilledButton.icon(
                onPressed: _addServer,
                icon: const Icon(Icons.add),
                label: const Text('Import configuration'),
              ),
            ],
          ),
        ),
      );
    }

    return ListView(
      padding: const EdgeInsets.all(20),
      children: [
        const Text(
          'Your configurations',
          style: TextStyle(
            color: ink,
            fontSize: 22,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 7),
        const Text(
          'Select a server before connecting.',
          style: TextStyle(color: muted),
        ),
        const SizedBox(height: 22),
        ..._servers.map(
          (server) => Padding(
            padding: const EdgeInsets.only(bottom: 10),
            child: ServerCard(
              server: server,
              selected: server.id == _selectedServerId,
              onTap: () => _selectServer(server),
              onDelete: () => _deleteServer(server),
            ),
          ),
        ),
        const SizedBox(height: 12),
        OutlinedButton.icon(
          onPressed: _addServer,
          icon: const Icon(Icons.add),
          label: const Text('Add configuration'),
        ),
      ],
    );
  }

  Widget _buildScanner() {
    return SingleChildScrollView(
      padding: const EdgeInsets.all(22),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'Server Scanner',
            style: TextStyle(
              color: ink,
              fontSize: 24,
              fontWeight: FontWeight.w800,
            ),
          ),
          const SizedBox(height: 8),
          const Text(
            'Check TCP and TLS connectivity.',
            style: TextStyle(color: muted),
          ),
          const SizedBox(height: 25),
          _panel(
            child: Column(
              children: [
                TextField(
                  controller: _hostController,
                  style: const TextStyle(color: ink),
                  decoration: _inputDecoration(
                    'Host / IP Address',
                    Icons.language_rounded,
                  ),
                ),
                const SizedBox(height: 15),
                TextField(
                  controller: _portController,
                  keyboardType: TextInputType.number,
                  style: const TextStyle(color: ink),
                  decoration: _inputDecoration(
                    'Port',
                    Icons.numbers_rounded,
                  ),
                ),
                const SizedBox(height: 20),
                SizedBox(
                  width: double.infinity,
                  height: 50,
                  child: FilledButton.icon(
                    onPressed: _scanning ? null : _scanServer,
                    icon: const Icon(Icons.radar_rounded),
                    label: Text(_scanning ? 'Scanning...' : 'START SCAN'),
                  ),
                ),
              ],
            ),
          ),
          if (_scanning) ...[
            const SizedBox(height: 25),
            const Center(child: CircularProgressIndicator(color: blue)),
          ],
          if (_scanResult != null) ...[
            const SizedBox(height: 20),
            _panel(
              child: SelectableText(
                _scanResult!,
                style: const TextStyle(color: ink, height: 1.7),
              ),
            ),
          ],
        ],
      ),
    );
  }

  InputDecoration _inputDecoration(String label, IconData icon) {
    return InputDecoration(
      labelText: label,
      labelStyle: const TextStyle(color: muted),
      prefixIcon: Icon(icon, color: blue),
      filled: true,
      fillColor: bg,
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(14),
        borderSide: BorderSide.none,
      ),
    );
  }

  Widget _buildSettings() {
    return ListView(
      padding: const EdgeInsets.all(22),
      children: [
        const SizedBox(height: 20),
        const Center(child: NexoLogo(size: 65)),
        const SizedBox(height: 14),
        const Center(
          child: Text(
            'Nexo VPN',
            style: TextStyle(
              color: ink,
              fontSize: 24,
              fontWeight: FontWeight.w800,
            ),
          ),
        ),
        const SizedBox(height: 5),
        const Center(
          child: Text(
            'Secure. Private. Connected.',
            style: TextStyle(color: muted),
          ),
        ),
        const SizedBox(height: 32),
        _settingTile(Icons.info_outline, 'App Version', '2.0'),
        _settingTile(Icons.security_outlined, 'VPN Engine', 'Xray Core'),
        _settingTile(Icons.storage_outlined, 'Storage', 'Local'),
        _settingTile(Icons.palette_outlined, 'Appearance', 'Light Mode'),
      ],
    );
  }

  Widget _settingTile(IconData icon, String title, String value) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: _panel(
        padding: const EdgeInsets.all(17),
        child: Row(
          children: [
            Icon(icon, color: blue, size: 23),
            const SizedBox(width: 14),
            Expanded(
              child: Text(
                title,
                style: const TextStyle(
                  color: ink,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
            Text(
              value,
              style: const TextStyle(
                color: muted,
                fontWeight: FontWeight.w600,
              ),
            ),
          ],
        ),
      ),
    );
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
      appBar: _currentTab == 0
          ? null
          : AppBar(
              title: Text(
                ['Home', 'Configs', 'Scanner', 'Settings'][_currentTab],
                style: const TextStyle(
                  color: ink,
                  fontWeight: FontWeight.w800,
                ),
              ),
              actions: [
                if (_currentTab == 1)
                  IconButton(
                    onPressed: _addServer,
                    icon: const Icon(Icons.add_rounded, color: ink),
                  ),
              ],
            ),
      body: SafeArea(child: pages[_currentTab]),
      bottomNavigationBar: NavigationBar(
        backgroundColor: surface,
        surfaceTintColor: Colors.transparent,
        indicatorColor: const Color(0xFFEAF0FF),
        elevation: 0,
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
    );
  }
}
