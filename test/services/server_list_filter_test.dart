import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/models/ping_result.dart';
import 'package:nexo_vpn/models/server_model.dart';
import 'package:nexo_vpn/services/server_list_filter.dart';

void main() {
  ServerModel profile(
    String id,
    String name, {
    String protocol = 'VLESS',
    String? group,
    String? subscription,
    bool favorite = false,
  }) => ServerModel.fromUri(
        'config-$id',
        id: id,
        name: name,
        protocol: protocol,
        groupName: group,
        subscriptionUrl: subscription,
        isFavorite: favorite,
      );

  group('ServerListFilter', () {
    final profiles = [
      profile('z', 'Zulu', group: 'West'),
      profile('a', 'Alpha', group: 'East', favorite: true),
      profile('sub', 'Subscription node', subscription: 'https://provider.example/token'),
    ];

    test('keeps storage order for custom sort and separates subscriptions', () {
      expect(
        ServerListFilter.apply(
          servers: profiles,
          showSubscriptions: false,
          searchQuery: '',
          sort: ServerListSort.custom,
          pingResults: const {},
        ).map((server) => server.id),
        ['z', 'a'],
      );
      expect(
        ServerListFilter.apply(
          servers: profiles,
          showSubscriptions: true,
          searchQuery: '',
          sort: ServerListSort.custom,
          pingResults: const {},
        ).map((server) => server.id),
        ['sub'],
      );
    });

    test('searches names, protocol and groups case-insensitively', () {
      final byName = ServerListFilter.apply(
        servers: profiles,
        showSubscriptions: false,
        searchQuery: 'ALPHA',
        sort: ServerListSort.custom,
        pingResults: const {},
      );
      final byGroup = ServerListFilter.apply(
        servers: profiles,
        showSubscriptions: false,
        searchQuery: 'west',
        sort: ServerListSort.custom,
        pingResults: const {},
      );
      final byProtocol = ServerListFilter.apply(
        servers: profiles,
        showSubscriptions: false,
        searchQuery: 'vless',
        sort: ServerListSort.custom,
        pingResults: const {},
      );

      expect(byName.map((server) => server.id), ['a']);
      expect(byGroup.map((server) => server.id), ['z']);
      expect(byProtocol.map((server) => server.id), ['z', 'a']);
    });

    test('sorts by name and puts unknown delays after measured results', () {
      final byName = ServerListFilter.apply(
        servers: profiles,
        showSubscriptions: false,
        searchQuery: '',
        sort: ServerListSort.name,
        pingResults: const {},
      );
      final byDelay = ServerListFilter.apply(
        servers: profiles,
        showSubscriptions: false,
        searchQuery: '',
        sort: ServerListSort.delay,
        pingResults: {'z': PingResult.fromDelay(88), 'a': PingResult.fromDelay(21)},
      );

      expect(byName.map((server) => server.id), ['a', 'z']);
      expect(byDelay.map((server) => server.id), ['a', 'z']);
    });

    test('sorts favorites first and then alphabetically', () {
      final result = ServerListFilter.apply(
        servers: profiles,
        showSubscriptions: false,
        searchQuery: '',
        sort: ServerListSort.favorites,
        pingResults: const {},
      );

      expect(result.map((server) => server.id), ['a', 'z']);
    });

    test('does not mutate the original profile collection', () {
      final originalIds = profiles.map((server) => server.id).toList();
      ServerListFilter.apply(
        servers: profiles,
        showSubscriptions: false,
        searchQuery: '',
        sort: ServerListSort.name,
        pingResults: const {},
      );

      expect(profiles.map((server) => server.id), originalIds);
    });
  });
}
