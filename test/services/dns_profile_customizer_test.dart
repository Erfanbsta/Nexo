import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/services/dns_profile_customizer.dart';

void main() {
  const source = '''
{
  "log": {"loglevel": "warning"},
  "dns": {
    "servers": ["localhost", {"address": "9.9.9.9", "domains": ["domain:internal.test"]}],
    "queryStrategy": "UseIPv4"
  },
  "outbounds": [
    {"tag": "proxy", "protocol": "vless", "settings": {}}
  ],
  "routing": {"rules": [{"type": "field", "domain": ["domain:internal.test"], "outboundTag": "proxy"}]}
}
''';

  test('profile mode preserves the imported DNS configuration', () {
    final result = jsonDecode(
      DnsProfileCustomizer.apply(source, NexoDnsMode.profile),
    ) as Map<String, dynamic>;
    final original = jsonDecode(source) as Map<String, dynamic>;
    expect(result, original);
  });

  test('Cloudflare DoH is preferred and imported DNS entries remain', () {
    final result = jsonDecode(
      DnsProfileCustomizer.apply(source, NexoDnsMode.cloudflare),
    ) as Map<String, dynamic>;
    final dns = result['dns'] as Map<String, dynamic>;
    final servers = dns['servers'] as List;
    expect(servers.first, {
      'address': 'https+local://cloudflare-dns.com/dns-query',
      'tag': 'nexo-app-dns',
    });
    expect(servers.skip(1).toList(), [
      'localhost',
      {'address': '9.9.9.9', 'domains': ['domain:internal.test']},
    ]);
    expect(dns['queryStrategy'], 'UseIPv4');
    expect(dns['hosts'], {'cloudflare-dns.com': '1.1.1.1'});
    expect(result['routing'], (jsonDecode(source) as Map)['routing']);
  });

  test('changing resolver replaces the previous Nexo-owned entry only', () {
    final cloudflare = DnsProfileCustomizer.apply(
      source,
      NexoDnsMode.cloudflare,
    );
    final google = DnsProfileCustomizer.apply(cloudflare, NexoDnsMode.google);
    final servers = (jsonDecode(google) as Map)['dns']['servers'] as List;
    expect(servers.first, {
      'address': 'https+local://dns.google/dns-query',
      'tag': 'nexo-app-dns',
    });
    expect(servers.where((entry) =>
        entry is Map && entry['tag'] == 'nexo-app-dns'), hasLength(1));
    expect(servers, hasLength(3));
    final hosts = (jsonDecode(google) as Map)['dns']['hosts'] as Map;
    expect(hosts, {'dns.google': '8.8.8.8'});
  });


  test('returning to profile DNS removes Nexo mappings but keeps imported hosts', () {
    const profileWithHost = '''
{
  "dns": {
    "servers": ["localhost"],
    "hosts": {"internal.test": "10.0.0.5"}
  }
}
''';
    final cloudflare = DnsProfileCustomizer.apply(
      profileWithHost,
      NexoDnsMode.cloudflare,
    );
    final restored = DnsProfileCustomizer.apply(
      cloudflare,
      NexoDnsMode.profile,
    );
    final dns = (jsonDecode(restored) as Map)['dns'] as Map;
    expect(dns['servers'], ['localhost']);
    expect(dns['hosts'], {'internal.test': '10.0.0.5'});
  });

  test('invalid DNS servers field is rejected instead of overwritten', () {
    expect(
      () => DnsProfileCustomizer.apply(
        '{"dns":{"servers":"invalid"}}',
        NexoDnsMode.google,
      ),
      throwsFormatException,
    );
  });

  test('custom DoH resolver is validated and installed with a bootstrap IP', () {
    final result = jsonDecode(DnsProfileCustomizer.apply(source, NexoDnsMode.custom, customEndpoint: 'https://dns.example.net/dns-query', customBootstrap: '203.0.113.53')) as Map<String, dynamic>;
    final dns = result['dns'] as Map<String, dynamic>;
    final servers = dns['servers'] as List;
    expect(servers.first, {'address': 'https+local://dns.example.net/dns-query', 'tag': 'nexo-app-dns'});
    expect((dns['hosts'] as Map)['dns.example.net'], '203.0.113.53');
  });

  test('custom DoH rejects insecure URLs and invalid bootstrap addresses', () {
    expect(() => DnsProfileCustomizer.validateCustomResolver('http://dns.example/dns-query', '1.1.1.1'), throwsFormatException);
    expect(() => DnsProfileCustomizer.validateCustomResolver('https://dns.example/dns-query', 'not-an-ip'), throwsFormatException);
  });

  test('unknown stored resolver safely falls back to profile default', () {
    expect(NexoDnsMode.fromStorage('unknown'), NexoDnsMode.profile);
    expect(NexoDnsMode.fromStorage('quad9'), NexoDnsMode.quad9);
  });
}
