import 'package:flutter/material.dart';

import '../models/server_model.dart';
import '../theme/nexo_design.dart';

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
    return Semantics(
      button: true,
      onTap: onTap,
      explicitChildNodes: true,
      label: '${server.name}, ${server.protocol}${selected ? ', selected' : ''}',
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
          child: AnimatedContainer(
            duration: NexoDesign.motionStandard,
            curve: NexoDesign.curve,
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
            decoration: BoxDecoration(
              color: NexoDesign.surface,
              borderRadius: BorderRadius.circular(17),
              border: Border.all(
                color: selected ? NexoDesign.accent.withValues(alpha: .42) : NexoDesign.separator,
                width: selected ? 1.25 : .8,
              ),
              boxShadow: selected
                  ? [BoxShadow(color: NexoDesign.accent.withValues(alpha: .055), blurRadius: 14, offset: const Offset(0, 4))]
                  : const [],
            ),
            child: Row(
              children: [
                AnimatedContainer(
                  duration: NexoDesign.motionStandard,
                  width: 38,
                  height: 38,
                  decoration: BoxDecoration(
                    color: selected ? NexoDesign.accent.withValues(alpha: .12) : const Color(0xFFF2F2F7),
                    shape: BoxShape.circle,
                  ),
                  child: Icon(
                    Icons.public_rounded,
                    color: NexoDesign.accent,
                    size: 20,
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        server.name,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          color: NexoDesign.ink,
                          fontSize: 15,
                          letterSpacing: -.15,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 3),
                      Text(
                        server.groupName == null || server.groupName!.isEmpty
                            ? server.protocol
                            : '${server.protocol}  ·  ${server.groupName}',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          color: NexoDesign.secondary,
                          fontSize: 12,
                          fontWeight: FontWeight.w500,
                        ),
                      ),
                    ],
                  ),
                ),
                if (pingText != null)
                  Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: pingTooltip == null
                        ? _DelayLabel(text: pingText!)
                        : Tooltip(
                            message: pingTooltip!,
                            child: _DelayLabel(text: pingText!),
                          ),
                  ),
                if (selected)
                  const Padding(
                    padding: EdgeInsets.only(right: 3),
                    child: Icon(Icons.check_circle, color: NexoDesign.accent, size: 19),
                  ),
                PopupMenuButton<String>(
                  tooltip: 'Server actions',
                  color: NexoDesign.surface,
                  iconColor: NexoDesign.secondary,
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
                    const PopupMenuItem(value: 'rename', child: ListTile(dense: true, leading: Icon(Icons.edit_outlined), title: Text('Rename'))),
                    const PopupMenuItem(value: 'duplicate', child: ListTile(dense: true, leading: Icon(Icons.copy_rounded), title: Text('Duplicate'))),
                    const PopupMenuItem(value: 'group', child: ListTile(dense: true, leading: Icon(Icons.folder_outlined), title: Text('Move to group'))),
                    if (server.subscriptionUrl != null && onToggleInsecureCertificate != null)
                      PopupMenuItem(
                        value: 'toggle_insecure',
                        child: ListTile(
                          dense: true,
                          leading: const Icon(Icons.verified_user_outlined),
                          title: Text(allowInsecureCertificate ? 'Disable insecure certificate' : 'Allow insecure certificate'),
                        ),
                      ),
                    if (onCopyLink != null)
                      PopupMenuItem(
                        value: 'copy',
                        child: ListTile(
                          dense: true,
                          leading: const Icon(Icons.content_copy_rounded),
                          title: Text(server.rawInput == null ? 'Copy generated configuration' : 'Copy original link'),
                        ),
                      ),
                    if (onShowQr != null)
                      const PopupMenuItem(value: 'qr', child: ListTile(dense: true, leading: Icon(Icons.qr_code_rounded), title: Text('Show QR code'))),
                    const PopupMenuItem(value: 'delete', child: ListTile(dense: true, leading: Icon(Icons.delete_outline_rounded, color: NexoDesign.danger), title: Text('Delete'))),
                  ],
                  child: const Padding(
                    padding: EdgeInsets.all(6),
                    child: Icon(Icons.more_vert_rounded, color: NexoDesign.secondary, size: 19),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _DelayLabel extends StatelessWidget {
  const _DelayLabel({required this.text});
  final String text;

  @override
  Widget build(BuildContext context) => Text(
        text,
        style: const TextStyle(
          color: NexoDesign.secondary,
          fontSize: 12,
          fontWeight: FontWeight.w600,
        ),
      );
}
