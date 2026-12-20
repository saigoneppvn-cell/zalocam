package com.yaahua.vcam.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class AppleColors(
    val isDark: Boolean,
    val blue: Color,
    val green: Color,
    val indigo: Color,
    val orange: Color,
    val pink: Color,
    val purple: Color,
    val red: Color,
    val teal: Color,
    val mint: Color,
    val yellow: Color,
    val gray: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val glassFill: Color,
    val glassFillSubtle: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val orbBlue: Color,
    val orbTeal: Color,
    val orbIndigo: Color
)

private val LightAppleColors = AppleColors(
    isDark = false,
    blue = AppleBlueLight,
    green = AppleGreenLight,
    indigo = AppleIndigoLight,
    orange = AppleOrangeLight,
    pink = ApplePinkLight,
    purple = ApplePurpleLight,
    red = AppleRedLight,
    teal = AppleTealLight,
    mint = AppleMintLight,
    yellow = AppleYellowLight,
    gray = AppleGrayLight,
    label = AppleLabelLight,
    secondaryLabel = AppleSecondaryLabelLight,
    tertiaryLabel = AppleTertiaryLabelLight,
    separator = AppleSeparatorLight,
    glassFill = GlassFillLight,
    glassFillSubtle = GlassFillSubtleLight,
    glassBorderTop = GlassBorderTopLight,
    glassBorderBottom = GlassBorderBottomLight,
    orbBlue = GlassOrbBlueLight,
    orbTeal = GlassOrbTealLight,
    orbIndigo = GlassOrbIndigoLight
)

private val DarkAppleColors = AppleColors(
    isDark = true,
    blue = AppleBlueDark,
    green = AppleGreenDark,
    indigo = AppleIndigoDark,
    orange = AppleOrangeDark,
    pink = ApplePinkDark,
    purple = ApplePurpleDark,
    red = AppleRedDark,
    teal = AppleTealDark,
    mint = AppleMintDark,
    yellow = AppleYellowDark,
    gray = AppleGrayDark,
    label = AppleLabelDark,
    secondaryLabel = AppleSecondaryLabelDark,
    tertiaryLabel = AppleTertiaryLabelDark,
    separator = AppleSeparatorDark,
    glassFill = GlassFillDark,
    glassFillSubtle = GlassFillSubtleDark,
    glassBorderTop = GlassBorderTopDark,
    glassBorderBottom = GlassBorderBottomDark,
    orbBlue = GlassOrbBlueDark,
    orbTeal = GlassOrbTealDark,
    orbIndigo = GlassOrbIndigoDark
)

val LocalAppleColors = staticCompositionLocalOf { LightAppleColors }

private val DarkColorScheme = darkColorScheme(
    primary = AppleBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0E2A47),
    onPrimaryContainer = AppleBlueDark,
    secondary = AppleTealDark,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF153138),
    onSecondaryContainer = AppleTealDark,
    tertiary = AppleIndigoDark,
    onTertiary = Color.White,
    error = AppleRedDark,
    onError = Color.White,
    errorContainer = Color(0xFF3E1614),
    onErrorContainer = AppleRedDark,
    background = AppleBackgroundDark,
    onBackground = AppleLabelDark,
    surface = AppleSurfaceDark,
    onSurface = AppleLabelDark,
    surfaceVariant = AppleGray6Dark,
    onSurfaceVariant = AppleSecondaryLabelDark,
    outline = AppleSeparatorDark
)

private val LightColorScheme = lightColorScheme(
    primary = AppleBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5F1FF),
    onPrimaryContainer = AppleBlueLight,
    secondary = AppleTealLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3F5F8),
    onSecondaryContainer = AppleTealLight,
    tertiary = AppleIndigoLight,
    onTertiary = Color.White,
    error = AppleRedLight,
    onError = Color.White,
    errorContainer = Color(0xFFFFEBEA),
    onErrorContainer = AppleRedLight,
    background = AppleBackgroundLight,
    onBackground = AppleLabelLight,
    surface = AppleSurfaceLight,
    onSurface = AppleLabelLight,
    surfaceVariant = AppleGray6Light,
    onSurfaceVariant = AppleSecondaryLabelLight,
    outline = AppleSeparatorLight
)

private val AppleShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun VCAMTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Disabled by default to preserve Apple HIG palette
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val appleColors = if (darkTheme) DarkAppleColors else LightAppleColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
    }

    CompositionLocalProvider(LocalAppleColors provides appleColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppleShapes,
            content = content
        )
    }
}
