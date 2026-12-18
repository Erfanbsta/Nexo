import 'dart:async';

enum PingStatus { success, timeout, error }

class PingResult {
  const PingResult._({
    required this.status,
    this.delayMs,
    this.reason,
  });

  factory PingResult.fromDelay(int delayMs) => delayMs >= 0
      ? PingResult._(status: PingStatus.success, delayMs: delayMs)
      : const PingResult._(
          status: PingStatus.timeout,
          reason: 'The native Xray delay probe returned a timeout/failure result.',
        );

  factory PingResult.fromError(Object error) {
    final raw = error is TimeoutException ? 'The real-delay probe timed out.' : error.toString();
    final reason = raw
        .replaceAll(RegExp(r'[A-Za-z][A-Za-z0-9+.\\-]*://\\S+'), '<link>')
        .replaceFirst(RegExp(r'^Exception: '), '')
        .trim();
    final timeout = error is TimeoutException ||
        reason.toLowerCase().contains('timeout') ||
        reason.toLowerCase().contains('timed out');
    final safeReason = reason.isEmpty
        ? (timeout ? 'The real-delay probe timed out.' : 'The delay probe failed for an unknown reason.')
        : (reason.length > 100 ? '${reason.substring(0, 100)}…' : reason);
    return PingResult._(
      status: timeout ? PingStatus.timeout : PingStatus.error,
      reason: safeReason,
    );
  }

  final PingStatus status;
  final int? delayMs;
  final String? reason;

  String get label => switch (status) {
        PingStatus.success => '${delayMs!} ms',
        PingStatus.timeout => 'Timeout',
        PingStatus.error => 'Error',
      };
}
