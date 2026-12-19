import 'dart:math' as math;


class ServerModel {
  final String id;
  final String name;
  final String uri;
  final String protocol;
  final DateTime createdAt;
  final String? subscriptionUrl;
  final String? subscriptionUserAgent;
  final String? groupName;
  final String? rawInput;
  final bool isFavorite;
  final bool allowInsecureHttp;
  final bool allowInsecureCertificate;

  const ServerModel({
    required this.id,
    required this.name,
    required this.uri,
    required this.protocol,
    required this.createdAt,
    this.subscriptionUrl,
    this.subscriptionUserAgent,
    this.groupName,
    this.rawInput,
    this.isFavorite = false,
    this.allowInsecureHttp = false,
    this.allowInsecureCertificate = false,
  });

  static String _generateId() {
    final random = math.Random.secure();
    final bytes = List<int>.generate(16, (_) => random.nextInt(256));
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    final hex = bytes.map((byte) => byte.toRadixString(16).padLeft(2, '0')).join();
    return [
      hex.substring(0, 8),
      hex.substring(8, 12),
      hex.substring(12, 16),
      hex.substring(16, 20),
      hex.substring(20),
    ].join('-');
  }

  factory ServerModel.fromUri(
    String uri, {
    String? name,
    String? protocol,
    String? id,
    String? subscriptionUrl,
    String? subscriptionUserAgent,
    String? groupName,
    String? rawInput,
    DateTime? createdAt,
    bool isFavorite = false,
    bool allowInsecureHttp = false,
    bool allowInsecureCertificate = false,
  }) {
    final value = uri.trim();
    final detectedProtocol = value.split('://').first.toUpperCase();
    final resolvedProtocol = protocol ?? detectedProtocol;

    return ServerModel(
      id: id ?? _generateId(),
      name: name?.trim().isNotEmpty == true
          ? name!.trim()
          : 'New $resolvedProtocol Server',
      uri: value,
      protocol: resolvedProtocol,
      createdAt: createdAt ?? DateTime.now(),
      subscriptionUrl: subscriptionUrl,
      subscriptionUserAgent: subscriptionUserAgent,
      groupName: groupName,
      rawInput: rawInput,
      isFavorite: isFavorite,
      allowInsecureHttp: allowInsecureHttp,
      allowInsecureCertificate: allowInsecureCertificate,
    );
  }

  Map<String, dynamic> toJson() {
    return {
      'id': id,
      'name': name,
      'uri': uri,
      'protocol': protocol,
      'createdAt': createdAt.toIso8601String(),
      'subscriptionUrl': subscriptionUrl,
      'subscriptionUserAgent': subscriptionUserAgent,
      'groupName': groupName,
      'rawInput': rawInput,
      'isFavorite': isFavorite,
      'allowInsecureHttp': allowInsecureHttp,
      'allowInsecureCertificate': allowInsecureCertificate,
    };
  }

  factory ServerModel.fromJson(Map<String, dynamic> json) {
    return ServerModel(
      id: json['id'] as String,
      name: json['name'] as String,
      uri: json['uri'] as String,
      protocol: json['protocol'] as String,
      createdAt: DateTime.parse(json['createdAt'] as String),
      subscriptionUrl: json['subscriptionUrl'] as String?,
      subscriptionUserAgent: json['subscriptionUserAgent'] as String?,
      groupName: json['groupName'] as String?,
      rawInput: json['rawInput'] as String?,
      isFavorite: json['isFavorite'] as bool? ?? false,
      allowInsecureHttp: json['allowInsecureHttp'] as bool? ?? false,
      allowInsecureCertificate: json['allowInsecureCertificate'] as bool? ?? false,
    );
  }

  ServerModel copyWith({
    String? name,
    String? groupName,
    String? subscriptionUserAgent,
    bool clearGroupName = false,
    String? rawInput,
    bool? isFavorite,
    bool? allowInsecureHttp,
    bool? allowInsecureCertificate,
  }) {
    return ServerModel(
      id: id,
      name: name ?? this.name,
      uri: uri,
      protocol: protocol,
      createdAt: createdAt,
      subscriptionUrl: subscriptionUrl,
      subscriptionUserAgent: subscriptionUserAgent ?? this.subscriptionUserAgent,
      groupName: clearGroupName ? null : (groupName ?? this.groupName),
      rawInput: rawInput ?? this.rawInput,
      isFavorite: isFavorite ?? this.isFavorite,
      allowInsecureHttp: allowInsecureHttp ?? this.allowInsecureHttp,
      allowInsecureCertificate: allowInsecureCertificate ?? this.allowInsecureCertificate,
    );
  }
}
