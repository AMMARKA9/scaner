package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class SnapPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val surfaceTint: Color,
    val primary: Color,
    val primaryDeep: Color,
    val primaryContainer: Color,
    val secondary: Color,
    val secondaryDeep: Color,
    val secondaryContainer: Color,
    val accent: Color,
    val accentDeep: Color,
    val accentContainer: Color,
    val textPrimary: Color,
    val textBody: Color,
    val textMuted: Color,
    val outline: Color,
    val outlineSoft: Color,
    val error: Color,
    val errorContainer: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    val headerTop: Color
)

// SnapDoc Visual Identity — Deeper Calm Light Palette
val SnapLightPalette = SnapPalette(
    isDark = false,
    background = Color(0xFFEAF0F4),
    surface = Color(0xFFF9FBFC),
    surfaceSubtle = Color(0xFFDEE6EC),
    surfaceTint = Color(0xFFD9E8F2),
    primary = Color(0xFF4D9CC9),
    primaryDeep = Color(0xFF1E5C85),
    primaryContainer = Color(0xFFD3E7F5),
    secondary = Color(0xFF62B593),
    secondaryDeep = Color(0xFF1E5A44),
    secondaryContainer = Color(0xFFD5ECE2),
    accent = Color(0xFFEBB094),
    accentDeep = Color(0xFF7D3F24),
    accentContainer = Color(0xFFF5DDD1),
    textPrimary = Color(0xFF243442),
    textBody = Color(0xFF3E5060),
    textMuted = Color(0xFF647686),
    outline = Color(0xFFCFD9E1),
    outlineSoft = Color(0xFFDCE4EB),
    error = Color(0xFFBA4A4A),
    errorContainer = Color(0xFFF5DFDF),
    gradientStart = Color(0xFF3E90C4),
    gradientEnd = Color(0xFF4BA88C),
    headerTop = Color(0xFFD5E6F2)
)

// SnapDoc Visual Identity — Calm Slate Night Palette
val SnapDarkPalette = SnapPalette(
    isDark = true,
    background = Color(0xFF111921),
    surface = Color(0xFF19232D),
    surfaceSubtle = Color(0xFF212E3B),
    surfaceTint = Color(0xFF1D2D3B),
    primary = Color(0xFF5CAEE0),
    primaryDeep = Color(0xFF8ECDF0),
    primaryContainer = Color(0xFF1D3B50),
    secondary = Color(0xFF68C29F),
    secondaryDeep = Color(0xFF8EDBBF),
    secondaryContainer = Color(0xFF1B3A30),
    accent = Color(0xFFE8AE91),
    accentDeep = Color(0xFFF5CBB5),
    accentContainer = Color(0xFF3E2B22),
    textPrimary = Color(0xFFE7EFF5),
    textBody = Color(0xFFC2D0DC),
    textMuted = Color(0xFF8B9FAF),
    outline = Color(0xFF2D3E4E),
    outlineSoft = Color(0xFF243340),
    error = Color(0xFFE07575),
    errorContainer = Color(0xFF3D2224),
    gradientStart = Color(0xFF347FAF),
    gradientEnd = Color(0xFF3F947B),
    headerTop = Color(0xFF172633)
)

val LocalSnapPalette = staticCompositionLocalOf { SnapLightPalette }

// Theme-reactive color properties so every screen automatically supports Light & Dark mode
val SnapBackground: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.background
val SnapSurface: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.surface
val SnapSurfaceSubtle: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.surfaceSubtle
val SnapSurfaceTint: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.surfaceTint

val SnapPrimary: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.primary
val SnapPrimaryDeep: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.primaryDeep
val SnapPrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.primaryContainer

val SnapSecondary: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.secondary
val SnapSecondaryDeep: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.secondaryDeep
val SnapSecondaryContainer: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.secondaryContainer

val SnapAccent: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.accent
val SnapAccentDeep: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.accentDeep
val SnapAccentContainer: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.accentContainer

val SnapTextPrimary: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.textPrimary
val SnapTextBody: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.textBody
val SnapTextMuted: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.textMuted

val SnapOutline: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.outline
val SnapOutlineSoft: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.outlineSoft

val SnapError: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.error
val SnapErrorContainer: Color @Composable @ReadOnlyComposable get() = LocalSnapPalette.current.errorContainer
