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
      expect(server.groupName, isNull);
      expect(server.id, 'legacy-1');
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

      expect(server.copyWith(name: 'Renamed').subscriptionUrl,
          'https://example.com/sub');
    });
  });
}
