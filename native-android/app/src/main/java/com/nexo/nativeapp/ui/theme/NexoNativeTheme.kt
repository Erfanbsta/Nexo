package com.nexo.nativeapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.nexo.nativeapp.data.ThemePreference

/**
 * Central Native Nexo theme entry point.
 *
 * Keep the established Nexo palette and user-selectable light/dark/system behavior
 * stable while screens are progressively moved out of MainActivity.
 */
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
    val currentDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale * textScale.coerceIn(0.8f, 1.4f),
        ),
    ) {
        val scheme = if (dark) {
            darkColorScheme(
                primary = Color(0xFF9DBBFF),
                onPrimary = Color(0xFF062E69),
                primaryContainer = Color(0xFF174A9A),
                onPrimaryContainer = Color(0xFFDCE7FF),
                secondary = Color(0xFFB8C7E8),
                background = Color(0xFF0B111B),
                surface = Color(0xFF111A27),
                surfaceVariant = Color(0xFF253247),
                onSurface = Color(0xFFE7ECF5),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF245EDB),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFDCE7FF),
                onPrimaryContainer = Color(0xFF102F70),
                secondary = Color(0xFF526887),
                background = Color(0xFFF4F7FC),
                surface = Color(0xFFFFFFFF),
                surfaceVariant = Color(0xFFE8EEF8),
                onSurface = Color(0xFF182337),
            )
        }
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

