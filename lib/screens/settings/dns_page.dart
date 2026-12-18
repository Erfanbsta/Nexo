import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../../services/dns_profile_customizer.dart';
import '../../theme/ios_tokens.dart';
import '../../widgets/ios_settings.dart';

class DnsPage extends StatefulWidget {
  const DnsPage({
    super.key,
    required this.selectedMode,
    required this.onSave,
  });

  final NexoDnsMode selectedMode;
  final Future<void> Function(NexoDnsMode) onSave;

  @override
  State<DnsPage> createState() => _DnsPageState();
}

class _DnsPageState extends State<DnsPage> {
  late NexoDnsMode _selected;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _selected = widget.selectedMode;
  }

  Future<void> _select(NexoDnsMode mode) async {
    if (_saving) return;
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
                    },
                    trailing: _selected == mode
                        ? const Icon(CupertinoIcons.checkmark, color: iosBlue, size: 20)
                        : null,
                    showChevron: false,
                    enabled: !_saving,
                    onTap: () => _select(mode),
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
