import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:nexo_vpn/models/server_model.dart';
import 'package:nexo_vpn/services/storage_service.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  late StorageService storage;

  setUp(() async {
    SharedPreferences.setMockInitialValues({});
    storage = StorageService();
  });

  group('StorageService', () {
    test('returns an empty list when no configurations are saved', () async {
      expect(await storage.loadServers(), isEmpty);
    });

    test('round-trips server profiles and selected server', () async {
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
    });

    test('removes the selected server key when selection is cleared', () async {
      await storage.saveSelectedServer('server-1');
      await storage.saveSelectedServer(null);

      expect(await storage.loadSelectedServer(), isNull);
    });

    test('backs up malformed JSON without throwing', () async {
      const raw = '{not-valid-json';
      SharedPreferences.setMockInitialValues({'nexo_servers': raw});

      expect(await storage.loadServers(), isEmpty);

      final prefs = await SharedPreferences.getInstance();
      expect(prefs.getString('nexo_servers_unreadable_backup'), raw);
      expect(prefs.getString('nexo_servers'), raw);
    });

    test('backs up unexpected top-level data without throwing', () async {
      const raw = '{"id":"not-a-list"}';
      SharedPreferences.setMockInitialValues({'nexo_servers': raw});

      expect(await storage.loadServers(), isEmpty);

      final prefs = await SharedPreferences.getInstance();
      expect(prefs.getString('nexo_servers_unreadable_backup'), raw);
    });

    test('keeps valid entries and backs up a list containing invalid entries', () async {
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
      final prefs = await SharedPreferences.getInstance();
      expect(prefs.getString('nexo_servers_unreadable_backup'), raw);
    });
  });
}
