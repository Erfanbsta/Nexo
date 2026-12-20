import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../lib/domain/repositories/app_settings_repository.dart';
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
    SharedPreferences.setMockInitialValues({});
  });

  test('loads safe defaults when no preferences have been saved', () async {
    final store = _MemorySecureStore();
    final repository = AppSettingsRepository(
      storage: StorageService(secureStore: store),
    );
    expect(repository, isA<AppSettingsRepositoryContract>());

    final snapshot = await repository.load();

    expect(snapshot.dnsMode, isNull);
    expect(snapshot.routingRulesText, isEmpty);
    expect(snapshot.blockedApps, isEmpty);
    expect(snapshot.subscriptionUserAgent, isEmpty);
    expect(snapshot.customDnsEndpoint, isEmpty);
    expect(snapshot.customDnsBootstrap, isEmpty);
    expect(snapshot.readFailed, isFalse);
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
    await repository.saveCustomDnsSettings('https://dns.example/dns-query', '9.9.9.9');

    final snapshot = await repository.load();

    expect(snapshot.dnsMode, 'custom');
    expect(snapshot.routingRulesText, 'domain:example.com');
    expect(snapshot.blockedApps, ['com.example.app']);
    expect(snapshot.subscriptionUserAgent, 'Nexo-Test/1.0');
    expect(snapshot.customDnsEndpoint, 'https://dns.example/dns-query');
    expect(snapshot.customDnsBootstrap, '9.9.9.9');
    expect(snapshot.readFailed, isFalse);
  });
}
