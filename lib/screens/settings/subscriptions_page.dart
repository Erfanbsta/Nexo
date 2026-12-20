import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../../theme/ios_tokens.dart';
import '../../widgets/ios_settings.dart';

class SubscriptionsPage extends StatefulWidget {
  const SubscriptionsPage({
    super.key,
    required this.initialUserAgent,
    required this.onSave,
  });

  final String initialUserAgent;
  final Future<void> Function(String) onSave;

  @override
  State<SubscriptionsPage> createState() => _SubscriptionsPageState();
}

class _SubscriptionsPageState extends State<SubscriptionsPage> {
  late final TextEditingController _controller;
  late final FocusNode _focusNode;
  bool _saving = false;
  String _savedValue = '';

  @override
  void initState() {
    super.initState();
    _savedValue = widget.initialUserAgent;
    _controller = TextEditingController(text: widget.initialUserAgent);
    _focusNode = FocusNode()..addListener(_handleFocusChange);
  }

  @override
  void dispose() {
    _focusNode.removeListener(_handleFocusChange);
    _focusNode.dispose();
    _controller.dispose();
    super.dispose();
  }

  void _handleFocusChange() {
    if (!_focusNode.hasFocus) _saveIfChanged();
  }

  Future<void> _saveIfChanged() async {
    final value = _controller.text.trim();
    if (_saving || value == _savedValue) return;
    setState(() => _saving = true);
    try {
      await widget.onSave(value);
      if (!mounted) return;
      setState(() => _savedValue = value);
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not save User-Agent: $error')),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return IosPage(
      title: 'Subscriptions',
      showBackButton: true,
      slivers: [
        SliverPadding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              header: 'Subscription User-Agent',
              footer: 'Some subscription providers require a specific User-Agent. Leave this field empty to use the platform default. Changes are saved when you submit the field or leave it.',
              children: [
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
                  child: CupertinoTextField(
                    controller: _controller,
                    focusNode: _focusNode,
                    enabled: !_saving,
                    placeholder: 'NekoBox/1.4.2',
                    maxLength: 256,
                    maxLines: 1,
                    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
                    decoration: BoxDecoration(
                      color: context.iosBackground,
                      borderRadius: BorderRadius.circular(12),
                    ),
                    style: TextStyle(color: context.iosLabel, fontSize: 16),
                    placeholderStyle: TextStyle(color: context.iosSecondary, fontSize: 16),
                    textCapitalization: TextCapitalization.none,
                    autocorrect: false,
                    onSubmitted: (_) => _saveIfChanged(),
                  ),
                ),
              ],
            ),
          ),
        ),
        if (_saving)
          SliverToBoxAdapter(
            child: Padding(
              padding: EdgeInsets.symmetric(horizontal: 32),
              child: Row(
                children: [
                  CupertinoActivityIndicator(),
                  SizedBox(width: 8),
                  Text('Saving…', style: TextStyle(color: context.iosSecondary, fontSize: 13)),
                ],
              ),
            ),
          ),
      ],
    );
  }
}
