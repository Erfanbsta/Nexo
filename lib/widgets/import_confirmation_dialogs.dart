import 'package:flutter/cupertino.dart';
import 'package:flutter/widgets.dart';

import '../utils/safe_subscription_display.dart';

/// Centralizes the user-facing security and confirmation dialogs used by
/// configuration import flows. The import itself remains in the existing
/// parser/repository pipeline and never connects automatically.
abstract final class ImportConfirmationDialogs {
  static Future<bool> confirmDeepLinkImport(
    BuildContext context,
    Uri uri,
    String protocol,
  ) async {
    final endpoint = uri.hasAuthority && uri.host.isNotEmpty
        ? uri.hasPort
            ? '${uri.host}:${uri.port}'
            : uri.host
        : 'Endpoint hidden in link';
    return await showCupertinoDialog<bool>(
          context: context,
          builder: (dialogContext) => CupertinoAlertDialog(
            title: const Text('Import configuration?'),
            content: Text(
              'Nexo received a $protocol link.\n\n'
              'Name: Incoming configuration\n'
              'Server: $endpoint\n\n'
              'Import it into your saved profiles? This will not connect automatically.',
            ),
            actions: [
              CupertinoDialogAction(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: const Text('Cancel'),
              ),
              CupertinoDialogAction(
                isDefaultAction: true,
                onPressed: () => Navigator.pop(dialogContext, true),
                child: const Text('Import'),
              ),
            ],
          ),
        ) ??
        false;
  }

  static Future<bool> confirmInsecureHttpSubscription(
    BuildContext context,
    Uri url,
  ) async {
    return await showCupertinoDialog<bool>(
          context: context,
          builder: (dialogContext) => CupertinoAlertDialog(
            title: const Text('Use an unencrypted subscription?'),
            content: Text(
              'This subscription uses HTTP (${safeSubscriptionOrigin(url)}). '
              'The URL and response are not encrypted and may be read or modified '
              'in transit. Continue only if you trust this provider and network.',
            ),
            actions: [
              CupertinoDialogAction(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: const Text('Cancel'),
              ),
              CupertinoDialogAction(
                isDestructiveAction: true,
                onPressed: () => Navigator.pop(dialogContext, true),
                child: const Text('Allow HTTP'),
              ),
            ],
          ),
        ) ??
        false;
  }

  static Future<bool> confirmInsecureCertificate(
    BuildContext context,
    Uri url,
  ) async {
    return await showCupertinoDialog<bool>(
          context: context,
          builder: (dialogContext) => CupertinoAlertDialog(
            title: const Text('Allow an untrusted certificate?'),
            content: Text(
              'The TLS certificate for ${url.host} could not be verified. '
              'Allowing it disables certificate verification for this subscription '
              'host and can expose the response to interception.',
            ),
            actions: [
              CupertinoDialogAction(
                onPressed: () => Navigator.pop(dialogContext, false),
                child: const Text('Cancel'),
              ),
              CupertinoDialogAction(
                isDestructiveAction: true,
                onPressed: () => Navigator.pop(dialogContext, true),
                child: const Text('Allow certificate'),
              ),
            ],
          ),
        ) ??
        false;
  }
}
