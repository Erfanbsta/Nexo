import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../models/server_model.dart';
import '../services/storage_service.dart';
import '../services/vpn_service.dart';
import '../services/vpn_connection_controller.dart';
import '../services/configuration_parser_service.dart';
import '../services/subscription_reconciler.dart';
import '../widgets/nexo_logo.dart';
import '../widgets/liquid_glass.dart';
import '../widgets/server_card.dart';
import 'settings_screen.dart';
import '../theme/app_colors.dart';

class NexoHomePage extends StatefulWidget {
  const NexoHomePage({super.key});

  @override
  State<NexoHomePage> createState() => _NexoHomePageState();
}

class _NexoHomePageState extends State<NexoHomePage> {
  final StorageService _storage = StorageService();
  final VpnConnectionController _connection = VpnConnectionController();
  final ConfigurationParserService _configurationParser =
      ConfigurationParserService();

  List<ServerModel> _servers = [];
  String? _selectedServerId;

  bool _connected = false;
  bool _loading = true;
  bool _storageLoadFailed = false;
  bool _connecting = false;
  bool _refreshingSubscriptions = false;

  int _currentTab = 0;

  ServerModel? get _selectedServer {
    for (final server in _servers) {
      if (server.id == _selectedServerId) return server;
    }
    return null;
  }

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
    try {
      await _connection.initialize();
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
    _connection.removeListener(_handleVpnStateChanged);
    _connection.dispose();
    super.dispose();
  }

  void _handleVpnStateChanged() {
    if (!mounted) return;

    final phase = _connection.phase;
    setState(() {
      _connected = phase == VpnPhase.connected;
      _connecting = phase == VpnPhase.connecting ||
          phase == VpnPhase.disconnecting;
    });
  }

