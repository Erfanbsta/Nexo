import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/models/ping_result.dart';

void main() {
  test('successful delay is displayed in milliseconds', () {
    final result = PingResult.fromDelay(123);
    expect(result.status, PingStatus.success);
    expect(result.label, '123 ms');
    expect(result.reason, isNull);
  });

  test('negative native delay is classified as timeout', () {
    final result = PingResult.fromDelay(-1);
    expect(result.status, PingStatus.timeout);
    expect(result.label, 'Timeout');
    expect(result.reason, isNotEmpty);
  });

  test('TimeoutException is distinguished from other errors', () {
    expect(
      PingResult.fromError(TimeoutException('probe timed out')).status,
      PingStatus.timeout,
    );
    expect(
      PingResult.fromError(StateError('invalid profile')).status,
      PingStatus.error,
    );
  });

  test('error tooltip redacts URLs and bounds the reason', () {
    final result = PingResult.fromError(
      Exception('failed https://user:secret@example.com/path NaN'),
    );
    expect(result.reason, isNot(contains('secret')));
    expect(result.reason!.length, lessThanOrEqualTo(101));
  });
}
