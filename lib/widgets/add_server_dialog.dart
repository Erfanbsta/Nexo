import 'package:flutter/cupertino.dart';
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
      showCupertinoDialog<void>(
        context: context,
        builder: (dialogContext) => CupertinoAlertDialog(
          content: const Text('Clipboard is empty.'),
          actions: [
            CupertinoDialogAction(
              onPressed: () => Navigator.pop(dialogContext),
              child: const Text('OK'),
            ),
          ],
        ),
      );
      return;
    }
    _controller.text = value;
    _controller.selection = TextSelection.collapsed(offset: value.length);
  }

  @override
  Widget build(BuildContext context) {
    return CupertinoPopupSurface(
      isSurfacePainted: true,
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: 440,
          maxHeight: MediaQuery.sizeOf(context).height * .78,
        ),
        child: SingleChildScrollView(
          padding: const EdgeInsets.fromLTRB(20, 18, 20, 16),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Container(
                    width: 42,
                    height: 42,
                    decoration: BoxDecoration(
                      color: NexoDesign.selectedSurface,
                      borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                    ),
                    child: const Icon(
                      CupertinoIcons.link,
                      color: NexoDesign.accent,
                      size: 21,
                    ),
                  ),
                  const SizedBox(width: 12),
                  const Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Add configuration',
                          style: TextStyle(
                            color: NexoDesign.ink,
                            fontSize: 17,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        SizedBox(height: 3),
                        Text(
                          'Import a link, subscription or profile',
                          style: TextStyle(
                            color: NexoDesign.secondary,
                            fontSize: 12,
                          ),
                        ),
                      ],
                    ),
                  ),
                  CupertinoButton(
                    padding: const EdgeInsets.all(6),
                    minSize: 0,
                    onPressed: () => Navigator.pop(context),
                    child: const Icon(
                      CupertinoIcons.xmark_circle_fill,
                      color: NexoDesign.secondary,
                      size: 22,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 18),
              Align(
                alignment: Alignment.centerLeft,
                child: CupertinoButton(
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                  minSize: 0,
                  onPressed: _pasteClipboard,
                  child: const Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(CupertinoIcons.doc_on_clipboard, size: 17),
                      SizedBox(width: 7),
                      Text('Paste from clipboard'),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 8),
              const Text(
                'CONFIGURATION',
                style: TextStyle(
                  color: NexoDesign.secondary,
                  fontSize: 11,
                  letterSpacing: .9,
                  fontWeight: FontWeight.w600,
                ),
              ),
              const SizedBox(height: 8),
              CupertinoTextField(
                controller: _controller,
                autofocus: true,
                minLines: 4,
                maxLines: 7,
                padding: const EdgeInsets.all(14),
                style: const TextStyle(
                  color: NexoDesign.ink,
                  fontSize: 13,
                  height: 1.4,
                ),
                placeholder:
                    'Paste a link, subscription URL, base64, Xray JSON, Clash YAML or sing-box JSON. WireGuard profiles are imported through Clash or sing-box formats.',
                placeholderStyle: const TextStyle(
                  color: NexoDesign.secondary,
                  fontSize: 12,
                  height: 1.4,
                ),
                decoration: BoxDecoration(
                  color: NexoDesign.background,
                  borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  border: Border.all(color: NexoDesign.separator),
                ),
              ),
              const SizedBox(height: 16),
              SizedBox(
                width: double.infinity,
                child: CupertinoButton.filled(
                  padding: const EdgeInsets.symmetric(vertical: 13),
                  borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  onPressed: () => Navigator.pop(context, _controller.text.trim()),
                  child: const Text(
                    'Import configuration',
                    style: TextStyle(fontSize: 15, fontWeight: FontWeight.w600),
                  ),
                ),
              ),
              const SizedBox(height: 10),
              const Center(
                child: Text(
                  'Links · Subscriptions · Xray JSON · Clash YAML · sing-box JSON · WireGuard*',
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    color: NexoDesign.secondary,
                    fontSize: 11,
                    height: 1.35,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
