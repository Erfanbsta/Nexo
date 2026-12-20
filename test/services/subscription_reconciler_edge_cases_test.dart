import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/models/server_model.dart';
import 'package:nexo_vpn/services/configuration_parser_service.dart';
import 'package:nexo_vpn/services/subscription_reconciler.dart';

void main() {
  const subscriptionUrl = 'https://example.com/sub';

  ParsedServerLink profile(
    String uri, {
    String name = 'Node',
    bool allowInsecureHttp = false,
    bool allowInsecureCertificate = false,
  }) {
    return ParsedServerLink(
      uri: uri,
      name: name,
      protocol: 'VLESS',
      configuration: uri,
      subscriptionUrl: subscriptionUrl,
      allowInsecureHttp: allowInsecureHttp,
      allowInsecureCertificate: allowInsecureCertificate,
    );
  }

  test('rejects an empty refresh instead of deleting saved subscription nodes', () {
    final saved = ServerModel.fromUri(
      'old-config',
      id: 'saved-id',
      name: 'Saved node',
      protocol: 'VLESS',
      subscriptionUrl: subscriptionUrl,
    );

    expect(
      () => SubscriptionReconciler.reconcile(
        allServers: [saved],
        subscriptionUrl: subscriptionUrl,
        fetchedProfiles: const [],
        selectedServerId: saved.id,
      ),
      throwsA(isA<FormatException>()),
    );
  });

  test('keeps selected local profile when refreshing a subscription', () {
    final local = ServerModel.fromUri(
      'local-config',
      id: 'local-id',
      name: 'Local profile',
    );
    final oldSubscriptionNode = ServerModel.fromUri(
      'old-config',
      id: 'subscription-id',
      name: 'Old node',
      protocol: 'VLESS',
      subscriptionUrl: subscriptionUrl,
    );

    final result = SubscriptionReconciler.reconcile(
      allServers: [local, oldSubscriptionNode],
      subscriptionUrl: subscriptionUrl,
      fetchedProfiles: [profile('fresh-config', name: 'Fresh node')],
      selectedServerId: local.id,
    );

    expect(result.selectedServerId, local.id);
    expect(result.servers.map((server) => server.id), contains(local.id));
    expect(result.servers.map((server) => server.name), [
      'Local profile',
      'Fresh node',
    ]);
  });

  test('selects refreshed first node if the previous subscription selection vanished', () {
    final old = ServerModel.fromUri(
      'old-config',
      id: 'old-id',
      name: 'Old node',
      protocol: 'VLESS',
      subscriptionUrl: subscriptionUrl,
    );

    final result = SubscriptionReconciler.reconcile(
      allServers: [old],
      subscriptionUrl: subscriptionUrl,
      fetchedProfiles: [profile('new-config', name: 'New node')],
      selectedServerId: old.id,
    );

    expect(result.selectedServerId, result.servers.first.id);
    expect(result.selectedServerId, isNot(old.id));
  });

  test('repairs a stale selected ID to a refreshed profile', () {
    final result = SubscriptionReconciler.reconcile(
      allServers: const [],
      subscriptionUrl: subscriptionUrl,
      fetchedProfiles: [profile('fresh-config', name: 'Fresh node')],
      selectedServerId: 'missing-legacy-id',
    );

    expect(result.selectedServerId, result.servers.first.id);
    expect(result.servers.any((server) => server.id == result.selectedServerId), isTrue);
  });

  test('does not carry insecure HTTP or TLS consent to a changed config', () {
    final old = ServerModel.fromUri(
      'old-config',
      id: 'stable-id',
      name: 'Node',
      protocol: 'VLESS',
      subscriptionUrl: subscriptionUrl,
      allowInsecureHttp: true,
      allowInsecureCertificate: true,
    );

    final result = SubscriptionReconciler.reconcile(
      allServers: [old],
      subscriptionUrl: subscriptionUrl,
      fetchedProfiles: [profile('new-config', name: 'Node')],
      selectedServerId: old.id,
    );

    final refreshed = result.servers.single;
    expect(refreshed.id, isNot(old.id));
    expect(refreshed.name, old.name);
    expect(refreshed.allowInsecureHttp, isFalse);
    expect(refreshed.allowInsecureCertificate, isFalse);
  });

  test('keeps explicit insecure consent when the exact config is unchanged', () {
    final old = ServerModel.fromUri(
      'same-config',
      id: 'stable-id',
      name: 'Node',
      protocol: 'VLESS',
      subscriptionUrl: subscriptionUrl,
      allowInsecureHttp: true,
      allowInsecureCertificate: true,
    );

    final result = SubscriptionReconciler.reconcile(
      allServers: [old],
      subscriptionUrl: subscriptionUrl,
      fetchedProfiles: [profile('same-config', name: 'Node')],
      selectedServerId: old.id,
    );

    final refreshed = result.servers.single;
    expect(refreshed.allowInsecureHttp, isTrue);
    expect(refreshed.allowInsecureCertificate, isTrue);
  });
}
