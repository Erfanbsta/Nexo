/// Returns only the public origin for consent prompts, never paths, query
/// parameters, fragments, or user-info that may contain subscription secrets.
String safeSubscriptionOrigin(Uri uri) {
  final scheme = uri.scheme.toLowerCase();
  final host = uri.host;
  if (host.isEmpty) return 'subscription provider';
  if (scheme.isEmpty) return host;
  return '$scheme://$host';
}
