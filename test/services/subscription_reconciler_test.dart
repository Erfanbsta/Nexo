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
  }) {
    return ParsedServerLink(
      uri: uri,
      name: name,
      protocol: protocol,
      configuration: uri,
      subscriptionUrl: url,
    );
  }

  group('SubscriptionReconciler', () {
    test('preserves IDs, local names, groups and selection on exact matches', () {
      final old = ServerModel.fromUri(
        '{"outbounds":[{"protocol":"vless"}]}',
        id: 'old-id',
        name: 'My renamed node',
        protocol: 'VLESS',
        subscriptionUrl: url,
        groupName: 'Favorites',
      );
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
      );
      final result = SubscriptionReconciler.reconcile(
        allServers: [old],
        subscriptionUrl: url,
        fetchedProfiles: [
          profile(
            uri: '{"outbounds":[{"protocol":"vless","tag":"new"}]}',
            name: 'London',
          ),
        ],
        selectedServerId: old.id,
      );

      expect(result.servers.single.id, old.id);
      expect(result.servers.single.name, 'London');
      expect(result.servers.single.groupName, 'Europe');
      expect(result.selectedServerId, old.id);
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

      expect(result.servers.map((server) => server.id).toList(), [
        'local',
        result.servers[1].id,
        'other',
      ]);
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
