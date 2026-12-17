import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/configuration_parser_service.dart';

void main() {
  group('ConfigurationParserService.protocolForShareLink', () {
    test('recognizes supported share-link schemes', () {
      expect(
        ConfigurationParserService.protocolForShareLink(
          'vless://id@example.com:443',
        ),
        'VLESS',
      );
      expect(
        ConfigurationParserService.protocolForShareLink(
          'vmess://eyJhZGQiOiJleGFtcGxlLmNvbSJ9',
        ),
        'VMESS',
      );
      expect(
        ConfigurationParserService.protocolForShareLink(
          'trojan://password@example.com:443',
        ),
        'TROJAN',
      );
      expect(
        ConfigurationParserService.protocolForShareLink(
          'ss://YWVzLTI1Ni1nY206cGFzcw@example.com:8388',
        ),
        'SHADOWSOCKS',
      );
      expect(
        ConfigurationParserService.protocolForShareLink(
          'socks://user:pass@example.com:1080',
        ),
        'SOCKS',
      );
      expect(
        ConfigurationParserService.protocolForShareLink(
          'hysteria2://password@example.com:443',
        ),
        'HYSTERIA2',
      );
      expect(
        ConfigurationParserService.protocolForShareLink(
          'hy2://password@example.com:443',
        ),
        'HYSTERIA2',
      );
    });

    test('matches supported schemes case-insensitively', () {
      expect(
        ConfigurationParserService.protocolForShareLink(
          'VLESS://id@example.com:443',
        ),
        'VLESS',
      );
      expect(
        ConfigurationParserService.protocolForShareLink(
          'Hy2://password@example.com:443',
        ),
        'HYSTERIA2',
      );
    });

    test('rejects unsupported schemes and non-URI input', () {
      expect(
        ConfigurationParserService.protocolForShareLink(
          'tuic://password@example.com:443',
        ),
        isNull,
      );
      expect(
        ConfigurationParserService.protocolForShareLink('not a link'),
        isNull,
      );
    });
  });

  group('ConfigurationParserService.normalizeProtocolLabel', () {
    test('normalizes Hysteria engine protocol names consistently', () {
      expect(ConfigurationParserService.normalizeProtocolLabel('hysteria'), 'HYSTERIA2');
      expect(ConfigurationParserService.normalizeProtocolLabel('hysteria2'), 'HYSTERIA2');
      expect(ConfigurationParserService.normalizeProtocolLabel('hy2'), 'HYSTERIA2');
    });
  });

  test('parses a valid VLESS link into a usable Xray JSON configuration', () {
    final parsed = ConfigurationParserService().parseShareLink(
      'vless://11111111-1111-1111-1111-111111111111@example.com:443?encryption=none&type=tcp#TestNode',
    );

    expect(parsed.protocol, 'VLESS');
    expect(parsed.name, 'TestNode');
    expect(parsed.configuration, isNotEmpty);
    expect(parsed.uri, isNotEmpty);
  });

  test('parseShareLink gives a safe error for unsupported formats', () {
    expect(
      () => ConfigurationParserService().parseShareLink(
        'tuic://password@example.com:443',
      ),
      throwsA(isA<FormatException>()),
    );
  });
  group('ConfigurationParserService invalid input handling', () {
    test('rejects empty and whitespace-only single links with FormatException', () {
      final parser = ConfigurationParserService();
      expect(() => parser.parseShareLink(''), throwsA(isA<FormatException>()));
      expect(() => parser.parseShareLink('   '), throwsA(isA<FormatException>()));
    });

    test('rejects malformed supported links with a safe FormatException', () {
      final parser = ConfigurationParserService();
      expect(() => parser.parseShareLink('vless://'), throwsA(isA<FormatException>()));
      expect(() => parser.parseShareLink('trojan://'), throwsA(isA<FormatException>()));
      expect(() => parser.parseShareLink('socks://'), throwsA(isA<FormatException>()));
      expect(() => parser.parseShareLink('vmess://not-base64'), throwsA(isA<FormatException>()));
    });

    test('rejects empty multi-profile input with FormatException', () {
      expect(
        () => ConfigurationParserService().parseMany('  '),
        throwsA(isA<FormatException>()),
      );
    });

    test('normalizes protocol labels consistently', () {
      expect(ConfigurationParserService.normalizeProtocolLabel('VLESS'), 'VLESS');
      expect(ConfigurationParserService.normalizeProtocolLabel('Ss'), 'SHADOWSOCKS');
      expect(ConfigurationParserService.normalizeProtocolLabel('Hy2'), 'HYSTERIA2');
    });
  });

  group('ConfigurationParserService raw Xray JSON import', () {
    test('imports a raw Xray config and derives protocol from outbound', () {
      const rawConfig = '''
        {"outbounds":[{"protocol":"shadowsocks","settings":{"servers":[{"address":"example.com","port":443,"method":"aes-128-gcm","password":"test-password"}]}}]}
      ''';

      final parsed = ConfigurationParserService().parseMany(rawConfig);

      expect(parsed, hasLength(1));
      expect(parsed.single.protocol, 'SHADOWSOCKS');
      expect(parsed.single.configuration, contains('shadowsocks'));
      expect(parsed.single.name, 'Xray JSON');
    });

    test('detects the proxy protocol when a direct outbound is listed first', () {
      const rawConfig = '''
        {"outbounds":[{"protocol":"freedom","tag":"direct"},{"protocol":"shadowsocks","settings":{"servers":[{"address":"example.com","port":443,"method":"aes-128-gcm","password":"test-password"}]}}]}
      ''';

      final parsed = ConfigurationParserService().parseMany(rawConfig);

      expect(parsed, hasLength(1));
      expect(parsed.single.protocol, 'SHADOWSOCKS');
    });

    test('rejects malformed JSON import with a safe FormatException', () {
      expect(
        () => ConfigurationParserService().parseMany('{"outbounds": [}'),
        throwsA(isA<FormatException>()),
      );
    });
  });

}
