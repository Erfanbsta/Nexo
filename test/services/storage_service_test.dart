import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:nexo_vpn/models/server_model.dart';
import 'package:nexo_vpn/services/storage_service.dart';

class FakeSecureStore implements SecureKeyValueStore {
  final Map<String, String> values = {};
  String? mismatchReadKey;
  String? failNextWriteKey;

  @override
  Future<String?> read(String key) async =>
      key == mismatchReadKey && values.containsKey(key)
          ? 'mismatched-value'
          : values[key];

  @override
  Future<void> write(String key, String value) async {
    if (failNextWriteKey == key) {
      failNextWriteKey = null;
      throw StateError('Simulated secure-storage write failure.');
    }
    values[key] = value;
  }

  @override
  Future<void> delete(String key) async {
    values.remove(key);
  }
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  late StorageService storage;
  late FakeSecureStore secureStore;

  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    secureStore = FakeSecureStore();
    storage = StorageService(secureStore: secureStore);
  });

  group('StorageService encrypted persistence', () {
    test('round-trips excluded app package names in encrypted storage', () async {
      await storage.saveBlockedApps([
        'com.example.video',
        'com.example.chat',
        'com.example.video',
      ]);

      expect(
        await storage.loadBlockedApps(),
        ['com.example.chat', 'com.example.video'],
      );
      expect(secureStore.values['nexo_blocked_apps'], isNotNull);
    });

    test('round-trips subscription User-Agent in encrypted storage', () async {
      await storage.saveSubscriptionUserAgent('NekoBox/1.4.2');
      expect(await storage.loadSubscriptionUserAgent(), 'NekoBox/1.4.2');
      expect(secureStore.values['nexo_subscription_user_agent'], 'NekoBox/1.4.2');
    });
    test('round-trips custom DNS settings through encrypted storage', () async {
      await storage.saveCustomDnsSettings('https://dns.example/dns-query', '1.1.1.1');
      expect(await storage.loadCustomDnsSettings(), {
        'endpoint': 'https://dns.example/dns-query',
        'bootstrap': '1.1.1.1',
      });
      expect(secureStore.values['nexo_custom_dns_settings'], isNotNull);
    });

    test('returns an empty list when no configurations are saved', () async {
      expect(await storage.loadServers(), isEmpty);
    });

    test('round-trips server profiles and selected server through secure store', () async {
      final server = ServerModel.fromUri(
        'vless://example',
        id: 'server-1',
        name: 'Main server',
        protocol: 'VLESS',
        subscriptionUrl: 'https://example.com/sub',
        groupName: 'Favorites',
      );

      await storage.saveServers([server]);
      await storage.saveSelectedServer(server.id);

      final restored = await storage.loadServers();
      expect(restored, hasLength(1));
      expect(restored.single.id, server.id);
      expect(restored.single.name, 'Main server');
      expect(restored.single.subscriptionUrl, 'https://example.com/sub');
      expect(restored.single.groupName, 'Favorites');
      expect(await storage.loadSelectedServer(), server.id);
      expect(secureStore.values.containsKey('nexo_servers'), isTrue);
      expect(secureStore.values.containsKey('nexo_selected_server'), isTrue);

      final prefs = await SharedPreferences.getInstance();
      expect(prefs.getString('nexo_servers'), isNull);
      expect(prefs.getString('nexo_selected_server'), isNull);
    });

    test('migrates existing plaintext profile data and removes it after verification', () async {
      final server = ServerModel.fromUri(
        'vless://legacy',
        id: 'legacy-1',
        name: 'Legacy server',
        protocol: 'VLESS',
      );
      final raw = jsonEncode([server.toJson()]);
      SharedPreferences.setMockInitialValues({'nexo_servers': raw});
      final prefs = await SharedPreferences.getInstance();

      final restored = await storage.loadServers();

      expect(restored.single.id, 'legacy-1');
      expect(secureStore.values['nexo_servers'], raw);
      expect(prefs.getString('nexo_servers'), isNull);
    });

    test('keeps legacy plaintext when secure migration verification fails', () async {
      const raw = '[{"id":"legacy"}]';
      SharedPreferences.setMockInitialValues({'nexo_servers': raw});
      final prefs = await SharedPreferences.getInstance();
      secureStore.mismatchReadKey = 'nexo_servers';

      await expectLater(storage.loadServers(), throwsA(isA<StateError>()));

      expect(prefs.getString('nexo_servers'), raw);
      expect(secureStore.values['nexo_servers'], raw);
    });

    test('keeps original encrypted profiles when recovery backup cannot be written', () async {
      const raw = '{malformed-profile-data';
      secureStore.values['nexo_servers'] = raw;
      secureStore.failNextWriteKey = 'nexo_servers_unreadable_backup';

      await expectLater(storage.loadServers(), throwsA(isA<StateError>()));

      expect(secureStore.values['nexo_servers'], raw);
      expect(secureStore.values.containsKey('nexo_servers_unreadable_backup'), isFalse);
    });

    test('removes the selected server key when selection is cleared', () async {
      await storage.saveSelectedServer('server-1');
      await storage.saveSelectedServer(null);
      expect(await storage.loadSelectedServer(), isNull);
      expect(secureStore.values.containsKey('nexo_selected_server'), isFalse);
    });

    test('keeps an encrypted backup of malformed JSON and retains original until migration', () async {
      const raw = '{not-valid-json';
      SharedPreferences.setMockInitialValues({'nexo_servers': raw});

      expect(await storage.loadServers(), isEmpty);

      expect(secureStore.values['nexo_servers_unreadable_backup'], raw);
      final prefs = await SharedPreferences.getInstance();
      expect(prefs.getString('nexo_servers'), isNull);
    });

    test('backs up unexpected top-level data securely', () async {
      const raw = '{"id":"not-a-list"}';
      SharedPreferences.setMockInitialValues({'nexo_servers': raw});

      expect(await storage.loadServers(), isEmpty);
      expect(secureStore.values['nexo_servers_unreadable_backup'], raw);
    });

    test('keeps valid entries and securely backs up a list containing invalid entries', () async {
      final valid = ServerModel.fromUri(
        'vless://example',
        id: 'valid-server',
        name: 'Valid server',
        protocol: 'VLESS',
      );
      final raw = jsonEncode([
        valid.toJson(),
        {'id': 'broken', 'name': 'Missing required fields'},
      ]);
      SharedPreferences.setMockInitialValues({'nexo_servers': raw});

      final restored = await storage.loadServers();

      expect(restored, hasLength(1));
      expect(restored.single.id, 'valid-server');
      expect(secureStore.values['nexo_servers_unreadable_backup'], raw);
    });
  });
}
