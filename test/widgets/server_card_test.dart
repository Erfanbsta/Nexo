import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/semantics.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/models/server_model.dart';
import 'package:nexo_vpn/widgets/server_card.dart';

void main() {
  testWidgets('server card exposes an accessible tappable label', (tester) async {
    final server = ServerModel.fromUri(
      '{"outbounds":[]}',
      name: 'Demo server',
      protocol: 'VLESS',
    );
    var tapped = false;
    final semantics = tester.ensureSemantics();

    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: ServerCard(
            server: server,
            selected: true,
            onTap: () => tapped = true,
            onDelete: () {},
            onRename: () {},
            onDuplicate: () {},
            onGroup: () {},
          ),
        ),
      ),
    );

    final accessibleCard = find.bySemanticsLabel('Demo server, VLESS, selected');
    expect(accessibleCard, findsOneWidget);
    expect(
      tester.getSemantics(accessibleCard).getSemanticsData().hasAction(SemanticsAction.tap),
      isTrue,
    );
    await tester.tap(accessibleCard);
    expect(tapped, isTrue);

    semantics.dispose();
  });
  testWidgets('server actions open an iOS action sheet and invoke the selected action', (tester) async {
    final server = ServerModel.fromUri(
      '{"outbounds":[]}',
      name: 'Demo server',
      protocol: 'VLESS',
    );
    var renamed = false;

    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: ServerCard(
            server: server,
            selected: false,
            onTap: () {},
            onDelete: () {},
            onRename: () => renamed = true,
            onDuplicate: () {},
            onGroup: () {},
          ),
        ),
      ),
    );

    // Tap the actual overflow control; semantics are covered by the dedicated accessibility test.
    await tester.tap(find.byType(CupertinoButton));
    await tester.pumpAndSettle();

    expect(find.byType(CupertinoActionSheet), findsOneWidget);
    await tester.tap(find.text('Rename'));
    await tester.pumpAndSettle();

    expect(renamed, isTrue);
    expect(find.byType(CupertinoActionSheet), findsNothing);
    expect(tester.takeException(), isNull);
  });

}
