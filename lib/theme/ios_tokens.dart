import 'package:flutter/material.dart';

import 'nexo_design.dart';

extension IosThemeTokens on BuildContext {
  Color get iosBackground => nexoColors.background;
  Color get iosGroup => nexoColors.surface;
  Color get iosLabel => nexoColors.ink;
  Color get iosSecondary => nexoColors.secondary;
  Color get iosSeparator => nexoColors.separator;
}

const Color iosBlue = Color(0xFF0056B8);
const Color iosGreen = Color(0xFF30B765);
const Color iosOrange = Color(0xFFFF9500);
const Color iosPurple = Color(0xFFAF52DE);
const Color iosGray = Color(0xFF8E8E93);