  Future<void> _loadData() async {
    try {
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

  Future<void> _saveData() async {
    // Never overwrite persistent profiles with an empty in-memory list after
    // startup loading failed. The original on-device data may still be intact.
    if (_storageLoadFailed) {
      _showMessage('Saved configurations could not be loaded. Changes are disabled to protect your data.');
      return;
    }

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
                const SizedBox(height: 18),
                Align(
                  alignment: Alignment.centerLeft,
                  child: OutlinedButton.icon(
                    onPressed: () async {
                      final clipboardText = await Clipboard.getData(
                        Clipboard.kTextPlain,
                      );
                      final value = clipboardText?.text?.trim();
                      if (value == null || value.isEmpty) {
                        ScaffoldMessenger.of(dialogContext).showSnackBar(
                          const SnackBar(content: Text('Clipboard is empty.')),
                        );
                        return;
                      }
                      controller.text = value;
                      controller.selection = TextSelection.collapsed(
                        offset: controller.text.length,
                      );
                    },
                    icon: const Icon(Icons.content_paste_rounded, size: 17),
                    label: const Text('Paste from clipboard'),
                  ),
                ),
                const SizedBox(height: 12),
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

    if (_connection.isConnected || _connection.isBusy) {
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
    });
    await _saveData();
    _showMessage(normalized.isEmpty ? 'Server removed from its group.' : 'Server moved to $normalized.');
  }

  Future<void> _deleteServer(ServerModel server) async {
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
    if (confirmed != true || !mounted) return;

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

    setState(() => _connecting = true);
    try {
      await _connection.disconnect();
      if (!mounted) return;
      setState(() {
        _connected = false;
        _connecting = false;
      });
      _showMessage('VPN disconnected.');
    } catch (e) {
      if (!mounted) return;
      setState(() => _connecting = false);
      _showMessage('Could not confirm VPN shutdown. Check Android VPN status and retry.');
      debugPrint('VPN disconnect retry failed: $e');
    }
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
        await _connection.disconnect();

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
      await _connection.connect(server.uri);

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

  // Home screen

  Future<void> _pingSelectedServer() async {
    if (!_connected) { _showMessage('Connect first to test ping.'); return; }
    try {
      final delay = await _connection.testCurrentConnection();
      if (mounted) _showMessage(delay >= 0 ? 'Ping: $delay ms' : 'Ping test failed.');
    } catch (e) { if (mounted) _showMessage('Ping failed: $e'); }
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
        const Center(child: Text('CONNECTION TIME', style: TextStyle(color: muted, fontSize: 10, letterSpacing: 1.2, fontWeight: FontWeight.w700))),
        const SizedBox(height: 7),
        Center(child: Text(_connected ? _formatDuration(_connection.durationSeconds) : '00:00:00', style: const TextStyle(color: ink, fontSize: 25, fontFeatures: [FontFeature.tabularFigures()]))),
        const SizedBox(height: 24),
        Center(child: GestureDetector(
          onTap: _connecting ? null : _toggleConnection,
          child: AnimatedContainer(duration: const Duration(milliseconds: 400), curve: Curves.easeOutCubic,
            width: 116, height: 116,
            decoration: BoxDecoration(shape: BoxShape.circle, color: _connected ? const Color(0xFFE5F8EF) : const Color(0xFFEAF2FF),
              boxShadow: [BoxShadow(color: (_connected ? green : blue).withValues(alpha: .18), blurRadius: _connecting ? 32 : 22, spreadRadius: _connecting ? 7 : 2)]),
            child: Center(child: AnimatedContainer(duration: const Duration(milliseconds: 350), width: 82, height: 82,
              decoration: BoxDecoration(shape: BoxShape.circle, gradient: LinearGradient(colors: _connected ? const [Color(0xFF36C98A), Color(0xFF19A96D)] : const [Color(0xFF4598FF), Color(0xFF1672E8)])),
              child: Icon(_connecting ? Icons.hourglass_top_rounded : Icons.power_settings_new_rounded, color: Colors.white, size: 43))),
        )),
        const SizedBox(height: 20),
        Center(child: Container(padding: const EdgeInsets.symmetric(horizontal: 17, vertical: 10), decoration: BoxDecoration(color: surface, borderRadius: BorderRadius.circular(24), border: Border.all(color: line)),
          child: Row(mainAxisSize: MainAxisSize.min, children: [Container(width: 7, height: 7, decoration: BoxDecoration(color: statusColor, shape: BoxShape.circle)), const SizedBox(width: 9),
            Text(_disconnecting ? 'Disconnecting' : _connecting ? 'Connecting' : _connected ? 'Connected · Protected' : 'Not connected', style: const TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w700))]))),
        if (_disconnecting) Center(child: TextButton.icon(onPressed: _retryDisconnect, icon: const Icon(Icons.refresh_rounded), label: const Text('Retry disconnect'))),
        if (_connected) Center(child: TextButton.icon(onPressed: _pingSelectedServer, icon: const Icon(Icons.speed_rounded, size: 18), label: const Text('Test ping'))),
        const SizedBox(height: 27),
        Row(children: [const Expanded(child: Text('CONFIGURATIONS', style: TextStyle(color: muted, fontSize: 10, fontWeight: FontWeight.w800, letterSpacing: 1.3))), Text('${_servers.length}', style: const TextStyle(color: blue, fontWeight: FontWeight.w800))]),
        const SizedBox(height: 12),
        if (_loading) const Center(child: Padding(padding: EdgeInsets.all(22), child: CircularProgressIndicator()))
        else if (_servers.isEmpty) GlassPanel(padding: const EdgeInsets.all(22), child: Column(children: [
          const Icon(Icons.add_link_rounded, color: blue, size: 30), const SizedBox(height: 8),
          const Text('No configurations yet', style: TextStyle(color: ink, fontWeight: FontWeight.w800)),
          const Text('Tap + to import a server or subscription.', textAlign: TextAlign.center, style: TextStyle(color: muted, fontSize: 11)),
          FilledButton.icon(onPressed: _addServer, icon: const Icon(Icons.add_rounded), label: const Text('Add configuration')),
        ]))
        else ..._servers.map((item) => Padding(padding: const EdgeInsets.only(bottom: 10), child: ServerCard(
          server: item, selected: item.id == _selectedServerId, onTap: () => _selectServer(item),
          onDelete: () => _deleteServer(item), onRename: () => _renameServer(item),
          onDuplicate: () => _duplicateServer(item), onGroup: () => _moveServerToGroup(item),
        ))),
        if (_refreshingSubscriptions) const Center(child: Padding(padding: EdgeInsets.all(8), child: CircularProgressIndicator())),
      ],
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
                'Nexo',
                style: TextStyle(
                  color: ink,
                  fontSize: 20,
                  fontWeight: FontWeight.w900,
                  letterSpacing: -0.6,
                ),
              ),
              SizedBox(height: 3),
              Text(
                'MULTI-PROTOCOL. SIMPLE. CONNECTED.',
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

  // Main navigation

  @override
  Widget build(BuildContext context) {
    final pages = [_buildHome(), SettingsScreen(servers: _servers, phase: _connection.phase)];
    return Scaffold(
      backgroundColor: bg,
      body: SafeArea(bottom: false, child: IndexedStack(index: _currentTab, sizing: StackFit.expand,
        children: [for (var i = 0; i < pages.length; i++) TickerMode(enabled: i == _currentTab, child: pages[i])],
      )),
      bottomNavigationBar: Padding(
        padding: const EdgeInsets.fromLTRB(14, 5, 14, 9),
        child: GlassPanel(padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 3), radius: 30, color: Colors.white,
          child: Row(mainAxisAlignment: MainAxisAlignment.spaceAround, children: [
            _bottomTab(Icons.home_outlined, Icons.home_rounded, 'Home', 0),
            _bottomTab(Icons.settings_outlined, Icons.settings_rounded, 'Settings', 1),
          ]),
        ),
      ),
    );
  }

  Widget _bottomTab(IconData icon, IconData selectedIcon, String label, int index) {
    final selected = _currentTab == index;
    return InkWell(borderRadius: BorderRadius.circular(25), onTap: () => setState(() => _currentTab = index),
      child: AnimatedContainer(duration: const Duration(milliseconds: 220), padding: const EdgeInsets.symmetric(horizontal: 25, vertical: 10),
        decoration: BoxDecoration(color: selected ? paleBlue : Colors.transparent, borderRadius: BorderRadius.circular(25)),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Icon(selected ? selectedIcon : icon, color: selected ? blue : muted, size: 23),
          const SizedBox(height: 3),
          Text(label, style: TextStyle(color: selected ? blue : muted, fontSize: 10, fontWeight: FontWeight.w700)),
        ]),
      ),
    );
  }
}
