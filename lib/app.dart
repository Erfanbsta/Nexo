import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'models/appearance_preferences.dart';
import 'screens/nexo_home_page.dart';
import 'theme/nexo_design.dart';

class NexoApp extends StatefulWidget {
  const NexoApp({super.key});

  @override
  State<NexoApp> createState() => _NexoAppState();
}

class _NexoAppState extends State<NexoApp> with WidgetsBindingObserver {
  NexoThemePreference _themePreference = NexoThemePreference.system;
  bool _hapticsEnabled = true;
  bool _reduceMotion = false;
  double _textScale = 1;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _loadPreferences();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangePlatformBrightness() {
    if (_themePreference == NexoThemePreference.system && mounted) {
      setState(() {});
    }
  }

  Future<void> _loadPreferences() async {
    final prefs = await SharedPreferences.getInstance();
    final savedTheme = prefs.getString('nexo_theme_preference');
    final theme = NexoThemePreference.values.where((value) => value.name == savedTheme);
    if (!mounted) return;
    setState(() {
      _themePreference = theme.isEmpty ? NexoThemePreference.system : theme.first;
      _hapticsEnabled = prefs.getBool('nexo_haptics_enabled') ?? true;
      _reduceMotion = prefs.getBool('nexo_reduce_motion') ?? false;
      _textScale = (prefs.getDouble('nexo_text_scale') ?? 1).clamp(.9, 1.3).toDouble();
    });
  }

  Future<void> _saveTheme(NexoThemePreference value) async {
    setState(() => _themePreference = value);
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString('nexo_theme_preference', value.name);
  }

  Future<void> _saveHaptics(bool value) async {
    setState(() => _hapticsEnabled = value);
    final prefs = await SharedPreferences.getInstance();
    await prefs.setBool('nexo_haptics_enabled', value);
  }

  Future<void> _saveReduceMotion(bool value) async {
    setState(() => _reduceMotion = value);
    final prefs = await SharedPreferences.getInstance();
    await prefs.setBool('nexo_reduce_motion', value);
  }

  Future<void> _saveTextScale(double value) async {
    setState(() => _textScale = value.clamp(.9, 1.3).toDouble());
    final prefs = await SharedPreferences.getInstance();
    await prefs.setDouble('nexo_text_scale', _textScale);
  }

  SystemUiOverlayStyle _systemUiStyle(Brightness brightness) {
    final dark = brightness == Brightness.dark;
    return SystemUiOverlayStyle(
      statusBarColor: Colors.transparent,
      statusBarIconBrightness: dark ? Brightness.light : Brightness.dark,
      statusBarBrightness: dark ? Brightness.dark : Brightness.light,
      systemNavigationBarColor: dark ? const Color(0xFF000000) : NexoDesign.background,
      systemNavigationBarIconBrightness: dark ? Brightness.light : Brightness.dark,
      systemNavigationBarDividerColor: NexoDesign.separator,
      systemStatusBarContrastEnforced: false,
      systemNavigationBarContrastEnforced: false,
    );
  }

  ThemeData _buildTheme(Brightness brightness) {
    final previous = NexoDesign.darkMode;
    NexoDesign.darkMode = brightness == Brightness.dark;
    final colors = ColorScheme.fromSeed(
      seedColor: NexoDesign.accent,
      brightness: brightness,
    ).copyWith(
      primary: NexoDesign.accent,
      onPrimary: Colors.white,
      secondary: NexoDesign.success,
      error: NexoDesign.danger,
      surface: NexoDesign.surface,
      surfaceTint: Colors.transparent,
    );
    final theme = ThemeData(
      useMaterial3: true,
      brightness: brightness,
      colorScheme: colors,
      scaffoldBackgroundColor: NexoDesign.background,
      canvasColor: NexoDesign.background,
      fontFamily: null,
      visualDensity: VisualDensity.standard,
      splashFactory: InkSparkle.splashFactory,
      textTheme: TextTheme(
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
        labelLarge: const TextStyle(fontWeight: FontWeight.w600),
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
          side: BorderSide(color: NexoDesign.separator),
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
              : NexoDesign.separator,
        ),
        trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: NexoDesign.subtleSurface,
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
        hintStyle: TextStyle(color: NexoDesign.secondary),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
          borderSide: BorderSide(color: NexoDesign.separator),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
          borderSide: BorderSide(color: NexoDesign.separator),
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
          side: BorderSide(color: NexoDesign.separator),
        ),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: NexoDesign.surface,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusLarge),
          side: BorderSide(color: NexoDesign.separator),
        ),
        titleTextStyle: TextStyle(
          color: NexoDesign.ink,
          fontSize: 18,
          fontWeight: FontWeight.w700,
        ),
        contentTextStyle: TextStyle(
          color: NexoDesign.secondary,
          fontSize: 14,
          height: 1.5,
        ),
      ),
      appBarTheme: AppBarTheme(
        backgroundColor: NexoDesign.background,
        foregroundColor: NexoDesign.ink,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        centerTitle: false,
        systemOverlayStyle: _systemUiStyle(brightness),
      ),
      navigationBarTheme: NavigationBarThemeData(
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
    );
    NexoDesign.darkMode = previous;
    return theme;
  }

  @override
  Widget build(BuildContext context) {
    final platformBrightness = WidgetsBinding.instance.platformDispatcher.platformBrightness;
    final effectiveBrightness = switch (_themePreference) {
      NexoThemePreference.system => platformBrightness,
      NexoThemePreference.light => Brightness.light,
      NexoThemePreference.dark => Brightness.dark,
    };
    NexoDesign.darkMode = effectiveBrightness == Brightness.dark;

    return MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Nexo',
      themeMode: switch (_themePreference) {
        NexoThemePreference.system => ThemeMode.system,
        NexoThemePreference.light => ThemeMode.light,
        NexoThemePreference.dark => ThemeMode.dark,
      },
      theme: _buildTheme(Brightness.light),
      darkTheme: _buildTheme(Brightness.dark),
      builder: (context, child) {
        final media = MediaQuery.of(context);
        final systemTextScale = media.textScaler.scale(1);
        return AnnotatedRegion<SystemUiOverlayStyle>(
          value: _systemUiStyle(effectiveBrightness),
          child: MediaQuery(
            data: media.copyWith(
              textScaler: TextScaler.linear(systemTextScale * _textScale),
              disableAnimations: _reduceMotion,
            ),
            child: child ?? const SizedBox.shrink(),
          ),
        );
      },
      home: NexoHomePage(
        themePreference: _themePreference,
        hapticsEnabled: _hapticsEnabled,
        reduceMotion: _reduceMotion,
        textScale: _textScale,
        onThemeChanged: _saveTheme,
        onHapticsChanged: _saveHaptics,
        onReduceMotionChanged: _saveReduceMotion,
        onTextScaleChanged: _saveTextScale,
      ),
    );
  }
}
