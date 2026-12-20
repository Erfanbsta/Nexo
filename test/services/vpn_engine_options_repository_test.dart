import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_vless/flutter_vless.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../lib/services/storage_service.dart';
import '../../lib/services/vpn_engine_options_repository.dart';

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

  setUp(() => SharedPreferences.setMockInitialValues({}));

  test('loads branded safe defaults when no engine options exist', () async {
    final repository = VpnEngineOptionsRepository(
      storage: StorageService(secureStore: _MemorySecureStore()),
    );

    final snapshot = await repository.load();

    expect(snapshot.readFailed, isFalse);
    expect(snapshot.options.notification.iconResourceName,
        'nexo_vpn_notification');
  });

  test('persists engine options through the isolated adapter', () async {
    final repository = VpnEngineOptionsRepository(
      storage: StorageService(secureStore: _MemorySecureStore()),
    );
    const options = VlessOptions(
      notification: NotificationOptions(
        iconResourceType: 'drawable',
        iconResourceName: 'nexo_vpn_notification',
      ),
    );

    await repository.save(options);
    final snapshot = await repository.load();

    expect(snapshot.readFailed, isFalse);
    expect(snapshot.options.notification.iconResourceName,
        'nexo_vpn_notification');
  });
}
