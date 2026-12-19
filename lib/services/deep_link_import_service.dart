import 'dart:async';

import 'package:flutter/services.dart';

/// Receives Android share intents for supported VPN configuration links.
///
/// The native Android side forwards the initial launch URI and subsequent
/// VIEW intents over this event channel. Parsing and persistence remain in the
/// existing configuration import pipeline.
class DeepLinkImportService {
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

  /// Accepts URI-shaped VIEW intents so unsupported protocols can be reported
  /// explicitly instead of being silently dropped by the native bridge.
  static bool isConfigurationLinkCandidate(String value) {
    final input = value.trim();
    if (input.isEmpty || input.length > 2 * 1024 * 1024 ||
        input.contains(RegExp(r'\s'))) {
      return false;
    }
    final separator = input.indexOf('://');
    if (separator <= 0) return false;
    final scheme = input.substring(0, separator);
    return RegExp(r'^[a-z][a-z0-9+.-]*$', caseSensitive: false)
        .hasMatch(scheme);
  }

  Stream<String> get links => _channel
      .receiveBroadcastStream()
      .where((event) => event is String && isConfigurationLinkCandidate(event))
      .cast<String>();
}


/// Small FIFO for incoming share links while confirmation dialogs are active.
class DeepLinkImportQueue {
  DeepLinkImportQueue({this.maxLength = 5})
      : assert(maxLength > 0);

  final int maxLength;
  final List<String> _items = <String>[];

  int get length => _items.length;
  bool get isEmpty => _items.isEmpty;
  bool get isNotEmpty => _items.isNotEmpty;
  bool contains(String link) => _items.contains(link);

  /// Returns false for duplicates or when the queue is full.
  bool enqueue(String link) {
    if (_items.contains(link) || _items.length >= maxLength) return false;
    _items.add(link);
    return true;
  }

  String? removeNext() {
    if (_items.isEmpty) return null;
    return _items.removeAt(0);
  }

  void clear() => _items.clear();
}
