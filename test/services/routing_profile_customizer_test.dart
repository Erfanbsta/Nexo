import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/routing_profile_customizer.dart';

void main() {
  const source = '''
{
  "outbounds": [
    {"tag": "proxy", "protocol": "vless", "settings": {}},
    {"tag": "direct", "protocol": "freedom"}
  ],
  "routing": {
    "domainStrategy": "AsIs",
    "rules": [
      {"type": "field", "domain": ["domain:imported.test"], "outboundTag": "direct"}
    ]
  }
}
''';

  test('empty custom rules preserve the source byte-for-byte', () {
    expect(RoutingProfileCustomizer.apply(source, '# no rules'), source);
  });

  test('domain and IP rules are prepended without deleting imported rules', () {
    final result = jsonDecode(RoutingProfileCustomizer.apply(
      source,
      'domain:example.com => proxy\nip:192.168.1.0/24 => direct',
    )) as Map<String, dynamic>;
    final routing = result['routing'] as Map<String, dynamic>;
    final rules = routing['rules'] as List;
    expect(rules[0], {
      'type': 'field',
      'domain': ['domain:example.com'],
      'outboundTag': 'proxy',
    });
    expect(rules[1], {
      'type': 'field',
      'ip': ['192.168.1.0/24'],
      'outboundTag': 'direct',
    });
    expect(rules[2], (jsonDecode(source) as Map)['routing']['rules'][0]);
    expect(routing['domainStrategy'], 'IPIfNonMatch');
    expect(result['outbounds'], (jsonDecode(source) as Map)['outbounds']);
  });

  test('GeoSite and GeoIP matchers use Xray native matcher syntax', () {
    final result = jsonDecode(RoutingProfileCustomizer.apply(
      source,
      'geosite:category-ads-all => block\ngeoip:private => direct',
    )) as Map<String, dynamic>;
    final rules = (result['routing'] as Map)['rules'] as List;
    expect(rules[0]['domain'], ['geosite:category-ads-all']);
    expect(rules[0]['outboundTag'], 'nexo-block');
    expect(rules[1]['ip'], ['geoip:private']);
    expect(rules[1]['outboundTag'], 'direct');
    final outbounds = result['outbounds'] as List;
    expect(outbounds.any((item) => item['tag'] == 'nexo-block' && item['protocol'] == 'blackhole'), isTrue);
  });

  test('missing routing section is created and direct/block outbounds are added', () {
    const profile = '{"outbounds":[{"protocol":"vless","tag":"node"}]}';
    final result = jsonDecode(RoutingProfileCustomizer.apply(
      profile,
      'full:example.org => block',
    )) as Map<String, dynamic>;
    expect((result['routing'] as Map)['rules'], hasLength(1));
    expect(
      (result['outbounds'] as List).any(
        (item) => item['protocol'] == 'blackhole' && item['tag'] == 'nexo-block',
      ),
      isTrue,
    );
  });

  test('IP and GeoIP rules add IPIfNonMatch when domainStrategy is missing', () {
    const profile = '{"outbounds":[{"tag":"proxy","protocol":"vless"}]}';
    final result = jsonDecode(RoutingProfileCustomizer.apply(
      profile,
      'geoip:private => direct',
    )) as Map<String, dynamic>;
    expect((result['routing'] as Map)['domainStrategy'], 'IPIfNonMatch');
  });

  test('explicit IPOnDemand strategy is preserved', () {
    const profile = '''
{
  "outbounds": [{"tag":"proxy","protocol":"vless"}],
  "routing": {"domainStrategy":"IPOnDemand","rules":[]}
}
''';
    final result = jsonDecode(RoutingProfileCustomizer.apply(
      profile,
      'ip:192.168.0.0/16 => direct',
    )) as Map<String, dynamic>;
    expect((result['routing'] as Map)['domainStrategy'], 'IPOnDemand');
  });

  test('domain-only rules preserve AsIs strategy', () {
    final result = jsonDecode(RoutingProfileCustomizer.apply(
      source,
      'domain:example.com => direct',
    )) as Map<String, dynamic>;
    expect((result['routing'] as Map)['domainStrategy'], 'AsIs');
  });

  test('malformed CIDR, empty regexp and unsupported matcher are rejected', () {
    expect(
      () => NexoRoutingRule.parseText('ip:192.168.1.1/33 => direct'),
      throwsFormatException,
    );
    expect(
      () => NexoRoutingRule.parseText('regexp: => proxy'),
      throwsFormatException,
    );
    expect(
      () => NexoRoutingRule.parseText('port:443 => proxy'),
      throwsFormatException,
    );
  });

  test('proxy rule is rejected when the profile has no proxy outbound', () {
    const profile = '{"outbounds":[{"tag":"direct","protocol":"freedom"}]}';
    expect(
      () => RoutingProfileCustomizer.apply(profile, 'domain:example.org => proxy'),
      throwsFormatException,
    );
  });

  test('invalid routing section is not overwritten', () {
    const profile = '{"outbounds":[{"tag":"proxy","protocol":"vless"}],"routing":"bad"}';
    expect(
      () => RoutingProfileCustomizer.apply(profile, 'domain:example.org => direct'),
      throwsFormatException,
    );
  });

  test('more than 100 rules are rejected', () {
    final input = List.generate(101, (i) => 'domain:host$i.example => direct').join('\n');
    expect(() => NexoRoutingRule.parseText(input), throwsFormatException);
  });
}
