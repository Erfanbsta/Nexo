import 'package:flutter/material.dart';

import '../models/server_model.dart';
import '../services/vpn_service.dart';
import '../widgets/nexo_logo.dart';
import '../widgets/liquid_glass.dart';
import '../theme/app_colors.dart';

const String _appVersion = '2.7.0';
const String _expectedCoreVersion = '26.11.9';

class SettingsScreen extends StatefulWidget {
  final List<ServerModel> servers;
  final VpnPhase phase;
  final Future<String> Function() loadCoreVersion;

  const SettingsScreen({
    super.key,
    required this.servers,
    required this.phase,
    required this.loadCoreVersion,
  });

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  late final Future<String> _coreVersionFuture;

  @override
  void initState() {
    super.initState();
    _coreVersionFuture = widget.loadCoreVersion();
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
                    return Column(
                      crossAxisAlignment: CrossAxisAlignment.end,
                      children: [
                        Text(
                          actual,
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
                trailing: const Text(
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
          trailing,
        ],
      );
}
