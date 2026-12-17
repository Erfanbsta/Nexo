import 'dart:convert';

import 'package:flutter_vless/flutter_vless.dart';

/// A successfully parsed single server share link.
///
/// Parsing here is deliberately separate from the VPN connection lifecycle:
/// this class validates that the selected engine can turn the input into a
/// complete Xray JSON configuration before the app stores it.
class ParsedServerLink {
  const ParsedServerLink({
    required this.uri,
    required this.protocol,
    required this.name,
    required this.configuration,
    this.subscriptionUrl,
  });

  final String uri;
  final String protocol;
  final String name;
  final String configuration;
  final String? subscriptionUrl;
}

class ConfigurationParserService {
  static const Set<String> supportedShareLinkSchemes = {
    'vless',
    'vmess',
    'trojan',
    'ss',
    'socks',
    'hysteria2',
    'hy2',
  };

  /// Returns a normalized protocol label for a share-link URI.
  ///
  /// This only classifies the URI scheme. [parseShareLink] additionally asks
  /// flutter_vless to parse and generate the runtime configuration.
  static String? protocolForShareLink(String input) {
    final value = input.trim();
    final separator = value.indexOf('://');
    if (separator <= 0) return null;

    final scheme = value.substring(0, separator).toLowerCase();
    if (!supportedShareLinkSchemes.contains(scheme)) return null;

    return switch (scheme) {
      'ss' => 'SHADOWSOCKS',
      'socks' => 'SOCKS',
      'hy2' || 'hysteria2' => 'HYSTERIA2',
      _ => scheme.toUpperCase(),
    };
  }

  ParsedServerLink parseShareLink(String input) {
    final value = input.trim();
    if (value.isEmpty) {
      throw const FormatException('Paste a configuration link first.');
    }

    final protocol = protocolForShareLink(value);
    if (protocol == null) {
      throw const FormatException(
        'Unsupported link format. Supported links: VLESS, VMess, Trojan, '
        'Shadowsocks, SOCKS and Hysteria2.',
      );
    }

    final parsedUri = Uri.tryParse(value);
    if (parsedUri == null || parsedUri.host.isEmpty) {
      throw const FormatException('The server link is missing a valid address.');
    }

    try {
      final parsed = FlutterVless.parse(value);
      final configuration = parsed.getFullConfiguration();
      final decoded = jsonDecode(configuration);

      if (decoded is! Map<String, dynamic>) {
        throw const FormatException('The generated server configuration is invalid.');
      }

      final remark = parsed.remark.trim();
      return ParsedServerLink(
        uri: configuration,
        protocol: protocol,
        name: remark.isEmpty ? 'New $protocol Server' : remark,
        configuration: configuration,
      );
    } on FormatException {
      rethrow;
    } catch (_) {
      throw const FormatException(
        'This server link is invalid or uses unsupported settings.',
      );
    }
  }
  /// Parses every supported profile from a pasted subscription, base64 list,
  /// Clash YAML, sing-box JSON, raw Xray JSON, or a single share link.
  /// WireGuard profiles are supported through Clash YAML and sing-box JSON,
  /// not through a standalone WireGuard share-link scheme.
  List<ParsedServerLink> parseMany(String input) {
    final value = input.trim();
    if (value.isEmpty) {
      throw const FormatException('Paste a configuration or subscription first.');
    }

    try {
      final profiles = FlutterVless.parseMany(value);
      if (profiles.isEmpty) {
        throw const FormatException('No supported server profiles were found.');
      }

      return profiles.map((profile) {
        final configuration = profile.getFullConfiguration();
        final decoded = jsonDecode(configuration);
        if (decoded is! Map<String, dynamic>) {
          throw const FormatException('A server profile generated invalid configuration.');
        }

        final outboundProtocol = _primaryOutboundProtocol(decoded['outbounds']);
        final protocol = normalizeProtocolLabel(
          outboundProtocol ?? _schemeFromProfileUrl(profile.url),
        );
        final remark = profile.remark.trim();

        return ParsedServerLink(
          uri: configuration,
          protocol: protocol,
          name: remark.isEmpty ? 'New $protocol Server' : remark,
          configuration: configuration,
        );
      }).toList(growable: false);
    } on FormatException {
      rethrow;
    } catch (_) {
      throw const FormatException(
        'Could not read this input. Check the link, subscription, JSON or YAML format.',
      );
    }
  }

  /// Fetches an HTTPS subscription and parses every returned profile.
  Future<List<ParsedServerLink>> fetchSubscription(Uri url) async {
    if (url.scheme.toLowerCase() != 'https' || url.host.isEmpty) {
      throw const FormatException('Subscription links must use HTTPS.');
    }

    try {
      final profiles = await FlutterVless.fetchSubscription(url);
      if (profiles.isEmpty) {
        throw const FormatException('The subscription contains no supported servers.');
      }

      return profiles.map((profile) {
        final configuration = profile.getFullConfiguration();
        final decoded = jsonDecode(configuration);
        if (decoded is! Map<String, dynamic>) {
          throw const FormatException('A subscription profile generated invalid configuration.');
        }

        final outboundProtocol = _primaryOutboundProtocol(decoded['outbounds']);
        final protocol = normalizeProtocolLabel(
          outboundProtocol ?? _schemeFromProfileUrl(profile.url),
        );
        final remark = profile.remark.trim();

        return ParsedServerLink(
          uri: configuration,
          protocol: protocol,
          name: remark.isEmpty ? 'New $protocol Server' : remark,
          configuration: configuration,
          subscriptionUrl: url.toString(),
        );
      }).toList(growable: false);
    } on FormatException {
      rethrow;
    } catch (_) {
      throw const FormatException(
        'Could not download or parse this subscription. Check the URL and try again.',
      );
    }
  }

  /// Selects the proxy outbound rather than Xray's direct/blocking helper routes.
  /// Some imports put freedom/blackhole before the actual proxy outbound.
  static String? _primaryOutboundProtocol(dynamic outbounds) {
    if (outbounds is! List) return null;

    String? fallback;
    for (final outbound in outbounds) {
      if (outbound is! Map) continue;
      final protocol = outbound['protocol']?.toString().trim();
      if (protocol == null || protocol.isEmpty) continue;
      fallback ??= protocol;
      final normalized = protocol.toLowerCase();
      if (normalized != 'freedom' &&
          normalized != 'blackhole' &&
          normalized != 'dns' &&
          normalized != 'loopback') {
        return protocol;
      }
    }
    return fallback;
  }

  static String _schemeFromProfileUrl(String value) {
    final separator = value.indexOf('://');
    return separator > 0 ? value.substring(0, separator) : 'xray';
  }

  static String normalizeProtocolLabel(String value) {
    final normalized = value.toLowerCase();
    return switch (normalized) {
      'shadowsocks' || 'shadowsocks2022' || 'ss' => 'SHADOWSOCKS',
      'socks' || 'socks5' => 'SOCKS',
      'hysteria' || 'hysteria2' || 'hy2' => 'HYSTERIA2',
      'wireguard' => 'WIREGUARD',
      'xray' => 'XRAY',
      _ => normalized.toUpperCase(),
    };
  }

}
