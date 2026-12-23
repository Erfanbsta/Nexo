import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:package_info_plus/package_info_plus.dart';

import '../../models/server_model.dart';
import '../../models/appearance_preferences.dart';
import '../../services/dns_profile_customizer.dart';
import '../../services/routing_profile_customizer.dart';
import '../../services/vpn_service.dart';
import '../../theme/ios_tokens.dart';
import '../../theme/nexo_design.dart';
import '../../widgets/ios_settings.dart';
import '../../widgets/nexo_logo.dart';
import 'about_page.dart';
import 'appearance_page.dart';
import 'dns_page.dart';
import 'routing_page.dart';
import 'split_tunnel_page.dart';
import 'subscriptions_page.dart';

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
  final String customDnsEndpoint;
  final String customDnsBootstrap;
  final Future<void> Function(String, String)? onSaveCustomDns;
  final String routingRulesText;
  final Future<void> Function(String) onSaveRoutingRules;
  final List<String> blockedApps;
  final Future<void> Function(List<String>) onSaveBlockedApps;
  final String subscriptionUserAgent;
  final Future<void> Function(String) onSaveSubscriptionUserAgent;
  final Future<void> Function()? onExportMigrationSnapshot;
  final NexoThemePreference themePreference;
  final bool hapticsEnabled;
  final bool reduceMotion;
  final double textScale;
  final Future<void> Function(NexoThemePreference)? onThemeChanged;
  final Future<void> Function(bool)? onHapticsChanged;
  final Future<void> Function(bool)? onReduceMotionChanged;
  final Future<void> Function(double)? onTextScaleChanged;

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
    this.customDnsEndpoint = '',
    this.customDnsBootstrap = '',
    this.onSaveCustomDns,
    required this.routingRulesText,
    required this.onSaveRoutingRules,
    required this.blockedApps,
    required this.onSaveBlockedApps,
    required this.subscriptionUserAgent,
    required this.onSaveSubscriptionUserAgent,
    this.onExportMigrationSnapshot,
    this.themePreference = NexoThemePreference.system,
    this.hapticsEnabled = true,
    this.reduceMotion = false,
    this.textScale = 1,
    this.onThemeChanged,
    this.onHapticsChanged,
    this.onReduceMotionChanged,
    this.onTextScaleChanged,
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
  String _appVersion = '—';
  bool _savingOptions = false;

  bool get _canEditNetwork => widget.phase == VpnPhase.disconnected;

  @override
  void initState() {
    super.initState();
    _coreVersionFuture = widget.loadCoreVersion();
    _autoReconnect = widget.vpnOptions.reconnect.enabled;
    _quickTileEnabled = widget.vpnOptions.quickAccess.enabled;
    _diagnosticsEnabled = widget.vpnOptions.diagnostics.enabled;
    _recordBalancerSelections =
        widget.vpnOptions.diagnostics.recordBalancerSelections;
    _loadAppVersion();
  }

  @override
  void didUpdateWidget(covariant SettingsScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.vpnOptions != widget.vpnOptions) {
      _autoReconnect = widget.vpnOptions.reconnect.enabled;
      _quickTileEnabled = widget.vpnOptions.quickAccess.enabled;
      _diagnosticsEnabled = widget.vpnOptions.diagnostics.enabled;
      _recordBalancerSelections =
          widget.vpnOptions.diagnostics.recordBalancerSelections;
    }
  }

  Future<void> _loadAppVersion() async {
    try {
      final info = await PackageInfo.fromPlatform();
      if (!mounted) return;
      setState(() => _appVersion = info.version.isEmpty ? '—' : info.version);
    } catch (_) {
      if (mounted) setState(() => _appVersion = '—');
    }
  }

  void _showMessage(String message) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(message)),
    );
  }

  Future<void> _saveOptions({
    bool? autoReconnect,
    bool? quickTileEnabled,
    bool? diagnosticsEnabled,
    bool? recordBalancerSelections,
  }) async {
    if (_savingOptions) return;
    if (!_canEditNetwork) {
      _showMessage('Disconnect the VPN to change these settings.');
      return;
    }

    final previousAutoReconnect = _autoReconnect;
    final previousQuickTile = _quickTileEnabled;
    final previousDiagnostics = _diagnosticsEnabled;
    final previousBalancerSelections = _recordBalancerSelections;

    setState(() {
      if (autoReconnect != null) _autoReconnect = autoReconnect;
      if (quickTileEnabled != null) _quickTileEnabled = quickTileEnabled;
      if (diagnosticsEnabled != null) {
        _diagnosticsEnabled = diagnosticsEnabled;
        if (!diagnosticsEnabled) _recordBalancerSelections = false;
      }
      if (recordBalancerSelections != null) {
        _recordBalancerSelections = recordBalancerSelections;
      }
      _savingOptions = true;
    });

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
    } catch (error) {
      if (!mounted) return;
      setState(() {
        _autoReconnect = previousAutoReconnect;
        _quickTileEnabled = previousQuickTile;
        _diagnosticsEnabled = previousDiagnostics;
        _recordBalancerSelections = previousBalancerSelections;
      });
      _showMessage('Could not save VPN settings: $error');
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
      _showMessage(message);
    } catch (error) {
      if (mounted) _showMessage('Could not add Quick Settings tile: $error');
    }
  }

  Future<void> _openAbout() => Navigator.of(context).push<void>(
        CupertinoPageRoute<void>(
          builder: (_) => AboutPage(
            appVersion: _appVersion,
            coreVersion: _coreVersionFuture,
          ),
        ),
      );

  Future<void> _openDns() async {
    if (!_canEditNetwork) return;
    await Navigator.of(context).push<NexoDnsMode>(
      CupertinoPageRoute<NexoDnsMode>(
        builder: (_) => DnsPage(
          selectedMode: widget.dnsMode,
          onSave: widget.onSaveDnsMode,
          initialCustomEndpoint: widget.customDnsEndpoint,
          initialCustomBootstrap: widget.customDnsBootstrap,
          onSaveCustomDns: widget.onSaveCustomDns,
        ),
      ),
    );
  }

  Future<void> _openSplitTunnel() async {
    if (!_canEditNetwork) return;
    await Navigator.of(context).push<void>(
      CupertinoPageRoute<void>(
        builder: (_) => SplitTunnelPage(
          selectedPackages: widget.blockedApps,
          onSave: widget.onSaveBlockedApps,
          enabled: _canEditNetwork,
        ),
      ),
    );
  }

  Future<void> _openRouting() async {
    if (!_canEditNetwork) return;
    await Navigator.of(context).push<void>(
      CupertinoPageRoute<void>(
        builder: (_) => RoutingPage(
          initialText: widget.routingRulesText,
          onSave: widget.onSaveRoutingRules,
          enabled: _canEditNetwork,
        ),
      ),
    );
  }

  Future<void> _openAppearance() => Navigator.of(context).push<void>(
        CupertinoPageRoute<void>(
          builder: (_) => AppearancePage(
            themePreference: widget.themePreference,
            hapticsEnabled: widget.hapticsEnabled,
            reduceMotion: widget.reduceMotion,
            textScale: widget.textScale,
            onThemeChanged: widget.onThemeChanged ?? (_) async {},
            onHapticsChanged: widget.onHapticsChanged ?? (_) async {},
            onReduceMotionChanged: widget.onReduceMotionChanged ?? (_) async {},
            onTextScaleChanged: widget.onTextScaleChanged ?? (_) async {},
          ),
        ),
      );

  Future<void> _openSubscriptions() => Navigator.of(context).push<void>(
        CupertinoPageRoute<void>(
          builder: (_) => SubscriptionsPage(
            initialUserAgent: widget.subscriptionUserAgent,
            onSave: widget.onSaveSubscriptionUserAgent,
          ),
        ),
      );

  Future<void> _exportMigrationSnapshot() async {
    final export = widget.onExportMigrationSnapshot;
    if (export == null) return;
    final confirmed = await showCupertinoDialog<bool>(
      context: context,
      builder: (dialogContext) => CupertinoAlertDialog(
        title: const Text('Export migration snapshot?'),
        content: const Text(
          'The JSON file contains saved server links, credentials, subscription URLs, DNS/routing rules, split-tunnel choices and app preferences. '
          'Anyone with the file may be able to use those connections. Save it somewhere secure, '
          'transfer it only to your own Native Nexo installation, and delete the file after migration. '
          'Your existing Flutter profiles will not be changed.',
        ),
        actions: [
          CupertinoDialogAction(
            onPressed: () => Navigator.of(dialogContext).pop(false),
            child: const Text('Cancel'),
          ),
          CupertinoDialogAction(
            isDefaultAction: true,
            onPressed: () => Navigator.of(dialogContext).pop(true),
            child: const Text('Export JSON'),
          ),
        ],
      ),
    );
    if (!mounted || confirmed != true) return;
    try {
      await export();
    } catch (_) {
      if (mounted) {
        _showMessage('Could not export the migration snapshot. Check saved profiles and recovery data.');
      }
    }
  }

  Widget _section(IosSection section) => SliverPadding(
        padding: const EdgeInsets.symmetric(horizontal: 16),
        sliver: SliverToBoxAdapter(child: section),
      );

  int get _routingRuleCount {
    try {
      return NexoRoutingRule.parseText(widget.routingRulesText).length;
    } catch (_) {
      return 0;
    }
  }

  @override
  Widget build(BuildContext context) {
    final canEdit = _canEditNetwork;
    final supportsQuickTile = widget.capabilities.quickAccessSurfaces
        .contains(QuickAccessSurface.quickTile);

    return IosPage(
      title: 'Settings',
      slivers: [
        _section(
          IosSection(
            children: [
              IosTile(
                leading: const NexoLogo(size: 44),
                title: 'Nexo',
                subtitle: 'Version $_appVersion',
                showChevron: true,
                onTap: _openAbout,
              ),
            ],
          ),
        ),
        _section(
          IosSection(
            header: 'Appearance',
            children: [
              IosTile(
                icon: CupertinoIcons.paintbrush,
                iconColor: context.nexoColors.accent,
                title: 'Appearance & accessibility',
                value: switch (widget.themePreference) {
                  NexoThemePreference.system => 'System',
                  NexoThemePreference.light => 'Light',
                  NexoThemePreference.dark => 'Dark',
                },
                onTap: _openAppearance,
              ),
            ],
          ),
        ),
        if (widget.onExportMigrationSnapshot != null)
          _section(
            IosSection(
              header: 'Data & migration',
              footer: 'Export profiles, per-profile subscription metadata, global VPN settings and appearance preferences for Native migration.',
              children: [
                IosTile(
                  icon: CupertinoIcons.archivebox,
                  iconColor: context.nexoColors.warning,
                  title: 'Export migration snapshot',
                  subtitle: 'Save profiles and supported app settings to a JSON migration file.',
                  onTap: _exportMigrationSnapshot,
                ),
              ],
            ),
          ),
        _section(
          IosSection(
            header: 'Connection',
            footer: 'Automatic reconnect restores the tunnel after an unexpected runtime or network interruption.',
            children: [
              IosSwitchTile(
                icon: CupertinoIcons.arrow_2_circlepath,
                iconColor: context.nexoColors.success,
                title: 'Automatic reconnect',
                subtitle: 'Reconnect after an unexpected interruption.',
                value: _autoReconnect,
                enabled: canEdit && !_savingOptions,
                onChanged: (value) => _saveOptions(autoReconnect: value),
              ),
              IosSwitchTile(
                icon: CupertinoIcons.square_grid_2x2,
                iconColor: context.nexoColors.accent,
                title: 'Quick Settings tile',
                subtitle: supportsQuickTile
                    ? 'Control Nexo from Android Quick Settings.'
                    : 'Not supported by the installed native backend.',
                value: _quickTileEnabled,
                enabled: canEdit && !_savingOptions && supportsQuickTile,
                onChanged: (value) => _saveOptions(quickTileEnabled: value),
              ),
              if (widget.capabilities.requestAddQuickTile)
                IosTile(
                  icon: CupertinoIcons.add_circled,
                  iconColor: context.nexoColors.accent,
                  title: 'Add to Quick Settings',
                  titleColor: context.nexoColors.accent,
                  trailing: Text(
                    'Add',
                    style: TextStyle(color: context.nexoColors.accent, fontSize: 15),
                  ),
                  showChevron: false,
                  onTap: _quickTileEnabled ? _addQuickTile : null,
                  enabled: _quickTileEnabled,
                ),
              IosTile(
                icon: CupertinoIcons.shield,
                iconColor: context.nexoColors.success,
                title: 'Traffic protection',
                subtitle: widget.capabilities.killSwitch
                    ? 'Capability reported by the native VPN backend; not a live tunnel status.'
                    : 'Not reported by the native backend.',
                showChevron: false,
                trailing: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Flexible(
                      child: Text(
                        widget.capabilities.killSwitch ? 'Supported' : 'Unavailable',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          color: widget.capabilities.killSwitch ? context.nexoColors.success : context.iosSecondary,
                          fontSize: 13,
                        ),
                      ),
                    ),
                    const SizedBox(width: 5),
                    Icon(
                      widget.capabilities.killSwitch
                          ? CupertinoIcons.checkmark_circle_fill
                          : CupertinoIcons.info_circle,
                      color: widget.capabilities.killSwitch ? context.nexoColors.success : context.iosSecondary,
                      size: 17,
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
        _section(
          IosSection(
            header: 'Network',
            footer: canEdit
                ? 'DNS, split tunnelling and routing changes apply to new VPN sessions.'
                : 'Disconnect the VPN to change these settings.',
            children: [
              IosTile(
                icon: CupertinoIcons.globe,
                iconColor: context.nexoColors.accent,
                title: 'DNS',
                value: widget.dnsMode.label,
                onTap: canEdit ? _openDns : null,
                enabled: canEdit,
              ),
              IosTile(
                icon: CupertinoIcons.square_stack_3d_up,
                iconColor: context.nexoColors.success,
                title: 'Split tunnelling',
                value: '${widget.blockedApps.length} apps',
                onTap: canEdit ? _openSplitTunnel : null,
                enabled: canEdit,
              ),
              IosTile(
                icon: CupertinoIcons.arrow_branch,
                iconColor: context.nexoColors.warning,
                title: 'Routing rules',
                value: '$_routingRuleCount rules',
                onTap: canEdit ? _openRouting : null,
                enabled: canEdit,
              ),
              IosTile(
                icon: CupertinoIcons.link,
                iconColor: iosPurple,
                title: 'Subscriptions',
                value: widget.subscriptionUserAgent.trim().isEmpty ? 'Default' : 'Custom UA',
                onTap: _openSubscriptions,
              ),
            ],
          ),
        ),
        _section(
          IosSection(
            header: 'Diagnostics',
            footer: 'Diagnostics are bounded and privacy-filtered. Raw profiles and credentials are never recorded.',
            children: [
              IosSwitchTile(
                icon: CupertinoIcons.lock_shield,
                iconColor: context.iosSecondary,
                title: 'Private diagnostics',
                subtitle: 'Keep limited runtime diagnostics on this device.',
                value: _diagnosticsEnabled,
                enabled: canEdit && !_savingOptions,
                onChanged: (value) => _saveOptions(diagnosticsEnabled: value),
              ),
              if (widget.capabilities.balancerSelections)
                IosSwitchTile(
                  icon: CupertinoIcons.list_bullet,
                  iconColor: context.iosSecondary,
                  title: 'Record balancer selections',
                  subtitle: 'Session-local group and node selections.',
                  value: _recordBalancerSelections,
                  enabled: canEdit && !_savingOptions && _diagnosticsEnabled,
                  onChanged: (value) =>
                      _saveOptions(recordBalancerSelections: value),
                ),
            ],
          ),
        ),
        SliverToBoxAdapter(
          child: Padding(
            padding: EdgeInsets.only(top: 2),
            child: Center(
              child: Text(
                'Nexo',
                style: TextStyle(
                  color: context.iosSecondary,
                  fontSize: 12,
                  letterSpacing: .3,
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}
