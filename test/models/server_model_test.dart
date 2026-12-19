import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/models/server_model.dart';

void main() {
  group('ServerModel persistence', () {
    test('reads legacy saved servers without subscription metadata', () {
      final server = ServerModel.fromJson({
        'id': 'legacy-1',
        'name': 'Legacy server',
        'uri': 'vless://example',
        'protocol': 'VLESS',
        'createdAt': '2026-01-01T00:00:00.000',
      });

      expect(server.subscriptionUrl, isNull);
      expect(server.providerName, isNull);
      expect(server.customName, 'Legacy server');
      expect(server.groupName, isNull);
      expect(server.isFavorite, isFalse);
      expect(server.subscriptionUserAgent, isNull);
      expect(server.id, 'legacy-1');
    });

    test('migrates legacy records with no raw input or insecure flags', () {
      final server = ServerModel.fromJson({
        'id': 'legacy-security',
        'name': 'Legacy server',
        'uri': '{"outbounds":[]}',
        'protocol': 'VLESS',
        'createdAt': '2026-01-01T00:00:00.000',
      });

      expect(server.rawInput, isNull);
      expect(server.allowInsecureHttp, isFalse);
      expect(server.allowInsecureCertificate, isFalse);
    });

    test('persists provider and explicit custom names independently', () {
      final server = ServerModel.fromUri(
        'vless://example',
        name: 'Provider label',
      );
      final renamed = server.copyWith(name: 'My label');
      final restored = ServerModel.fromJson(renamed.toJson());

      expect(restored.name, 'My label');
      expect(restored.providerName, 'Provider label');
      expect(restored.customName, 'My label');
      expect(restored.copyWith(clearCustomName: true).name, 'Provider label');
      expect(restored.copyWith(clearCustomName: true).customName, isNull);
    });

    test('persists original input and per-subscription security choices', () {
      final server = ServerModel.fromUri(
        '{"outbounds":[]}',
        rawInput: 'vless://original-share-link',
        subscriptionUrl: 'https://example.com/sub',
        allowInsecureHttp: true,
        allowInsecureCertificate: true,
      );
      final restored = ServerModel.fromJson(server.toJson());

      expect(restored.rawInput, 'vless://original-share-link');
      expect(restored.allowInsecureHttp, isTrue);
      expect(restored.allowInsecureCertificate, isTrue);
    });

    test('persists favorite state and per-subscription User-Agent', () {
      final server = ServerModel.fromUri(
        'vless://example',
        subscriptionUrl: 'https://example.com/sub',
        subscriptionUserAgent: 'NekoBox/1.4.2',
        isFavorite: true,
      );
      final restored = ServerModel.fromJson(server.toJson());

      expect(restored.isFavorite, isTrue);
      expect(restored.subscriptionUserAgent, 'NekoBox/1.4.2');
      expect(restored.copyWith(isFavorite: false).isFavorite, isFalse);
      expect(restored.copyWith(subscriptionUserAgent: '').subscriptionUserAgent, '');
    });

    test('generates collision-resistant UUID v4 profile identifiers', () {
      final ids = List.generate(
        100,
        (_) => ServerModel.fromUri('vless://example').id,
      );

      expect(ids.toSet(), hasLength(ids.length));
      for (final id in ids) {
        expect(
          id,
          matches(
            RegExp(r'^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$'),
          ),
        );
      }
    });

    test('persists subscription source URL', () {
      final server = ServerModel.fromUri(
        '{"outbounds":[]}',
        name: 'Subscription node',
        protocol: 'VLESS',
        subscriptionUrl: 'https://example.com/sub',
      );

      final restored = ServerModel.fromJson(server.toJson());

      expect(restored.subscriptionUrl, 'https://example.com/sub');
      expect(restored.name, 'Subscription node');
    });

    test('persists and updates custom group metadata', () {
      final server = ServerModel.fromUri(
        'vless://example',
        groupName: 'Europe',
      );
      final restored = ServerModel.fromJson(server.toJson());
      expect(restored.groupName, 'Europe');
      expect(restored.copyWith(groupName: 'Favorites').groupName, 'Favorites');
      expect(restored.copyWith(clearGroupName: true).groupName, isNull);
    });

    test('copyWith preserves subscription source URL', () {
      final server = ServerModel.fromUri(
        'vless://example',
        subscriptionUrl: 'https://example.com/sub',
      );

      expect(
        server.copyWith(name: 'Renamed').subscriptionUrl,
        'https://example.com/sub',
      );
    });
  });
}
