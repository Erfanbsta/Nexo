
import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import '../models/server_model.dart';

class StorageService {
  static const String _serversKey = 'nexo_servers';
  static const String _selectedKey = 'nexo_selected_server';

  Future<List<ServerModel>> loadServers() async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_serversKey);

    if (raw == null || raw.isEmpty) {
      return [];
    }

    try {
      final List<dynamic> decoded = jsonDecode(raw);

      return decoded
          .map(
            (item) => ServerModel.fromJson(
              Map<String, dynamic>.from(item as Map),
            ),
          )
          .toList();
    } catch (_) {
      return [];
    }
  }

  Future<void> saveServers(List<ServerModel> servers) async {
    final prefs = await SharedPreferences.getInstance();

    final raw = jsonEncode(
      servers.map((server) => server.toJson()).toList(),
    );

    await prefs.setString(_serversKey, raw);
  }

  Future<String?> loadSelectedServer() async {
    final prefs = await SharedPreferences.getInstance();
    return prefs.getString(_selectedKey);
  }

  Future<void> saveSelectedServer(String? id) async {
    final prefs = await SharedPreferences.getInstance();

    if (id == null) {
      await prefs.remove(_selectedKey);
    } else {
      await prefs.setString(_selectedKey, id);
    }
  }
}
