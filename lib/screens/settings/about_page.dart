import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../../theme/ios_tokens.dart';
import '../../widgets/ios_settings.dart';
import '../../widgets/nexo_logo.dart';

class AboutPage extends StatelessWidget {
  const AboutPage({
    super.key,
    required this.appVersion,
    required this.coreVersion,
  });

  final String appVersion;
  final Future<String> coreVersion;

  String _shortCoreVersion(String raw) {
    final match = RegExp(r'(\d+\.\d+\.\d+)').firstMatch(raw);
    if (match != null) return 'Xray ${match.group(1)}';
    final first = raw.split(RegExp(r'[\n(]')).first.trim();
    return first.length > 24 ? '${first.substring(0, 24)}…' : first;
  }

  @override
  Widget build(BuildContext context) {
    return IosPage(
      title: 'About',
      showBackButton: true,
      slivers: [
        SliverPadding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              children: [
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 22),
                  child: Column(
                    children: [
                      const NexoLogo(size: 68),
                      const SizedBox(height: 10),
                      const Text(
                        'Nexo',
                        style: TextStyle(color: iosLabel, fontSize: 22, fontWeight: FontWeight.w700),
                      ),
                      const SizedBox(height: 4),
                      const Text(
                        'Private connections, made simple.',
                        style: TextStyle(color: iosSecondary, fontSize: 13),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
        SliverPadding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 0),
          sliver: SliverToBoxAdapter(
            child: IosSection(
              header: 'Application',
              children: [
                IosTile(title: 'Version', value: appVersion, showChevron: false),
                IosTile(title: 'Flutter bridge', value: '1.1.8+1', showChevron: false),
                const IosTile(title: 'Configuration storage', value: 'Encrypted', showChevron: false),
                const IosTile(title: 'Appearance', value: 'Light', showChevron: false),
                IosTile(
                  title: 'Core',
                  value: null,
                  showChevron: false,
                  trailing: FutureBuilder<String>(
                    future: coreVersion,
                    builder: (context, snapshot) {
                      if (snapshot.connectionState != ConnectionState.done) {
                        return const CupertinoActivityIndicator();
                      }
                      if (!snapshot.hasData || snapshot.data!.trim().isEmpty) {
                        return const Text('Unavailable', style: TextStyle(color: iosGray, fontSize: 15));
                      }
                      final raw = snapshot.data!.trim();
                      return Tooltip(
                        message: raw,
                        child: Text(
                          _shortCoreVersion(raw),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(color: iosGray, fontSize: 15),
                        ),
                      );
                    },
                  ),
                ),
              ],
            ),
          ),
        ),
        const SliverToBoxAdapter(
          child: Padding(
            padding: EdgeInsets.symmetric(horizontal: 32),
            child: Text(
              'Nexo stores your imported profiles locally on this device. No account is required.',
              style: TextStyle(color: iosSecondary, fontSize: 13, height: 1.4),
            ),
          ),
        ),
      ],
    );
  }
}
