import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter/foundation.dart' show visibleForTesting;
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
    this.rawInput,
    this.allowInsecureHttp = false,
    this.allowInsecureCertificate = false,
  });

  final String uri;
  final String protocol;
  final String name;
  final String configuration;
  final String? subscriptionUrl;
  final String? rawInput;
  final bool allowInsecureHttp;
  final bool allowInsecureCertificate;
}

typedef SubscriptionPayloadLoader = Future<String> Function(Uri url, String? userAgent);

class SubscriptionCertificateException implements Exception {
  const SubscriptionCertificateException();

  @override
  String toString() => 'The subscription TLS certificate is not trusted.';
}

class ConfigurationParserService {
  ConfigurationParserService({SubscriptionPayloadLoader? subscriptionLoader})
      : _subscriptionLoader = subscriptionLoader;

  final SubscriptionPayloadLoader? _subscriptionLoader;
  static const Duration _subscriptionTimeout = Duration(seconds: 12);
  static const int _maxSubscriptionBytes = 2 * 1024 * 1024;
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
        rawInput: value,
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
          rawInput: protocolForShareLink(profile.url) != null ? profile.url.trim() : value,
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

  /// Validates a custom HTTP User-Agent. Empty means use the platform default.
  static String normalizeSubscriptionUserAgent(String value) {
    final normalized = value.trim();
    if (normalized.length > 256 ||
        normalized.runes.any((rune) => rune < 0x20 || rune > 0x7e)) {
      throw const FormatException(
        'User-Agent must contain printable ASCII characters and be at most 256 characters.',
      );
    }
    return normalized;
  }

  /// Rejects HTTPS-to-HTTP redirects even when HTTP import is opted in.
  @visibleForTesting
  static bool isAllowedSubscriptionRedirect(Uri originalUrl, Uri target, {required bool allowInsecureHttp}) {
    final originalScheme = originalUrl.scheme.toLowerCase();
    final targetScheme = target.scheme.toLowerCase();
    if (target.host.isEmpty || target.userInfo.isNotEmpty) return false;
    if (originalScheme == 'https') return targetScheme == 'https';
    if (originalScheme == 'http') {
      return targetScheme == 'https' || (targetScheme == 'http' && allowInsecureHttp);
    }
    return false;
  }

  /// Fetches a bounded subscription response with an optional custom User-Agent.
  /// HTTP and untrusted TLS certificates require explicit per-subscription consent.
  Future<List<ParsedServerLink>> fetchSubscription(
    Uri url, {
    String? userAgent,
    bool allowInsecureHttp = false,
    bool allowInsecureCertificate = false,
  }) async {
    final scheme = url.scheme.toLowerCase();
    if ((scheme != 'https' && !(scheme == 'http' && allowInsecureHttp)) ||
        url.host.isEmpty ||
        url.userInfo.isNotEmpty) {
      throw const FormatException(
        'Subscription links must use HTTPS unless HTTP was explicitly allowed.',
      );
    }
    final normalizedAgent = normalizeSubscriptionUserAgent(userAgent ?? '');
    try {
      final payload = await (_subscriptionLoader?.call(
                url,
                normalizedAgent.isEmpty ? null : normalizedAgent,
              ) ??
              _downloadSubscription(
                url,
                normalizedAgent.isEmpty ? null : normalizedAgent,
                allowInsecureHttp: allowInsecureHttp,
                allowInsecureCertificate: allowInsecureCertificate,
              ))
          .timeout(_subscriptionTimeout);
      final parsed = parseMany(payload);
      return parsed
          .map(
            (profile) => ParsedServerLink(
              uri: profile.uri,
              protocol: profile.protocol,
              name: profile.name,
              configuration: profile.configuration,
              subscriptionUrl: url.toString(),
              rawInput: profile.rawInput,
              allowInsecureHttp: allowInsecureHttp,
              allowInsecureCertificate: allowInsecureCertificate,
            ),
          )
          .toList(growable: false);
    } on FormatException {
      rethrow;
    } on SubscriptionCertificateException {
      rethrow;
    } catch (_) {
      throw const FormatException(
        'Could not download or parse this subscription. Check the URL and try again.',
      );
    }
  }

  Future<String> _downloadSubscription(
    Uri url,
    String? userAgent, {
    required bool allowInsecureHttp,
    required bool allowInsecureCertificate,
  }) async {
    HttpClient? client;
    try {
      client = HttpClient();
      final allowedCertificateHosts = <String>{url.host.toLowerCase()};
      if (allowInsecureCertificate) {
        client.badCertificateCallback = (_, host, __) =>
            allowedCertificateHosts.contains(host.toLowerCase());
      }
      return await _downloadWithClient(
        client,
        url,
        userAgent,
        allowInsecureHttp: allowInsecureHttp,
      ).timeout(_subscriptionTimeout);
    } on TimeoutException {
      throw const FormatException('Subscription download timed out.');
    } on HandshakeException {
      throw const SubscriptionCertificateException();
    } on FormatException {
      rethrow;
    } catch (_) {
      throw const FormatException('Unable to download the subscription.');
    } finally {
      client?.close(force: true);
    }
  }

  Future<String> _downloadWithClient(
    HttpClient client,
    Uri url,
    String? userAgent, {
    required bool allowInsecureHttp,
  }) async {
    const redirectCodes = {
      HttpStatus.movedPermanently,
      HttpStatus.found,
      HttpStatus.seeOther,
      HttpStatus.temporaryRedirect,
      HttpStatus.permanentRedirect,
    };
    const maxRedirects = 5;
    var target = url.removeFragment();
    for (var redirects = 0;; redirects++) {
      final scheme = target.scheme.toLowerCase();
      if (!isAllowedSubscriptionRedirect(url, target, allowInsecureHttp: allowInsecureHttp)) {
        throw const FormatException('The subscription returned an invalid or insecure redirect.');
      }
      // Certificate bypass is scoped to the original subscription host only.
      // A redirect must not silently expand the user's trust exception to a
      // different host.
      final request = await client.getUrl(target);
      request.followRedirects = false;
      if (userAgent != null) {
        request.headers.set(HttpHeaders.userAgentHeader, userAgent);
      }
      final response = await request.close();
      if (redirectCodes.contains(response.statusCode)) {
        final location = response.headers.value(HttpHeaders.locationHeader);
        if (redirects == maxRedirects || location == null || location.isEmpty) {
          throw const FormatException('The subscription returned an invalid redirect.');
        }
        target = target.resolve(location).removeFragment();
        await response.listen(null).cancel();
        continue;
      }
      if (response.statusCode != HttpStatus.ok) {
        throw const FormatException('The subscription server did not return a list.');
      }
      if (response.contentLength > _maxSubscriptionBytes) {
        throw const FormatException('The subscription response is too large.');
      }
      final bytes = BytesBuilder(copy: false);
      await for (final chunk in response) {
        if (bytes.length + chunk.length > _maxSubscriptionBytes) {
          throw const FormatException('The subscription response is too large.');
        }
        bytes.add(chunk);
      }
      final content = utf8.decode(bytes.takeBytes());
      if (content.trim().isEmpty) {
        throw const FormatException('The subscription is empty.');
      }
      return content;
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
