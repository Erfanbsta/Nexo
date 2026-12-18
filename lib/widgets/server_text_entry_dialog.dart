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
    return AlertDialog(
      title: Text(widget.title),
      content: TextField(
        controller: _controller,
        autofocus: true,
        maxLength: widget.maxLength,
        decoration: InputDecoration(labelText: widget.label, hintText: widget.hint),
        onSubmitted: (value) => Navigator.pop(context, value.trim()),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('Cancel'),
        ),
        if (widget.allowClear)
          TextButton(
            onPressed: () => Navigator.pop(context, ''),
            child: const Text('Remove group'),
          ),
        FilledButton(
          onPressed: () => Navigator.pop(context, _controller.text.trim()),
          child: Text(widget.saveLabel),
        ),
      ],
    );
  }
}
