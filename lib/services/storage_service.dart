import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../models/server_model.dart';

class StorageService {
  static const String _serversKey = 'nexo_servers';
  static const String _selectedKey = 'nexo_selected_server';
  static const String _backupKey = 'nexo_servers_unreadable_backup';

  /// Loads saved servers.
  ///
  /// Entries that cannot be read are skipped instead of discarding everything.
  /// If the whole list is unreadable, the raw data is copied to a backup key
  /// before it can be overwritten by a later save.
  Future<List<ServerModel>> loadServers() async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_serversKey);

    if (raw == null || raw.isEmpty) {
      return [];
    }

    final dynamic decoded;

    try {
      decoded = jsonDecode(raw);
    } catch (_) {
      await prefs.setString(_backupKey, raw);
      debugPrint('Saved configurations were unreadable; backup kept.');
      return [];
    }

    if (decoded is! List) {
      await prefs.setString(_backupKey, raw);
      debugPrint('Saved configurations had an unexpected format; backup kept.');
      return [];
    }

    final servers = <ServerModel>[];
    var skipped = 0;

    for (final item in decoded) {
      try {
        servers.add(
          ServerModel.fromJson(Map<String, dynamic>.from(item as Map)),
        );
      } catch (_) {
        skipped++;
      }
    }

    if (skipped > 0) {
      await prefs.setString(_backupKey, raw);
      debugPrint('$skipped saved configuration(s) could not be read.');
    }

    return servers;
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
