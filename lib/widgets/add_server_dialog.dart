import 'package:flutter/cupertino.dart';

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
                      color: context.nexoColors.selectedSurface,
                      borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                    ),
                    child: Icon(
                      CupertinoIcons.link,
                      color: context.nexoColors.accent,
                      size: 21,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Import manually',
                          style: TextStyle(
                            color: context.nexoColors.ink,
                            fontSize: 17,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        SizedBox(height: 3),
                        Text(
                          'Enter a configuration link or profile text',
                          style: TextStyle(
                            color: context.nexoColors.secondary,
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
                    child: Icon(
                      CupertinoIcons.xmark_circle_fill,
                      color: context.nexoColors.secondary,
                      size: 22,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 18),
              Text(
                'CONFIGURATION',
                style: TextStyle(
                  color: context.nexoColors.secondary,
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
                style: TextStyle(
                  color: context.nexoColors.ink,
                  fontSize: 13,
                  height: 1.4,
                ),
                placeholder:
                    'Enter a configuration link, base64 text, Xray JSON, Clash YAML or sing-box JSON.',
                placeholderStyle: TextStyle(
                  color: context.nexoColors.secondary,
                  fontSize: 12,
                  height: 1.4,
                ),
                decoration: BoxDecoration(
                  color: context.nexoColors.background,
                  borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  border: Border.all(color: context.nexoColors.separator),
                ),
              ),
              const SizedBox(height: 16),
              SizedBox(
                width: double.infinity,
                child: CupertinoButton.filled(
                  padding: const EdgeInsets.symmetric(vertical: 13),
                  borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  onPressed: () => Navigator.pop(context, _controller.text.trim()),
                  child: Text(
                    'Import configuration',
                    style: TextStyle(
                      color: context.nexoColors.onAccent,
                      fontSize: 15,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              ),
              const SizedBox(height: 10),
              Center(
                child: Text(
                  'Links · Subscriptions · Xray JSON · Clash YAML · sing-box JSON · WireGuard*',
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    color: context.nexoColors.secondary,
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


class SubscriptionUrlDialog extends StatefulWidget {
  const SubscriptionUrlDialog({super.key});

  @override
  State<SubscriptionUrlDialog> createState() => _SubscriptionUrlDialogState();
}

class _SubscriptionUrlDialogState extends State<SubscriptionUrlDialog> {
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

  @override
  Widget build(BuildContext context) {
    return CupertinoPopupSurface(
      isSurfacePainted: true,
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 440),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(20, 20, 20, 16),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'Import subscription',
                style: TextStyle(
                  color: context.nexoColors.ink,
                  fontSize: 18,
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: 8),
              Text(
                'Paste the subscription URL provided by your service.',
                style: TextStyle(color: context.nexoColors.secondary, fontSize: 13),
              ),
              const SizedBox(height: 18),
              CupertinoTextField(
                controller: _controller,
                autofocus: true,
                keyboardType: TextInputType.url,
                textInputAction: TextInputAction.done,
                placeholder: 'https://example.com/subscription',
                padding: const EdgeInsets.all(14),
                style: TextStyle(color: context.nexoColors.ink, fontSize: 14),
                decoration: BoxDecoration(
                  color: context.nexoColors.background,
                  borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                  border: Border.all(color: context.nexoColors.separator),
                ),
                onSubmitted: (value) {
                  if (value.trim().isNotEmpty) {
                    Navigator.pop(context, value.trim());
                  }
                },
              ),
              const SizedBox(height: 16),
              Row(
                children: [
                  Expanded(
                    child: CupertinoButton(
                      onPressed: () => Navigator.pop(context),
                      child: Text('Cancel'),
                    ),
                  ),
                  Expanded(
                    child: CupertinoButton.filled(
                      borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
                      onPressed: () {
                        final value = _controller.text.trim();
                        if (value.isNotEmpty) Navigator.pop(context, value);
                      },
                      child: Text('Import'),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}
