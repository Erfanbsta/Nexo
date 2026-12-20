import '../../models/server_model.dart';

/// Application-facing contract for persisted server profiles.
///
/// The UI and application layer depend on this abstraction rather than on
/// secure-storage implementation details. Android-specific persistence can
/// later be replaced without changing profile-management consumers.
abstract interface class ProfileRepository {
  Future<ProfileSnapshot> load();

  Future<void> save({
    required List<ServerModel> servers,
    required String? selectedServerId,
  });

  Future<bool> hasRecoveryBackup();

  Future<List<ServerModel>> loadRecoveryBackup();
}

/// A consistent view of the saved profile collection and current selection.
class ProfileSnapshot {
  const ProfileSnapshot({
    required this.servers,
    required this.selectedServerId,
  });

  final List<ServerModel> servers;
  final String? selectedServerId;
}
