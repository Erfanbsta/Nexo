import 'package:flutter/material.dart';

import '../models/server_model.dart';
import '../widgets/server_card.dart';
import '../widgets/liquid_glass.dart';
import '../theme/app_colors.dart';

class ConfigurationsScreen extends StatefulWidget {
  final List<ServerModel> servers;
  final String? selectedServerId;
  final bool loading;
  final bool refreshingSubscriptions;
  final VoidCallback onRefreshSubscriptions;
  final VoidCallback onAddServer;
  final ValueChanged<ServerModel> onSelectServer;
  final ValueChanged<ServerModel> onDeleteServer;
  final ValueChanged<ServerModel> onRenameServer;
  final ValueChanged<ServerModel> onDuplicateServer;
  final ValueChanged<ServerModel> onMoveServerToGroup;

  const ConfigurationsScreen({
    super.key,
    required this.servers,
    required this.selectedServerId,
    required this.loading,
    required this.refreshingSubscriptions,
    required this.onRefreshSubscriptions,
    required this.onAddServer,
    required this.onSelectServer,
    required this.onDeleteServer,
    required this.onRenameServer,
    required this.onDuplicateServer,
    required this.onMoveServerToGroup,
  });

  @override
  State<ConfigurationsScreen> createState() => _ConfigurationsScreenState();
}

class _ConfigurationsScreenState extends State<ConfigurationsScreen> {
  final TextEditingController _searchController = TextEditingController();
  String _selectedGroupFilter = 'All';

  @override
  void didUpdateWidget(covariant ConfigurationsScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (_selectedGroupFilter != 'All' &&
        _selectedGroupFilter != 'Ungrouped' &&
        !widget.servers.any((server) => server.groupName == _selectedGroupFilter)) {
      _selectedGroupFilter = 'All';
    }
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => _buildServers();

  Widget _buildServers() {
    if (widget.loading) {
      return const Center(
        child: CircularProgressIndicator(color: blue),
      );
    }

    final query = _searchController.text.trim().toLowerCase();
    final groupNames = widget.servers
        .map((server) => server.groupName)
        .whereType<String>()
        .where((name) => name.trim().isNotEmpty)
        .toSet()
        .toList()
      ..sort((a, b) => a.toLowerCase().compareTo(b.toLowerCase()));
    final subscriptionCount = widget.servers
        .map((server) => server.subscriptionUrl)
        .whereType<String>()
        .toSet()
        .length;
    final visibleServers = widget.servers.where((server) {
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
            controller: _searchController,
            onChanged: (_) => setState(() {}),
            style: const TextStyle(color: ink, fontSize: 12),
            decoration: InputDecoration(
              hintText: 'Search name, protocol, group or host',
              hintStyle: const TextStyle(color: muted, fontSize: 11),
              prefixIcon: const Icon(Icons.search_rounded, color: blue),
              suffixIcon: _searchController.text.isEmpty
                  ? null
                  : IconButton(
                      tooltip: 'Clear search',
                      onPressed: () {
                        _searchController.clear();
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
                  ? widget.servers.length
                  : group == 'Ungrouped'
                      ? widget.servers.where((server) => server.groupName == null || server.groupName!.isEmpty).length
                      : widget.servers.where((server) => server.groupName == group).length;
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

        if (widget.servers.any((server) => server.subscriptionUrl != null)) ...[
          GlassPanel(
            padding: const EdgeInsets.all(6),
            radius: 18,
            blur: 20,
            child: SizedBox(
              width: double.infinity,
              height: 43,
              child: OutlinedButton.icon(
                onPressed:
                    widget.refreshingSubscriptions ? null : widget.onRefreshSubscriptions,
                icon: widget.refreshingSubscriptions
                    ? const SizedBox(
                        width: 15,
                        height: 15,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.sync_rounded, size: 17),
                label: Text(
                  widget.refreshingSubscriptions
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
                      '${widget.servers.length} configurations',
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
              '${visibleServers.length} / ${widget.servers.length} TOTAL',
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

        if (widget.servers.isEmpty)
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
                    _searchController.clear();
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
              final selected = server.id == widget.selectedServerId;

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
                    onTap: () => widget.onSelectServer(server),
                    onDelete: () => widget.onDeleteServer(server),
                    onRename: () => widget.onRenameServer(server),
                    onDuplicate: () => widget.onDuplicateServer(server),
                    onGroup: () => widget.onMoveServerToGroup(server),
                  ),
                ),
              );
            },
          ),

        const SizedBox(height: 10),

        SizedBox(
          height: 53,
          child: OutlinedButton.icon(
            onPressed: widget.onAddServer,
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
            onPressed: widget.onAddServer,
            icon: const Icon(Icons.add_rounded),
            label: const Text('Import server'),
          ),
        ],
      ),
    );
  }

  // Scanner screen

  // Settings screen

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
}
