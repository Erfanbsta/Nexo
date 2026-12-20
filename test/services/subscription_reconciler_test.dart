import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/models/server_model.dart';
import 'package:nexo_vpn/services/configuration_parser_service.dart';
import 'package:nexo_vpn/services/subscription_reconciler.dart';

void main() {
  const url = 'https://example.com/sub';

  ParsedServerLink profile({
    required String uri,
    String name = 'Node',
    String protocol = 'VLESS',
    String? rawInput,
  }) {
    return ParsedServerLink(
      uri: uri,
      name: name,
      protocol: protocol,
      configuration: uri,
      subscriptionUrl: url,
      rawInput: rawInput,
    );
  }

  group('SubscriptionReconciler', () {
    test('preserves IDs, names, groups, favorite and creation date on exact matches', () {
      final createdAt = DateTime.utc(2024, 3, 15, 12, 30);
      final old = ServerModel.fromUri(
        '{"outbounds":[{"protocol":"vless"}]}',
        id: 'old-id',
        name: 'London',
        protocol: 'VLESS',
        subscriptionUrl: url,
        groupName: 'Favorites',
        subscriptionUserAgent: 'CustomAgent/2.0',
        createdAt: createdAt,
        isFavorite: true,
      ).copyWith(name: 'My renamed node');
      final result = SubscriptionReconciler.reconcile(
        allServers: [old],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(uri: '{"outbounds":[{"protocol":"vless"}]}'),
        ],
        selectedServerId: old.id,
      );

      expect(result.servers.single.id, old.id);
      expect(result.servers.single.name, 'My renamed node');
      expect(result.servers.single.groupName, 'Favorites');
      expect(result.servers.single.subscriptionUserAgent, 'CustomAgent/2.0');
      expect(result.servers.single.createdAt, createdAt);
      expect(result.servers.single.isFavorite, isTrue);
      expect(result.selectedServerId, old.id);
      expect(result.updated, 1);
      expect(result.added, 0);
      expect(result.removed, 0);
    });

    test('preserves local metadata when provider regenerates config JSON', () {
      final old = ServerModel.fromUri(
        '{"outbounds":[{"protocol":"vless","tag":"old"}]}',
        id: 'stable-id',
        name: 'London',
        protocol: 'VLESS',
        subscriptionUrl: url,
        groupName: 'Europe',
        rawInput: 'vless://id@london.example:443?type=tcp#OldLabel',
      );
      final result = SubscriptionReconciler.reconcile(
        allServers: [old],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(
            uri: '{"outbounds":[{"protocol":"vless","tag":"new"}]}',
            name: 'Provider renamed London',
            rawInput: 'vless://id@london.example:443?type=tcp#London',
          ),
        ],
        selectedServerId: old.id,
      );

      expect(result.servers.single.id, old.id);
      expect(result.servers.single.name, 'Provider renamed London');
      expect(result.servers.single.groupName, 'Europe');
      expect(result.selectedServerId, old.id);
    });

    test('updates provider name when no custom name is set', () {
      final old = ServerModel.fromUri(
        'same-config',
        id: 'provider-name-id',
        name: 'Old provider name',
        protocol: 'VLESS',
        subscriptionUrl: url,
      );

      final result = SubscriptionReconciler.reconcile(
        allServers: [old],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(uri: 'same-config', name: 'New provider name'),
        ],
        selectedServerId: old.id,
      );

      expect(result.servers.single.id, old.id);
      expect(result.servers.single.name, 'New provider name');
      expect(result.servers.single.providerName, 'New provider name');
      expect(result.servers.single.customName, isNull);
    });

    test('matches regenerated configs only by a unique canonical share link', () {
      final old = ServerModel.fromUri(
        'old-generated-config',
        id: 'stable-share-link-id',
        name: 'Old provider name',
        protocol: 'VLESS',
        subscriptionUrl: url,
        groupName: 'Pinned group',
        rawInput: 'vless://user@node.example:443?type=tcp#OldName',
      );
      final result = SubscriptionReconciler.reconcile(
        allServers: [old],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(
            uri: 'new-generated-config',
            name: 'New provider name',
            rawInput: 'VLESS://user@node.example:443?type=tcp#NewName',
          ),
        ],
        selectedServerId: old.id,
      );

      expect(result.servers.single.id, old.id);
      expect(result.servers.single.name, 'New provider name');
      expect(result.servers.single.groupName, 'Pinned group');
      expect(result.selectedServerId, old.id);
    });

    test('does not transfer local metadata when protocol and name are ambiguous', () {
      final first = ServerModel.fromUri(
        'old-config-1',
        id: 'first-id',
        name: 'Same name',
        protocol: 'VLESS',
        subscriptionUrl: url,
        groupName: 'First group',
      );
      final second = ServerModel.fromUri(
        'old-config-2',
        id: 'second-id',
        name: 'Same name',
        protocol: 'VLESS',
        subscriptionUrl: url,
        groupName: 'Second group',
      );

      final result = SubscriptionReconciler.reconcile(
        allServers: [first, second],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(uri: 'new-config-1', name: 'Same name'),
          profile(uri: 'new-config-2', name: 'Same name'),
        ],
        selectedServerId: first.id,
      );

      expect(result.updated, 0);
      expect(result.added, 2);
      expect(result.removed, 2);
      expect(result.servers.map((server) => server.id),
          isNot(contains('first-id')));
      expect(result.servers.map((server) => server.id),
          isNot(contains('second-id')));
      expect(result.servers.map((server) => server.groupName), [null, null]);
      expect(result.selectedServerId, isNot(first.id));
    });

    test('does not reuse profile metadata based on protocol and name alone', () {
      final old = ServerModel.fromUri(
        'old-endpoint-config',
        id: 'old-endpoint-id',
        name: 'Same provider label',
        protocol: 'VLESS',
        subscriptionUrl: url,
        groupName: 'Private group',
      );
      final result = SubscriptionReconciler.reconcile(
        allServers: [old],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(uri: 'different-endpoint-config', name: 'Same provider label'),
        ],
        selectedServerId: old.id,
      );

      expect(result.updated, 0);
      expect(result.added, 1);
      expect(result.removed, 1);
      expect(result.servers.single.id, isNot(old.id));
      expect(result.servers.single.groupName, isNull);
      expect(result.selectedServerId, result.servers.single.id);
    });

    test('keeps unrelated local and other-subscription profiles in order', () {
      final local = ServerModel.fromUri('local', id: 'local', name: 'Local');
      final other = ServerModel.fromUri(
        'other',
        id: 'other',
        name: 'Other subscription',
        subscriptionUrl: 'https://other.example/sub',
      );
      final old = ServerModel.fromUri(
        'old',
        id: 'old',
        name: 'Old node',
        protocol: 'VLESS',
        subscriptionUrl: url,
      );
      final result = SubscriptionReconciler.reconcile(
        allServers: [local, old, other],
        subscriptionUrl: url,
        fetchedProfiles: [profile(uri: 'new', name: 'New node')],
        selectedServerId: 'local',
      );

      expect(
        result.servers.map((server) => server.name).toList(),
        ['Local', 'New node', 'Other subscription'],
      );
      expect(result.servers.first.id, 'local');
      expect(result.servers.last.id, 'other');
      expect(result.selectedServerId, 'local');
      expect(result.removed, 1);
    });

    test('protects saved profiles from an unusually small refresh result', () {
      final old = List.generate(
        6,
        (index) => ServerModel.fromUri(
          'old-$index',
          id: 'old-$index',
          name: 'Node $index',
          protocol: 'VLESS',
          subscriptionUrl: url,
        ),
      );

      expect(
        () => SubscriptionReconciler.reconcile(
          allServers: old,
          subscriptionUrl: url,
          fetchedProfiles: [profile(uri: 'only-one', name: 'New node')],
          selectedServerId: old.first.id,
        ),
        throwsA(isA<SubscriptionShrinkException>()),
      );
    });

    test('preserves original input and insecure settings when refreshing', () {
      final old = ServerModel.fromUri(
        '{"outbounds":[{"protocol":"vless"}]}',
        id: 'tls-old',
        name: 'TLS node',
        protocol: 'VLESS',
        subscriptionUrl: url,
        rawInput: 'vless://old-share-link',
        allowInsecureHttp: true,
        allowInsecureCertificate: true,
      );
      final result = SubscriptionReconciler.reconcile(
        allServers: [old],
        subscriptionUrl: url,
        fetchedProfiles: [
          ParsedServerLink(
            uri: '{"outbounds":[{"protocol":"vless","tag":"new"}]}',
            name: 'TLS node',
            protocol: 'VLESS',
            configuration: '{"outbounds":[{"protocol":"vless","tag":"new"}]}',
            subscriptionUrl: url,
            rawInput: 'vless://new-share-link',
            allowInsecureHttp: true,
            allowInsecureCertificate: true,
          ),
        ],
        selectedServerId: old.id,
      );

      expect(result.servers.single.rawInput, 'vless://new-share-link');
      expect(result.servers.single.allowInsecureHttp, isTrue);
      expect(result.servers.single.allowInsecureCertificate, isTrue);
    });

    test('does not carry insecure-consent flags to a regenerated configuration', () {
      final old = ServerModel.fromUri(
        'old-generated-config',
        id: 'stable-profile-id',
        name: 'Old node',
        protocol: 'VLESS',
        subscriptionUrl: url,
        rawInput: 'vless://user@node.example:443?type=tcp#Node',
        allowInsecureHttp: true,
        allowInsecureCertificate: true,
      );

      final result = SubscriptionReconciler.reconcile(
        allServers: [old],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(
            uri: 'new-generated-config',
            name: 'Updated node',
            rawInput: 'vless://user@node.example:443?type=tcp#Node',
          ),
        ],
        selectedServerId: old.id,
      );

      expect(result.servers.single.id, old.id);
      expect(result.servers.single.allowInsecureHttp, isFalse);
      expect(result.servers.single.allowInsecureCertificate, isFalse);
    });

    test('selects the first profile when importing the first subscription', () {
      final result = SubscriptionReconciler.reconcile(
        allServers: const [],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(uri: 'first-config', name: 'First node'),
          profile(uri: 'second-config', name: 'Second node'),
        ],
        selectedServerId: null,
      );

      expect(result.servers, hasLength(2));
      expect(result.selectedServerId, result.servers.first.id);
      expect(result.added, 2);
      expect(result.updated, 0);
    });

    test('re-importing a subscription replaces its existing profile set', () {
      final first = ServerModel.fromUri(
        'same-config',
        id: 'stable-profile-id',
        name: 'Provider node',
        protocol: 'VLESS',
        subscriptionUrl: url,
        groupName: 'Favorites',
      ).copyWith(name: 'My custom name');
      final duplicate = ServerModel.fromUri(
        'same-config',
        id: 'duplicate-profile-id',
        name: 'My custom name',
        protocol: 'VLESS',
        subscriptionUrl: url,
      );

      final result = SubscriptionReconciler.reconcile(
        allServers: [first, duplicate],
        subscriptionUrl: url,
        fetchedProfiles: [profile(uri: 'same-config', name: 'Node')],
        selectedServerId: first.id,
      );

      expect(result.servers, hasLength(1));
      expect(result.servers.single.id, first.id);
      expect(result.servers.single.name, 'My custom name');
      expect(result.servers.single.providerName, 'Node');
      expect(result.servers.single.customName, 'My custom name');
      expect(result.servers.single.groupName, 'Favorites');
      expect(result.selectedServerId, first.id);
      expect(result.removed, 1);
    });

    test('retains duplicate profiles as separate entries', () {
      final first = ServerModel.fromUri(
        'same',
        id: 'first',
        name: 'Duplicate',
        protocol: 'VLESS',
        subscriptionUrl: url,
      );
      final second = ServerModel.fromUri(
        'same',
        id: 'second',
        name: 'Duplicate',
        protocol: 'VLESS',
        subscriptionUrl: url,
      );
      final result = SubscriptionReconciler.reconcile(
        allServers: [first, second],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(uri: 'same', name: 'Duplicate'),
          profile(uri: 'same', name: 'Duplicate'),
        ],
        selectedServerId: 'second',
      );

      expect(result.servers.map((server) => server.id).toList(), [
        'first',
        'second',
      ]);
      expect(result.selectedServerId, 'second');
    });
  });
}
