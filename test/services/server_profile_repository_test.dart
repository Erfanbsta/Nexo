import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../lib/models/server_model.dart';
import '../../lib/services/server_profile_repository.dart';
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

  test('loads empty profile snapshot when storage has no saved profiles', () async {
    final repository = ServerProfileRepository(
      storage: StorageService(secureStore: _MemorySecureStore()),
    );

    final snapshot = await repository.load();

    expect(snapshot.servers, isEmpty);
    expect(snapshot.selectedServerId, isNull);
  });

  test('round-trips profiles, metadata and selected profile', () async {
    final repository = ServerProfileRepository(
      storage: StorageService(secureStore: _MemorySecureStore()),
    );
    final profile = ServerModel.fromUri(
      'vless://user@example.com:443',
      id: 'profile-1',
      name: 'Primary',
      subscriptionUrl: 'https://example.com/sub',
      groupName: 'Work',
      rawInput: 'original-link',
      allowInsecureHttp: true,
      allowInsecureCertificate: true,
    );

    await repository.save(
      servers: [profile],
      selectedServerId: profile.id,
    );

    final snapshot = await repository.load();

    expect(snapshot.servers, hasLength(1));
    final restored = snapshot.servers.single;
    expect(restored.id, profile.id);
    expect(restored.name, profile.name);
    expect(restored.uri, profile.uri);
    expect(restored.protocol, profile.protocol);
    expect(restored.subscriptionUrl, profile.subscriptionUrl);
    expect(restored.groupName, profile.groupName);
    expect(restored.rawInput, profile.rawInput);
    expect(restored.allowInsecureHttp, isTrue);
    expect(restored.allowInsecureCertificate, isTrue);
    expect(snapshot.selectedServerId, profile.id);
  });

  test('clears selected profile without deleting stored profiles', () async {
    final repository = ServerProfileRepository(
      storage: StorageService(secureStore: _MemorySecureStore()),
    );
    final profile = ServerModel.fromUri(
      'vless://user@example.com:443',
      id: 'profile-keep',
      name: 'Keep',
    );

    await repository.save(servers: [profile], selectedServerId: profile.id);
    await repository.save(servers: [profile], selectedServerId: null);

    final snapshot = await repository.load();

    expect(snapshot.servers.map((item) => item.id), ['profile-keep']);
    expect(snapshot.selectedServerId, isNull);
  });
}
