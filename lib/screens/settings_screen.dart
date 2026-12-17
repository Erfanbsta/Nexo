import 'package:flutter/material.dart';

import '../models/server_model.dart';
import '../services/vpn_service.dart';
import '../widgets/nexo_logo.dart';
import '../widgets/liquid_glass.dart';
import '../theme/app_colors.dart';

const String _appVersion = '2.6.1';

class SettingsScreen extends StatelessWidget {
  final List<ServerModel> servers;
  final VpnPhase phase;

  const SettingsScreen({super.key, required this.servers, required this.phase});

  @override
  Widget build(BuildContext context) => _buildSettings();

  Widget _buildSettings() {
    final connected = phase == VpnPhase.connected;
    final subscriptionCount = servers
        .where((server) => server.subscriptionUrl != null)
        .map((server) => server.subscriptionUrl)
        .toSet()
        .length;
    final connectionLabel = connected
        ? 'Protected'
        : phase == VpnPhase.disconnecting
            ? 'Disconnecting'
            : phase == VpnPhase.connecting
                ? 'Connecting'
            : 'Disconnected';
    final connectionColor = connected ? green : blue;

    return ListView(
      physics: const BouncingScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(21, 23, 21, 30),
      children: [
        _pageIntro(
          'Settings',
          'Manage your connections and app information.',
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
                          'Nexo',
                          style: TextStyle(
                            color: ink,
                            fontSize: 22,
                            fontWeight: FontWeight.w900,
                            letterSpacing: -0.7,
                          ),
                        ),
                        SizedBox(height: 5),
                        Text(
                          'MULTI-PROTOCOL CONNECTION CLIENT',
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
                      _appVersion,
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
                      servers.length.toString(),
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
          _appVersion,
          'Current installed application version',
        ),
        _settingTile(
          Icons.security_rounded,
          'VPN Engine',
          'flutter_vless engine',
          'Android VPN tunnel',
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
          'Light',
          'Current app appearance',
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
            'NEXO · ANDROID CONNECTION CLIENT',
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
