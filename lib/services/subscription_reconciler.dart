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
    final incomingIdentityCounts = <String, int>{};
    for (final profile in fetchedProfiles) {
      final identity = _canonicalShareLinkIdentity(profile.rawInput);
      if (identity != null) {
        incomingIdentityCounts.update(identity, (count) => count + 1,
            ifAbsent: () => 1);
      }
    }
    var updated = 0;

    for (final parsed in fetchedProfiles) {
      var matchIndex = unmatched.indexWhere((old) => old.uri == parsed.uri);

      // If the generated Xray JSON changed, only reuse identity when the
      // canonical per-profile share link is unique on both sides. Names and
      // protocol labels are not server identity and must never transfer
      // selection or user metadata between unrelated endpoints.
      final incomingIdentity = _canonicalShareLinkIdentity(parsed.rawInput);
      if (matchIndex < 0 &&
          incomingIdentity != null &&
          incomingIdentityCounts[incomingIdentity] == 1) {
        final candidates = unmatched
            .asMap()
            .entries
            .where((entry) =>
                _canonicalShareLinkIdentity(entry.value.rawInput) ==
                incomingIdentity)
            .toList(growable: false);
        if (candidates.length == 1) {
          matchIndex = candidates.single.key;
        }
      }

      final ServerModel? old =
          matchIndex >= 0 ? unmatched.removeAt(matchIndex) : null;
      if (old != null) updated++;

      // Legacy records did not persist providerName/customName separately.
      // Their old display name is conservatively treated as a user override.
      final customName = old?.customName ??
          (old?.providerName == null ? old?.name : null);

      // Security exceptions are consent attached to an exact configuration,
      // not to a share-link identity that may have rotated credentials/settings.
      final preserveInsecureHttpConsent =
          old != null && old.uri == parsed.uri && old.allowInsecureHttp;
      final preserveInsecureCertificateConsent =
          old != null && old.uri == parsed.uri && old.allowInsecureCertificate;

      final oldRawInput = old?.rawInput;
      final safeOldRawInput = oldRawInput != null &&
              ConfigurationParserService.protocolForShareLink(oldRawInput) !=
                  null
          ? oldRawInput
          : null;

      refreshed.add(
        ServerModel.fromUri(
          parsed.uri,
          id: old?.id,
          name: customName ?? parsed.name,
          providerName: parsed.name,
          customName: customName,
          protocol: parsed.protocol,
          subscriptionUrl: subscriptionUrl,
          subscriptionUserAgent: old?.subscriptionUserAgent,
          groupName: old?.groupName,
          createdAt: old?.createdAt,
          isFavorite: old?.isFavorite ?? false,
          rawInput: parsed.rawInput ?? safeOldRawInput,
          allowInsecureHttp: parsed.allowInsecureHttp ||
              preserveInsecureHttpConsent,
          allowInsecureCertificate: parsed.allowInsecureCertificate ||
              preserveInsecureCertificateConsent,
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

    // Preserve selection only if the ID still exists after reconciliation.
    // A stale ID can come from legacy storage or an earlier partial update;
    // leaving it untouched makes the UI appear to have no selected profile.
    final selectedStillExists = selectedServerId != null &&
        nextServers.any((server) => server.id == selectedServerId);
    final nextSelectedId = selectedStillExists
        ? selectedServerId
        : refreshed.first.id;

    return SubscriptionReconciliationResult(
      servers: nextServers,
      selectedServerId: nextSelectedId,
      added: fetchedProfiles.length - updated,
      updated: updated,
      removed: unmatched.length,
    );
  }
}
String? _canonicalShareLinkIdentity(String? value) {
  if (value == null ||
      ConfigurationParserService.protocolForShareLink(value) == null) {
    return null;
  }
  final uri = Uri.tryParse(value.trim());
  if (uri == null) return null;
  return uri
      .replace(
        scheme: uri.scheme.toLowerCase(),
        host: uri.host.isEmpty ? null : uri.host.toLowerCase(),
        fragment: '',
      )
      .toString();
}
