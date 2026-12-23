import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import '../../lib/domain/repositories/profile_repository.dart';
import '../../lib/models/server_model.dart';
import '../../lib/services/legacy_profile_migration_exporter.dart';

class _FakeProfileRepository implements ProfileRepository {
  _FakeProfileRepository(this.snapshot, {this.hasBackup = false});
  final ProfileSnapshot snapshot;
  final bool hasBackup;
  @override Future<ProfileSnapshot> load() async => snapshot;
  @override Future<void> save({required List<ServerModel> servers, required String? selectedServerId}) async {
    throw UnimplementedError('Exporter must never write legacy storage.');
  }
  @override Future<bool> hasRecoveryBackup() async => hasBackup;
  @override Future<List<ServerModel>> loadRecoveryBackup() async => throw UnimplementedError();
}

void main() {
  test('exports exact ServerModel JSON fields and selected profile without writes', () async {
    final profile = ServerModel.fromUri('vless://secret-user@example.test:443',
      id: 'profile-1', name: 'Main', providerName: 'Provider', customName: 'Main',
      subscriptionUrl: 'https://sub.example.test', subscriptionUserAgent: 'Nexo/4.1.1',
      groupName: 'Work', rawInput: 'original share link', isFavorite: true,
      allowInsecureHttp: false, allowInsecureCertificate: true);
    final exporter = LegacyProfileMigrationExporter(_FakeProfileRepository(
      ProfileSnapshot(servers: [profile], selectedServerId: profile.id)));
    const settings = <String, Object?>{
      'dnsMode': 'cloudflare',
      'routingRules': 'domain:example.com => direct',
      'blockedApplications': ['com.example.chat'],
      'subscriptionUserAgent': 'Nexo/4.1.1',
      'customDnsEndpoint': 'https://dns.example/dns-query',
      'customDnsBootstrap': '1.1.1.1',
      'engineOptions': {'reconnect': {'enabled': true}},
      'theme': 'dark',
      'hapticsEnabled': false,
      'reduceMotion': true,
      'textScale': 1.1,
    };
    final decoded = jsonDecode(await exporter.exportJson(settings: settings)) as Map<String, dynamic>;
    expect(decoded['schemaVersion'], 2);
    expect(decoded['settings'], settings);
    expect(decoded['selectedProfileId'], profile.id);
    final record = (decoded['profiles'] as List).single as Map<String, dynamic>;
    expect(record['id'], profile.id);
    expect(record['displayName'], profile.name);
    expect(record['groupName'], profile.groupName);
    expect(jsonDecode(record['payloadJson'] as String), profile.toJson());
  });

  test('matches the shared Flutter-to-Native schema v2 fixture byte-for-data', () async {
    final fixture = jsonDecode(
      File('native-android/app/src/test/resources/legacy_migration_schema_v2.json').readAsStringSync(),
    ) as Map<String, dynamic>;
    final source = jsonDecode(
      (fixture['profiles'] as List).single['payloadJson'] as String,
    ) as Map<String, dynamic>;
    final profile = ServerModel.fromUri(
      source['uri'] as String,
      id: source['id'] as String,
      name: source['name'] as String,
      providerName: source['providerName'] as String,
      customName: source['customName'] as String?,
      protocol: source['protocol'] as String,
      createdAt: DateTime.parse(source['createdAt'] as String),
      subscriptionUrl: source['subscriptionUrl'] as String?,
      subscriptionUserAgent: source['subscriptionUserAgent'] as String?,
      groupName: source['groupName'] as String?,
      rawInput: source['rawInput'] as String?,
      isFavorite: source['isFavorite'] as bool,
      allowInsecureHttp: source['allowInsecureHttp'] as bool,
      allowInsecureCertificate: source['allowInsecureCertificate'] as bool,
    );
    final exporter = LegacyProfileMigrationExporter(_FakeProfileRepository(
      ProfileSnapshot(servers: [profile], selectedServerId: profile.id),
    ));
    final actual = await exporter.exportSnapshot(
      settings: Map<String, Object?>.from(fixture['settings'] as Map),
    );
    expect(actual, fixture);
  });

  test('rejects unsafe settings before creating a schema v2 snapshot', () async {
    final exporter = LegacyProfileMigrationExporter(_FakeProfileRepository(
      ProfileSnapshot(servers: [], selectedServerId: null),
    ));
    await expectLater(
      exporter.exportSnapshot(settings: const {
        'blockedApplications': ['com.nexo.nexo_vpn'],
      }),
      throwsStateError,
    );
    await expectLater(
      exporter.exportSnapshot(settings: const {
        'dnsMode': 'custom',
        'customDnsEndpoint': 'https://user:password@dns.example/dns-query',
        'customDnsBootstrap': '1.1.1.1',
      }),
      throwsStateError,
    );
    await expectLater(
      exporter.exportSnapshot(settings: const {
        'subscriptionUserAgent': 'unsafe\nagent',
      }),
      throwsStateError,
    );
  });

  test('rejects selected profile missing from source snapshot', () async {
    final exporter = LegacyProfileMigrationExporter(_FakeProfileRepository(
      ProfileSnapshot(servers: [], selectedServerId: 'missing')));
    await expectLater(exporter.exportSnapshot(), throwsStateError);
  });

  test('refuses export when source recovery backup exists', () async {
    final exporter = LegacyProfileMigrationExporter(_FakeProfileRepository(
      ProfileSnapshot(servers: [], selectedServerId: null), hasBackup: true));
    await expectLater(exporter.exportSnapshot(), throwsStateError);
  });
}
