/// Formats elapsed VPN session time as a stable HH:MM:SS display.
class SessionDurationFormatter {
  const SessionDurationFormatter._();

  static String format(int totalSeconds) {
    final seconds = totalSeconds < 0 ? 0 : totalSeconds;
    final hours = seconds ~/ 3600;
    final minutes = (seconds % 3600) ~/ 60;
    final remainder = seconds % 60;

    return '${hours.toString().padLeft(2, '0')}:'
        '${minutes.toString().padLeft(2, '0')}:'
        '${remainder.toString().padLeft(2, '0')}';
  }
}
