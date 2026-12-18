import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/configuration_parser_service.dart';

void main() {
  group('Nexo 3.0 profile import readiness', () {
    const first =
        'vless://11111111-1111-1111-1111-111111111111@one.example:443?encryption=none&type=tcp#One';
    const second =
        'trojan://secret@two.example:443?type=tcp#Two';

    test('multi-profile import parses supported entries and keeps names/protocols', () {
      final profiles = ConfigurationParserService().parseMany('$first\n$second');
      expect(profiles, hasLength(2));
      expect(profiles.map((profile) => profile.name), ['One', 'Two']);
      expect(profiles.map((profile) => profile.protocol), ['VLESS', 'TROJAN']);
      expect(profiles.every((profile) => profile.configuration.isNotEmpty), isTrue);
    });

    test('unsupported or malformed entries do not become empty configurations', () {
      expect(
        () => ConfigurationParserService().parseMany('tuic://unsupported.example:443'),
        throwsA(isA<FormatException>()),
      );
      expect(
        () => ConfigurationParserService().parseMany('vless://\n\n'),
        throwsA(isA<FormatException>()),
      );
    });

    test('preserves exact original link as copy/export source', () {
      final parsed = ConfigurationParserService().parseShareLink(first);
      expect(parsed.rawInput, first);
    });
  });
}
