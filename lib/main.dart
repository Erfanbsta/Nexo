
import 'package:flutter/material.dart';

import 'models/server_model.dart';
import 'services/storage_service.dart';
import 'services/vpn_service.dart';
import 'services/scanner_service.dart';
import 'widgets/nexo_logo.dart';
import 'widgets/server_card.dart';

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
      title: 'NEXO VPN',
      theme: ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: const Color(0xFF0A1220),
        colorScheme: ColorScheme.fromSeed(
          seedColor: const Color(0xFF278DFF),
          brightness: Brightness.dark,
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
      if (server.id == _selectedServerId) {
        return server;
      }
    }
    return null;
  }

  @override
  void initState() {
    super.initState();

    _vpn.onStatusChanged = (status) {
      if (!mounted) return;

      setState(() {
        _vpnStatus = status;
      });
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
      SnackBar(content: Text(message)),
    );
  }

  Future<void> _addServer() async {
    final controller = TextEditingController();

    final link = await showDialog<String>(
      context: context,
      builder: (context) {
        return AlertDialog(
          backgroundColor: const Color(0xFF151F31),
          title: const Text('Add Server'),
          content: TextField(
            controller: controller,
            autofocus: true,
            decoration: const InputDecoration(
              hintText: 'Paste VLESS / VMess / Trojan link',
              border: OutlineInputBorder(),
            ),
            maxLines: 3,
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () {
                Navigator.pop(context, controller.text.trim());
              },
              child: const Text('Add'),
            ),
          ],
        );
      },
    );

    controller.dispose();

    if (link == null || link.isEmpty) return;

    try {
      final parsed = ServerModel.fromUri(link);

      final protocol = parsed.protocol.toLowerCase();

      if (!['vless', 'vmess', 'trojan'].contains(protocol)) {
        _showMessage('This protocol is not supported by this app.');
        return;
      }

      setState(() {
        _servers.add(parsed);
        _selectedServerId = parsed.id;
      });

      await _saveData();

      _showMessage('Server added successfully.');
    } catch (e) {
      _showMessage('Could not add server: $e');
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
        _selectedServerId =
            _servers.isEmpty ? null : _servers.first.id;
      }
    });

    await _saveData();
  }

  Future<void> _selectServer(ServerModel server) async {
    if (_connected) {
      _showMessage('Disconnect before changing servers.');
      return;
    }

    setState(() {
      _selectedServerId = server.id;
    });

    await _saveData();
  }

  Future<void> _toggleConnection() async {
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
          _vpnStatus = 'Disconnected';
        });
      } catch (e) {
        _showMessage('Disconnect failed: $e');
      } finally {
        if (mounted) {
          setState(() {
            _connecting = false;
          });
        }
      }

      return;
    }

    final server = _selectedServer;

    if (server == null) {
      _showMessage('Please add and select a server first.');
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
      if (mounted) {
        setState(() {
          _connecting = false;
        });
      }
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
      final result = await _scanner.scan(
        host: host,
        port: port,
      );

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
      setState(() {
        _scanResult = 'Scan failed: $e';
      });
    } finally {
      if (mounted) {
        setState(() {
          _scanning = false;
        });
      }
    }
  }

  Widget _buildHome() {
    final server = _selectedServer;

    return SingleChildScrollView(
      padding: const EdgeInsets.all(22),
      child: Column(
        children: [
          const SizedBox(height: 18),
          const NexoLogo(size: 76),
          const SizedBox(height: 15),
          const Text(
            'NEXO VPN',
            style: TextStyle(
              fontSize: 27,
              fontWeight: FontWeight.w900,
              letterSpacing: 3,
            ),
          ),
          const SizedBox(height: 5),
          const Text(
            'Secure. Private. Connected.',
            style: TextStyle(color: Colors.white54),
          ),
          const SizedBox(height: 45),

          GestureDetector(
            onTap: _toggleConnection,
            child: AnimatedContainer(
              duration: const Duration(milliseconds: 300),
              width: 190,
              height: 190,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: const Color(0xFF14243A),
                border: Border.all(
                  color: _connected
                      ? const Color(0xFF27D69B)
                      : const Color(0xFF278DFF),
                  width: 3,
                ),
                boxShadow: [
                  BoxShadow(
                    color: (_connected
                            ? const Color(0xFF27D69B)
                            : const Color(0xFF278DFF))
                        .withValues(alpha: 0.22),
                    blurRadius: 35,
                    spreadRadius: 5,
                  ),
                ],
              ),
              child: Center(
                child: _connecting
                    ? const CircularProgressIndicator()
                    : Icon(
                        _connected
                            ? Icons.power_settings_new
                            : Icons.power_settings_new,
                        size: 75,
                        color: _connected
                            ? const Color(0xFF27D69B)
                            : const Color(0xFF278DFF),
                      ),
              ),
            ),
          ),

          const SizedBox(height: 25),

          Text(
            _connecting ? 'Connecting...' : _vpnStatus,
            style: TextStyle(
              fontSize: 19,
              fontWeight: FontWeight.bold,
              color: _connected
                  ? const Color(0xFF27D69B)
                  : Colors.white,
            ),
          ),

          const SizedBox(height: 9),

          Text(
            server?.name ?? 'No server selected',
            style: const TextStyle(color: Colors.white54),
          ),

          const SizedBox(height: 35),

          SizedBox(
            width: double.infinity,
            height: 52,
            child: FilledButton(
              onPressed: _connecting ? null : _toggleConnection,
              child: Text(
                _connected ? 'DISCONNECT' : 'CONNECT',
                style: const TextStyle(
                  fontWeight: FontWeight.bold,
                  letterSpacing: 1.5,
                ),
              ),
            ),
          ),

          const SizedBox(height: 25),

          _infoCard(
            Icons.dns_rounded,
            'Selected Server',
            server?.protocol ?? 'Not configured',
          ),

          const SizedBox(height: 12),

          _infoCard(
            Icons.shield_outlined,
            'VPN Protection',
            _connected ? 'Active' : 'Inactive',
          ),
        ],
      ),
    );
  }

  Widget _buildServers() {
    if (_loading) {
      return const Center(child: CircularProgressIndicator());
    }

    if (_servers.isEmpty) {
      return const Center(
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Icon(Icons.dns_outlined, size: 65, color: Colors.white38),
            SizedBox(height: 15),
            Text(
              'No servers added yet',
              style: TextStyle(color: Colors.white70),
            ),
            SizedBox(height: 8),
            Text(
              'Tap + to import a server link.',
              style: TextStyle(color: Colors.white38),
            ),
          ],
        ),
      );
    }

    return ListView.builder(
      padding: const EdgeInsets.all(18),
      itemCount: _servers.length,
      itemBuilder: (context, index) {
        final server = _servers[index];

        return ServerCard(
          server: server,
          selected: server.id == _selectedServerId,
          onTap: () => _selectServer(server),
          onDelete: () => _deleteServer(server),
        );
      },
    );
  }

  Widget _buildScanner() {
    return SingleChildScrollView(
      padding: const EdgeInsets.all(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const SizedBox(height: 15),
          const Text(
            'Server Scanner',
            style: TextStyle(
              fontSize: 23,
              fontWeight: FontWeight.bold,
            ),
          ),
          const SizedBox(height: 8),
          const Text(
            'Check TCP and TLS connectivity.',
            style: TextStyle(color: Colors.white54),
          ),
          const SizedBox(height: 28),

          TextField(
            controller: _hostController,
            decoration: const InputDecoration(
              labelText: 'Host / IP Address',
              hintText: 'example.com',
              border: OutlineInputBorder(),
              prefixIcon: Icon(Icons.language),
            ),
          ),

          const SizedBox(height: 16),

          TextField(
            controller: _portController,
            keyboardType: TextInputType.number,
            decoration: const InputDecoration(
              labelText: 'Port',
              border: OutlineInputBorder(),
              prefixIcon: Icon(Icons.numbers),
            ),
          ),

          const SizedBox(height: 22),

          SizedBox(
            width: double.infinity,
            height: 50,
            child: FilledButton.icon(
              onPressed: _scanning ? null : _scanServer,
              icon: const Icon(Icons.radar),
              label: Text(_scanning ? 'Scanning...' : 'START SCAN'),
            ),
          ),

          if (_scanning) ...[
            const SizedBox(height: 25),
            const Center(child: CircularProgressIndicator()),
          ],

          if (_scanResult != null) ...[
            const SizedBox(height: 25),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.all(17),
              decoration: BoxDecoration(
                color: const Color(0xFF151F31),
                borderRadius: BorderRadius.circular(16),
              ),
              child: SelectableText(_scanResult!),
            ),
          ],
        ],
      ),
    );
  }

  Widget _buildSettings() {
    return ListView(
      padding: const EdgeInsets.all(20),
      children: [
        const SizedBox(height: 15),
        const Center(child: NexoLogo(size: 65)),
        const SizedBox(height: 15),
        const Center(
          child: Text(
            'NEXO VPN',
            style: TextStyle(
              fontSize: 24,
              fontWeight: FontWeight.bold,
              letterSpacing: 2,
            ),
          ),
        ),
        const SizedBox(height: 35),
        _infoCard(Icons.info_outline, 'App Version', '1.0.0'),
        const SizedBox(height: 12),
        _infoCard(Icons.security, 'VPN Engine', 'Xray Core'),
        const SizedBox(height: 12),
        _infoCard(Icons.palette_outlined, 'Appearance', 'Dark Mode'),
        const SizedBox(height: 12),
        _infoCard(Icons.storage_outlined, 'Storage', 'Local'),
      ],
    );
  }

  Widget _infoCard(IconData icon, String title, String value) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: const Color(0xFF151F31),
        borderRadius: BorderRadius.circular(15),
        border: Border.all(color: const Color(0xFF26354C)),
      ),
      child: Row(
        children: [
          Icon(icon, color: const Color(0xFF278DFF), size: 25),
          const SizedBox(width: 14),
          Expanded(
            child: Text(
              title,
              style: const TextStyle(color: Colors.white70),
            ),
          ),
          Text(
            value,
            style: const TextStyle(
              color: Colors.white,
              fontWeight: FontWeight.bold,
            ),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final titles = [
      'NEXO VPN',
      'Servers',
      'Scanner',
      'Settings',
    ];

    final pages = [
      _buildHome(),
      _buildServers(),
      _buildScanner(),
      _buildSettings(),
    ];

    return Scaffold(
      appBar: AppBar(
        title: Text(
          titles[_currentTab],
          style: const TextStyle(fontWeight: FontWeight.bold),
        ),
        backgroundColor: const Color(0xFF0A1220),
        actions: [
          if (_currentTab == 1)
            IconButton(
              onPressed: _addServer,
              icon: const Icon(Icons.add),
              tooltip: 'Add server',
            ),
        ],
      ),
      body: pages[_currentTab],
      bottomNavigationBar: NavigationBar(
        selectedIndex: _currentTab,
        onDestinationSelected: (index) {
          setState(() {
            _currentTab = index;
          });
        },
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.home_outlined),
            selectedIcon: Icon(Icons.home),
            label: 'Home',
          ),
          NavigationDestination(
            icon: Icon(Icons.dns_outlined),
            selectedIcon: Icon(Icons.dns),
            label: 'Servers',
          ),
          NavigationDestination(
            icon: Icon(Icons.radar),
            label: 'Scanner',
          ),
          NavigationDestination(
            icon: Icon(Icons.settings_outlined),
            selectedIcon: Icon(Icons.settings),
            label: 'Settings',
          ),
        ],
      ),
    );
  }
}
