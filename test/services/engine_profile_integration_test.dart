import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/dns_profile_customizer.dart';
import 'package:nexo_vpn/services/ping_profile_builder.dart';
import 'package:nexo_vpn/services/routing_profile_customizer.dart';

void main() {
  group('engine profile customization integration', () {
    test('reapplying app DNS mode is idempotent and keeps unrelated DNS entries', () {
      const source = '{"dns":{"servers":["localhost"],"hosts":{"custom.test":"10.0.0.9"}},"outbounds":[{"protocol":"vless","tag":"proxy"}]}';
      final once = DnsProfileCustomizer.apply(source, NexoDnsMode.quad9);
      final twice = DnsProfileCustomizer.apply(once, NexoDnsMode.quad9);
      expect(jsonDecode(twice), jsonDecode(once));
      final dns = (jsonDecode(twice) as Map)['dns'] as Map;
      expect(dns['servers'], [
        {'address':'https+local://dns.quad9.net/dns-query','tag':'nexo-app-dns'},
        'localhost',
      ]);
      expect(dns['hosts'], {'custom.test':'10.0.0.9','dns.quad9.net':'9.9.9.9'});
    });

    test('custom DNS and routing are applied to a derived probe profile only', () {
      const source = '{"outbounds":[{"protocol":"vless","tag":"proxy"}]}';
      final built = PingProfileBuilder.build(
        source: source,
        dnsMode: NexoDnsMode.google,
        routingRules: 'domain:example.com => direct',
      );
      expect(jsonDecode(source), {'outbounds':[{'protocol':'vless','tag':'proxy'}]});
      final result = jsonDecode(built) as Map<String, dynamic>;
      expect((result['dns'] as Map)['servers'], [
        {'address':'https+local://dns.google/dns-query','tag':'nexo-app-dns'}
      ]);
      expect(((result['routing'] as Map)['rules'] as List).first['domain'],
          ['domain:example.com']);
      expect((result['outbounds'] as List).any(
          (outbound) => outbound['protocol'] == 'freedom'), isTrue);
    });

    test('invalid DNS hosts section is rejected without being discarded', () {
      expect(
        () => DnsProfileCustomizer.apply(
          '{"dns":{"hosts":"invalid"}}',
          NexoDnsMode.cloudflare,
        ),
        throwsFormatException,
      );
    });

    test('invalid regular expression route is rejected', () {
      expect(
        () => NexoRoutingRule.parseText('regexp:[ => proxy'),
        throwsFormatException,
      );
    });

    test('routing rules preserve explicit domain strategy', () {
      const profile = '{"outbounds":[{"protocol":"vless","tag":"proxy"}],"routing":{"domainStrategy":"IPOnDemand","rules":[]}}';
      final result = jsonDecode(RoutingProfileCustomizer.apply(
        profile,
        'ip:10.0.0.0/8 => direct',
      )) as Map<String, dynamic>;
      expect((result['routing'] as Map)['domainStrategy'], 'IPOnDemand');
    });
  });
}
