import 'dart:convert';

/// DNS resolver selected for newly started VPN sessions.
enum NexoDnsMode {
  profile,
  cloudflare,
  google,
  quad9;

  String get label => switch (this) {
        profile => 'Profile default',
        cloudflare => 'Cloudflare',
        google => 'Google',
        quad9 => 'Quad9',
      };

  String? get endpoint => switch (this) {
        profile => null,
        cloudflare => 'https+local://cloudflare-dns.com/dns-query',
        google => 'https+local://dns.google/dns-query',
        quad9 => 'https+local://dns.quad9.net/dns-query',
      };

  String? get endpointHost => switch (this) {
        profile => null,
        cloudflare => 'cloudflare-dns.com',
        google => 'dns.google',
        quad9 => 'dns.quad9.net',
      };

  String? get bootstrapAddress => switch (this) {
        profile => null,
        cloudflare => '1.1.1.1',
        google => '8.8.8.8',
        quad9 => '9.9.9.9',
      };

  static NexoDnsMode fromStorage(String? value) {
    for (final mode in NexoDnsMode.values) {
      if (mode.name == value) return mode;
    }
    return NexoDnsMode.profile;
  }
}

/// Applies an app-level resolver without changing the saved source profile.
///
/// The selected resolver is placed first so it is the default resolver. Its
/// hostname is pinned to the provider IP in Xray hosts. The `https+local` scheme
/// keeps resolver bootstrap outside the proxy route while preserving TLS checks. Imported entries remain.
class DnsProfileCustomizer {
  static const String _ownedTag = 'nexo-app-dns';

  static String apply(String source, NexoDnsMode mode) {
    final decoded = jsonDecode(source);
    if (decoded is! Map<String, dynamic>) {
      throw const FormatException('The server profile must be a JSON object.');
    }

    final profile = Map<String, dynamic>.from(decoded);
    final dnsValue = profile['dns'];
    if (dnsValue != null && dnsValue is! Map) {
      throw const FormatException('The profile DNS section is invalid.');
    }
    final dns = dnsValue is Map
        ? Map<String, dynamic>.from(dnsValue)
        : <String, dynamic>{};
    final existing = dns['servers'];
    if (existing != null && existing is! List) {
      throw const FormatException('The profile DNS servers field is invalid.');
    }
    final servers = existing is List ? List<dynamic>.from(existing) : <dynamic>[];

    // Remove only the resolver owned by Nexo. Never discard imported DNS rules.
    servers.removeWhere(
      (server) => server is Map && server['tag'] == _ownedTag,
    );

    final endpoint = mode.endpoint;
    if (endpoint != null) {
      servers.insert(0, {
        'address': endpoint,
        'tag': _ownedTag,
      });
    }

    final hostsValue = dns['hosts'];
    if (hostsValue != null && hostsValue is! Map) {
      throw const FormatException('The profile DNS hosts field is invalid.');
    }
    final hosts = hostsValue is Map
        ? Map<String, dynamic>.from(hostsValue)
        : <String, dynamic>{};

    // Remove only mappings previously inserted by Nexo. Leave unrelated
    // imported host overrides untouched, including when returning to profile DNS.
    for (final resolver in NexoDnsMode.values) {
      final host = resolver.endpointHost;
      final bootstrap = resolver.bootstrapAddress;
      if (host != null && hosts[host] == bootstrap) {
        hosts.remove(host);
      }
    }
    if (endpoint != null) {
      hosts[mode.endpointHost!] = mode.bootstrapAddress!;
    }
    if (hosts.isEmpty) {
      dns.remove('hosts');
    } else {
      // The selected resolver may have created the hosts map even when the
      // imported profile did not contain a hosts section.
      dns['hosts'] = hosts;
    }

    if (endpoint != null || existing is List) {
      dns['servers'] = servers;
    }
    if (dns.isNotEmpty || profile.containsKey('dns')) {
      profile['dns'] = dns;
    }

    return jsonEncode(profile);
  }
}
