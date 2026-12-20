/// Application-facing contract for preferences that do not belong to a VPN engine.
///
/// Engine-specific options (for example flutter_vless' VlessOptions) must be
/// persisted through an engine adapter and must not enter this domain model.
abstract interface class AppSettingsRepositoryContract {
  Future<AppSettingsSnapshot> load();
  Future<void> saveDnsMode(String mode);
  Future<void> saveRoutingRules(String rules);
  Future<void> saveBlockedApps(List<String> packageNames);
  Future<void> saveCustomDnsSettings(String endpoint, String bootstrap);
  Future<void> saveSubscriptionUserAgent(String userAgent);
}

class AppSettingsSnapshot {
  const AppSettingsSnapshot({
    required this.dnsMode,
    required this.routingRulesText,
    required this.blockedApps,
    required this.subscriptionUserAgent,
    this.customDnsEndpoint = '',
    this.customDnsBootstrap = '',
    required this.readFailed,
  });

  final String? dnsMode;
  final String routingRulesText;
  final List<String> blockedApps;
  final String subscriptionUserAgent;
  final String customDnsEndpoint;
  final String customDnsBootstrap;
  final bool readFailed;
}
