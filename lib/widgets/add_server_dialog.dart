import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../theme/nexo_design.dart';

class AddServerDialog extends StatefulWidget {
  const AddServerDialog({super.key});

  @override
  State<AddServerDialog> createState() => _AddServerDialogState();
}

class _AddServerDialogState extends State<AddServerDialog> {
  late final TextEditingController _controller;

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _pasteClipboard() async {
    final clipboardText = await Clipboard.getData(Clipboard.kTextPlain);
    if (!mounted) return;
    final value = clipboardText?.text?.trim();
    if (value == null || value.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Clipboard is empty.')),
      );
      return;
    }
    _controller.text = value;
    _controller.selection = TextSelection.collapsed(offset: value.length);
  }

  @override
  Widget build(BuildContext context) {
    return Dialog(
      backgroundColor: NexoDesign.surface,
      elevation: 0,
      insetPadding: const EdgeInsets.symmetric(horizontal: 22),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(NexoDesign.radiusLarge),
        side: const BorderSide(color: NexoDesign.separator),
      ),
      child: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Container(
                  width: 46,
                  height: 46,
                  decoration: BoxDecoration(
                    color: NexoDesign.selectedSurface,
                    borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  ),
                  child: const Icon(Icons.add_link_rounded, color: NexoDesign.accent, size: 23),
                ),
                const SizedBox(width: 13),
                const Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Add configuration',
                        style: TextStyle(color: NexoDesign.ink, fontSize: 17, fontWeight: FontWeight.w800),
                      ),
                      SizedBox(height: 3),
                      Text(
                        'Import links, subscriptions, JSON or YAML',
                        style: TextStyle(color: NexoDesign.secondary, fontSize: 12),
                      ),
                    ],
                  ),
                ),
                IconButton(
                  onPressed: () => Navigator.pop(context),
                  icon: const Icon(Icons.close_rounded, color: NexoDesign.secondary),
                ),
              ],
            ),
            const SizedBox(height: 18),
            Align(
              alignment: Alignment.centerLeft,
              child: OutlinedButton.icon(
                onPressed: _pasteClipboard,
                icon: const Icon(Icons.content_paste_rounded, size: 17),
                label: const Text('Paste from clipboard'),
              ),
            ),
            const SizedBox(height: 12),
            const Text(
              'CONFIGURATION LINK',
              style: TextStyle(color: NexoDesign.secondary, fontSize: 12, letterSpacing: 1.2, fontWeight: FontWeight.w800),
            ),
            const SizedBox(height: 10),
            TextField(
              controller: _controller,
              autofocus: true,
              minLines: 4,
              maxLines: 6,
              style: const TextStyle(color: NexoDesign.ink, fontSize: 12),
              decoration: InputDecoration(
                hintText: 'Paste a link, subscription URL, base64, Xray JSON, Clash YAML or sing-box JSON. WireGuard profiles are imported through Clash or sing-box formats.',
                hintStyle: const TextStyle(color: NexoDesign.secondary, fontSize: 12),
                filled: true,
                fillColor: NexoDesign.background,
                contentPadding: const EdgeInsets.all(16),
                border: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  borderSide: const BorderSide(color: NexoDesign.separator),
                ),
                enabledBorder: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  borderSide: const BorderSide(color: NexoDesign.separator),
                ),
                focusedBorder: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  borderSide: const BorderSide(color: NexoDesign.accent, width: 1.4),
                ),
              ),
            ),
            const SizedBox(height: 19),
            SizedBox(
              width: double.infinity,
              height: NexoDesign.controlHeight,
              child: FilledButton.icon(
                onPressed: () => Navigator.pop(context, _controller.text.trim()),
                icon: const Icon(Icons.download_rounded, size: 19),
                label: const Text(
                  'IMPORT CONFIGURATION',
                  style: TextStyle(fontSize: 12, fontWeight: FontWeight.w800, letterSpacing: .6),
                ),
                style: FilledButton.styleFrom(
                  backgroundColor: NexoDesign.accent,
                  foregroundColor: Colors.white,
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(NexoDesign.radiusMedium)),
                ),
              ),
            ),
            const SizedBox(height: 9),
            const Center(
              child: Text(
                'Links · Subscriptions · Xray JSON · Clash YAML · sing-box JSON · WireGuard*',
                style: TextStyle(color: NexoDesign.secondary, fontSize: 12),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
