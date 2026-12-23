import 'dart:convert';
import 'dart:io';
import '../domain/repositories/profile_repository.dart';
/// Read-only exporter using production repository snapshots and exact ServerModel.toJson().
/// Never writes, deletes, or changes profile selection.
class LegacyProfileMigrationExporter {
  const LegacyProfileMigrationExporter(this.repository);
  final ProfileRepository repository;
  static const schemaVersion = 2, maxProfiles = 500, maxRecordBytes = 1024 * 1024, maxSnapshotBytes = 16 * 1024 * 1024;
  Future<Map<String, Object?>> exportSnapshot({Map<String, Object?> settings = const {}}) async {
    _validateSettings(settings);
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

  static void _validateSettings(Map<String, Object?> settings) {
    final dnsMode = settings['dnsMode'];
    if (dnsMode != null && !{'profile', 'cloudflare', 'google', 'quad9', 'custom'}.contains(dnsMode)) {
      throw StateError('The saved DNS mode is not supported for migration.');
    }

    final routingRules = settings['routingRules'];
    if (routingRules != null &&
        (routingRules is! String ||
            utf8.encode(routingRules).length > 64 * 1024 ||
            routingRules.runes.any((value) =>
                (value < 0x20 || value == 0x7f) && value != 0x0a && value != 0x0d && value != 0x09))) {
      throw StateError('Saved routing rules are invalid or too large to migrate.');
    }

    final blocked = settings['blockedApplications'];
    final packageSegmentPattern = RegExp(r'^[A-Za-z_][A-Za-z0-9_]*$');
    if (blocked != null &&
        (blocked is! List ||
            blocked.length > 256 ||
            blocked.toSet().length != blocked.length ||
            blocked.any((item) =>
                item is! String ||
                item.length > 255 ||
                item.split('.').length < 2 ||
                item.split('.').any((segment) => !packageSegmentPattern.hasMatch(segment)) ||
                item == 'com.nexo.nexo_vpn'))) {
      throw StateError('Saved split-tunnelling application list is invalid.');
    }

    final userAgent = settings['subscriptionUserAgent'];
    if (userAgent != null &&
        (userAgent is! String ||
            userAgent.length > 512 ||
            userAgent.runes.any((value) => value < 0x20 || value == 0x7f))) {
      throw StateError('Saved subscription User-Agent is invalid.');
    }

    final endpointValue = settings['customDnsEndpoint'];
    final bootstrapValue = settings['customDnsBootstrap'];
    if (endpointValue != null && endpointValue is! String ||
        bootstrapValue != null && bootstrapValue is! String) {
      throw StateError('Saved custom DNS settings are invalid.');
    }
    final endpoint = (endpointValue as String?)?.trim() ?? '';
    final bootstrap = (bootstrapValue as String?)?.trim() ?? '';
    if (endpoint.isNotEmpty != bootstrap.isNotEmpty) {
      throw StateError('Custom DNS endpoint and bootstrap address must be supplied together.');
    }
    if (endpoint.isNotEmpty) {
      final uri = Uri.tryParse(endpoint);
      if (uri == null ||
          uri.scheme.toLowerCase() != 'https' ||
          uri.host.isEmpty ||
          (uri.hasPort && (uri.port < 1 || uri.port > 65535)) ||
          uri.userInfo.isNotEmpty ||
          uri.hasQuery ||
          uri.hasFragment ||
          bootstrap.contains('%') ||
          InternetAddress.tryParse(bootstrap) == null) {
        throw StateError('Custom DNS must use a credential-free HTTPS URL and numeric bootstrap IP.');
      }
    }
    if (dnsMode == 'custom' && endpoint.isEmpty) {
      throw StateError('Custom DNS mode requires a saved endpoint and numeric bootstrap address.');
    }

    final engineOptions = settings['engineOptions'];
    if (engineOptions != null &&
        (engineOptions is! Map || utf8.encode(jsonEncode(engineOptions)).length > 64 * 1024)) {
      throw StateError('Saved VPN engine options are invalid or too large to migrate.');
    }
    final theme = settings['theme'];
    if (theme != null && !{'system', 'light', 'dark'}.contains(theme)) {
      throw StateError('Saved appearance theme is invalid.');
    }
    for (final key in ['hapticsEnabled', 'reduceMotion']) {
      final value = settings[key];
      if (value != null && value is! bool) {
        throw StateError('Saved $key preference is invalid.');
      }
    }
    final textScale = settings['textScale'];
    if (textScale != null &&
        (textScale is! num || !textScale.isFinite || textScale < .9 || textScale > 1.3)) {
      throw StateError('Saved text scale is outside the supported range.');
    }
  }
}
