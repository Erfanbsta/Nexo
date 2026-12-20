import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../../services/dns_profile_customizer.dart';
import '../../theme/ios_tokens.dart';
import '../../theme/nexo_design.dart';
import '../../widgets/ios_settings.dart';

class DnsPage extends StatefulWidget {
  const DnsPage({
    super.key,
    required this.selectedMode,
    required this.onSave,
    this.initialCustomEndpoint = '',
    this.initialCustomBootstrap = '',
    this.onSaveCustomDns,
  });

  final NexoDnsMode selectedMode;
  final Future<void> Function(NexoDnsMode) onSave;
  final String initialCustomEndpoint;
  final String initialCustomBootstrap;
  final Future<void> Function(String, String)? onSaveCustomDns;

  @override
  State<DnsPage> createState() => _DnsPageState();
}

class _DnsPageState extends State<DnsPage> {
  late NexoDnsMode _selected;
  bool _saving = false;
  late final TextEditingController _endpointController;
  late final TextEditingController _bootstrapController;

  @override
  void initState() {
    super.initState();
    _selected = widget.selectedMode;
    _endpointController = TextEditingController(text: widget.initialCustomEndpoint);
    _bootstrapController = TextEditingController(text: widget.initialCustomBootstrap);
  }

  @override
  void dispose() {
    _endpointController.dispose();
    _bootstrapController.dispose();
    super.dispose();
  }

  Future<void> _select(NexoDnsMode mode) async {
    if (_saving) return;
    if (mode == NexoDnsMode.custom) {
      setState(() => _selected = mode);
      return;
    }
    if (mode == _selected) {
      Navigator.of(context).pop(mode);
      return;
    }
    final previous = _selected;
    setState(() {
      _selected = mode;
      _saving = true;
    });
    try {
      await widget.onSave(mode);
      if (!mounted) return;
      Navigator.of(context).pop(mode);
    } catch (error) {
      if (!mounted) return;
      setState(() => _selected = previous);
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not save DNS settings: $error')),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _saveCustomDns() async {
    if (_saving) return;
    setState(() => _saving = true);
    try {
      DnsProfileCustomizer.validateCustomResolver(
        _endpointController.text,
        _bootstrapController.text,
      );
      final saveCustom = widget.onSaveCustomDns;
      if (saveCustom == null) {
        throw StateError('Custom DNS settings are unavailable.');
      }
      await saveCustom(_endpointController.text, _bootstrapController.text);
      await widget.onSave(NexoDnsMode.custom);
      if (!mounted) return;
      Navigator.of(context).pop(NexoDnsMode.custom);
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not save custom DNS: $error')),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return IosPage(
      title: 'DNS',
      showBackButton: true,
      slivers: [
        SliverPadding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              header: 'Resolver',
              footer: 'DNS-over-HTTPS encrypts DNS requests between Nexo and the selected provider. The resolver is applied to new VPN sessions; imported DNS entries are preserved.',
              children: [
                for (final mode in NexoDnsMode.values)
                  IosTile(
                    title: mode.label,
                    subtitle: switch (mode) {
                      NexoDnsMode.profile => 'Use the imported profile resolver',
                      NexoDnsMode.cloudflare => 'cloudflare-dns.com · DoH',
                      NexoDnsMode.google => 'dns.google · DoH',
                      NexoDnsMode.quad9 => 'dns.quad9.net · DoH',
                      NexoDnsMode.custom => 'Use your own HTTPS DNS-over-HTTPS resolver',
                    },
                    trailing: _selected == mode
                        ? const Icon(CupertinoIcons.checkmark, color: context.nexoColors.accent, size: 20)
                        : null,
                    showChevron: false,
                    enabled: !_saving,
                    onTap: () => _select(mode),
                  ),
              ],
            ),
          ),
        ),
        if (_selected == NexoDnsMode.custom)
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
            sliver: SliverToBoxAdapter(
              child: IosSection(
                header: 'Custom DNS-over-HTTPS',
                footer: 'Use an HTTPS DNS endpoint and a numeric bootstrap IP to avoid a DNS lookup loop. TLS certificate validation remains enabled.',
                children: [
                  Padding(
                    padding: const EdgeInsets.all(14),
                    child: Column(
                      children: [
                        TextField(
                          controller: _endpointController,
                          enabled: !_saving,
                          keyboardType: TextInputType.url,
                          autocorrect: false,
                          decoration: const InputDecoration(
                            labelText: 'HTTPS resolver URL',
                            hintText: 'https://dns.example/dns-query',
                          ),
                        ),
                        const SizedBox(height: 12),
                        TextField(
                          controller: _bootstrapController,
                          enabled: !_saving,
                          keyboardType: TextInputType.url,
                          autocorrect: false,
                          decoration: const InputDecoration(
                            labelText: 'Bootstrap IP address',
                            hintText: '1.1.1.1',
                          ),
                        ),
                        const SizedBox(height: 12),
                        SizedBox(
                          width: double.infinity,
                          child: FilledButton(
                            onPressed: _saving ? null : _saveCustomDns,
                            child: _saving
                                ? const CupertinoActivityIndicator()
                                : const Text('Save custom DNS'),
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        if (_saving)
          const SliverToBoxAdapter(
            child: Padding(
              padding: EdgeInsets.symmetric(horizontal: 32),
              child: LinearProgressIndicator(minHeight: 2),
            ),
          ),
      ],
    );
  }
}
