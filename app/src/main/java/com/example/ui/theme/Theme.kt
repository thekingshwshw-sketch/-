package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val SpiderLightColorScheme = lightColorScheme(
    primary = SpiderBlue,
    onPrimary = Color.White,
    primaryContainer = SpiderLightBlue,
    onPrimaryContainer = SpiderNavy,
    secondary = SpiderNavy,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE8F6),
    onSecondaryContainer = SpiderNavy,
    tertiary = SpiderCyan,
    onTertiary = SpiderNavy,
    tertiaryContainer = Color(0xFFD9F6FF),
    onTertiaryContainer = SpiderNavy,
    background = SpiderBackground,
    onBackground = SpiderTextPrimary,
    surface = SpiderSurface,
    onSurface = SpiderTextPrimary,
    surfaceVariant = SpiderSurfaceAlt,
    onSurfaceVariant = SpiderTextSecondary,
    outline = SpiderOutline,
    outlineVariant = Color(0xFFE5ECF4),
    error = SpiderError,
    onError = Color.White,
    errorContainer = SpiderErrorBg,
    onErrorContainer = SpiderError,
)

private val SpiderDarkColorScheme = darkColorScheme(
    primary = SpiderCyan,
    onPrimary = SpiderNavy,
    primaryContainer = SpiderBlueDark,
    onPrimaryContainer = Color.White,
    secondary = SpiderCyanSoft,
    onSecondary = SpiderNavy,
    secondaryContainer = SpiderDarkSurfaceAlt,
    onSecondaryContainer = SpiderDarkText,
    tertiary = SpiderCyan,
    onTertiary = SpiderNavy,
    background = SpiderDarkBg,
    onBackground = SpiderDarkText,
    surface = SpiderDarkSurface,
    onSurface = SpiderDarkText,
    surfaceVariant = SpiderDarkSurfaceAlt,
    onSurfaceVariant = SpiderDarkTextSecondary,
    outline = SpiderDarkOutline,
    outlineVariant = Color(0xFF1B3454),
    error = Color(0xFFEF5350),
    onError = SpiderNavy,
    errorContainer = Color(0xFF4A1818),
    onErrorContainer = Color(0xFFFFCDD2),
)

val SpiderNetShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun SpiderNetTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) SpiderDarkColorScheme else SpiderLightColorScheme
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SpiderNetTypography,
            shapes = SpiderNetShapes,
            content = content,
        )
    }
}
