package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val SnapDocLightColorScheme = lightColorScheme(
    primary = SnapLightPalette.primary,
    onPrimary = Color.White,
    primaryContainer = SnapLightPalette.primaryContainer,
    onPrimaryContainer = SnapLightPalette.primaryDeep,
    secondary = SnapLightPalette.secondary,
    onSecondary = Color.White,
    secondaryContainer = SnapLightPalette.secondaryContainer,
    onSecondaryContainer = SnapLightPalette.secondaryDeep,
    tertiary = SnapLightPalette.accent,
    onTertiary = SnapLightPalette.accentDeep,
    tertiaryContainer = SnapLightPalette.accentContainer,
    onTertiaryContainer = SnapLightPalette.accentDeep,
    background = SnapLightPalette.background,
    onBackground = SnapLightPalette.textBody,
    surface = SnapLightPalette.surface,
    onSurface = SnapLightPalette.textBody,
    surfaceVariant = SnapLightPalette.surfaceSubtle,
    onSurfaceVariant = SnapLightPalette.textMuted,
    surfaceContainerLowest = SnapLightPalette.surface,
    surfaceContainerLow = Color(0xFFF3F6F9),
    surfaceContainer = SnapLightPalette.surfaceSubtle,
    surfaceContainerHigh = Color(0xFFD4DEE6),
    surfaceContainerHighest = Color(0xFFCAD5DF),
    outline = SnapLightPalette.outline,
    outlineVariant = SnapLightPalette.outlineSoft,
    error = SnapLightPalette.error,
    onError = Color.White,
    errorContainer = SnapLightPalette.errorContainer,
    onErrorContainer = SnapLightPalette.error
)

private val SnapDocDarkColorScheme = darkColorScheme(
    primary = SnapDarkPalette.primary,
    onPrimary = Color(0xFF0A1B27),
    primaryContainer = SnapDarkPalette.primaryContainer,
    onPrimaryContainer = SnapDarkPalette.primaryDeep,
    secondary = SnapDarkPalette.secondary,
    onSecondary = Color(0xFF0B2219),
    secondaryContainer = SnapDarkPalette.secondaryContainer,
    onSecondaryContainer = SnapDarkPalette.secondaryDeep,
    tertiary = SnapDarkPalette.accent,
    onTertiary = Color(0xFF2B180F),
    tertiaryContainer = SnapDarkPalette.accentContainer,
    onTertiaryContainer = SnapDarkPalette.accentDeep,
    background = SnapDarkPalette.background,
    onBackground = SnapDarkPalette.textBody,
    surface = SnapDarkPalette.surface,
    onSurface = SnapDarkPalette.textBody,
    surfaceVariant = SnapDarkPalette.surfaceSubtle,
    onSurfaceVariant = SnapDarkPalette.textMuted,
    surfaceContainerLowest = Color(0xFF0D141B),
    surfaceContainerLow = Color(0xFF151E27),
    surfaceContainer = SnapDarkPalette.surface,
    surfaceContainerHigh = SnapDarkPalette.surfaceSubtle,
    surfaceContainerHighest = Color(0xFF2A3947),
    outline = SnapDarkPalette.outline,
    outlineVariant = SnapDarkPalette.outlineSoft,
    error = SnapDarkPalette.error,
    onError = Color(0xFF2B0E0E),
    errorContainer = SnapDarkPalette.errorContainer,
    onErrorContainer = SnapDarkPalette.error
)

val SnapDocShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/** Signature sky-blue to mint-teal gradient reactive to Light/Dark theme */
val SnapGradientBrush: Brush
    @Composable
    @ReadOnlyComposable
    get() = Brush.linearGradient(
        colors = listOf(LocalSnapPalette.current.gradientStart, LocalSnapPalette.current.gradientEnd)
    )

val SnapSoftHeaderBrush: Brush
    @Composable
    @ReadOnlyComposable
    get() = Brush.verticalGradient(
        colors = listOf(
            LocalSnapPalette.current.headerTop,
            LocalSnapPalette.current.background
        )
    )

@Composable
fun SnapDocTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) SnapDarkPalette else SnapLightPalette
    val colorScheme = if (darkTheme) SnapDocDarkColorScheme else SnapDocLightColorScheme
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalSnapPalette provides palette
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SnapDocTypography,
            shapes = SnapDocShapes,
            content = content
        )
    }
}
