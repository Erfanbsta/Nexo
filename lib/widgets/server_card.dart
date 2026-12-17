import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import '../models/server_model.dart';

class ServerCard extends StatelessWidget {
  final ServerModel server;
  final bool selected;
  final VoidCallback onTap;
  final VoidCallback onDelete;
  final VoidCallback onRename;
  final VoidCallback onDuplicate;
  final VoidCallback onGroup;

  const ServerCard({
    super.key,
    required this.server,
    required this.selected,
    required this.onTap,
    required this.onDelete,
    required this.onRename,
    required this.onDuplicate,
    required this.onGroup,
  });

  @override
  Widget build(BuildContext context) {
    const accent = Color(0xFF1672E8);
    const muted = Color(0xFF7B8798);
    return ClipRRect(
      borderRadius: BorderRadius.circular(22),
      child: BackdropFilter(
        filter: ui.ImageFilter.blur(sigmaX: 15, sigmaY: 15),
        child: Material(
          color: Colors.transparent,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(22),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 280),
          curve: Curves.easeOutCubic,
          padding: const EdgeInsets.all(16),
          decoration: BoxDecoration(
            color: selected
                ? const Color(0xFFEAF2FF)
                : Colors.white,
            borderRadius: BorderRadius.circular(22),
            border: Border.all(
              color: selected
                  ? accent.withValues(alpha: 0.48)
                  : const Color(0xFFE4EAF2),
              width: selected ? 1.4 : 1,
            ),
            boxShadow: [
              if (selected)
                BoxShadow(
                  color: accent.withValues(alpha: 0.13),
                  blurRadius: 24,
                  spreadRadius: 1,
                ),
            ],
          ),
          child: Row(
            children: [
              AnimatedContainer(
                duration: const Duration(milliseconds: 280),
                width: 48,
                height: 48,
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: selected
                        ? const [Color(0xFF4598FF), Color(0xFF1672E8)]
                        : const [Color(0xFFEAF2FF), Color(0xFFDCEBFF)],
                  ),
                  borderRadius: BorderRadius.circular(16),
                  boxShadow: [
                    BoxShadow(
                      color: accent.withValues(alpha: selected ? 0.24 : 0.08),
                      blurRadius: 14,
                    ),
                  ],
                ),
                child: const Icon(
                  Icons.public_rounded,
                  color: selected ? Colors.white : accent,
                  size: 25,
                ),
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      server.name,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: Color(0xFFF2F7FF),
                        fontSize: 14,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      server.groupName == null || server.groupName!.isEmpty
                          ? server.protocol
                          : '${server.protocol}  ·  ${server.groupName}',
                      style: const TextStyle(
                        color: const Color(0xFF7B8798),
                        fontSize: 11,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ),
              if (selected)
                const Padding(
                  padding: EdgeInsets.only(right: 3),
                  child: Icon(
                    Icons.check_circle_rounded,
                    color: Color(0xFF62A5FF),
                    size: 22,
                  ),
                ),
              PopupMenuButton<String>(
                tooltip: 'Server actions',
                color: Colors.white,
                iconColor: muted,
                onSelected: (action) {
                  switch (action) {
                    case 'rename':
                      onRename();
                    case 'duplicate':
                      onDuplicate();
                    case 'group':
                      onGroup();
                    case 'delete':
                      onDelete();
                  }
                },
                itemBuilder: (context) => const [
                  PopupMenuItem(
                    value: 'rename',
                    child: ListTile(
                      dense: true,
                      leading: Icon(Icons.edit_outlined),
                      title: Text('Rename'),
                    ),
                  ),
                  PopupMenuItem(
                    value: 'duplicate',
                    child: ListTile(
                      dense: true,
                      leading: Icon(Icons.copy_rounded),
                      title: Text('Duplicate'),
                    ),
                  ),
                  PopupMenuItem(
                    value: 'group',
                    child: ListTile(
                      dense: true,
                      leading: Icon(Icons.folder_outlined),
                      title: Text('Move to group'),
                    ),
                  ),
                  PopupMenuItem(
                    value: 'delete',
                    child: ListTile(
                      dense: true,
                      leading: Icon(Icons.delete_outline_rounded, color: Colors.red),
                      title: Text('Delete'),
                    ),
                  ),
                ],
                child: const Padding(
                  padding: EdgeInsets.all(8),
                  child: Icon(Icons.more_vert_rounded, color: muted, size: 22),
                ),
              ),
            ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
