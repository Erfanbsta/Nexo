import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'models/appearance_preferences.dart';
import 'screens/nexo_home_page.dart';
import 'services/app_settings_repository.dart';
import 'services/vpn_engine_options_repository.dart';
import 'services/server_profile_repository.dart';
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
  final ServerProfileRepository _profileRepository = ServerProfileRepository();
  final AppSettingsRepository _appSettingsRepository = AppSettingsRepository();
  final VpnEngineOptionsRepository _vpnEngineOptionsRepository =
      VpnEngineOptionsRepository();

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
      systemNavigationBarColor: dark ? NexoColors.dark.background : NexoColors.light.background,
      systemNavigationBarIconBrightness: dark ? Brightness.light : Brightness.dark,
      systemNavigationBarDividerColor: dark ? NexoColors.dark.separator : NexoColors.light.separator,
      systemStatusBarContrastEnforced: false,
      systemNavigationBarContrastEnforced: false,
    );
  }

  ThemeData _buildTheme(Brightness brightness) {
    final colors = brightness == Brightness.dark
        ? NexoColors.dark
        : NexoColors.light;
    final colorScheme = ColorScheme.fromSeed(
      seedColor: colors.accent,
      brightness: brightness,
    ).copyWith(
      primary: colors.accent,
      onPrimary: colors.onAccent,
      secondary: colors.success,
      error: colors.danger,
      surface: colors.surface,
      surfaceTint: Colors.transparent,
    );

    return ThemeData(
      useMaterial3: true,
      brightness: brightness,
      colorScheme: colorScheme,
      extensions: <ThemeExtension<dynamic>>[colors],
      scaffoldBackgroundColor: colors.background,
      canvasColor: colors.background,
      fontFamily: null,
      visualDensity: VisualDensity.standard,
      splashFactory: InkRipple.splashFactory,
      textTheme: TextTheme(
        displayLarge: TextStyle(color: colors.ink, fontWeight: FontWeight.w700),
        displayMedium: TextStyle(color: colors.ink, fontWeight: FontWeight.w700),
        displaySmall: TextStyle(color: colors.ink, fontWeight: FontWeight.w700),
        headlineLarge: TextStyle(color: colors.ink, fontWeight: FontWeight.w700),
        headlineMedium: TextStyle(color: colors.ink, fontWeight: FontWeight.w700),
        headlineSmall: TextStyle(color: colors.ink, fontWeight: FontWeight.w700),
        titleLarge: TextStyle(color: colors.ink, fontWeight: FontWeight.w700),
        titleMedium: TextStyle(color: colors.ink, fontWeight: FontWeight.w600),
        titleSmall: TextStyle(color: colors.ink, fontWeight: FontWeight.w600),
        bodyLarge: TextStyle(color: colors.ink),
        bodyMedium: TextStyle(color: colors.ink),
        bodySmall: TextStyle(color: colors.secondary),
        labelLarge: const TextStyle(fontWeight: FontWeight.w600),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          backgroundColor: colors.accent,
          foregroundColor: colors.onAccent,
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
          foregroundColor: colors.accent,
          minimumSize: const Size(0, NexoDesign.controlHeight),
          side: BorderSide(color: colors.separator),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
          ),
        ),
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(
          foregroundColor: colors.accent,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(NexoDesign.radiusSmall),
          ),
        ),
      ),
      switchTheme: SwitchThemeData(
        thumbColor: const WidgetStatePropertyAll(Colors.white),
        trackColor: WidgetStateProperty.resolveWith((states) =>
            states.contains(WidgetState.selected)
                ? colors.success
                : colors.separator,
        ),
        trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: colors.subtleSurface,
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
        hintStyle: TextStyle(color: colors.secondary),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
          borderSide: BorderSide(color: colors.separator),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
          borderSide: BorderSide(color: colors.separator),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
          borderSide: BorderSide(color: colors.accent, width: 1.5),
        ),
      ),
      cardTheme: CardThemeData(
        color: colors.surface,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        margin: EdgeInsets.zero,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusLarge),
          side: BorderSide(color: colors.separator),
        ),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: colors.surface,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusLarge),
          side: BorderSide(color: colors.separator),
        ),
        titleTextStyle: TextStyle(
          color: colors.ink,
          fontSize: 18,
          fontWeight: FontWeight.w700,
        ),
        contentTextStyle: TextStyle(
          color: colors.secondary,
          fontSize: 14,
          height: 1.5,
        ),
      ),
      appBarTheme: AppBarTheme(
        backgroundColor: colors.background,
        foregroundColor: colors.ink,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        centerTitle: false,
        systemOverlayStyle: _systemUiStyle(brightness),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: Colors.transparent,
        indicatorColor: colors.selectedSurface,
        elevation: 0,
        height: 68,
        labelTextStyle: WidgetStatePropertyAll(
          TextStyle(
            color: colors.secondary,
            fontSize: 11,
            fontWeight: FontWeight.w600,
          ),
        ),
      ),
      snackBarTheme: SnackBarThemeData(
        behavior: SnackBarBehavior.floating,
        backgroundColor: brightness == Brightness.dark ? colors.surface : colors.ink,
        contentTextStyle: TextStyle(
          color: brightness == Brightness.dark ? colors.ink : Colors.white,
          fontSize: 14,
        ),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(NexoDesign.radiusMedium),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final platformBrightness = WidgetsBinding.instance.platformDispatcher.platformBrightness;
    final effectiveBrightness = switch (_themePreference) {
      NexoThemePreference.system => platformBrightness,
      NexoThemePreference.light => Brightness.light,
      NexoThemePreference.dark => Brightness.dark,
    };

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
            child: CupertinoTheme(
              data: CupertinoThemeData(
                brightness: effectiveBrightness,
                primaryColor: effectiveBrightness == Brightness.dark
                    ? NexoColors.dark.accent
                    : NexoColors.light.accent,
                scaffoldBackgroundColor: effectiveBrightness == Brightness.dark
                    ? NexoColors.dark.background
                    : NexoColors.light.background,
              ),
              child: child ?? const SizedBox.shrink(),
            ),
          ),
        );
      },
      home: NexoHomePage(
        profileRepository: _profileRepository,
        settingsRepository: _appSettingsRepository,
        vpnEngineOptionsRepository: _vpnEngineOptionsRepository,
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
