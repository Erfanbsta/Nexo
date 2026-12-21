import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../models/server_model.dart';

/// Small storage interface to keep profile persistence testable.
abstract class SecureKeyValueStore {
  Future<String?> read(String key);
  Future<void> write(String key, String value);
  Future<void> delete(String key);
}

class FlutterSecureKeyValueStore implements SecureKeyValueStore {
  // flutter_secure_storage v11 removed the legacy
  // encryptedSharedPreferences option. The default Android configuration
  // uses the current RSA-OAEP/AES-GCM encrypted storage backend.
  FlutterSecureKeyValueStore() : _storage = const FlutterSecureStorage();

  final FlutterSecureStorage _storage;

  @override
  Future<String?> read(String key) => _storage.read(key: key);

  @override
  Future<void> write(String key, String value) =>
      _storage.write(key: key, value: value);

  @override
  Future<void> delete(String key) => _storage.delete(key: key);
}

class StorageService {
  StorageService({SecureKeyValueStore? secureStore})
      : _secureStore = secureStore ?? FlutterSecureKeyValueStore();

  static const String _serversKey = 'nexo_servers';
  static const String _selectedKey = 'nexo_selected_server';
  static const String _backupKey = 'nexo_servers_unreadable_backup';
  static const String _vpnOptionsKey = 'nexo_vpn_engine_options';
  static const String _dnsModeKey = 'nexo_dns_mode';
  static const String _routingRulesKey = 'nexo_routing_rules';
  static const String _blockedAppsKey = 'nexo_blocked_apps';
  static const String _subscriptionUserAgentKey = 'nexo_subscription_user_agent';
  static const String _customDnsKey = 'nexo_custom_dns_settings';

  final SecureKeyValueStore _secureStore;

  /// Reads encrypted storage first and migrates existing SharedPreferences
  /// values only after a secure write can be read back successfully.
  Future<String?> _readAndMigrate(String key) async {
    final secureValue = await _secureStore.read(key);
    if (secureValue != null) return secureValue;

    final prefs = await SharedPreferences.getInstance();
    final legacyValue = prefs.getString(key);
    if (legacyValue == null) return null;

    await _secureStore.write(key, legacyValue);
    final verified = await _secureStore.read(key);
    if (verified != legacyValue) {
      throw StateError('Secure migration verification failed for $key.');
    }

    // Remove plaintext only after the encrypted copy is verified.
    await prefs.remove(key);
    return verified;
  }

  Future<void> _writeSecure(String key, String value) async {
    await _secureStore.write(key, value);
    final verified = await _secureStore.read(key);
    if (verified != value) {
      throw StateError('Secure storage verification failed for $key.');
    }

    // Clean up old plaintext entries from prior app versions after a
    // successful encrypted write. This is safe even when no legacy value exists.
    final prefs = await SharedPreferences.getInstance();
    await prefs.remove(key);
  }

  /// Loads profiles from encrypted storage, migrating legacy local data.
  ///
  /// Unreadable raw profile data is preserved in an encrypted backup before
  /// returning an empty/partial list, so a later save cannot silently destroy it.
  Future<List<ServerModel>> loadServers() async {
    final raw = await _readAndMigrate(_serversKey);
    if (raw == null || raw.isEmpty) return [];

    dynamic decoded;
    try {
      decoded = jsonDecode(raw);
    } catch (_) {
      await _writeSecure(_backupKey, raw);
      debugPrint('Saved configurations were unreadable; encrypted backup kept.');
      return [];
    }

    if (decoded is! List) {
      await _writeSecure(_backupKey, raw);
      debugPrint('Saved configurations had an unexpected format; encrypted backup kept.');
      return [];
    }

    final servers = <ServerModel>[];
    var skipped = 0;

    for (final item in decoded) {
      try {
        servers.add(
          ServerModel.fromJson(Map<String, dynamic>.from(item as Map)),
        );
      } catch (_) {
        skipped++;
      }
    }

    if (skipped > 0) {
      await _writeSecure(_backupKey, raw);
      debugPrint('$skipped saved configuration(s) could not be read; encrypted backup kept.');
    }

    return servers;
  }

  Future<void> saveServers(List<ServerModel> servers) async {
    final raw = jsonEncode(servers.map((server) => server.toJson()).toList());
    await _writeSecure(_serversKey, raw);
  }

  /// Indicates whether an encrypted copy of unreadable profile data is kept.
  Future<bool> hasUnreadableBackup() async =>
      (await _secureStore.read(_backupKey)) != null;

  /// Parses the retained recovery copy without changing the current profile
  /// data or deleting the backup. The caller must ask the user before restore.
  Future<List<ServerModel>> loadUnreadableBackupServers() async {
    final raw = await _secureStore.read(_backupKey);
    if (raw == null || raw.isEmpty) {
      throw StateError('No profile recovery backup is available.');
    }

    final decoded = jsonDecode(raw);
    if (decoded is! List) {
      throw const FormatException('The profile recovery backup is not a list.');
    }

    final recovered = <ServerModel>[];
    for (final item in decoded) {
      try {
        recovered.add(
          ServerModel.fromJson(Map<String, dynamic>.from(item as Map)),
        );
      } catch (_) {
        // Keep the encrypted source untouched and salvage readable profiles.
      }
    }
    if (recovered.isEmpty) {
      throw const FormatException(
        'No readable profiles could be recovered from the backup.',
      );
    }
    return recovered;
  }

