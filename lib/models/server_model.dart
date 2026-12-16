
class ServerModel {
  final String id;
  final String name;
  final String uri;
  final String protocol;
  final DateTime createdAt;
  final String? subscriptionUrl;

  const ServerModel({
    required this.id,
    required this.name,
    required this.uri,
    required this.protocol,
    required this.createdAt,
    this.subscriptionUrl,
  });

  factory ServerModel.fromUri(
    String uri, {
    String? name,
    String? protocol,
    String? id,
    String? subscriptionUrl,
  }) {
    final value = uri.trim();
    final detectedProtocol = value.split('://').first.toUpperCase();
    final resolvedProtocol = protocol ?? detectedProtocol;

    return ServerModel(
      id: id ?? DateTime.now().microsecondsSinceEpoch.toString(),
      name: name?.trim().isNotEmpty == true
          ? name!.trim()
          : 'New $resolvedProtocol Server',
      uri: value,
      protocol: resolvedProtocol,
      createdAt: DateTime.now(),
      subscriptionUrl: subscriptionUrl,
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
    );
  }

  ServerModel copyWith({String? name}) {
    return ServerModel(
      id: id,
      name: name ?? this.name,
      uri: uri,
      protocol: protocol,
      createdAt: createdAt,
      subscriptionUrl: subscriptionUrl,
    );
  }
}
