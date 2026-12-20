import 'dart:typed_data';

import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:installed_apps/installed_apps.dart';

import '../../theme/ios_tokens.dart';
import '../../widgets/ios_settings.dart';

class InstalledAppItem {
  const InstalledAppItem({
    required this.name,
    required this.packageName,
    required this.isSystemApp,
  });

  final String name;
  final String packageName;
  final bool isSystemApp;
}

class SplitTunnelPage extends StatefulWidget {
  const SplitTunnelPage({
    super.key,
    required this.selectedPackages,
    required this.onSave,
    required this.enabled,
    this.loadApps,
    this.loadIcon,
  });

  final List<String> selectedPackages;
  final Future<void> Function(List<String>) onSave;
  final bool enabled;
  final Future<List<InstalledAppItem>> Function()? loadApps;
  final Future<Uint8List?> Function(String packageName)? loadIcon;

  @override
  State<SplitTunnelPage> createState() => _SplitTunnelPageState();
}

class _SplitTunnelPageState extends State<SplitTunnelPage> {
  List<InstalledAppItem>? _apps;
  Object? _loadError;
  bool _loading = true;
  late Set<String> _selected;
  final Map<String, Future<Uint8List?>> _iconCache = {};
  String _query = '';
  bool _showSystemApps = false;
  final Set<String> _savingPackages = {};

  @override
  void initState() {
    super.initState();
    _selected = Set<String>.of(widget.selectedPackages);
    _loadApps();
  }

  Future<void> _loadApps() async {
    try {
      final List<InstalledAppItem> apps;
      if (widget.loadApps != null) {
        apps = await widget.loadApps!();
      } else {
        final installed = await InstalledApps.getInstalledApps(
          excludeSystemApps: false,
          excludeNonLaunchableApps: true,
          withIcon: false,
          detectPlatformType: false,
        );
        apps = installed
            .where((app) => app.packageName != 'com.nexo.nexo_vpn')
            .map((app) => InstalledAppItem(
                  name: app.name,
                  packageName: app.packageName,
                  isSystemApp: app.isSystemApp,
                ))
            .toList();
      }
      if (!mounted) return;
      setState(() {
        _apps = apps;
        _loading = false;
      });
    } catch (error) {
      if (!mounted) return;
      setState(() {
        _loadError = error;
        _loading = false;
      });
    }
  }

  Future<Uint8List?> _loadIcon(String packageName) async {
    if (widget.loadIcon != null) return widget.loadIcon!(packageName);
    final info = await InstalledApps.getAppInfo(packageName, withIcon: true);
    return info?.icon;
  }

  Future<Uint8List?> _iconFor(String packageName) =>
      _iconCache.putIfAbsent(packageName, () => _loadIcon(packageName));

  static List<InstalledAppItem> filterApps(
    List<InstalledAppItem> apps, {
    required String query,
    required bool showSystemApps,
    required Set<String> selected,
  }) {
    final normalized = query.trim().toLowerCase();
    final filtered = apps.where((app) {
      if (!showSystemApps && app.isSystemApp) return false;
      if (normalized.isEmpty) return true;
      return app.name.toLowerCase().contains(normalized) ||
          app.packageName.toLowerCase().contains(normalized);
    }).toList();
    filtered.sort((a, b) {
      final selectedOrder = (selected.contains(b.packageName) ? 1 : 0)
          .compareTo(selected.contains(a.packageName) ? 1 : 0);
      return selectedOrder != 0
          ? selectedOrder
          : a.name.toLowerCase().compareTo(b.name.toLowerCase());
    });
    return filtered;
  }

