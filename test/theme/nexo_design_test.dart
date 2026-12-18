import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/theme/nexo_design.dart';
import 'package:nexo_vpn/theme/ios_tokens.dart';

void main() {
  test('legacy iOS settings palette stays aligned with shared Nexo design', () {
    expect(iosBackground, NexoDesign.background);
    expect(iosGroup, NexoDesign.surface);
    expect(iosLabel, NexoDesign.ink);
    expect(iosSecondary, NexoDesign.secondary);
    expect(iosBlue, NexoDesign.accent);
    expect(iosGreen, NexoDesign.success);
    expect(iosSeparator, NexoDesign.separator);
  });

  test('shared design system keeps bright surface and compact control sizing', () {
    expect(NexoDesign.background.computeLuminance(), greaterThan(.8));
    expect(NexoDesign.surface, isNot(NexoDesign.ink));
    expect(NexoDesign.controlHeight, 48);
    expect(NexoDesign.motionStandard.inMilliseconds, lessThan(300));
  });
}
