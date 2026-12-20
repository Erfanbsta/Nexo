import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../../services/routing_profile_customizer.dart';
import '../../theme/ios_tokens.dart';
import '../../theme/nexo_design.dart';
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
  static const _matchers = ['domain', 'full', 'keyword', 'regexp', 'ip', 'geoip', 'geosite'];
  static const _actions = ['proxy', 'direct', 'block'];

  late final TextEditingController _controller;
  late final TextEditingController _valueController;
  late List<NexoRoutingRule> _rules;
  String _matcher = 'domain';
  String _action = 'proxy';
  bool _visualMode = true;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController(text: widget.initialText);
    _valueController = TextEditingController();
    try {
      _rules = NexoRoutingRule.parseText(widget.initialText);
      if (widget.initialText.split(RegExp(r'\r?\n')).any((line) => line.trim().startsWith('#'))) {
        _visualMode = false;
      }
    } on FormatException {
      // Keep legacy/custom text visible rather than replacing unrecognized rules.
      _rules = [];
      _visualMode = false;
    }
    _controller.addListener(_refreshValidation);
  }

  @override
  void dispose() {
    _controller.removeListener(_refreshValidation);
    _controller.dispose();
    _valueController.dispose();
    super.dispose();
  }

  void _refreshValidation() {
    if (mounted) setState(() {});
  }

  String _serializeRules(Iterable<NexoRoutingRule> rules) =>
      rules.map((rule) => '${rule.matcher}:${rule.value} => ${rule.action.name}').join('\n');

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

  void _syncTextFromRules() {
    _controller.text = _serializeRules(_rules);
  }

  void _addRule() {
    final line = '$_matcher:${_valueController.text.trim()} => $_action';
    try {
      final rule = NexoRoutingRule.parseLine(line);
      if (_rules.length >= 100) {
        throw const FormatException('You can add up to 100 routing rules.');
      }
      setState(() {
        _rules = [..._rules, rule];
        _valueController.clear();
        _syncTextFromRules();
      });
    } catch (error) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(error.toString().replaceFirst('FormatException: ', ''))),
      );
    }
  }

  void _removeRule(int index) {
    setState(() {
      _rules = [..._rules]..removeAt(index);
      _syncTextFromRules();
    });
  }

  void _reorderRule(int oldIndex, int newIndex) {
    setState(() {
      final reordered = [..._rules];
      final rule = reordered.removeAt(oldIndex);
      reordered.insert(newIndex, rule);
      _rules = reordered;
      _syncTextFromRules();
    });
  }

  void _toggleEditorMode() {
    if (_visualMode) {
      _syncTextFromRules();
      setState(() => _visualMode = false);
      return;
    }
    try {
      final parsed = NexoRoutingRule.parseText(_controller.text);
      setState(() {
        _rules = parsed;
        _visualMode = true;
      });
    } catch (error) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Fix the rules before switching to visual mode: $error')),
      );
    }
  }

  void _insertPresets() {
    const presets = 'geoip:private => direct\ngeosite:category-ads-all => block';
    if (_visualMode) {
      try {
        final additions = NexoRoutingRule.parseText(presets);
        final existing = _rules.map((rule) => '${rule.matcher}:${rule.value}').toSet();
        final unique = additions.where((rule) => !existing.contains('${rule.matcher}:${rule.value}'));
        if (_rules.length + unique.length > 100) {
          throw const FormatException('You can add up to 100 routing rules.');
        }
        setState(() {
          _rules = [..._rules, ...unique];
          _syncTextFromRules();
        });
      } catch (error) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('$error')));
      }
      return;
    }
    final current = _controller.text.trimRight();
    final existing = current.isEmpty ? '' : '$current\n';
    _controller.text = '$existing$presets';
    _controller.selection = TextSelection.collapsed(offset: _controller.text.length);
  }

  Future<void> _save() async {
    if (_saving || !widget.enabled) return;
    final value = _visualMode ? _serializeRules(_rules).trim() : _controller.text.trim();
    try {
      NexoRoutingRule.parseText(value);
    } catch (error) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('Invalid routing rules: $error')));
      return;
    }
    setState(() => _saving = true);
    try {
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

  Widget _buildVisualEditor() {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(14, 12, 14, 4),
          child: Row(
            children: [
              Expanded(
                child: DropdownButtonFormField<String>(
                  initialValue: _matcher,
                  isExpanded: true,
                  decoration: InputDecoration(labelText: 'Match', isDense: true),
                  items: _matchers.map((value) => DropdownMenuItem(value: value, child: Text(value))).toList(),
                  onChanged: _saving || !widget.enabled ? null : (value) => setState(() => _matcher = value ?? _matcher),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: DropdownButtonFormField<String>(
                  initialValue: _action,
                  isExpanded: true,
                  decoration: const InputDecoration(labelText: 'Action', isDense: true),
                  items: _actions.map((value) => DropdownMenuItem(value: value, child: Text(value))).toList(),
                  onChanged: _saving || !widget.enabled ? null : (value) => setState(() => _action = value ?? _action),
                ),
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(14, 8, 14, 12),
          child: Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _valueController,
                  enabled: widget.enabled && !_saving,
                  autocorrect: false,
                  enableSuggestions: false,
                  decoration: const InputDecoration(
                    labelText: 'Value',
                    hintText: 'example.com or 192.168.1.0/24',
                    isDense: true,
                    border: OutlineInputBorder(),
                  ),
                  onSubmitted: (_) => _addRule(),
                ),
              ),
              const SizedBox(width: 8),
              IconButton.filled(
                tooltip: 'Add routing rule',
                onPressed: widget.enabled && !_saving ? _addRule : null,
                icon: const Icon(CupertinoIcons.add),
              ),
            ],
          ),
        ),
        const Divider(height: 1),
        if (_rules.isEmpty)
          Padding(
            padding: const EdgeInsets.all(20),
            child: Center(child: Text('No custom rules yet.', style: TextStyle(color: context.iosSecondary))),
          )
        else
          ReorderableListView.builder(
            shrinkWrap: true,
            physics: const NeverScrollableScrollPhysics(),
            buildDefaultDragHandles: true,
            itemCount: _rules.length,
            onReorderItem: widget.enabled && !_saving ? _reorderRule : (_, __) {},
            itemBuilder: (context, index) {
              final rule = _rules[index];
              final color = switch (rule.action) {
                NexoRouteAction.proxy => context.nexoColors.accent,
                NexoRouteAction.direct => context.nexoColors.success,
                NexoRouteAction.block => context.nexoColors.danger,
              };
              return Container(
                key: ValueKey('routing-rule-$index-${rule.matcher}-${rule.value}'),
                decoration: BoxDecoration(
                  border: Border(bottom: BorderSide(color: context.iosSeparator, width: .5)),
                ),
                child: ListTile(
                  dense: true,
                  title: Text('${rule.matcher}: ${rule.value}', maxLines: 2, overflow: TextOverflow.ellipsis),
                  subtitle: Text(rule.action.name.toUpperCase(), style: TextStyle(color: color, fontSize: 11, fontWeight: FontWeight.w700)),
                  trailing: IconButton(
                    tooltip: 'Remove rule',
                    onPressed: widget.enabled && !_saving ? () => _removeRule(index) : null,
                    icon: Icon(CupertinoIcons.delete, color: context.iosSecondary, size: 18),
                  ),
                ),
              );
            },
          ),
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    final error = _visualMode ? null : _validationError;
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
              header: _visualMode ? 'Visual rule editor' : 'Advanced rules',
              footer: 'Rules are evaluated before imported profile rules. Matchers: domain, full, keyword, regexp, ip, geoip, geosite. Actions: proxy, direct, block. Drag rules to change priority.',
              children: [
                if (_visualMode)
                  _buildVisualEditor()
                else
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
                      style: TextStyle(color: context.iosLabel, fontSize: 14, fontFamily: 'monospace', height: 1.5),
                      decoration: const InputDecoration(
                        hintText: 'domain:example.com => direct\nip:192.168.1.0/24 => proxy\ngeosite:category-ads-all => block',
                        hintStyle: TextStyle(color: context.iosSecondary, fontSize: 14, fontFamily: 'monospace'),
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
                CupertinoButton(
                  padding: EdgeInsets.zero,
                  onPressed: _saving ? null : _toggleEditorMode,
                  child: Text(_visualMode ? 'Advanced text' : 'Visual editor', style: const TextStyle(fontSize: 15)),
                ),
              ],
            ),
          ),
        ),
        if (!widget.enabled)
          SliverToBoxAdapter(
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 32),
              child: Text('Disconnect the VPN to change routing rules.', style: TextStyle(color: context.iosSecondary, fontSize: 13)),
            ),
          ),
        if (error != null)
          SliverToBoxAdapter(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(32, 0, 32, 16),
              child: Text('Line ${error.line}: ${error.message}', style: TextStyle(color: context.nexoColors.danger, fontSize: 13)),
            ),
          ),
      ],
    );
  }
}
