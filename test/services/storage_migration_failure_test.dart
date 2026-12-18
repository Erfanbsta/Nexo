import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:nexo_vpn/services/storage_service.dart';

class FailingVerificationStore implements SecureKeyValueStore {
  final Map<String, String> values = {};

  @override
  Future<String?> read(String key) async => null;

  @override
  Future<void> write(String key, String value) async {
    values[key] = value;
  }

  @override
  Future<void> delete(String key) async {
    values.remove(key);
  }
}

class ReadbackMismatchStore implements SecureKeyValueStore {
  final Map<String, String> values = {};
  final Set<String> writtenKeys = {};

  @override
  Future<String?> read(String key) async {
    // First read represents an empty secure store; the migration's readback
    // must then return a mismatched value to exercise verification failure.
    if (!writtenKeys.contains(key)) return null;
    return 'wrong-value';
  }

  @override
  Future<void> write(String key, String value) async {
    values[key] = value;
    writtenKeys.add(key);
  }

  @override
  Future<void> delete(String key) async {
    values.remove(key);
    writtenKeys.remove(key);
  }
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('does not delete legacy plaintext when secure migration readback fails', () async {
    const legacy = 'legacy-sensitive-value';
    SharedPreferences.setMockInitialValues({'nexo_subscription_user_agent': legacy});
    final prefs = await SharedPreferences.getInstance();
    final storage = StorageService(secureStore: ReadbackMismatchStore());

    await expectLater(
      storage.loadSubscriptionUserAgent(),
      throwsA(isA<StateError>()),
    );

    expect(prefs.getString('nexo_subscription_user_agent'), legacy);
  });

  test('does not delete legacy server data when secure write fails', () async {
    const legacy = '[{"legacy":"profiles"}]';
    SharedPreferences.setMockInitialValues({'nexo_servers': legacy});
    final prefs = await SharedPreferences.getInstance();
    final storage = StorageService(secureStore: FailingVerificationStore());

    await expectLater(
      storage.loadServers(),
      throwsA(isA<StateError>()),
    );

    expect(prefs.getString('nexo_servers'), legacy);
  });

  test('does not remove legacy preference before secure write verification', () async {
    const legacy = 'Nexo/legacy';
    SharedPreferences.setMockInitialValues({'nexo_subscription_user_agent': legacy});
    final prefs = await SharedPreferences.getInstance();
    final store = ReadbackMismatchStore();
    final storage = StorageService(secureStore: store);

    await expectLater(
      storage.loadSubscriptionUserAgent(),
      throwsA(isA<StateError>()),
    );

    expect(store.values['nexo_subscription_user_agent'], legacy);
    expect(prefs.getString('nexo_subscription_user_agent'), legacy);
  });
}
