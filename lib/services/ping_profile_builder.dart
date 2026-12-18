import 'dns_profile_customizer.dart';
import 'routing_profile_customizer.dart';

class PingProfileBuilder {
  static String build({
    required String source,
    required NexoDnsMode dnsMode,
    required String routingRules,
    String customDnsEndpoint = '',
    String customDnsBootstrap = '',
  }) {
    final dnsProfile = DnsProfileCustomizer.apply(source, dnsMode, customEndpoint: customDnsEndpoint, customBootstrap: customDnsBootstrap);
    return RoutingProfileCustomizer.apply(dnsProfile, routingRules);
  }
}
