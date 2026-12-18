import 'package:flutter_test/flutter_test.dart';

import '../../lib/services/app_settings_repository.dart';
import '../../lib/services/storage_service.dart';

class _MemorySecureStore implements SecureKeyValueStore {
  final Map<String, String> values = {};

  @override
  Future<String?> read(String key) async => values[key];

  @override
  Future<void> write(String key, String value) async {
    values[key] = value;
  }

  @override
  Future<void> delete(String key) async {
    values.remove(key);
  }
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUp(() {
    // StorageService also checks legacy SharedPreferences during migration
    // and after writes, so initialize its platform-backed store per test.
    // The in-memory secure store keeps tests independent of Android Keystore.
  });

  test('loads safe defaults when no preferences have been saved', () async {
    final store = _MemorySecureStore();
    final repository = AppSettingsRepository(
      storage: StorageService(secureStore: store),
    );

    final snapshot = await repository.load();

    expect(snapshot.dnsMode, isNull);
    expect(snapshot.routingRulesText, isEmpty);
    expect(snapshot.blockedApps, isEmpty);
    expect(snapshot.subscriptionUserAgent, isEmpty);
    expect(snapshot.readFailed, isFalse);
    expect(
      snapshot.vpnOptions.notification.iconResourceName,
      'nexo_vpn_notification',
    );
  });

  test('persists and reloads app preference values', () async {
    final store = _MemorySecureStore();
    final repository = AppSettingsRepository(
      storage: StorageService(secureStore: store),
    );

    await repository.saveDnsMode('custom');
    await repository.saveRoutingRules('domain:example.com');
    await repository.saveBlockedApps(['com.example.app']);
    await repository.saveSubscriptionUserAgent('Nexo-Test/1.0');

    final snapshot = await repository.load();

    expect(snapshot.dnsMode, 'custom');
    expect(snapshot.routingRulesText, 'domain:example.com');
    expect(snapshot.blockedApps, ['com.example.app']);
    expect(snapshot.subscriptionUserAgent, 'Nexo-Test/1.0');
    expect(snapshot.readFailed, isFalse);
  });
}
