import 'package:flutter/material.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:installed_apps/installed_apps.dart';
import 'package:package_info_plus/package_info_plus.dart';

import '../models/server_model.dart';
import '../services/vpn_service.dart';
import '../services/dns_profile_customizer.dart';
import '../services/routing_profile_customizer.dart';
import '../services/configuration_parser_service.dart';
import '../widgets/nexo_logo.dart';
import '../widgets/liquid_glass.dart';
import '../theme/app_colors.dart';

const String _expectedCoreVersion = '26.11.9';

String _shortCoreVersion(String raw) {
  final match = RegExp(r'(\d+\.\d+\.\d+)').firstMatch(raw);
  if (match != null) return 'Xray ${match.group(1)}';
  final first = raw.split(RegExp(r'[\n(]')).first.trim();
  return first.length > 24 ? '${first.substring(0, 24)}…' : first;
}

class SettingsScreen extends StatefulWidget {
  final List<ServerModel> servers;
  final VpnPhase phase;
  final Future<String> Function() loadCoreVersion;
  final VlessOptions vpnOptions;
  final VlessCapabilities capabilities;
  final Future<void> Function(VlessOptions) onSaveVpnOptions;
  final Future<QuickTileAddResult> Function() onAddQuickTile;
  final NexoDnsMode dnsMode;
  final Future<void> Function(NexoDnsMode) onSaveDnsMode;
  final String routingRulesText;
  final Future<void> Function(String) onSaveRoutingRules;
  final List<String> blockedApps;
  final Future<void> Function(List<String>) onSaveBlockedApps;
  final String subscriptionUserAgent;
  final Future<void> Function(String) onSaveSubscriptionUserAgent;

  const SettingsScreen({
    super.key,
    required this.servers,
    required this.phase,
    required this.loadCoreVersion,
    required this.vpnOptions,
    required this.capabilities,
    required this.onSaveVpnOptions,
    required this.onAddQuickTile,
    required this.dnsMode,
    required this.onSaveDnsMode,
    required this.routingRulesText,
    required this.onSaveRoutingRules,
    required this.blockedApps,
    required this.onSaveBlockedApps,
    required this.subscriptionUserAgent,
    required this.onSaveSubscriptionUserAgent,
  });

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  late final Future<String> _coreVersionFuture;
  late bool _autoReconnect;
  late bool _quickTileEnabled;
  late bool _diagnosticsEnabled;
  late bool _recordBalancerSelections;
  bool _savingOptions = false;
  late NexoDnsMode _dnsMode;
  bool _savingDns = false;
  late final TextEditingController _routingRulesController;
  bool _savingRouting = false;
  late List<String> _blockedApps;
  bool _loadingApps = false;
  bool _savingBlockedApps = false;
  late final TextEditingController _subscriptionUserAgentController;
  bool _savingSubscriptionUserAgent = false;
  String _appVersion = '—';

  @override
  void initState() {
    super.initState();
    _coreVersionFuture = widget.loadCoreVersion();
    _loadAppVersion();
    _autoReconnect = widget.vpnOptions.reconnect.enabled;
    _quickTileEnabled = widget.vpnOptions.quickAccess.enabled;
    _diagnosticsEnabled = widget.vpnOptions.diagnostics.enabled;
    _recordBalancerSelections =
        widget.vpnOptions.diagnostics.recordBalancerSelections;
    _dnsMode = widget.dnsMode;
    _routingRulesController = TextEditingController(text: widget.routingRulesText);
    _blockedApps = List<String>.of(widget.blockedApps);
    _subscriptionUserAgentController = TextEditingController(text: widget.subscriptionUserAgent);
  }




  Future<void> _loadAppVersion() async {
    try {
      final packageInfo = await PackageInfo.fromPlatform();
      if (!mounted) return;
      setState(() => _appVersion = packageInfo.version.isEmpty ? '—' : packageInfo.version);
    } catch (_) {
      if (mounted) setState(() => _appVersion = '—');
    }
  }

