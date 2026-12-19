import 'dart:async';

import 'package:flutter/services.dart';

/// Receives Android share intents for supported VPN configuration links.
///
/// The native Android side forwards the initial launch URI and subsequent
/// VIEW intents over this event channel. Parsing and persistence remain in the
/// existing configuration import pipeline.
class DeepLinkImportService {
  DeepLinkImportService._();

  static const EventChannel _channel = EventChannel('nexo/deep_link_events');

  static const Set<String> supportedSchemes = {
    'vless',
    'vmess',
    'trojan',
    'ss',
    'socks',
    'hysteria2',
    'hy2',
  };

  static bool isSupportedLink(String value) {
    final input = value.trim();
    if (input.isEmpty || input.length > 2 * 1024 * 1024 ||
        input.contains(RegExp(r'\s'))) {
      return false;
    }
    final separator = input.indexOf('://');
    if (separator <= 0) return false;
    return supportedSchemes.contains(input.substring(0, separator).toLowerCase());
  }

  Stream<String> get links => _channel
      .receiveBroadcastStream()
      .where((event) => event is String && isSupportedLink(event))
      .cast<String>();
}
