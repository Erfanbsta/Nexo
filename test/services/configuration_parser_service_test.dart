import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/configuration_parser_service.dart';

void main() {
  group('ConfigurationParserService subscription User-Agent', () {
    test('forwards the custom User-Agent and records the source subscription URL', () async {
      Uri? requestedUrl;
      String? requestedAgent;
      final parser = ConfigurationParserService(
        subscriptionLoader: (url, userAgent) async {
          requestedUrl = url;
          requestedAgent = userAgent;
          return 'vless://11111111-1111-1111-1111-111111111111@example.com:443?encryption=none&type=tcp#SubscriptionNode';
        },
      );
      final url = Uri.parse('https://sub.example/list');
      final profiles = await parser.fetchSubscription(url, userAgent: 'NekoBox/1.4.2');
      expect(requestedUrl, url);
      expect(requestedAgent, 'NekoBox/1.4.2');
      expect(profiles, hasLength(1));
      expect(profiles.single.subscriptionUrl, url.toString());
      expect(profiles.single.name, 'SubscriptionNode');
    });

    test('uses the default User-Agent when the custom value is empty', () async {
      String? requestedAgent = 'not-null';
      final parser = ConfigurationParserService(
        subscriptionLoader: (url, userAgent) async {
          requestedAgent = userAgent;
          return 'vless://11111111-1111-1111-1111-111111111111@example.com:443?encryption=none&type=tcp#Node';
        },
      );
      await parser.fetchSubscription(Uri.parse('https://sub.example/list'), userAgent: '  ');
      expect(requestedAgent, isNull);
    });

    test('allows HTTP only after explicit opt-in and records the choice', () async {
      final parser = ConfigurationParserService(
        subscriptionLoader: (_, __) async =>
            'vless://11111111-1111-1111-1111-111111111111@example.com:443?encryption=none&type=tcp#HTTPNode',
      );
      final url = Uri.parse('http://sub.example/list');

      await expectLater(
        parser.fetchSubscription(url),
        throwsA(isA<FormatException>()),
      );
      final profiles = await parser.fetchSubscription(
        url,
        allowInsecureHttp: true,
      );
      expect(profiles.single.allowInsecureHttp, isTrue);
      expect(profiles.single.allowInsecureCertificate, isFalse);
    });

    test('downloads plain HTTP only when explicit opt-in is supplied', () async {
      final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
      addTearDown(() => server.close(force: true));
      server.listen((request) async {
        request.response
          ..statusCode = HttpStatus.ok
          ..write(
            'vless://11111111-1111-1111-1111-111111111111@example.com:443?encryption=none&type=tcp#LocalHTTP',
          );
        await request.response.close();
      });

      final parser = ConfigurationParserService();
      final url = Uri.parse('http://127.0.0.1:${server.port}/subscription');

      final profiles = await parser.fetchSubscription(
        url,
        allowInsecureHttp: true,
      );
      expect(profiles.single.name, 'LocalHTTP');
      expect(profiles.single.allowInsecureHttp, isTrue);
    });

    test('records insecure certificate consent only when explicitly enabled', () async {
      final parser = ConfigurationParserService(
        subscriptionLoader: (_, __) async =>
            'vless://11111111-1111-1111-1111-111111111111@example.com:443?encryption=none&type=tcp#TLSNode',
      );
      final profiles = await parser.fetchSubscription(
        Uri.parse('https://sub.example/list'),
        allowInsecureCertificate: true,
      );
      expect(profiles.single.allowInsecureCertificate, isTrue);
      expect(profiles.single.allowInsecureHttp, isFalse);
    });

    test('rejects unsafe URL and invalid User-Agent values', () async {
      final parser = ConfigurationParserService(subscriptionLoader: (_, __) async => '');
      expect(
        () => parser.fetchSubscription(Uri.parse('http://sub.example/list')),
        throwsA(isA<FormatException>()),
      );
      expect(
        () => parser.fetchSubscription(Uri.parse('https://user:pass@sub.example/list')),
        throwsA(isA<FormatException>()),
      );
      expect(
        () => parser.fetchSubscription(
          Uri.parse('https://sub.example/list'),
          userAgent: 'bad\r\nInjected: header',
        ),
        throwsA(isA<FormatException>()),
      );
    });
  });
  group('ConfigurationParserService raw input', () {
    test('retains the exact original share link', () {
      const link = 'vless://11111111-1111-1111-1111-111111111111@example.com:443?encryption=none&type=tcp#Raw';
      final parsed = ConfigurationParserService().parseShareLink(link);
      expect(parsed.rawInput, link);
    });
  });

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
      expect(parsed.single.rawInput, isNull);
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

  group('ConfigurationParserService multi-profile raw input', () {
    test('keeps each share-link input with its own parsed profile', () {
      const first = 'vless://00000000-0000-4000-8000-000000000001@one.example:443?encryption=none&type=tcp#One';
      const second = 'vless://00000000-0000-4000-8000-000000000002@two.example:443?encryption=none&type=tcp#Two';
      const third = 'vless://00000000-0000-4000-8000-000000000003@three.example:443?encryption=none&type=tcp#Three';

      final parsed = ConfigurationParserService().parseMany(
        '$first\\n$second\\n$third',
      );

      expect(parsed, hasLength(3));
      expect(parsed.map((profile) => profile.rawInput), [first, second, third]);
    });

    test('does not copy the full Clash YAML payload into every profile', () {
      const yaml = '''
proxies:
  - name: Alpha
    type: vless
    server: alpha.example
    port: 443
    uuid: 00000000-0000-4000-8000-000000000001
    tls: true
  - name: Beta
    type: vless
    server: beta.example
    port: 443
    uuid: 00000000-0000-4000-8000-000000000002
    tls: true
  - name: Gamma
    type: vless
    server: gamma.example
    port: 443
    uuid: 00000000-0000-4000-8000-000000000003
    tls: true
''';

      final parsed = ConfigurationParserService().parseMany(yaml);

      expect(parsed, hasLength(3));
      expect(parsed.map((profile) => profile.name), ['Alpha', 'Beta', 'Gamma']);
      expect(parsed.every((profile) => profile.rawInput != yaml), isTrue);
      expect(parsed.map((profile) => profile.rawInput).toSet(), hasLength(3));
      expect(parsed.map((profile) => profile.rawInput), everyElement(isNotNull));
    });

    test('does not copy the full sing-box JSON payload into every profile', () {
      const json = '''
{
  "outbounds": [
    {"type":"vless","tag":"Alpha","server":"alpha.example","server_port":443,"uuid":"00000000-0000-4000-8000-000000000001","tls":{"enabled":true}},
    {"type":"vless","tag":"Beta","server":"beta.example","server_port":443,"uuid":"00000000-0000-4000-8000-000000000002","tls":{"enabled":true}},
    {"type":"vless","tag":"Gamma","server":"gamma.example","server_port":443,"uuid":"00000000-0000-4000-8000-000000000003","tls":{"enabled":true}}
  ]
}
''';

      final parsed = ConfigurationParserService().parseMany(json);

      expect(parsed, hasLength(3));
      expect(parsed.map((profile) => profile.name), ['Alpha', 'Beta', 'Gamma']);
      expect(parsed.every((profile) => profile.rawInput != json), isTrue);
      expect(parsed.map((profile) => profile.rawInput).toSet(), hasLength(3));
      expect(parsed.map((profile) => profile.rawInput), everyElement(isNotNull));
    });
  });

  group('Subscription redirect security', () {
    test('never allows HTTPS to downgrade to HTTP despite HTTP opt-in', () {
      expect(
        ConfigurationParserService.isAllowedSubscriptionRedirect(
          Uri.parse('https://secure.example/sub'),
          Uri.parse('http://plain.example/sub'),
          allowInsecureHttp: true,
        ),
        isFalse,
      );
    });

    test('allows HTTPS redirects from HTTPS origins', () {
      expect(
        ConfigurationParserService.isAllowedSubscriptionRedirect(
          Uri.parse('https://secure.example/sub'),
          Uri.parse('https://cdn.example/sub'),
          allowInsecureHttp: true,
        ),
        isTrue,
      );
    });

    test('allows HTTP redirects only for explicitly opted-in HTTP sources', () {
      final origin = Uri.parse('http://legacy.example/sub');
      final target = Uri.parse('http://legacy.example/next');
      expect(
        ConfigurationParserService.isAllowedSubscriptionRedirect(
          origin, target, allowInsecureHttp: true,
        ),
        isTrue,
      );
      expect(
        ConfigurationParserService.isAllowedSubscriptionRedirect(
          origin, target, allowInsecureHttp: false,
        ),
        isFalse,
      );
    });

    test('rejects redirects containing URL credentials or missing host', () {
      final origin = Uri.parse('https://secure.example/sub');
      expect(
        ConfigurationParserService.isAllowedSubscriptionRedirect(
          origin, Uri.parse('https://user:pass@other.example/sub'),
          allowInsecureHttp: false,
        ),
        isFalse,
      );
      expect(
        ConfigurationParserService.isAllowedSubscriptionRedirect(
          origin, Uri.parse('https:///sub'), allowInsecureHttp: false,
        ),
        isFalse,
      );
    });
  });

}