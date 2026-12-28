package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = ForgeAmber,
    onPrimary = Color(0xFF1F1200),
    primaryContainer = ForgeAmberContainerDark,
    onPrimaryContainer = ForgeOnAmberContainerDark,
    secondary = ForgeEmerald,
    onSecondary = Color(0xFF002116),
    secondaryContainer = ForgeEmeraldContainerDark,
    onSecondaryContainer = ForgeOnEmeraldContainerDark,
    tertiary = ForgeSky,
    onTertiary = Color(0xFF001E2E),
    tertiaryContainer = ForgeSkyContainerDark,
    onTertiaryContainer = ForgeOnSkyContainerDark,
    error = ForgeError,
    onError = Color(0xFF2B0000),
    errorContainer = ForgeErrorContainerDark,
    onErrorContainer = ForgeOnErrorContainerDark,
    background = ForgeBgDark,
    onBackground = ForgeOnBgDark,
    surface = ForgeSurfaceDark,
    onSurface = ForgeOnBgDark,
    surfaceVariant = ForgeSurfaceVariantDark,
    onSurfaceVariant = ForgeOnSurfaceMutedDark,
    surfaceContainerLowest = ForgeBgDark,
    surfaceContainerLow = Color(0xFF12171E),
    surfaceContainer = ForgeSurfaceDark,
    surfaceContainerHigh = ForgeSurfaceVariantDark,
    surfaceContainerHighest = ForgeSurfaceHighDark,
    outline = ForgeOutlineDark,
    outlineVariant = ForgeOutlineVariantDark
)

private val LightColorScheme = lightColorScheme(
    primary = ForgeAmberDark,
    onPrimary = Color.White,
    primaryContainer = ForgeAmberContainerLight,
    onPrimaryContainer = ForgeOnAmberContainerLight,
    secondary = ForgeEmeraldDark,
    onSecondary = Color.White,
    secondaryContainer = ForgeEmeraldContainerLight,
    onSecondaryContainer = ForgeOnEmeraldContainerLight,
    tertiary = ForgeSkyDark,
    onTertiary = Color.White,
    tertiaryContainer = ForgeSkyContainerLight,
    onTertiaryContainer = ForgeOnSkyContainerLight,
    error = ForgeErrorDark,
    onError = Color.White,
    errorContainer = ForgeErrorContainerLight,
    onErrorContainer = ForgeOnErrorContainerLight,
    background = ForgeBgLight,
    onBackground = ForgeOnBgLight,
    surface = ForgeSurfaceLight,
    onSurface = ForgeOnBgLight,
    surfaceVariant = ForgeSurfaceVariantLight,
    onSurfaceVariant = ForgeOnSurfaceMutedLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = ForgeSurfaceLight,
    surfaceContainerHigh = ForgeSurfaceVariantLight,
    surfaceContainerHighest = ForgeSurfaceHighLight,
    outline = ForgeOutlineLight,
    outlineVariant = ForgeOutlineVariantLight
)

val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VijenderApkBuilderTheme(
    themeMode: String = "dark",
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColorScheme else LightColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
