import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/configuration_parser_service.dart';

void main() {
  group('subscription User-Agent validation', () {
    test('trims printable ASCII and accepts the 256-character limit', () {
      expect(
        ConfigurationParserService.normalizeSubscriptionUserAgent('  Nexo/1.0  '),
        'Nexo/1.0',
      );
      expect(
        ConfigurationParserService.normalizeSubscriptionUserAgent('A' * 256),
        'A' * 256,
      );
    });

    test('rejects values longer than 256 characters', () {
      expect(
        () => ConfigurationParserService.normalizeSubscriptionUserAgent('A' * 257),
        throwsA(isA<FormatException>()),
      );
    });

    test('rejects control characters to prevent header injection', () {
      expect(
        () => ConfigurationParserService.normalizeSubscriptionUserAgent('Nexo\r\nInjected: yes'),
        throwsA(isA<FormatException>()),
      );
      expect(
        () => ConfigurationParserService.normalizeSubscriptionUserAgent('Nexo\tAgent'),
        throwsA(isA<FormatException>()),
      );
    });

    test('rejects non-ASCII characters', () {
      expect(
        () => ConfigurationParserService.normalizeSubscriptionUserAgent('Nexo/客户端'),
        throwsA(isA<FormatException>()),
      );
    });

    test('allows an empty value to use the platform default', () {
      expect(ConfigurationParserService.normalizeSubscriptionUserAgent(''), '');
      expect(ConfigurationParserService.normalizeSubscriptionUserAgent('   '), '');
    });
  });
}
