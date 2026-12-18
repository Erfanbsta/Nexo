import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import '../models/server_model.dart';

class ServerCard extends StatelessWidget {
  final ServerModel server;
  final bool selected;
  final String? pingText;
  final String? pingTooltip;
  final VoidCallback onTap;
  final VoidCallback onDelete;
  final VoidCallback onRename;
  final VoidCallback onDuplicate;
  final VoidCallback onGroup;
  final bool allowInsecureCertificate;
  final VoidCallback? onToggleInsecureCertificate;
  final VoidCallback? onCopyLink;
  final VoidCallback? onShowQr;

  const ServerCard({
    super.key,
    required this.server,
    required this.selected,
    this.pingText,
    this.pingTooltip,
    required this.onTap,
    required this.onDelete,
    required this.onRename,
    required this.onDuplicate,
    required this.onGroup,
    this.allowInsecureCertificate = false,
    this.onToggleInsecureCertificate,
    this.onCopyLink,
    this.onShowQr,
  });

  @override
  Widget build(BuildContext context) {
    const accent = Color(0xFF1672E8);
    const muted = Color(0xFF7B8798);
    return ClipRRect(
      borderRadius: BorderRadius.circular(16),
      child: BackdropFilter(
        filter: ui.ImageFilter.blur(sigmaX: 15, sigmaY: 15),
        child: Material(
          color: Colors.transparent,
      child: Semantics(
        button: true,
        onTap: onTap,
        explicitChildNodes: true,
        label: '${server.name}, ${server.protocol}${selected ? ', selected' : ''}',
        child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(16),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 280),
          curve: Curves.easeOutCubic,
          padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 9),
          decoration: BoxDecoration(
            color: selected
                ? const Color(0xFFEAF2FF)
                : Colors.white,
            borderRadius: BorderRadius.circular(16),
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
                width: 36,
                height: 36,
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: selected
                        ? const [Color(0xFF4598FF), Color(0xFF1672E8)]
                        : const [Color(0xFFEAF2FF), Color(0xFFDCEBFF)],
                  ),
                  borderRadius: BorderRadius.circular(12),
                  boxShadow: [
                    BoxShadow(
                      color: accent.withValues(alpha: selected ? 0.24 : 0.08),
                      blurRadius: 14,
                    ),
                  ],
                ),
                child: Icon(
                  Icons.public_rounded,
                  color: selected ? Colors.white : accent,
                  size: 20,
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      server.name,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: Color(0xFF17243A),
                        fontSize: 13,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      server.groupName == null || server.groupName!.isEmpty
                          ? server.protocol
                          : '${server.protocol}  ·  ${server.groupName}',
                      style: const TextStyle(
                        color: muted,
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ),
              if (pingText != null)
                Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: pingTooltip == null
                      ? Text(
                          pingText!,
                          style: const TextStyle(color: muted, fontSize: 12, fontWeight: FontWeight.w700),
                        )
                      : Tooltip(
                          message: pingTooltip!,
                          child: Text(
                            pingText!,
                            style: const TextStyle(color: muted, fontSize: 12, fontWeight: FontWeight.w700),
                          ),
                        ),
                ),
              if (selected)
                const Padding(
                  padding: EdgeInsets.only(right: 3),
                  child: Icon(
                    Icons.check_circle_rounded,
                    color: Color(0xFF62A5FF),
                    size: 18,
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
                    case 'copy':
                      onCopyLink?.call();
                    case 'qr':
                      onShowQr?.call();
                    case 'toggle_insecure':
                      onToggleInsecureCertificate?.call();
                  }
                },
                itemBuilder: (context) => [
                  const PopupMenuItem(
                    value: 'rename',
                    child: ListTile(
                      dense: true,
                      leading: Icon(Icons.edit_outlined),
                      title: Text('Rename'),
                    ),
                  ),
                  const PopupMenuItem(
                    value: 'duplicate',
                    child: ListTile(
                      dense: true,
                      leading: Icon(Icons.copy_rounded),
                      title: Text('Duplicate'),
                    ),
                  ),
                  const PopupMenuItem(
                    value: 'group',
                    child: ListTile(
                      dense: true,
                      leading: Icon(Icons.folder_outlined),
                      title: Text('Move to group'),
                    ),
                  ),
                  if (server.subscriptionUrl != null &&
                      onToggleInsecureCertificate != null)
                    PopupMenuItem(
                      value: 'toggle_insecure',
                      child: ListTile(
                        dense: true,
                        leading: const Icon(Icons.verified_user_outlined),
                        title: Text(
                          allowInsecureCertificate
                              ? 'Disable insecure certificate'
                              : 'Allow insecure certificate',
                        ),
                      ),
                    ),
                  if (onCopyLink != null)
                    PopupMenuItem(
                      value: 'copy',
                      child: ListTile(
                        dense: true,
                        leading: const Icon(Icons.content_copy_rounded),
                        title: Text(
                          server.rawInput == null
                              ? 'Copy generated configuration'
                              : 'Copy original link',
                        ),
                      ),
                    ),
                  if (onShowQr != null)
                    const PopupMenuItem(
                      value: 'qr',
                      child: ListTile(
                        dense: true,
                        leading: Icon(Icons.qr_code_rounded),
                        title: Text('Show QR code'),
                      ),
                    ),
                  const PopupMenuItem(
                    value: 'delete',
                    child: ListTile(
                      dense: true,
                      leading: Icon(Icons.delete_outline_rounded, color: Colors.red),
                      title: Text('Delete'),
                    ),
                  ),
                ],
                child: const Padding(
                  padding: EdgeInsets.all(6),
                  child: Icon(Icons.more_vert_rounded, color: muted, size: 19),
                ),
              ),

            ],
              ),
            ),
            ),
          ),
        ),
      ),
    );
  }
}
