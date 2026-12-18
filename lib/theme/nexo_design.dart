import 'package:flutter/material.dart';

/// Shared visual language for Nexo's bright, quiet, iOS-inspired interface.
abstract final class NexoDesign {
  static const background = Color(0xFFF2F2F7);
  static const surface = Colors.white;
  static const ink = Color(0xFF1C1C1E);
  static const secondary = Color(0xFF6D6D72);
  static const accent = Color(0xFF0A84FF);
  static const success = Color(0xFF34C759);
  static const warning = Color(0xFFFF9500);
  static const danger = Color(0xFFFF3B30);
  static const separator = Color(0x1F3C3C43);
  static const selectedSurface = Color(0xFFEAF3FF);
  static const subtleSurface = Color(0xFFF8F8FA);

  static const radiusSmall = 10.0;
  static const radiusMedium = 14.0;
  static const radiusLarge = 20.0;

  static const pagePadding = 16.0;
  static const sectionSpacing = 20.0;
  static const controlHeight = 48.0;

  static const motionFast = Duration(milliseconds: 180);
  static const motionStandard = Duration(milliseconds: 240);
  static const motionSlow = Duration(milliseconds: 320);

  static const curve = Curves.easeOutCubic;
}
