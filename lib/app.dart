import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'screens/nexo_home_page.dart';
import 'theme/nexo_design.dart';

class NexoApp extends StatelessWidget {
  const NexoApp({super.key});

  static const SystemUiOverlayStyle _systemUiStyle = SystemUiOverlayStyle(
    statusBarColor: Colors.transparent,
    statusBarIconBrightness: Brightness.dark,
    statusBarBrightness: Brightness.light,
    systemNavigationBarColor: NexoDesign.background,
    systemNavigationBarIconBrightness: Brightness.dark,
    systemNavigationBarDividerColor: NexoDesign.separator,
    systemStatusBarContrastEnforced: false,
    systemNavigationBarContrastEnforced: false,
  );

  @override
  Widget build(BuildContext context) {
    final colors = ColorScheme.fromSeed(
      seedColor: NexoDesign.accent,
      brightness: Brightness.light,
    ).copyWith(
      primary: NexoDesign.accent,
      onPrimary: Colors.white,
      secondary: NexoDesign.success,
      error: NexoDesign.danger,
      surface: NexoDesign.surface,
      surfaceTint: Colors.transparent,
    );

    return MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Nexo',
      builder: (context, child) => AnnotatedRegion<SystemUiOverlayStyle>(
        value: _systemUiStyle,
        child: child ?? const SizedBox.shrink(),
      ),
      theme: ThemeData(
        useMaterial3: true,
        brightness: Brightness.light,
        colorScheme: colors,
        scaffoldBackgroundColor: NexoDesign.background,
        canvasColor: NexoDesign.background,
        fontFamily: null,
        visualDensity: VisualDensity.standard,
        splashFactory: InkSparkle.splashFactory,
        textTheme: const TextTheme(
          displayLarge: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w700),
          displayMedium: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w700),
          displaySmall: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w700),
          headlineLarge: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w700),
          headlineMedium: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w700),
          headlineSmall: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w700),
          titleLarge: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w700),
          titleMedium: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w600),
          titleSmall: TextStyle(color: NexoDesign.ink, fontWeight: FontWeight.w600),
          bodyLarge: TextStyle(color: NexoDesign.ink),
          bodyMedium: TextStyle(color: NexoDesign.ink),
          bodySmall: TextStyle(color: NexoDesign.secondary),
          labelLarge: TextStyle(fontWeight: FontWeight.w600),
        ),
        filledButtonTheme: FilledButtonThemeData(
          style: FilledButton.styleFrom(
            backgroundColor: NexoDesign.accent,
            foregroundColor: Colors.white,
            minimumSize: const Size(0, NexoDesign.controlHeight),
            padding: const EdgeInsets.symmetric(horizontal: 20),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
            ),
            textStyle: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600),
          ),
        ),
        outlinedButtonTheme: OutlinedButtonThemeData(
          style: OutlinedButton.styleFrom(
            foregroundColor: NexoDesign.accent,
            minimumSize: const Size(0, NexoDesign.controlHeight),
            side: const BorderSide(color: NexoDesign.separator),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
            ),
          ),
        ),
        textButtonTheme: TextButtonThemeData(
          style: TextButton.styleFrom(
            foregroundColor: NexoDesign.accent,
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(NexoDesign.radiusSmall),
            ),
          ),
        ),
        switchTheme: SwitchThemeData(
          thumbColor: const WidgetStatePropertyAll(Colors.white),
          trackColor: WidgetStateProperty.resolveWith((states) =>
            states.contains(WidgetState.selected)
                ? NexoDesign.success
                : const Color(0xFFE5E5EA),
          ),
          trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
        ),
        inputDecorationTheme: InputDecorationTheme(
          filled: true,
          fillColor: NexoDesign.subtleSurface,
          contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
          hintStyle: const TextStyle(color: NexoDesign.secondary),
          border: OutlineInputBorder(
            borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
            borderSide: const BorderSide(color: NexoDesign.separator),
          ),
          enabledBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
            borderSide: const BorderSide(color: NexoDesign.separator),
          ),
          focusedBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
            borderSide: const BorderSide(color: NexoDesign.accent, width: 1.5),
          ),
        ),
        cardTheme: CardThemeData(
          color: NexoDesign.surface,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          margin: EdgeInsets.zero,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(NexoDesign.radiusLarge),
            side: const BorderSide(color: NexoDesign.separator),
          ),
        ),
        dialogTheme: DialogThemeData(
          backgroundColor: NexoDesign.surface,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(NexoDesign.radiusLarge),
            side: const BorderSide(color: NexoDesign.separator),
          ),
          titleTextStyle: const TextStyle(
            color: NexoDesign.ink,
            fontSize: 18,
            fontWeight: FontWeight.w700,
          ),
          contentTextStyle: const TextStyle(
            color: NexoDesign.secondary,
            fontSize: 14,
            height: 1.5,
          ),
        ),
        appBarTheme: const AppBarTheme(
          backgroundColor: NexoDesign.background,
          foregroundColor: NexoDesign.ink,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          centerTitle: false,
          systemOverlayStyle: _systemUiStyle,
        ),
        navigationBarTheme: const NavigationBarThemeData(
          backgroundColor: Colors.transparent,
          indicatorColor: NexoDesign.selectedSurface,
          elevation: 0,
          height: 68,
          labelTextStyle: WidgetStatePropertyAll(
            TextStyle(
              color: NexoDesign.secondary,
              fontSize: 11,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
        snackBarTheme: SnackBarThemeData(
          behavior: SnackBarBehavior.floating,
          backgroundColor: NexoDesign.ink,
          contentTextStyle: const TextStyle(color: Colors.white, fontSize: 14),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
          ),
        ),
      ),
      home: const NexoHomePage(),
    );
  }
}
