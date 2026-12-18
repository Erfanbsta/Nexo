import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/widgets/ios_settings.dart';

void main() {
  testWidgets('IosTile keeps long values within a narrow phone width', (tester) async {
    tester.view.physicalSize = const Size(960, 2400);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: SizedBox(
            width: 320,
            child: IosTile(
              title: 'Core runtime',
              value: 'Xray 26.11.9 (Xray, Penetrates Everything.) v26.11.9',
              showChevron: false,
            ),
          ),
        ),
      ),
    );

    expect(tester.takeException(), isNull);
    expect(tester.getSize(find.byType(IosTile)).width, 320);
  });
}
