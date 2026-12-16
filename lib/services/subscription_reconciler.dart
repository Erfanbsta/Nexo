import '../models/server_model.dart';
import 'configuration_parser_service.dart';

/// Raised when a subscription unexpectedly returns far fewer profiles.
/// Existing local profiles are retained instead of being silently deleted.
class SubscriptionShrinkException implements Exception {
  const SubscriptionShrinkException(this.message);

  final String message;

  @override
  String toString() => message;
}

class SubscriptionReconciliationResult {
  const SubscriptionReconciliationResult({
    required this.servers,
    required this.selectedServerId,
    required this.added,
    required this.updated,
    required this.removed,
  });

  final List<ServerModel> servers;
  final String? selectedServerId;
  final int added;
  final int updated;
  final int removed;
}

class SubscriptionReconciler {
  const SubscriptionReconciler._();

  static SubscriptionReconciliationResult reconcile({
    required List<ServerModel> allServers,
    required String subscriptionUrl,
    required List<ParsedServerLink> fetchedProfiles,
    required String? selectedServerId,
  }) {
    if (fetchedProfiles.isEmpty) {
      throw const FormatException('The subscription returned no server profiles.');
    }

    final previous = allServers
        .where((server) => server.subscriptionUrl == subscriptionUrl)
        .toList(growable: false);

    // A sudden large reduction can be caused by a partial response, provider
    // outage, or temporary parser incompatibility. Do not erase local data.
    if (previous.length >= 4 &&
        fetchedProfiles.length < (previous.length / 2).ceil()) {
      throw SubscriptionShrinkException(
        'The subscription returned far fewer profiles than before.',
      );
    }

    final unmatched = List<ServerModel>.of(previous);
    final refreshed = <ServerModel>[];
    var updated = 0;

    for (final parsed in fetchedProfiles) {
      var matchIndex = unmatched.indexWhere((old) => old.uri == parsed.uri);

      // Providers sometimes regenerate their Xray JSON while keeping the
      // profile's visible name and protocol. Preserve local metadata when
      // that identity is still unique among the remaining old profiles.
      if (matchIndex < 0) {
        matchIndex = unmatched.indexWhere(
          (old) =>
              old.protocol.toUpperCase() == parsed.protocol.toUpperCase() &&
              old.name.trim().toLowerCase() == parsed.name.trim().toLowerCase(),
        );
      }

      final ServerModel? old =
          matchIndex >= 0 ? unmatched.removeAt(matchIndex) : null;
      if (old != null) updated++;

      refreshed.add(
        ServerModel.fromUri(
          parsed.uri,
          id: old?.id,
          name: old?.name ?? parsed.name,
          protocol: parsed.protocol,
          subscriptionUrl: subscriptionUrl,
          groupName: old?.groupName,
        ),
      );
    }

    final firstPreviousIndex = allServers.indexWhere(
      (server) => server.subscriptionUrl == subscriptionUrl,
    );
    final nextServers = allServers
        .where((server) => server.subscriptionUrl != subscriptionUrl)
        .toList();
    final insertAt = firstPreviousIndex < 0
        ? nextServers.length
        : firstPreviousIndex.clamp(0, nextServers.length).toInt();
    nextServers.insertAll(insertAt, refreshed);

    final selectedWasRemoved = previous.any(
          (server) => server.id == selectedServerId,
        ) &&
        !refreshed.any((server) => server.id == selectedServerId);
    final nextSelectedId = selectedWasRemoved
        ? refreshed.first.id
        : selectedServerId;

    return SubscriptionReconciliationResult(
      servers: nextServers,
      selectedServerId: nextSelectedId,
      added: fetchedProfiles.length - updated,
      updated: updated,
      removed: unmatched.length,
    );
  }
}
