import 'package:flutter_test/flutter_test.dart';
import 'package:nexo_vpn/utils/session_duration_formatter.dart';

void main() {
  group('SessionDurationFormatter', () {
    test('formats zero and short sessions as HH:MM:SS', () {
      expect(SessionDurationFormatter.format(0), '00:00:00');
      expect(SessionDurationFormatter.format(59), '00:00:59');
      expect(SessionDurationFormatter.format(60), '00:01:00');
      expect(SessionDurationFormatter.format(3599), '00:59:59');
    });

    test('keeps hours and seconds visible after one hour', () {
      expect(SessionDurationFormatter.format(3600), '01:00:00');
      expect(SessionDurationFormatter.format(3661), '01:01:01');
      expect(SessionDurationFormatter.format(360000), '100:00:00');
    });

    test('clamps a negative elapsed duration to zero', () {
      expect(SessionDurationFormatter.format(-1), '00:00:00');
    });
  });
}
