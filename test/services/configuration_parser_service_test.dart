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

  test('parseShareLink gives a safe error for unsupported formats', () {
    expect(
      () => ConfigurationParserService().parseShareLink(
        'tuic://password@example.com:443',
      ),
      throwsA(isA<FormatException>()),
    );
  });
}
