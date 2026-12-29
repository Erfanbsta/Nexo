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
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nexo.nativeapp.R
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
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF0754B0),
    secondary = Color(0xFF52678A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E6FF),
    onSecondaryContainer = Color(0xFF0B1A3A),
    background = Color(0xFFEEF4FF),
    onBackground = Color(0xFF0B1A3A),
    surface = Color(0xFFFBFDFF),
    onSurface = Color(0xFF0B1A3A),
    surfaceVariant = Color(0xFFE6EEFB),
    onSurfaceVariant = Color(0xFF5B6B8C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FBFF),
    surfaceContainer = Color(0xFFF3F8FF),
    surfaceContainerHigh = Color(0xFFFBFDFF),
    surfaceContainerHighest = Color(0xFFFBFDFF),
    outline = Color(0xFFA9BEDF),
    outlineVariant = Color(0xFFDCE7F8),
)

// Neutral black and grey surfaces; blue is kept only as the accent.
private val DarkScheme = darkColorScheme(
    primary = Color(0xFF3D9BFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF14283F),
    onPrimaryContainer = Color(0xFFD6E8FF),
    secondary = Color(0xFFC7C7CC),
    onSecondary = Color(0xFF1C1C1E),
    secondaryContainer = Color(0xFF2C2C2E),
    onSecondaryContainer = Color(0xFFF2F2F7),
    tertiary = Color(0xFF25D7FF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF2F2F7),
    surface = Color(0xFF141416),
    onSurface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFF242426),
    onSurfaceVariant = Color(0xFF9A9AA1),
    surfaceTint = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0E0E10),
    surfaceContainer = Color(0xFF141416),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF161618),
    outline = Color(0xFF55555A),
    outlineVariant = Color(0xFF29292C),
)

private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private fun TextStyle.inter(weight: FontWeight? = null) =
    copy(fontFamily = Inter, fontWeight = weight ?: fontWeight)

private val NexoTypography = Typography().let { base ->
    Typography(
        displayLarge = base.displayLarge.inter(FontWeight.Bold),
        displayMedium = base.displayMedium.inter(FontWeight.Bold),
        displaySmall = base.displaySmall.inter(FontWeight.Bold),
        headlineLarge = base.headlineLarge.inter(FontWeight.Bold),
        headlineMedium = base.headlineMedium.inter(FontWeight.Bold),
        headlineSmall = base.headlineSmall.inter(FontWeight.Bold),
        titleLarge = base.titleLarge.inter(FontWeight.SemiBold).copy(fontSize = 19.sp),
        titleMedium = base.titleMedium.inter(FontWeight.SemiBold),
        titleSmall = base.titleSmall.inter(FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.inter(),
        bodyMedium = base.bodyMedium.inter(),
        bodySmall = base.bodySmall.inter(),
        labelLarge = base.labelLarge.inter(FontWeight.SemiBold),
        labelMedium = base.labelMedium.inter(),
        labelSmall = base.labelSmall.inter(),
    )
}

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
            typography = NexoTypography,
            shapes = Shapes(
                small = RoundedCornerShape(14.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(26.dp),
            ),
            content = content,
        )
    }
}
