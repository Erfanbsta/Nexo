import '../models/server_model.dart';
import '../models/ping_result.dart';

/// Profile-list filtering and ordering, kept independent from Home widget state.
enum ServerListSort { custom, name, delay, favorites }

class ServerListFilter {
  const ServerListFilter._();

  static List<ServerModel> apply({
    required Iterable<ServerModel> servers,
    required bool showSubscriptions,
    required String searchQuery,
    required ServerListSort sort,
    required Map<String, PingResult> pingResults,
  }) {
    final query = searchQuery.trim().toLowerCase();
    final result = servers.where((server) {
      if (showSubscriptions != (server.subscriptionUrl != null)) return false;
      if (query.isEmpty) return true;
      return server.name.toLowerCase().contains(query) ||
          server.protocol.toLowerCase().contains(query) ||
          (server.groupName?.toLowerCase().contains(query) ?? false) ||
          (server.subscriptionUrl?.toLowerCase().contains(query) ?? false);
    }).toList();

    switch (sort) {
      case ServerListSort.custom:
        // Keep provider/storage order intact.
        break;
      case ServerListSort.name:
        result.sort((a, b) => a.name.toLowerCase().compareTo(b.name.toLowerCase()));
      case ServerListSort.delay:
        result.sort((a, b) {
          final left = pingResults[a.id]?.delayMs ?? 1 << 30;
          final right = pingResults[b.id]?.delayMs ?? 1 << 30;
          return left.compareTo(right);
        });
      case ServerListSort.favorites:
        result.sort((a, b) {
          final favoriteOrder = (b.isFavorite ? 1 : 0).compareTo(a.isFavorite ? 1 : 0);
          return favoriteOrder != 0
              ? favoriteOrder
              : a.name.toLowerCase().compareTo(b.name.toLowerCase());
        });
    }
    return result;
  }
}
