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
}
