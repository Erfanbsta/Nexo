import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/widgets/add_server_dialog.dart';

void main() {
  testWidgets('SubscriptionUrlDialog returns the entered subscription URL', (tester) async {
    String? result;
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: TextButton(
              onPressed: () async {
                result = await showCupertinoDialog<String>(
                  context: context,
                  builder: (_) => const SubscriptionUrlDialog(),
                );
              },
              child: const Text('Open subscription import'),
            ),
          ),
        ),
      ),
    );

    await tester.tap(find.text('Open subscription import'));
    await tester.pumpAndSettle();
    await tester.enterText(
      find.byType(CupertinoTextField),
      'https://provider.example/sub',
    );
    await tester.tap(find.text('Import'));
    await tester.pumpAndSettle();

    expect(result, 'https://provider.example/sub');
    expect(tester.takeException(), isNull);
  });
}
