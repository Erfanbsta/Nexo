import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/models/ping_result.dart';

void main() {
  group('PingResult', () {
    test('shows native Xray HTTP probe latency in milliseconds', () {
      final result = PingResult.fromDelay(47);
      expect(result.status, PingStatus.success);
      expect(result.delayMs, 47);
      expect(result.label, '47 ms');
      expect(result.reason, isNull);
    });

    test('zero is a valid measured delay, not a failure sentinel', () {
      final result = PingResult.fromDelay(0);
      expect(result.status, PingStatus.success);
      expect(result.label, '0 ms');
    });

    test('negative native result is reported as timeout/failure', () {
      final result = PingResult.fromDelay(-1);
      expect(result.status, PingStatus.timeout);
      expect(result.delayMs, isNull);
      expect(result.label, 'Timeout');
      expect(result.reason, isNotEmpty);
    });

    test('TimeoutException is classified as timeout', () {
      final result = PingResult.fromError(TimeoutException('probe timeout'));
      expect(result.status, PingStatus.timeout);
      expect(result.label, 'Timeout');
    });

    test('sanitizes share links and bounds long native error text', () {
      final result = PingResult.fromError(
        Exception('failed vless://secret@example.com:443 ' + 'x' * 160),
      );
      expect(result.status, PingStatus.error);
      expect(result.reason, isNot(contains('secret@example.com')));
      expect(result.reason!.length, lessThanOrEqualTo(101));
    });

    test('classifies native timeout wording consistently', () {
      final result = PingResult.fromError(Exception('request timed out'));
      expect(result.status, PingStatus.timeout);
    });
  });
}
