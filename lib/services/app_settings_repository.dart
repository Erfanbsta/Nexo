import 'package:flutter/foundation.dart';
import 'package:flutter_vless/flutter_vless.dart';

import 'storage_service.dart';

/// Reads and writes app-level VPN preferences independently from widget state.
class AppSettingsRepository {
  AppSettingsRepository({StorageService? storage})
      : _storage = storage ?? StorageService();

  final StorageService _storage;

  Future<AppSettingsSnapshot> load() async {
    var readFailed = false;

    Future<T> readOrDefault<T>(Future<T> future, T fallback, String key) async {
      try {
        return await future;
      } catch (error) {
        readFailed = true;
        debugPrint('Could not load $key; using its default: $error');
        return fallback;
      }
    }

    const defaultOptions = VlessOptions(
      notification: NotificationOptions(
        iconResourceType: 'drawable',
        iconResourceName: 'nexo_vpn_notification',
      ),
    );

    final values = await Future.wait<Object?>([
      readOrDefault(_storage.loadVpnOptions(), defaultOptions, 'VPN options'),
      readOrDefault<String?>(_storage.loadDnsMode(), null, 'DNS mode'),
      readOrDefault<String?>(_storage.loadRoutingRules(), null, 'routing rules'),
      readOrDefault<List<String>>(
        _storage.loadBlockedApps(),
        const [],
        'split-tunnelling apps',
      ),
      readOrDefault<String?>(
        _storage.loadSubscriptionUserAgent(),
        null,
        'subscription User-Agent',
      ),
      readOrDefault<Map<String, String>>(
        _storage.loadCustomDnsSettings(),
        const {},
        'custom DNS settings',
      ),
    ]);

    return AppSettingsSnapshot(
      vpnOptions: values[0] as VlessOptions,
      dnsMode: values[1] as String?,
      routingRulesText: values[2] as String? ?? '',
      blockedApps: values[3] as List<String>,
      subscriptionUserAgent: values[4] as String? ?? '',
      customDnsEndpoint: (values[5] as Map<String, String>)['endpoint'] ?? '',
      customDnsBootstrap: (values[5] as Map<String, String>)['bootstrap'] ?? '',
      readFailed: readFailed,
    );
  }

  Future<void> saveVpnOptions(VlessOptions options) =>
      _storage.saveVpnOptions(options);

  Future<void> saveDnsMode(String mode) => _storage.saveDnsMode(mode);

  Future<void> saveRoutingRules(String rules) =>
      _storage.saveRoutingRules(rules);

  Future<void> saveBlockedApps(List<String> packageNames) =>
      _storage.saveBlockedApps(packageNames);

  Future<void> saveCustomDnsSettings(String endpoint, String bootstrap) =>
      _storage.saveCustomDnsSettings(endpoint, bootstrap);

  Future<void> saveSubscriptionUserAgent(String userAgent) =>
      _storage.saveSubscriptionUserAgent(userAgent);
}

class AppSettingsSnapshot {
  const AppSettingsSnapshot({
    required this.vpnOptions,
    required this.dnsMode,
    required this.routingRulesText,
    required this.blockedApps,
    required this.subscriptionUserAgent,
    this.customDnsEndpoint = '',
    this.customDnsBootstrap = '',
    required this.readFailed,
  });

  final VlessOptions vpnOptions;
  final String? dnsMode;
  final String routingRulesText;
  final List<String> blockedApps;
  final String subscriptionUserAgent;
  final String customDnsEndpoint;
  final String customDnsBootstrap;
  final bool readFailed;
}
