import 'package:flutter/material.dart';

/// Immutable, theme-scoped color tokens for Nexo's light and dark interfaces.
@immutable
class NexoColors extends ThemeExtension<NexoColors> {
  const NexoColors({
    required this.background,
    required this.surface,
    required this.ink,
    required this.secondary,
    required this.separator,
    required this.selectedSurface,
    required this.subtleSurface,
    required this.accent,
    required this.onAccent,
    required this.success,
    required this.warning,
    required this.danger,
    required this.signal,
  });

  final Color background;
  final Color surface;
  final Color ink;
  final Color secondary;
  final Color separator;
  final Color selectedSurface;
  final Color subtleSurface;
  final Color accent;
  final Color onAccent;
  final Color success;
  final Color warning;
  final Color danger;
  final Color signal;

  static const light = NexoColors(
    background: Color(0xFFF2F5FC),
    surface: Colors.white,
    ink: Color(0xFF1C1C1E),
    secondary: Color(0xFF64666D),
    separator: Color(0x1F3C3C43),
    selectedSurface: Color(0xFFE5F1FF),
    subtleSurface: Color(0xFFF7F9FD),
    accent: Color(0xFF0056B8),
    onAccent: Colors.white,
    success: Color(0xFF34C759),
    warning: Color(0xFFFF9500),
    danger: Color(0xFFFF3B30),
    signal: Color(0xFF30B0C7),
  );

  static const dark = NexoColors(
    background: Color(0xFF000000),
    surface: Color(0xFF1C1C1E),
    ink: Color(0xFFF5F5F7),
    secondary: Color(0xFFB0B0B5),
    separator: Color(0x3DFFFFFF),
    selectedSurface: Color(0xFF152B43),
    subtleSurface: Color(0xFF2C2C2E),
    accent: Color(0xFF3895FF),
    onAccent: Color(0xFF1C1C1E),
    success: Color(0xFF34C759),
    warning: Color(0xFFFF9500),
    danger: Color(0xFFFF3B30),
    signal: Color(0xFF30B0C7),
  );

  @override
  NexoColors copyWith({
    Color? background,
    Color? surface,
    Color? ink,
    Color? secondary,
    Color? separator,
    Color? selectedSurface,
    Color? subtleSurface,
    Color? accent,
    Color? onAccent,
    Color? success,
    Color? warning,
    Color? danger,
    Color? signal,
  }) => NexoColors(
    background: background ?? this.background,
    surface: surface ?? this.surface,
    ink: ink ?? this.ink,
    secondary: secondary ?? this.secondary,
    separator: separator ?? this.separator,
    selectedSurface: selectedSurface ?? this.selectedSurface,
    subtleSurface: subtleSurface ?? this.subtleSurface,
    accent: accent ?? this.accent,
    onAccent: onAccent ?? this.onAccent,
    success: success ?? this.success,
    warning: warning ?? this.warning,
    danger: danger ?? this.danger,
    signal: signal ?? this.signal,
  );

  @override
  NexoColors lerp(ThemeExtension<NexoColors>? other, double t) {
    if (other is! NexoColors) return this;
    return NexoColors(
      background: Color.lerp(background, other.background, t)!,
      surface: Color.lerp(surface, other.surface, t)!,
      ink: Color.lerp(ink, other.ink, t)!,
      secondary: Color.lerp(secondary, other.secondary, t)!,
      separator: Color.lerp(separator, other.separator, t)!,
      selectedSurface: Color.lerp(selectedSurface, other.selectedSurface, t)!,
      subtleSurface: Color.lerp(subtleSurface, other.subtleSurface, t)!,
      accent: Color.lerp(accent, other.accent, t)!,
      onAccent: Color.lerp(onAccent, other.onAccent, t)!,
      success: Color.lerp(success, other.success, t)!,
      warning: Color.lerp(warning, other.warning, t)!,
      danger: Color.lerp(danger, other.danger, t)!,
      signal: Color.lerp(signal, other.signal, t)!,
    );
  }
}

extension NexoColorContext on BuildContext {
  NexoColors get nexoColors =>
      Theme.of(this).extension<NexoColors>() ?? NexoColors.light;
}

/// Shared non-color layout and motion constants.
abstract final class NexoDesign {
  static const radiusSmall = 10.0;
  static const radiusMedium = 16.0;
  static const radiusLarge = 22.0;

  static const pagePadding = 16.0;
  static const sectionSpacing = 20.0;
  static const controlHeight = 48.0;

  static const motionFast = Duration(milliseconds: 180);
  static const motionStandard = Duration(milliseconds: 240);
  static const motionSlow = Duration(milliseconds: 320);

  static const curve = Curves.easeOutCubic;
}
