import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/dns_profile_customizer.dart';
import 'package:nexo_vpn/services/ping_profile_builder.dart';

void main() {
  test('ping profile includes the same DNS and routing customizations as connect', () {
    const source = '{"outbounds":[{"tag":"proxy","protocol":"vless"}]}';
    final result = jsonDecode(PingProfileBuilder.build(
      source: source,
      dnsMode: NexoDnsMode.cloudflare,
      routingRules: 'geoip:private => direct',
    )) as Map<String, dynamic>;

    final dns = result['dns'] as Map<String, dynamic>;
    expect((dns['servers'] as List).first['address'],
        'https+local://cloudflare-dns.com/dns-query');
    final routing = result['routing'] as Map<String, dynamic>;
    expect(routing['domainStrategy'], 'IPIfNonMatch');
    expect((routing['rules'] as List).first['ip'], ['geoip:private']);
  });
}
