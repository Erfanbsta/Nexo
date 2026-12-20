import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/widgets/import_confirmation_dialogs.dart';

void main() {
  testWidgets('deep-link confirmation exposes endpoint but hides link credentials', (tester) async {
    var confirmed = false;
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: ElevatedButton(
              onPressed: () async {
                confirmed = await ImportConfirmationDialogs.confirmDeepLinkImport(
                  context,
                  Uri.parse('vless://alice:secret-token@example.com:443/path?key=private'),
                  'vless',
                );
              },
              child: const Text('Open confirmation'),
            ),
          ),
        ),
      ),
    );

    await tester.tap(find.text('Open confirmation'));
    await tester.pumpAndSettle();

    expect(find.textContaining('Server: example.com:443'), findsOneWidget);
    expect(find.textContaining('secret-token'), findsNothing);
    expect(find.textContaining('key=private'), findsNothing);

    await tester.tap(find.text('Import'));
    await tester.pumpAndSettle();
    expect(confirmed, isTrue);
  });

  testWidgets('insecure HTTP confirmation is explicit and cancellable', (tester) async {
    var confirmed = true;
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: ElevatedButton(
              onPressed: () async {
                confirmed = await ImportConfirmationDialogs.confirmInsecureHttpSubscription(
                  context,
                  Uri.parse('http://example.com/subscription'),
                );
              },
              child: const Text('Open warning'),
            ),
          ),
        ),
      ),
    );

    await tester.tap(find.text('Open warning'));
    await tester.pumpAndSettle();
    expect(find.text('Use an unencrypted subscription?'), findsOneWidget);
    expect(find.textContaining('example.com'), findsOneWidget);

    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(confirmed, isFalse);
  });
}
