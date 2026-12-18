import '../services/dns_profile_customizer.dart';
import '../services/routing_profile_customizer.dart';

class PingProfileBuilder {
  static String build({
    required String source,
    required NexoDnsMode dnsMode,
    required String routingRules,
  }) {
    final dnsProfile = DnsProfileCustomizer.apply(source, dnsMode);
    return RoutingProfileCustomizer.apply(dnsProfile, routingRules);
  }
}