  /// Loads non-secret native VPN preferences from encrypted local storage.
  Future<VlessOptions> loadVpnOptions() async {
    final raw = await _readAndMigrate(_vpnOptionsKey);
    if (raw == null || raw.isEmpty) return const VlessOptions(
      notification: NotificationOptions(
        iconResourceType: 'drawable',
        iconResourceName: 'nexo_vpn_notification',
      ),
    );
    try {
      final decoded = jsonDecode(raw);
      if (decoded is! Map) {
        throw const FormatException('Invalid options map');
      }
      final saved = VlessOptions.fromMap(Map<String, Object?>.from(decoded));
      // Keep Nexo's branded Android notification resource regardless of the
      // saved user preferences; the other native options remain configurable.
      return VlessOptions(
        notification: NotificationOptions(
          iconResourceType: 'drawable',
          iconResourceName: 'nexo_vpn_notification',
          buttonLabel: saved.notification.buttonLabel,
          action: saved.notification.action,
        ),
        quickAccess: saved.quickAccess,
        reconnect: saved.reconnect,
        protection: saved.protection,
        diagnostics: saved.diagnostics,
      );
    } catch (_) {
      debugPrint('Saved VPN engine options were invalid; using safe defaults.');
      return const VlessOptions(
        notification: NotificationOptions(
          iconResourceType: 'drawable',
          iconResourceName: 'nexo_vpn_notification',
        ),
      );
    }
  }

  Future<void> saveVpnOptions(VlessOptions options) async {
    options.validate();
    final persisted = VlessOptions(
      notification: NotificationOptions(
        iconResourceType: 'drawable',
        iconResourceName: 'nexo_vpn_notification',
        buttonLabel: options.notification.buttonLabel,
        action: options.notification.action,
      ),
      quickAccess: options.quickAccess,
      reconnect: options.reconnect,
      protection: options.protection,
      diagnostics: options.diagnostics,
    );
    await _writeSecure(_vpnOptionsKey, jsonEncode(persisted.toMap()));
  }

  Future<String?> loadSelectedServer() => _readAndMigrate(_selectedKey);

  Future<String?> loadDnsMode() => _readAndMigrate(_dnsModeKey);

  Future<void> saveDnsMode(String mode) => _writeSecure(_dnsModeKey, mode);

  Future<String?> loadRoutingRules() => _readAndMigrate(_routingRulesKey);

  Future<void> saveRoutingRules(String rules) =>
      _writeSecure(_routingRulesKey, rules);

  Future<List<String>> loadBlockedApps() async {
    final raw = await _readAndMigrate(_blockedAppsKey);
    if (raw == null || raw.isEmpty) return const [];
    try {
      final decoded = jsonDecode(raw);
      if (decoded is! List) return const [];
      return decoded
          .whereType<String>()
          .map((item) => item.trim())
          .where((item) => item.isNotEmpty && item.length <= 255)
          .toSet()
          .toList()
        ..sort();
    } catch (_) {
      debugPrint('Saved split-tunneling app list was invalid; using an empty list.');
      return const [];
    }
  }

  Future<Map<String, String>> loadCustomDnsSettings() async {
    final raw = await _readAndMigrate(_customDnsKey);
    if (raw == null || raw.isEmpty) return const {};
    try {
      final decoded = jsonDecode(raw);
      if (decoded is! Map) return const {};
      return {
        'endpoint': decoded['endpoint'] is String ? decoded['endpoint'] as String : '',
        'bootstrap': decoded['bootstrap'] is String ? decoded['bootstrap'] as String : '',
      };
    } catch (_) {
      debugPrint('Saved custom DNS settings were invalid; using defaults.');
      return const {};
    }
  }

  Future<void> saveCustomDnsSettings(String endpoint, String bootstrap) =>
      _writeSecure(_customDnsKey, jsonEncode({'endpoint': endpoint, 'bootstrap': bootstrap}));

  Future<String?> loadSubscriptionUserAgent() =>
      _readAndMigrate(_subscriptionUserAgentKey);

  Future<void> saveSubscriptionUserAgent(String userAgent) =>
      _writeSecure(_subscriptionUserAgentKey, userAgent);
  Future<void> saveBlockedApps(List<String> packageNames) async {
    final normalized = packageNames
        .map((item) => item.trim())
        .where((item) => item.isNotEmpty && item.length <= 255)
        .toSet()
        .toList()
      ..sort();
    await _writeSecure(_blockedAppsKey, jsonEncode(normalized));
  }

  Future<void> saveSelectedServer(String? id) async {
    if (id == null) {
      await _secureStore.delete(_selectedKey);
      final prefs = await SharedPreferences.getInstance();
      await prefs.remove(_selectedKey);
    } else {
      await _writeSecure(_selectedKey, id);
    }
  }
}
