import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/utils/safe_subscription_display.dart';

void main() {
  group('safeSubscriptionOrigin', () {
    test('omits path, query, fragment and credentials from subscription URLs', () {
      final uri = Uri.parse(
        'https://user:secret@example.com/private/token?key=secret#fragment',
      );

      expect(safeSubscriptionOrigin(uri), 'https://example.com');
    });

    test('keeps only the host when scheme is absent', () {
      expect(
        safeSubscriptionOrigin(Uri.parse('//example.com/private?token=secret')),
        'example.com',
      );
    });

    test('does not expose malformed or hostless input', () {
      expect(safeSubscriptionOrigin(Uri()), 'subscription provider');
    });
  });
}
