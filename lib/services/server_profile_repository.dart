import '../models/server_model.dart';
import 'storage_service.dart';

/// Owns persistence operations for the server profile collection and selection.
///
/// Keeps profile loading/saving out of the Home page so this boundary can be
/// tested and extended without coupling persistence to widget state.
class ServerProfileRepository {
  ServerProfileRepository({StorageService? storage})
      : _storage = storage ?? StorageService();

  final StorageService _storage;

  Future<ServerProfileSnapshot> load() async {
    final values = await Future.wait<Object?>([
      _storage.loadServers(),
      _storage.loadSelectedServer(),
    ]);
    return ServerProfileSnapshot(
      servers: values[0] as List<ServerModel>,
      selectedServerId: values[1] as String?,
    );
  }

  Future<void> save({
    required List<ServerModel> servers,
    required String? selectedServerId,
  }) async {
    // These values are stored under separate secure-storage keys. Capture the
    // previous snapshot so a failure in either write does not leave a new
    // profile list paired with a stale or partially updated selection.
    final previous = await load();
    final validSelectedServerId = selectedServerId != null &&
            servers.any((server) => server.id == selectedServerId)
        ? selectedServerId
        : null;

    try {
      await _storage.saveServers(servers);
      await _storage.saveSelectedServer(validSelectedServerId);
    } catch (error, stackTrace) {
      try {
        await _storage.saveServers(previous.servers);
        await _storage.saveSelectedServer(previous.selectedServerId);
      } catch (_) {
        throw StateError(
          'Profile persistence failed and the previous snapshot could not '
          'be restored. Do not clear app data; inspect the encrypted profile '
          'recovery state before retrying.',
        );
      }

      Error.throwWithStackTrace(error, stackTrace);
    }
  }

  Future<bool> hasRecoveryBackup() => _storage.hasUnreadableBackup();

  Future<List<ServerModel>> loadRecoveryBackup() =>
      _storage.loadUnreadableBackupServers();
}

/// Data returned by [ServerProfileRepository.load].
class ServerProfileSnapshot {
  const ServerProfileSnapshot({
    required this.servers,
    required this.selectedServerId,
  });

  final List<ServerModel> servers;
  final String? selectedServerId;
}
