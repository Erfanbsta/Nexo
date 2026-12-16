
class ServerModel {
  final String id;
  final String name;
  final String uri;
  final String protocol;
  final DateTime createdAt;

  const ServerModel({
    required this.id,
    required this.name,
    required this.uri,
    required this.protocol,
    required this.createdAt,
  });

  factory ServerModel.fromUri(String uri) {
    final value = uri.trim();
    final protocol = value.split('://').first.toUpperCase();

    return ServerModel(
      id: DateTime.now().microsecondsSinceEpoch.toString(),
      name: 'New $protocol Server',
      uri: value,
      protocol: protocol,
      createdAt: DateTime.now(),
    );
  }

  Map<String, dynamic> toJson() {
    return {
      'id': id,
      'name': name,
      'uri': uri,
      'protocol': protocol,
      'createdAt': createdAt.toIso8601String(),
    };
  }

  factory ServerModel.fromJson(Map<String, dynamic> json) {
    return ServerModel(
      id: json['id'] as String,
      name: json['name'] as String,
      uri: json['uri'] as String,
      protocol: json['protocol'] as String,
      createdAt: DateTime.parse(json['createdAt'] as String),
    );
  }

  ServerModel copyWith({String? name}) {
    return ServerModel(
      id: id,
      name: name ?? this.name,
      uri: uri,
      protocol: protocol,
      createdAt: createdAt,
    );
  }
}
