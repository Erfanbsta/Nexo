import 'package:flutter/foundation.dart';
import '../domain/repositories/app_settings_repository.dart';
import 'storage_service.dart';

/// Reads and writes app-level VPN preferences independently from widget state.
class AppSettingsRepository implements AppSettingsRepositoryContract {
  AppSettingsRepository({StorageService? storage})
      : _storage = storage ?? StorageService();

  final StorageService _storage;

  @override
  Future<AppSettingsSnapshot> load() async {
    var readFailed = false;

    Future<T> readOrDefault<T>(Future<T> future, T fallback, String key) async {
      try {
        return await future;
      } catch (error) {
        readFailed = true;
        debugPrint('Could not load $key; using its default.');
        return fallback;
      }
    }

    final values = await Future.wait<Object?>([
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
      dnsMode: values[0] as String?,
      routingRulesText: values[1] as String? ?? '',
      blockedApps: values[2] as List<String>,
      subscriptionUserAgent: values[3] as String? ?? '',
      customDnsEndpoint: (values[4] as Map<String, String>)['endpoint'] ?? '',
      customDnsBootstrap: (values[4] as Map<String, String>)['bootstrap'] ?? '',
      readFailed: readFailed,
    );
  }

  @override
  Future<void> saveDnsMode(String mode) => _storage.saveDnsMode(mode);

  @override
  Future<void> saveRoutingRules(String rules) =>
      _storage.saveRoutingRules(rules);

  @override
  Future<void> saveBlockedApps(List<String> packageNames) =>
      _storage.saveBlockedApps(packageNames);

  @override
  Future<void> saveCustomDnsSettings(String endpoint, String bootstrap) =>
      _storage.saveCustomDnsSettings(endpoint, bootstrap);

  @override
  Future<void> saveSubscriptionUserAgent(String userAgent) =>
      _storage.saveSubscriptionUserAgent(userAgent);
}

