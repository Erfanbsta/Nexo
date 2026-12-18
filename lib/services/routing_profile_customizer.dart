import 'dart:convert';
import 'dart:io';

enum NexoRouteAction { proxy, direct, block }

class NexoRoutingRule {
  const NexoRoutingRule({
    required this.matcher,
    required this.value,
    required this.action,
  });

  final String matcher;
  final String value;
  final NexoRouteAction action;

  static NexoRoutingRule parseLine(String line) {
    final parts = line.split('=>');
    if (parts.length != 2) {
      throw const FormatException('Use: matcher:value => proxy|direct|block');
    }
    final left = parts[0].trim();
    final right = parts[1].trim().toLowerCase();
    final separator = left.indexOf(':');
    if (separator <= 0 || separator == left.length - 1) {
      throw const FormatException('A routing matcher and value are required.');
    }
    final matcher = left.substring(0, separator).trim().toLowerCase();
    final value = left.substring(separator + 1).trim();
    final action = NexoRouteAction.values.where((item) => item.name == right);
    if (action.isEmpty) {
      throw const FormatException('Route action must be proxy, direct, or block.');
    }
    _validateMatcher(matcher, value);
    return NexoRoutingRule(matcher: matcher, value: value, action: action.first);
  }

  static List<NexoRoutingRule> parseText(String source) {
    final rules = <NexoRoutingRule>[];
    for (final rawLine in source.split(RegExp(r'\r?\n'))) {
      final line = rawLine.trim();
      if (line.isEmpty || line.startsWith('#')) continue;
      rules.add(parseLine(line));
    }
    if (rules.length > 100) {
      throw const FormatException('You can add up to 100 routing rules.');
    }
    return rules;
  }

  static void _validateMatcher(String matcher, String value) {
    if (value.isEmpty) {
      throw const FormatException('Matcher values cannot be empty.');
    }
    if (value.length > 253 || value.contains(RegExp(r'[\s,]'))) {
      throw const FormatException('Matcher values must be a single value up to 253 characters.');
    }
    switch (matcher) {
      case 'domain':
      case 'full':
      case 'keyword':
        if (value.isEmpty || value.startsWith('.') || value.endsWith('.')) {
          throw const FormatException('Enter a valid domain matcher value.');
        }
        break;
      case 'regexp':
        try {
          RegExp(value);
        } on FormatException {
          throw const FormatException('The domain regular expression is invalid.');
        }
        break;
      case 'ip':
        final pieces = value.split('/');
        if (pieces.length > 2) {
          throw const FormatException('Enter a valid IP address or CIDR range.');
        }
        final address = InternetAddress.tryParse(pieces.first);
        if (address == null) {
          throw const FormatException('Enter a valid IPv4 or IPv6 address/CIDR.');
        }
        if (pieces.length == 2) {
          final prefix = int.tryParse(pieces[1]);
          final maxPrefix = address.type == InternetAddressType.IPv4 ? 32 : 128;
          if (prefix == null || prefix < 0 || prefix > maxPrefix) {
            throw const FormatException('The CIDR prefix is outside the valid range.');
          }
        }
        break;
      case 'geoip':
      case 'geosite':
        if (!RegExp(r'^[a-zA-Z0-9_.-]+$').hasMatch(value)) {
          throw const FormatException('GeoIP/GeoSite tags may contain letters, numbers, dots, _ and - only.');
        }
        break;
      default:
        throw const FormatException('Supported matchers: domain, full, keyword, regexp, ip, geoip, geosite.');
    }
  }
}

