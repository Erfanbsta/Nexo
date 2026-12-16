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
  });

  final String uri;
  final String protocol;
  final String name;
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

    try {
      final parsed = FlutterVless.parse(value);
      final configuration = parsed.getFullConfiguration();
      final decoded = jsonDecode(configuration);

      if (decoded is! Map<String, dynamic>) {
        throw const FormatException('The generated server configuration is invalid.');
      }

      final remark = parsed.remark.trim();
      return ParsedServerLink(
        uri: value,
        protocol: protocol,
        name: remark.isEmpty ? 'New $protocol Server' : remark,
      );
    } on FormatException {
      rethrow;
    } catch (_) {
      throw const FormatException(
        'This server link is invalid or uses unsupported settings.',
      );
    }
  }
}
