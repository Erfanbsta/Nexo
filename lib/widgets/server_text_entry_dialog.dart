import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

class ServerTextEntryDialog extends StatefulWidget {
  const ServerTextEntryDialog({
    super.key,
    required this.title,
    required this.label,
    required this.initialValue,
    required this.maxLength,
    this.hint,
    this.saveLabel = 'Save',
    this.allowClear = false,
  });

  final String title;
  final String label;
  final String initialValue;
  final int maxLength;
  final String? hint;
  final String saveLabel;
  final bool allowClear;

  @override
  State<ServerTextEntryDialog> createState() => _ServerTextEntryDialogState();
}

class _ServerTextEntryDialogState extends State<ServerTextEntryDialog> {
  late final TextEditingController _controller;

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController(text: widget.initialValue);
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return CupertinoAlertDialog(
      title: Text(widget.title),
      content: Padding(
        padding: const EdgeInsets.only(top: 14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Align(
              alignment: Alignment.centerLeft,
              child: Text(
                widget.label,
                style: const TextStyle(fontSize: 13, color: CupertinoColors.secondaryLabel),
              ),
            ),
            const SizedBox(height: 7),
            CupertinoTextField(
              controller: _controller,
              autofocus: true,
              maxLength: widget.maxLength,
              padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 10),
              placeholder: widget.hint,
              onSubmitted: (value) => Navigator.pop(context, value.trim()),
            ),
          ],
        ),
      ),
      actions: [
        CupertinoDialogAction(
          onPressed: () => Navigator.pop(context),
          child: const Text('Cancel'),
        ),
        if (widget.allowClear)
          CupertinoDialogAction(
            isDestructiveAction: true,
            onPressed: () => Navigator.pop(context, ''),
            child: const Text('Remove group'),
          ),
        CupertinoDialogAction(
          isDefaultAction: true,
          onPressed: () => Navigator.pop(context, _controller.text.trim()),
          child: Text(widget.saveLabel),
        ),
      ],
    );
  }
}