/// Applies user routing rules to a fresh copy of an imported Xray profile.
/// Existing rules and source profiles are never mutated or discarded.
class RoutingProfileCustomizer {
  static String apply(String source, String rulesText) {
    final rules = NexoRoutingRule.parseText(rulesText);
    if (rules.isEmpty) return source;

    final decoded = jsonDecode(source);
    if (decoded is! Map<String, dynamic>) {
      throw const FormatException('The server profile must be a JSON object.');
    }
    final profile = Map<String, dynamic>.from(decoded);
    final outboundsValue = profile['outbounds'];
    if (outboundsValue is! List) {
      throw const FormatException('The profile does not contain valid outbounds.');
    }
    final outbounds = List<dynamic>.from(outboundsValue);
    String? proxyTag;
    String? directTag;
    String? blockTag;

    final routingValue = profile['routing'];
    if (routingValue != null && routingValue is! Map) {
      throw const FormatException('The profile routing section is invalid.');
    }
    final routing = routingValue is Map
        ? Map<String, dynamic>.from(routingValue)
        : <String, dynamic>{};
    final existingRules = routing['rules'];
    if (existingRules != null && existingRules is! List) {
      throw const FormatException('The profile routing rules field is invalid.');
    }
    final outputRules = <dynamic>[];
    for (final rule in rules) {
      final target = switch (rule.action) {
        NexoRouteAction.proxy => proxyTag ??= _proxyTag(outbounds),
        NexoRouteAction.direct => directTag ??=
            _ensureOutbound(outbounds, 'freedom', 'nexo-direct'),
        NexoRouteAction.block => blockTag ??=
            _ensureOutbound(outbounds, 'blackhole', 'nexo-block'),
      };
      final field = rule.matcher == 'ip' || rule.matcher == 'geoip' ? 'ip' : 'domain';
      final matcherValue = switch (rule.matcher) {
        'geoip' => 'geoip:${rule.value}',
        'geosite' => 'geosite:${rule.value}',
        'ip' => rule.value,
        'domain' || 'full' || 'keyword' || 'regexp' => '${rule.matcher}:${rule.value}',
        _ => throw const FormatException('Unsupported routing matcher.'),
      };
      outputRules.add({
        'type': 'field',
        field: [matcherValue],
        'outboundTag': target,
      });
    }

    if (existingRules is List) outputRules.addAll(existingRules);
    final hasIpMatcher = rules.any(
      (rule) => rule.matcher == 'ip' || rule.matcher == 'geoip',
    );
    final domainStrategy = routing['domainStrategy'];
    if (hasIpMatcher &&
        (domainStrategy == null ||
            domainStrategy.toString().trim().toLowerCase() == 'asis')) {
      // IP/GeoIP matchers need Xray to resolve domain targets when no earlier
      // domain rule matched. This mutates only the generated profile copy.
      routing['domainStrategy'] = 'IPIfNonMatch';
    }
    routing['rules'] = outputRules;
    profile['routing'] = routing;
    profile['outbounds'] = outbounds;
    return jsonEncode(profile);
  }

  static String _proxyTag(List<dynamic> outbounds) {
    for (final outbound in outbounds) {
      if (outbound is! Map) continue;
      final protocol = outbound['protocol']?.toString().toLowerCase();
      if (protocol == null ||
          protocol.isEmpty ||
          const {'freedom', 'blackhole', 'dns', 'loopback'}.contains(protocol)) {
        continue;
      }
      final tag = outbound['tag']?.toString().trim();
      if (tag != null && tag.isNotEmpty) return tag;
      final generated = _uniqueTag(outbounds, 'nexo-proxy');
      outbound['tag'] = generated;
      return generated;
    }
    throw const FormatException('No proxy outbound was found in this profile.');
  }

  static String _ensureOutbound(
    List<dynamic> outbounds,
    String protocol,
    String preferredTag,
  ) {
    for (final outbound in outbounds) {
      if (outbound is Map &&
          outbound['protocol']?.toString().toLowerCase() == protocol) {
        final tag = outbound['tag']?.toString().trim();
        if (tag != null && tag.isNotEmpty) return tag;
        final generated = _uniqueTag(outbounds, preferredTag);
        outbound['tag'] = generated;
        return generated;
      }
    }
    final tag = _uniqueTag(outbounds, preferredTag);
    outbounds.add({'protocol': protocol, 'tag': tag});
    return tag;
  }

  static String _uniqueTag(List<dynamic> outbounds, String base) {
    final used = outbounds
        .whereType<Map>()
        .map((outbound) => outbound['tag']?.toString())
        .whereType<String>()
        .toSet();
    if (!used.contains(base)) return base;
    var suffix = 2;
    while (used.contains('$base-$suffix')) {
      suffix++;
    }
    return '$base-$suffix';
  }
}
