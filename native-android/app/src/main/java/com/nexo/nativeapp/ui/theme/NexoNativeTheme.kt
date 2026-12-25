package com.nexo.nativeapp.ui.theme

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.data.ThemePreference

val NexoConnected = Color(0xFF12B76A)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0A7BFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF053A7A),
    secondary = Color(0xFF52678A),
    background = Color(0xFFEFF5FF),
    onBackground = Color(0xFF0B1A3A),
    surface = Color(0xF2FFFFFF),
    onSurface = Color(0xFF0B1A3A),
    surfaceVariant = Color(0xFFE6EEFB),
    onSurfaceVariant = Color(0xFF5B6B8C),
    surfaceContainerHighest = Color(0xE6FFFFFF),
    surfaceContainerHigh = Color(0xFFF6F9FF),
    outlineVariant = Color(0xFFD9E5F7),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4DA2FF),
    onPrimary = Color(0xFF00264F),
    primaryContainer = Color(0xFF12467F),
    onPrimaryContainer = Color(0xFFD9E9FF),
    secondary = Color(0xFFB4C4E4),
    background = Color(0xFF08101D),
    onBackground = Color(0xFFE8EFFB),
    surface = Color(0xF2131F33),
    onSurface = Color(0xFFE8EFFB),
    surfaceVariant = Color(0xFF1D2B44),
    onSurfaceVariant = Color(0xFF9FB0CE),
    surfaceContainerHighest = Color(0xE6162339),
    surfaceContainerHigh = Color(0xFF17233A),
    outlineVariant = Color(0xFF26385A),
)

/** Central Nexo theme: light-blue glass look with a matching dark palette. */
@Composable
fun NexoNativeTheme(
    preference: ThemePreference,
    textScale: Float,
    content: @Composable () -> Unit,
) {
    val dark = when (preference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    // System bar icon color must follow the in-app theme, not only the system theme.
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(activity, dark) {
        val style = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        activity?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    val currentDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale * textScale.coerceIn(0.8f, 1.4f),
        ),
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            shapes = Shapes(
                small = RoundedCornerShape(14.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(26.dp),
            ),
            content = content,
        )
    }
}