  @override
  void didUpdateWidget(covariant SettingsScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.dnsMode != widget.dnsMode) {
      _dnsMode = widget.dnsMode;
    }
    if (oldWidget.blockedApps != widget.blockedApps) {
      _blockedApps = List<String>.of(widget.blockedApps);
    }
    if (oldWidget.subscriptionUserAgent != widget.subscriptionUserAgent &&
        _subscriptionUserAgentController.text != widget.subscriptionUserAgent) {
      _subscriptionUserAgentController.text = widget.subscriptionUserAgent;
    }
    if (oldWidget.routingRulesText != widget.routingRulesText &&
        _routingRulesController.text != widget.routingRulesText) {
      _routingRulesController.text = widget.routingRulesText;
    }
  }

  @override
  void dispose() {
    _routingRulesController.dispose();
    _subscriptionUserAgentController.dispose();
    super.dispose();
  }

  Future<void> _saveRoutingRules() async {
    if (_savingRouting) return;
    final text = _routingRulesController.text.trim();
    try {
      NexoRoutingRule.parseText(text);
    } catch (error) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Invalid routing rules: $error')),
      );
      return;
    }
    setState(() => _savingRouting = true);
    try {
      await widget.onSaveRoutingRules(text);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Routing rules saved. Reconnect to apply.')),
      );
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not save routing rules: $error')),
      );
    } finally {
      if (mounted) setState(() => _savingRouting = false);
    }
  }

  Future<void> _editBlockedApps() async {
    if (_loadingApps || _savingBlockedApps) return;
    if (widget.phase != VpnPhase.disconnected) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Disconnect the VPN before changing app exclusions.')),
      );
      return;
    }

    setState(() => _loadingApps = true);
    try {
      final apps = await InstalledApps.getInstalledApps(
        excludeSystemApps: true,
        excludeNonLaunchableApps: true,
        withIcon: true,
        detectPlatformType: false,
      );
      final visibleApps = apps
          .where((app) => app.packageName != 'com.nexo.nexo_vpn')
          .toList()
        ..sort((a, b) => a.name.toLowerCase().compareTo(b.name.toLowerCase()));

      if (!mounted) return;
      final selection = await showDialog<Set<String>>(
        context: context,
        builder: (dialogContext) {
          final selected = Set<String>.of(_blockedApps);
          return StatefulBuilder(
            builder: (context, setDialogState) => AlertDialog(
              title: const Text('Apps excluded from VPN'),
              content: SizedBox(
                width: double.maxFinite,
                height: 440,
                child: visibleApps.isEmpty
                    ? const Center(child: Text('No launchable user apps were found.'))
                    : ListView.builder(
                        itemCount: visibleApps.length,
                        itemBuilder: (context, index) {
                          final app = visibleApps[index];
                          final checked = selected.contains(app.packageName);
                          return ListTile(
                            dense: true,
                            contentPadding: EdgeInsets.zero,
                            leading: app.icon == null
                                ? const CircleAvatar(child: Icon(Icons.apps_rounded))
                                : ClipRRect(
                                    borderRadius: BorderRadius.circular(9),
                                    child: Image.memory(
                                      app.icon!,
                                      width: 38,
                                      height: 38,
                                      fit: BoxFit.cover,
                                      errorBuilder: (_, __, ___) =>
                                          const Icon(Icons.apps_rounded),
                                    ),
                                  ),
                            title: Text(
                              app.name,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700),
                            ),
                            subtitle: Text(
                              app.packageName,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(fontSize: 9, color: muted),
                            ),
                            trailing: Checkbox(
                              value: checked,
                              onChanged: (value) => setDialogState(() {
                                if (value == true) {
                                  selected.add(app.packageName);
                                } else {
                                  selected.remove(app.packageName);
                                }
                              }),
                            ),
                            onTap: () => setDialogState(() {
                              if (checked) {
                                selected.remove(app.packageName);
                              } else {
                                selected.add(app.packageName);
                              }
                            }),
                          );
                        },
                      ),
              ),
              actions: [
                TextButton(
                  onPressed: () => Navigator.pop(dialogContext),
                  child: const Text('Cancel'),
                ),
                FilledButton(
                  onPressed: () => Navigator.pop(dialogContext, selected),
                  child: const Text('Save'),
                ),
              ],
            ),
          );
        },
      );

      if (selection == null || !mounted) return;
      setState(() => _savingBlockedApps = true);
      final normalized = selection.toList()..sort();
      await widget.onSaveBlockedApps(normalized);
      if (!mounted) return;
      setState(() => _blockedApps = normalized);
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            normalized.isEmpty
                ? 'No apps are excluded from the VPN.'
                : '${normalized.length} app(s) will bypass the VPN after reconnecting.',
          ),
        ),
      );
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not load or save apps: $error')),
      );
    } finally {
      if (mounted) {
        setState(() {
          _loadingApps = false;
          _savingBlockedApps = false;
        });
      }
    }
  }

  Future<void> _saveSubscriptionUserAgent() async {
    if (_savingSubscriptionUserAgent) return;
    final value = _subscriptionUserAgentController.text.trim();
    try {
      ConfigurationParserService.normalizeSubscriptionUserAgent(value);
      setState(() => _savingSubscriptionUserAgent = true);
      await widget.onSaveSubscriptionUserAgent(value);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Subscription User-Agent saved.')),
      );
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not save User-Agent: $error')),
      );
    } finally {
      if (mounted) setState(() => _savingSubscriptionUserAgent = false);
    }
  }
  Future<void> _changeDnsMode(NexoDnsMode? mode) async {
    if (mode == null || mode == _dnsMode || _savingDns) return;
    final previous = _dnsMode;
    setState(() {
      _dnsMode = mode;
      _savingDns = true;
    });
    try {
      await widget.onSaveDnsMode(mode);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('DNS resolver set to ${mode.label}. Reconnect to apply.')),
      );
    } catch (error) {
      if (!mounted) return;
      setState(() => _dnsMode = previous);
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not save DNS settings: $error')),
      );
    } finally {
      if (mounted) setState(() => _savingDns = false);
    }
  }

  Future<void> _saveOptions() async {
    setState(() => _savingOptions = true);
    final previous = widget.vpnOptions;
    final options = VlessOptions(
      notification: previous.notification,
      quickAccess: QuickAccessOptions(
        enabled: _quickTileEnabled,
        surface: _quickTileEnabled
            ? QuickAccessSurface.quickTile
            : previous.quickAccess.surface,
        label: previous.quickAccess.label,
        action: previous.quickAccess.action,
        requireUnlock: previous.quickAccess.requireUnlock,
        androidIconResourceName: previous.quickAccess.androidIconResourceName,
      ),
      reconnect: ReconnectOptions(
        enabled: _autoReconnect,
        initialDelay: previous.reconnect.initialDelay,
        maxDelay: previous.reconnect.maxDelay,
        maxAttempts: previous.reconnect.maxAttempts,
      ),
      protection: previous.protection,
      diagnostics: DiagnosticsOptions(
        enabled: _diagnosticsEnabled,
        maxBytes: previous.diagnostics.maxBytes,
        maxLines: previous.diagnostics.maxLines,
        recordBalancerSelections:
            _diagnosticsEnabled && _recordBalancerSelections,
      ),
    );
    try {
      options.validate();
      await widget.onSaveVpnOptions(options);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('VPN settings saved securely.')),
      );
    } catch (error) {
      if (!mounted) return;
      setState(() {
        _autoReconnect = previous.reconnect.enabled;
        _quickTileEnabled = previous.quickAccess.enabled;
        _diagnosticsEnabled = previous.diagnostics.enabled;
        _recordBalancerSelections =
            previous.diagnostics.recordBalancerSelections;
      });
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not apply VPN settings: $error')),
      );
    } finally {
      if (mounted) setState(() => _savingOptions = false);
    }
  }

  Future<void> _addQuickTile() async {
    try {
      final result = await widget.onAddQuickTile();
      if (!mounted) return;
      final message = switch (result) {
        QuickTileAddResult.added => 'Nexo tile added to Quick Settings.',
        QuickTileAddResult.alreadyAdded => 'Nexo tile is already added.',
        QuickTileAddResult.declined => 'Tile request was dismissed.',
        QuickTileAddResult.unsupported => 'Quick Settings tile is unavailable.',
      };
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(message)),
      );
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not add Quick Settings tile: $error')),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final connected = widget.phase == VpnPhase.connected;
    final subscriptionCount = widget.servers
        .where((server) => server.subscriptionUrl != null)
        .map((server) => server.subscriptionUrl)
        .toSet()
        .length;
    final status = switch (widget.phase) {
      VpnPhase.connected => 'Connected',
      VpnPhase.connecting => 'Connecting',
      VpnPhase.disconnecting => 'Disconnecting',
      VpnPhase.disconnected => 'Disconnected',
    };

    return ListView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(20, 18, 20, 30),
      children: [
        const Text(
          'Settings',
          style: TextStyle(
            color: ink,
            fontSize: 25,
            fontWeight: FontWeight.w900,
            letterSpacing: -0.8,
          ),
        ),
        const SizedBox(height: 5),
        const Text(
          'Control and inspect your Nexo client.',
          style: TextStyle(color: muted, fontSize: 11),
        ),
        const SizedBox(height: 20),
        GlassPanel(
          padding: const EdgeInsets.all(18),
          radius: 25,
          child: Column(
            children: [
              Row(
                children: [
                  const NexoLogo(size: 52),
                  const SizedBox(width: 13),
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
                          ),
                        ),
                        SizedBox(height: 4),
                        Text(
                          'ANDROID VPN CLIENT',
                          style: TextStyle(
                            color: muted,
                            fontSize: 8,
                            letterSpacing: 1.1,
                            fontWeight: FontWeight.w800,
                          ),
                        ),
                      ],
                    ),
                  ),
                  _versionBadge(_appVersion),
                ],
              ),
              const SizedBox(height: 18),
              Container(height: 1, color: line),
              const SizedBox(height: 15),
              Row(
                children: [
                  Expanded(
                    child: _metric(
                      'PROFILES',
                      widget.servers.length.toString(),
                      Icons.dns_rounded,
                      blue,
                    ),
                  ),
                  _metricDivider(),
                  Expanded(
                    child: _metric(
                      'SUBSCRIPTIONS',
                      subscriptionCount.toString(),
                      Icons.rss_feed_rounded,
                      const Color(0xFF9A78D6),
                    ),
                  ),
                  _metricDivider(),
                  Expanded(
                    child: _metric(
                      'VPN STATUS',
                      status,
                      Icons.shield_outlined,
                      connected ? green : muted,
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: 25),
        _sectionTitle('VPN ENGINE'),
        const SizedBox(height: 10),
        GlassPanel(
          padding: const EdgeInsets.all(16),
          radius: 20,
          child: Column(
            children: [
              _infoRow(
                icon: Icons.memory_rounded,
                title: 'Core',
                subtitle: 'Native Xray runtime',
                trailing: FutureBuilder<String>(
                  future: _coreVersionFuture,
                  builder: (context, snapshot) {
                    if (snapshot.connectionState == ConnectionState.waiting) {
                      return const SizedBox(
                        width: 15,
                        height: 15,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      );
                    }
                    if (snapshot.hasError ||
                        !snapshot.hasData ||
                        snapshot.data!.trim().isEmpty) {
                      return const Text(
                        'Unavailable',
                        style: TextStyle(
                          color: muted,
                          fontSize: 10,
                          fontWeight: FontWeight.w700,
                        ),
                      );
                    }
                    final actual = snapshot.data!.trim();
                    final matches = actual.contains(_expectedCoreVersion);
                    return Tooltip(
                      message: actual,
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        crossAxisAlignment: CrossAxisAlignment.end,
                        children: [
                          Text(
                            _shortCoreVersion(actual),
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            textAlign: TextAlign.end,
                            style: const TextStyle(
                              color: ink,
                              fontSize: 11,
                              fontWeight: FontWeight.w900,
                            ),
                          ),
                          const SizedBox(height: 3),
                          Text(
                            matches ? 'Expected release' : 'Runtime version',
                            style: TextStyle(
                              color: matches ? green : muted,
                              fontSize: 8,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                        ],
                      ),
                    );
                  },
                ),
              ),
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 13),
                child: Divider(height: 1, color: line),
              ),
              _infoRow(
                icon: Icons.extension_rounded,
                title: 'Flutter integration',
                subtitle: 'flutter_vless · Android native bridge',
                trailing: const Text(
                  '1.1.8+1',
                  style: TextStyle(
                    color: muted,
                    fontSize: 10,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 13),
                child: Divider(height: 1, color: line),
              ),
              _infoRow(
                icon: Icons.verified_user_outlined,
                title: 'Runtime source',
                subtitle: 'XTLS/Xray-core official release',
                trailing: const Icon(
                  Icons.verified_rounded,
                  color: green,
                  size: 18,
                ),
              ),
            ],
          ),
        ),

        const SizedBox(height: 25),
        _sectionTitle('VPN BEHAVIOR'),
        const SizedBox(height: 10),
        GlassPanel(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 7),
          radius: 20,
          child: Column(
            children: [
              SwitchListTile.adaptive(
                contentPadding: EdgeInsets.zero,
                secondary: const Icon(Icons.autorenew_rounded, color: blue),
                title: const Text(
                  'Automatic reconnect',
                  style: TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w800),
                ),
                subtitle: const Text(
                  'Recover the tunnel after an unexpected runtime or network failure.',
                  style: TextStyle(color: muted, fontSize: 9, height: 1.4),
                ),
                value: _autoReconnect,
                onChanged: _savingOptions ? null : (value) => setState(() => _autoReconnect = value),
              ),
              const Divider(height: 1, color: line),
              SwitchListTile.adaptive(
                contentPadding: EdgeInsets.zero,
                secondary: const Icon(Icons.dashboard_customize_rounded, color: blue),
                title: const Text(
                  'Quick Settings tile',
                  style: TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w800),
                ),
                subtitle: Text(
                  widget.capabilities.quickAccessSurfaces.contains(QuickAccessSurface.quickTile)
                      ? 'Control Nexo from Android Quick Settings.'
                      : 'Not reported by the installed native backend.',
                  style: const TextStyle(color: muted, fontSize: 9, height: 1.4),
                ),
                value: _quickTileEnabled,
                onChanged: _savingOptions ||
                        !widget.capabilities.quickAccessSurfaces.contains(QuickAccessSurface.quickTile)
                    ? null
                    : (value) => setState(() => _quickTileEnabled = value),
              ),
              if (widget.capabilities.requestAddQuickTile)
                Align(
                  alignment: Alignment.centerLeft,
                  child: Padding(
                    padding: const EdgeInsets.only(left: 48, bottom: 8),
                    child: OutlinedButton.icon(
                      onPressed: _savingOptions || !_quickTileEnabled ? null : _addQuickTile,
                      icon: const Icon(Icons.add, size: 16),
                      label: const Text('Add tile to Quick Settings'),
                    ),
                  ),
                ),
              const Divider(height: 1, color: line),
              SwitchListTile.adaptive(
                contentPadding: EdgeInsets.zero,
                secondary: const Icon(Icons.bug_report_outlined, color: blue),
                title: const Text(
                  'Private diagnostics',
                  style: TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w800),
                ),
                subtitle: const Text(
                  'Keep bounded, privacy-filtered engine diagnostics. Raw profiles and credentials are never logged.',
                  style: TextStyle(color: muted, fontSize: 9, height: 1.4),
                ),
                value: _diagnosticsEnabled,
                onChanged: _savingOptions ? null : (value) => setState(() {
                  _diagnosticsEnabled = value;
                  if (!value) _recordBalancerSelections = false;
                }),
              ),
              if (widget.capabilities.balancerSelections)
                SwitchListTile.adaptive(
                  contentPadding: const EdgeInsets.only(left: 48),
                  title: const Text(
                    'Record balancer selections',
                    style: TextStyle(color: ink, fontSize: 11, fontWeight: FontWeight.w700),
                  ),
                  subtitle: const Text(
                    'Session-local group and node selections for diagnostics.',
                    style: TextStyle(color: muted, fontSize: 9),
                  ),
                  value: _recordBalancerSelections,
                  onChanged: _savingOptions || !_diagnosticsEnabled
                      ? null
                      : (value) => setState(() => _recordBalancerSelections = value),
                ),
              const Divider(height: 1, color: line),
              Material(
                color: Colors.transparent,
                child: ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: const Icon(Icons.shield_outlined, color: green),
                  title: const Text(
                    'VPN traffic protection',
                    style: TextStyle(
                      color: ink,
                      fontSize: 12,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                  subtitle: Text(
                    widget.capabilities.killSwitch
                        ? 'Required protection is provided by the native backend.'
                        : 'The native backend does not advertise the protection capability.',
                    style: const TextStyle(
                      color: muted,
                      fontSize: 9,
                      height: 1.4,
                    ),
                  ),
                  trailing: Icon(
                    widget.capabilities.killSwitch
                        ? Icons.verified_rounded
                        : Icons.info_outline,
                    color: widget.capabilities.killSwitch ? green : muted,
                  ),
                ),
              ),
              const SizedBox(height: 8),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: _savingOptions || widget.phase != VpnPhase.disconnected
                      ? null
                      : _saveOptions,
                  child: Text(_savingOptions ? 'Applying…' : 'Save VPN settings'),
                ),
              ),
              if (widget.phase != VpnPhase.disconnected)
                const Padding(
                  padding: EdgeInsets.only(top: 7, bottom: 4),
                  child: Text(
                    'Disconnect the VPN before applying engine settings.',
                    style: TextStyle(color: muted, fontSize: 9),
                  ),
                ),
            ],
          ),
        ),

        const SizedBox(height: 25),
        _sectionTitle('DNS'),
        const SizedBox(height: 10),
        GlassPanel(
          padding: const EdgeInsets.all(16),
          radius: 20,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text(
                'Resolver for new VPN sessions',
                style: TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w800),
              ),
              const SizedBox(height: 10),
              DropdownButtonFormField<NexoDnsMode>(
                value: _dnsMode,
                isExpanded: true,
                decoration: const InputDecoration(
                  labelText: 'DNS provider',
                  filled: true,
                  fillColor: bg,
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                  enabledBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                  focusedBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                  isDense: true,
                ),
                items: [
                  for (final mode in NexoDnsMode.values)
                    DropdownMenuItem(value: mode, child: Text(mode.label)),
                ],
                onChanged: _savingDns || widget.phase != VpnPhase.disconnected
                    ? null
                    : _changeDnsMode,
              ),
              const SizedBox(height: 9),
              Text(
                _dnsMode == NexoDnsMode.profile
                    ? 'Use the DNS servers included in the imported profile.'
                    : 'Uses encrypted DNS-over-HTTPS via ${_dnsMode.label}. The resolver is applied to the Xray profile when you connect.',
                style: const TextStyle(color: muted, fontSize: 9, height: 1.5),
              ),
              if (_savingDns)
                const Padding(
                  padding: EdgeInsets.only(top: 8),
                  child: LinearProgressIndicator(minHeight: 2),
                ),
              if (widget.phase != VpnPhase.disconnected)
                const Padding(
                  padding: EdgeInsets.only(top: 7),
                  child: Text(
                    'Disconnect the VPN before changing DNS settings.',
                    style: TextStyle(color: muted, fontSize: 9),
                  ),
                ),
            ],
          ),
        ),

        const SizedBox(height: 25),
        _sectionTitle('SUBSCRIPTIONS'),
        const SizedBox(height: 10),
        GlassPanel(
          padding: const EdgeInsets.all(16),
          radius: 20,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text('Subscription User-Agent', style: TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w800)),
              const SizedBox(height: 7),
              const Text(
                'Some subscription providers require a specific User-Agent. Leave empty to use the default.',
                style: TextStyle(color: muted, fontSize: 9, height: 1.5),
              ),
              const SizedBox(height: 10),
              TextField(
                controller: _subscriptionUserAgentController,
                maxLength: 256,
                maxLines: 1,
                autocorrect: false,
                enableSuggestions: false,
                decoration: const InputDecoration(
                  hintText: 'NekoBox/1.4.2',
                  counterText: '',
                  isDense: true,
                  filled: true,
                  fillColor: bg,
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                  enabledBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                  focusedBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                ),
                style: const TextStyle(color: ink, fontSize: 11),
              ),
              const SizedBox(height: 8),
              Align(
                alignment: Alignment.centerRight,
                child: FilledButton.icon(
                  onPressed: _savingSubscriptionUserAgent ? null : _saveSubscriptionUserAgent,
                  icon: _savingSubscriptionUserAgent
                      ? const SizedBox(width: 14, height: 14, child: CircularProgressIndicator(strokeWidth: 2))
                      : const Icon(Icons.save_rounded, size: 16),
                  label: const Text('Save User-Agent'),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 25),
        _sectionTitle('SPLIT TUNNELING'),
        const SizedBox(height: 10),
        GlassPanel(
          padding: const EdgeInsets.all(16),
          radius: 20,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text(
                'Apps excluded from VPN',
                style: TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w800),
              ),
              const SizedBox(height: 7),
              const Text(
                'Selected apps use your normal internet connection instead of the VPN. Changes apply after reconnecting.',
                style: TextStyle(color: muted, fontSize: 9, height: 1.5),
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: Text(
                      _blockedApps.isEmpty
                          ? 'No apps selected'
                          : '${_blockedApps.length} app(s) excluded',
                      style: const TextStyle(color: ink, fontSize: 10, fontWeight: FontWeight.w700),
                    ),
                  ),
                  FilledButton.icon(
                    onPressed: widget.phase != VpnPhase.disconnected ||
                            _loadingApps ||
                            _savingBlockedApps
                        ? null
                        : _editBlockedApps,
                    icon: (_loadingApps || _savingBlockedApps)
                        ? const SizedBox(
                            width: 14,
                            height: 14,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.tune_rounded, size: 16),
                    label: Text(_blockedApps.isEmpty ? 'Choose apps' : 'Edit apps'),
                  ),
                ],
              ),
              if (widget.phase != VpnPhase.disconnected)
                const Padding(
                  padding: EdgeInsets.only(top: 7),
                  child: Text(
                    'Disconnect the VPN before changing app exclusions.',
                    style: TextStyle(color: muted, fontSize: 9),
                  ),
                ),
            ],
          ),
        ),
        const SizedBox(height: 25),
        _sectionTitle('ADVANCED ROUTING'),
        const SizedBox(height: 10),
        GlassPanel(
          padding: const EdgeInsets.all(16),
          radius: 20,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text(
                'Custom routing rules',
                style: TextStyle(color: ink, fontSize: 12, fontWeight: FontWeight.w800),
              ),
              const SizedBox(height: 7),
              const Text(
                'One rule per line. Rules are evaluated before imported profile rules. Supported matchers: domain, full, keyword, regexp, ip, geoip and geosite. Actions: proxy, direct or block.',
                style: TextStyle(color: muted, fontSize: 9, height: 1.5),
              ),
              const SizedBox(height: 10),
              TextField(
                controller: _routingRulesController,
                enabled: !_savingRouting && widget.phase == VpnPhase.disconnected,
                minLines: 4,
                maxLines: 8,
                autocorrect: false,
                enableSuggestions: false,
                style: const TextStyle(color: ink, fontSize: 11, height: 1.5),
                decoration: const InputDecoration(
                  hintText: 'domain:example.com => direct\nip:192.168.1.0/24 => proxy\ngeosite:category-ads-all => block\ngeoip:private => direct',
                  hintStyle: TextStyle(color: muted, fontSize: 10),
                  filled: true,
                  fillColor: bg,
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                  enabledBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                  focusedBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.all(Radius.circular(12)),
                    borderSide: BorderSide.none,
                  ),
                  isDense: true,
                ),
              ),
              const SizedBox(height: 10),
              Align(
                alignment: Alignment.centerRight,
                child: FilledButton.icon(
                  onPressed: _savingRouting || widget.phase != VpnPhase.disconnected
                      ? null
                      : _saveRoutingRules,
                  icon: _savingRouting
                      ? const SizedBox(
                          width: 14,
                          height: 14,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        )
                      : const Icon(Icons.save_outlined, size: 16),
                  label: const Text('Save rules'),
                ),
              ),
              if (widget.phase != VpnPhase.disconnected)
                const Text(
                  'Disconnect the VPN before changing routing rules.',
                  style: TextStyle(color: muted, fontSize: 9),
                ),
            ],
          ),
        ),
        const SizedBox(height: 25),
        _sectionTitle('APPLICATION'),
        const SizedBox(height: 10),
        GlassPanel(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 5),
          radius: 20,
          child: Column(
            children: [
              _infoRow(
                icon: Icons.info_outline_rounded,
                title: 'App version',
                subtitle: 'Installed Nexo version',
                trailing: Text(
                  _appVersion,
                  style: TextStyle(
                    color: blue,
                    fontSize: 11,
                    fontWeight: FontWeight.w800,
                  ),
                ),
              ),
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 11),
                child: Divider(height: 1, color: line),
              ),
              _infoRow(
                icon: Icons.storage_rounded,
                title: 'Configuration storage',
                subtitle: 'Encrypted local storage on this device',
                trailing: const Icon(
                  Icons.lock_outline_rounded,
                  color: green,
                  size: 18,
                ),
              ),
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 11),
                child: Divider(height: 1, color: line),
              ),
              _infoRow(
                icon: Icons.palette_outlined,
                title: 'Appearance',
                subtitle: 'Light theme',
                trailing: const Text(
                  'Light',
                  style: TextStyle(
                    color: muted,
                    fontSize: 10,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 18),
        GlassPanel(
          padding: const EdgeInsets.all(16),
          radius: 20,
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                width: 38,
                height: 38,
                decoration: BoxDecoration(
                  color: green.withValues(alpha: 0.10),
                  borderRadius: BorderRadius.circular(13),
                ),
                child: const Icon(
                  Icons.privacy_tip_outlined,
                  color: green,
                  size: 20,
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
                      'Your imported server profiles remain on this device. Nexo does not require an account to manage your connections.',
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
        const SizedBox(height: 22),
        const Center(
          child: Text(
            'NEXO · 2026',
            style: TextStyle(
              color: muted,
              fontSize: 8,
              letterSpacing: 1.3,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
      ],
    );
  }

  Widget _sectionTitle(String title) => Text(
        title,
        style: const TextStyle(
          color: muted,
          fontSize: 9,
          letterSpacing: 1.5,
          fontWeight: FontWeight.w900,
        ),
      );

  Widget _versionBadge(String version) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 7),
        decoration: BoxDecoration(
          color: paleBlue,
          borderRadius: BorderRadius.circular(20),
          border: Border.all(color: blue.withValues(alpha: 0.16)),
        ),
        child: Text(
          'v$version',
          style: const TextStyle(
            color: blue,
            fontSize: 10,
            fontWeight: FontWeight.w900,
          ),
        ),
      );

  Widget _metric(String label, String value, IconData icon, Color color) =>
      Padding(
        padding: const EdgeInsets.symmetric(horizontal: 3),
        child: Column(
          children: [
            Icon(icon, color: color, size: 16),
            const SizedBox(height: 7),
            Text(
              value,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                color: ink,
                fontSize: 10,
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
                letterSpacing: 0.4,
              ),
            ),
          ],
        ),
      );

  Widget _metricDivider() => Container(
        width: 1,
        height: 35,
        color: line,
      );

  Widget _infoRow({
    required IconData icon,
    required String title,
    required String subtitle,
    required Widget trailing,
  }) =>
      Row(
        children: [
          Container(
            width: 37,
            height: 37,
            decoration: BoxDecoration(
              color: paleBlue,
              borderRadius: BorderRadius.circular(12),
            ),
            child: Icon(icon, color: blue, size: 19),
          ),
          const SizedBox(width: 11),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: const TextStyle(
                    color: ink,
                    fontSize: 11,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 3),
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
          ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 150),
            child: trailing,
          ),
        ],
      );
}
