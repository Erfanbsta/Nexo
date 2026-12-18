import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/widgets/add_server_dialog.dart';

void main() {
  testWidgets('manual import dialog contains no clipboard action', (tester) async {
    String? result;
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: TextButton(
              onPressed: () async {
                result = await showCupertinoDialog<String>(
                  context: context,
                  builder: (_) => const AddServerDialog(),
                );
              },
              child: const Text('Open'),
            ),
          ),
        ),
      ),
    );

    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();

    expect(find.text('Import manually'), findsOneWidget);
    expect(find.text('Paste from clipboard'), findsNothing);

    await tester.enterText(find.byType(CupertinoTextField), 'vless://example');
    await tester.tap(find.text('Import configuration'));
    await tester.pumpAndSettle();

    expect(result, 'vless://example');
    expect(tester.takeException(), isNull);
  });
}
