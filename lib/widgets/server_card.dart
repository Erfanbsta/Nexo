import 'package:flutter/cupertino.dart';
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
  final VoidCallback? onToggleFavorite;
  final bool reduceMotion;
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
    this.onToggleFavorite,
    this.reduceMotion = false,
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
            duration: reduceMotion ? Duration.zero : NexoDesign.motionStandard,
            curve: NexoDesign.curve,
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
            decoration: BoxDecoration(
              color: selected ? context.nexoColors.selectedSurface : context.nexoColors.surface,
              borderRadius: BorderRadius.circular(17),
              border: Border.all(
                color: selected ? context.nexoColors.accent.withValues(alpha: .42) : context.nexoColors.separator,
                width: selected ? 1.25 : .8,
              ),
              boxShadow: selected
                  ? [BoxShadow(color: context.nexoColors.accent.withValues(alpha: .055), blurRadius: 14, offset: const Offset(0, 4))]
                  : const [],
            ),
            child: Row(
              children: [
                AnimatedContainer(
                  duration: NexoDesign.motionStandard,
                  width: 38,
                  height: 38,
                  decoration: BoxDecoration(
                    color: selected ? context.nexoColors.accent.withValues(alpha: .12) : context.nexoColors.subtleSurface,
                    shape: BoxShape.circle,
                  ),
                  child: Icon(
                    Icons.public_rounded,
                    color: context.nexoColors.accent,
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
                        style: TextStyle(
                          color: context.nexoColors.ink,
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
                        style: TextStyle(
                          color: context.nexoColors.secondary,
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
                  Padding(
                    padding: EdgeInsets.only(right: 3),
                    child: Icon(Icons.check_circle, color: context.nexoColors.accent, size: 19),
                  ),
                Semantics(
                  button: true,
                  label: 'Server actions',
                  child: CupertinoButton(
                    padding: const EdgeInsets.all(6),
                    minSize: 0,
                    onPressed: () => showCupertinoModalPopup<void>(
                      context: context,
                      builder: (sheetContext) => CupertinoActionSheet(
                        title: Text(server.name),
                        actions: [
                          if (onToggleFavorite != null)
                            CupertinoActionSheetAction(
                              onPressed: () { Navigator.pop(sheetContext); onToggleFavorite!.call(); },
                              child: Text(server.isFavorite ? 'Remove from favorites' : 'Add to favorites'),
                            ),
                          CupertinoActionSheetAction(
                            onPressed: () { Navigator.pop(sheetContext); onRename(); },
                            child: Text('Rename'),
                          ),
                          CupertinoActionSheetAction(
                            onPressed: () { Navigator.pop(sheetContext); onDuplicate(); },
                            child: Text('Duplicate'),
                          ),
                          CupertinoActionSheetAction(
                            onPressed: () { Navigator.pop(sheetContext); onGroup(); },
                            child: Text('Move to group'),
                          ),
                          if (server.subscriptionUrl != null && onToggleInsecureCertificate != null)
                            CupertinoActionSheetAction(
                              onPressed: () { Navigator.pop(sheetContext); onToggleInsecureCertificate!.call(); },
                              child: Text(allowInsecureCertificate ? 'Disable insecure certificate' : 'Allow insecure certificate'),
                            ),
                          if (onCopyLink != null)
                            CupertinoActionSheetAction(
                              onPressed: () { Navigator.pop(sheetContext); onCopyLink!.call(); },
                              child: Text(server.rawInput == null ? 'Copy generated configuration' : 'Copy original link'),
                            ),
                          if (onShowQr != null)
                            CupertinoActionSheetAction(
                              onPressed: () { Navigator.pop(sheetContext); onShowQr!.call(); },
                              child: Text('Show QR code'),
                            ),
                          CupertinoActionSheetAction(
                            isDestructiveAction: true,
                            onPressed: () { Navigator.pop(sheetContext); onDelete(); },
                            child: Text('Delete'),
                          ),
                        ],
                        cancelButton: CupertinoActionSheetAction(
                          onPressed: () => Navigator.pop(sheetContext),
                          child: Text('Cancel'),
                        ),
                      ),
                    ),
                    child: Icon(CupertinoIcons.ellipsis, color: context.nexoColors.secondary, size: 21),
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
        style: TextStyle(
          color: context.nexoColors.secondary,
          fontSize: 12,
          fontWeight: FontWeight.w600,
        ),
      );
}