  Future<void> _toggleApp(InstalledAppItem app, bool value) async {
    if (!widget.enabled || _savingPackages.contains(app.packageName)) return;
    final previous = Set<String>.of(_selected);
    setState(() {
      if (value) {
        _selected.add(app.packageName);
      } else {
        _selected.remove(app.packageName);
      }
      _savingPackages.add(app.packageName);
    });
    try {
      final packages = _selected.toList()..sort();
      await widget.onSave(packages);
    } catch (error) {
      if (!mounted) return;
      setState(() => _selected = previous);
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not save app exclusions: $error')),
      );
    } finally {
      if (mounted) setState(() => _savingPackages.remove(app.packageName));
    }
  }

  Widget _appIcon(String packageName) {
    return FutureBuilder<Uint8List?>(
      future: _iconFor(packageName),
      builder: (context, snapshot) {
        final bytes = snapshot.data;
        if (bytes == null || bytes.isEmpty) {
          return Container(
            width: 36,
            height: 36,
            decoration: BoxDecoration(
              color: context.iosBackground,
              borderRadius: BorderRadius.circular(9),
            ),
            child: Icon(CupertinoIcons.app, color: context.iosSecondary, size: 20),
          );
        }
        return ClipRRect(
          borderRadius: BorderRadius.circular(9),
          child: Image.memory(
            bytes,
            width: 36,
            height: 36,
            fit: BoxFit.cover,
            errorBuilder: (_, __, ___) => SizedBox(
              width: 36,
              height: 36,
              child: Icon(CupertinoIcons.app, color: context.iosSecondary, size: 20),
            ),
          ),
        );
      },
    );
  }

  @override
  Widget build(BuildContext context) {
    return IosPage(
      title: 'Split tunnelling',
      showBackButton: true,
      actions: [
        Padding(
          padding: const EdgeInsets.only(right: 16),
          child: Center(
            child: Text(
              '${_selected.length} apps',
              style: TextStyle(color: context.iosSecondary, fontSize: 13),
            ),
          ),
        ),
      ],
      slivers: [
        SliverPadding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 14),
          sliver: SliverToBoxAdapter(
            child: CupertinoSearchTextField(
              placeholder: 'Search apps',
              onChanged: (value) => setState(() => _query = value),
            ),
          ),
        ),
        SliverPadding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              children: [
                IosSwitchTile(
                  title: 'Show system apps',
                  subtitle: 'Include preinstalled apps such as Chrome and YouTube.',
                  value: _showSystemApps,
                  onChanged: (value) => setState(() => _showSystemApps = value),
                ),
              ],
            ),
          ),
        ),
        if (_loading)
          const SliverFillRemaining(
            hasScrollBody: false,
            child: Center(child: CupertinoActivityIndicator(radius: 14)),
          )
        else if (_loadError != null)
          SliverFillRemaining(
            hasScrollBody: false,
            child: Center(
              child: Padding(
                padding: const EdgeInsets.all(32),
                child: Text(
                  'Could not load installed apps: $_loadError',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: context.iosSecondary, fontSize: 13),
                ),
              ),
            ),
          )
        else
          Builder(
            builder: (context) {
              final apps = filterApps(
                _apps ?? const [],
                query: _query,
                showSystemApps: _showSystemApps,
                selected: _selected,
              );
              if (apps.isEmpty) {
                return SliverFillRemaining(
                  hasScrollBody: false,
                  child: Center(
                    child: Text(
                      'No matching apps found.',
                      style: TextStyle(color: context.iosSecondary, fontSize: 14),
                    ),
                  ),
                );
              }
              return SliverPadding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                sliver: SliverList.builder(
                  itemCount: apps.length,
                  itemBuilder: (context, index) {
                    final app = apps[index];
                    return Container(
                      decoration: BoxDecoration(
                        color: context.iosGroup,
                        borderRadius: BorderRadius.vertical(
                          top: index == 0 ? const Radius.circular(12) : Radius.zero,
                          bottom: index == apps.length - 1
                              ? const Radius.circular(12)
                              : Radius.zero,
                        ),
                      ),
                      child: Column(
                        children: [
                          IosSwitchTile(
                            leading: _appIcon(app.packageName),
                            title: app.name,
                            subtitle: app.packageName,
                            value: _selected.contains(app.packageName),
                            enabled: widget.enabled &&
                                !_savingPackages.contains(app.packageName),
                            onChanged: (value) => _toggleApp(app, value),
                          ),
                          if (index != apps.length - 1)
                            Padding(
                              padding: EdgeInsets.only(left: 64),
                              child: Divider(
                                height: .5,
                                thickness: .5,
                                color: context.iosSeparator,
                              ),
                            ),
                        ],
                      ),
                    );
                  },
                ),
              );
            },
          ),
        if (!widget.enabled)
          SliverToBoxAdapter(
            child: Padding(
              padding: EdgeInsets.fromLTRB(32, 14, 32, 0),
              child: Text(
                'Disconnect the VPN to change split-tunnelling apps.',
                style: TextStyle(color: context.iosSecondary, fontSize: 13),
              ),
            ),
          ),
      ],
    );
  }
}
