import 'dart:convert';
import '../domain/repositories/profile_repository.dart';
/// Read-only exporter using production repository snapshots and exact ServerModel.toJson().
/// Never writes, deletes, or changes profile selection.
class LegacyProfileMigrationExporter {
  const LegacyProfileMigrationExporter(this.repository);
  final ProfileRepository repository;
  static const schemaVersion = 2, maxProfiles = 500, maxRecordBytes = 1024 * 1024, maxSnapshotBytes = 16 * 1024 * 1024;
  Future<Map<String, Object?>> exportSnapshot({Map<String, Object?> settings = const {}}) async {
    if (await repository.hasRecoveryBackup()) {
      throw StateError('A profile recovery backup exists. Resolve or review it before migration export.');
    }
    final snapshot = await repository.load();
    if (snapshot.servers.length > maxProfiles) throw StateError('Profile export exceeds the supported profile count.');
    final records = snapshot.servers.map((server) {
      final payloadJson = jsonEncode(server.toJson());
      if (utf8.encode(payloadJson).length > maxRecordBytes) throw StateError('A profile record exceeds the supported export size.');
      return <String, Object?>{'id': server.id, 'displayName': server.name, 'groupName': server.groupName, 'payloadJson': payloadJson};
    }).toList(growable: false);
    final ids = records.map((record) => record['id'] as String).toSet();
    final selected = snapshot.selectedServerId;
    if (selected != null && !ids.contains(selected)) throw StateError('Selected profile is not present in the exported profile list.');
    final result = <String, Object?>{
      'schemaVersion': schemaVersion,
      'selectedProfileId': selected,
      'profiles': records,
      'settings': Map<String, Object?>.unmodifiable(settings),
    };
    if (utf8.encode(jsonEncode(result)).length > maxSnapshotBytes) throw StateError('Profile export exceeds the supported snapshot size.');
    return result;
  }
  Future<String> exportJson({Map<String, Object?> settings = const {}}) async =>
      jsonEncode(await exportSnapshot(settings: settings));
}
