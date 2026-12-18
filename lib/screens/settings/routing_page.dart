import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../../services/routing_profile_customizer.dart';
import '../../theme/ios_tokens.dart';
import '../../widgets/ios_settings.dart';

class RoutingPage extends StatefulWidget {
  const RoutingPage({
    super.key,
    required this.initialText,
    required this.onSave,
    required this.enabled,
  });

  final String initialText;
  final Future<void> Function(String) onSave;
  final bool enabled;

  @override
  State<RoutingPage> createState() => _RoutingPageState();
}

class _RoutingPageState extends State<RoutingPage> {
  late final TextEditingController _controller;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController(text: widget.initialText);
    _controller.addListener(_refreshValidation);
  }

  @override
  void dispose() {
    _controller.removeListener(_refreshValidation);
    _controller.dispose();
    super.dispose();
  }

  void _refreshValidation() {
    if (mounted) setState(() {});
  }

  ({int line, String message})? get _validationError {
    final lines = _controller.text.split(RegExp(r'\r?\n'));
    var ruleCount = 0;
    for (var i = 0; i < lines.length; i++) {
      final line = lines[i].trim();
      if (line.isEmpty || line.startsWith('#')) continue;
      ruleCount++;
      try {
        NexoRoutingRule.parseLine(line);
      } catch (error) {
        return (line: i + 1, message: error.toString().replaceFirst('FormatException: ', ''));
      }
      if (ruleCount > 100) {
        return (line: i + 1, message: 'You can add up to 100 routing rules.');
      }
    }
    return null;
  }

  void _insertPresets() {
    const presets = 'geoip:private => direct\ngeosite:category-ads-all => block';
    final current = _controller.text.trimRight();
    final existing = current.isEmpty ? '' : '$current\n';
    _controller.text = '$existing$presets';
    _controller.selection = TextSelection.collapsed(offset: _controller.text.length);
  }

  Future<void> _save() async {
    if (_saving || !widget.enabled) return;
    final error = _validationError;
    if (error != null) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Line ${error.line}: ${error.message}')),
      );
      return;
    }
    setState(() => _saving = true);
    try {
      final value = _controller.text.trim();
      NexoRoutingRule.parseText(value);
      await widget.onSave(value);
      if (!mounted) return;
      Navigator.of(context).pop();
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not save routing rules: $error')),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final error = _validationError;
    return IosPage(
      title: 'Routing rules',
      showBackButton: true,
      actions: [
        CupertinoButton(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          onPressed: _saving || !widget.enabled || error != null ? null : _save,
          child: _saving
              ? const CupertinoActivityIndicator()
              : const Text('Done', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
        ),
      ],
      slivers: [
        SliverPadding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              header: 'Custom rules',
              footer: 'One rule per line. Rules are evaluated before imported profile rules. Matchers: domain, full, keyword, regexp, ip, geoip, geosite. Actions: proxy, direct, block.',
              children: [
                Padding(
                  padding: const EdgeInsets.all(16),
                  child: TextField(
                    controller: _controller,
                    enabled: widget.enabled && !_saving,
                    minLines: 8,
                    maxLines: 16,
                    autocorrect: false,
                    enableSuggestions: false,
                    keyboardType: TextInputType.multiline,
                    style: const TextStyle(
                      color: iosLabel,
                      fontSize: 14,
                      fontFamily: 'monospace',
                      height: 1.5,
                    ),
                    decoration: const InputDecoration(
                      hintText: 'domain:example.com => direct\nip:192.168.1.0/24 => proxy\ngeosite:category-ads-all => block',
                      hintStyle: TextStyle(color: iosGray, fontSize: 14, fontFamily: 'monospace'),
                      border: InputBorder.none,
                      contentPadding: EdgeInsets.zero,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
        SliverToBoxAdapter(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(32, 0, 32, 16),
            child: Row(
              children: [
                CupertinoButton(
                  padding: EdgeInsets.zero,
                  onPressed: _saving || !widget.enabled ? null : _insertPresets,
                  child: const Text('Presets', style: TextStyle(fontSize: 15)),
                ),
                const Spacer(),
                if (error != null)
                  Expanded(
                    child: Text(
                      'Line ${error.line}: ${error.message}',
                      textAlign: TextAlign.end,
                      style: const TextStyle(color: Color(0xFFFF3B30), fontSize: 13),
                    ),
                  ),
              ],
            ),
          ),
        ),
        if (!widget.enabled)
          const SliverToBoxAdapter(
            child: Padding(
              padding: EdgeInsets.symmetric(horizontal: 32),
              child: Text(
                'Disconnect the VPN to change routing rules.',
                style: TextStyle(color: iosSecondary, fontSize: 13),
              ),
            ),
          ),
      ],
    );
  }
}
