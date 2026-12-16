
class ServerModel {
  final String id;
  final String name;
  final String uri;
  final String protocol;
  final DateTime createdAt;
  final String? subscriptionUrl;
  final String? groupName;

  const ServerModel({
    required this.id,
    required this.name,
    required this.uri,
    required this.protocol,
    required this.createdAt,
    this.subscriptionUrl,
    this.groupName,
  });

  factory ServerModel.fromUri(
    String uri, {
    String? name,
    String? protocol,
    String? id,
    String? subscriptionUrl,
    String? groupName,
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
      groupName: groupName,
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
      'groupName': groupName,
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
      groupName: json['groupName'] as String?,
    );
  }

  ServerModel copyWith({String? name, String? groupName, bool clearGroupName = false}) {
    return ServerModel(
      id: id,
      name: name ?? this.name,
      uri: uri,
      protocol: protocol,
      createdAt: createdAt,
      subscriptionUrl: subscriptionUrl,
      groupName: clearGroupName ? null : (groupName ?? this.groupName),
    );
  }
}
