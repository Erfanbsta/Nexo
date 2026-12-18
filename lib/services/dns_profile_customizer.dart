import 'dart:convert';
import 'dart:io';

/// DNS resolver selected for newly started VPN sessions.
enum NexoDnsMode {
  profile,
  cloudflare,
  google,
  quad9,
  custom;

  String get label => switch (this) {
        profile => 'Profile default',
        cloudflare => 'Cloudflare',
        google => 'Google',
        quad9 => 'Quad9',
        custom => 'Custom DoH',
      };

  String? get endpoint => switch (this) {
        profile => null,
        cloudflare => 'https+local://cloudflare-dns.com/dns-query',
        google => 'https+local://dns.google/dns-query',
        quad9 => 'https+local://dns.quad9.net/dns-query',
        custom => null,
      };

  String? get endpointHost => switch (this) {
        profile => null,
        cloudflare => 'cloudflare-dns.com',
        google => 'dns.google',
        quad9 => 'dns.quad9.net',
        custom => null,
      };

  String? get bootstrapAddress => switch (this) {
        profile => null,
        cloudflare => '1.1.1.1',
        google => '8.8.8.8',
        quad9 => '9.9.9.9',
        custom => null,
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

  static ({String endpoint, String host, String bootstrap}) validateCustomResolver(String endpoint, String bootstrap) {
    final uri = Uri.tryParse(endpoint.trim());
    if (uri == null || uri.scheme.toLowerCase() != 'https' || uri.host.isEmpty || uri.userInfo.isNotEmpty || uri.hasQuery || uri.hasFragment) {
      throw const FormatException('Enter a valid HTTPS DNS-over-HTTPS URL.');
    }
    final address = InternetAddress.tryParse(bootstrap.trim());
    if (address == null) {
      throw const FormatException('Enter a valid IPv4 or IPv6 bootstrap address.');
    }
    final path = uri.path.isEmpty ? '/dns-query' : uri.path;
    final port = uri.hasPort ? ':' + uri.port.toString() : '';
    return (endpoint: 'https+local://' + uri.host + port + path, host: uri.host, bootstrap: address.address);
  }

  static String apply(String source, NexoDnsMode mode, {String customEndpoint = '', String customBootstrap = ''}) {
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

    final custom = mode == NexoDnsMode.custom ? validateCustomResolver(customEndpoint, customBootstrap) : null;
    final endpoint = custom?.endpoint ?? mode.endpoint;
    final endpointHost = custom?.host ?? mode.endpointHost;
    final bootstrapAddress = custom?.bootstrap ?? mode.bootstrapAddress;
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

    // Remove only mappings owned by the built-in resolver presets. Leave
    // unrelated imported host overrides untouched.
    for (final resolver in NexoDnsMode.values) {
      final host = resolver.endpointHost;
      final bootstrap = resolver.bootstrapAddress;
      if (host != null && hosts[host] == bootstrap) {
        hosts.remove(host);
      }
    }
    if (endpoint != null) {
      hosts[endpointHost!] = bootstrapAddress!;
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
