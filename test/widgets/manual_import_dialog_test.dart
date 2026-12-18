import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/widgets/add_server_dialog.dart';

void main() {
  testWidgets('AddServerDialog owns its controller through route dismissal', (tester) async {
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
    expect(find.byType(CupertinoPopupSurface), findsOneWidget);
    expect(find.text('Paste from clipboard'), findsNothing);
    expect(find.text('Import manually'), findsOneWidget);
    await tester.enterText(find.byType(CupertinoTextField), 'vless://example');
    await tester.tap(find.text('Import configuration'));
    await tester.pumpAndSettle();

    expect(result, 'vless://example');
    expect(tester.takeException(), isNull);
  });

  testWidgets('ServerTextEntryDialog owns rename controller until dismissal', (tester) async {
    String? result;
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: TextButton(
              onPressed: () async {
                result = await showCupertinoDialog<String>(
                  context: context,
                  builder: (_) => const ServerTextEntryDialog(
                    title: 'Rename server',
                    label: 'Server name',
                    initialValue: 'Old name',
                    maxLength: 48,
                  ),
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
    expect(find.byType(CupertinoAlertDialog), findsOneWidget);
    await tester.enterText(find.byType(CupertinoTextField), 'New name');
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();

    expect(result, 'New name');
    expect(tester.takeException(), isNull);
  });
}
