package com.instaprep.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.instaprep.app.data.ThemeMode

// Forest green, sage, warm ivory and muted orange (from the InstaPrep prototype).
private val LightColors = lightColorScheme(
    primary = Color(0xFF216447),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBDD),
    onPrimaryContainer = Color(0xFF0F2F21),
    secondary = Color(0xFFB8682F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF9E5D1),
    onSecondaryContainer = Color(0xFF4A2410),
    tertiary = Color(0xFF214D39),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDECAD),
    onTertiaryContainer = Color(0xFF1E2A0B),
    background = Color(0xFFF8F5EE),
    onBackground = Color(0xFF20332B),
    surface = Color(0xFFF8F5EE),
    onSurface = Color(0xFF20332B),
    surfaceVariant = Color(0xFFEEEAE1),
    onSurfaceVariant = Color(0xFF66736B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF4F1EA),
    surfaceContainerHighest = Color(0xFFEEEAE1),
    outline = Color(0xFFD5D0C4),
    outlineVariant = Color(0xFFE6E2D8),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7CC4A0),
    onPrimary = Color(0xFF07291A),
    primaryContainer = Color(0xFF1F3A2D),
    onPrimaryContainer = Color(0xFFCDEBD8),
    secondary = Color(0xFFE6A06B),
    onSecondary = Color(0xFF3A1E08),
    secondaryContainer = Color(0xFF3A2A1E),
    onSecondaryContainer = Color(0xFFF9DCC4),
    tertiary = Color(0xFFB9D38A),
    onTertiary = Color(0xFF1E2A0B),
    tertiaryContainer = Color(0xFF3D4A22),
    onTertiaryContainer = Color(0xFFDDECAD),
    background = Color(0xFF111915),
    onBackground = Color(0xFFE6EEE8),
    surface = Color(0xFF111915),
    onSurface = Color(0xFFE6EEE8),
    surfaceVariant = Color(0xFF22302A),
    onSurfaceVariant = Color(0xFFA3B1A8),
    surfaceContainerLowest = Color(0xFF0C130F),
    surfaceContainerLow = Color(0xFF18221D),
    surfaceContainer = Color(0xFF18221D),
    surfaceContainerHigh = Color(0xFF1E2A24),
    surfaceContainerHighest = Color(0xFF22302A),
    outline = Color(0xFF3A4A41),
    outlineVariant = Color(0xFF2C3A33),
    error = Color(0xFFF2B8B5),
)

private val base = Typography()
private val AppTypography = base.copy(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

val Eyebrow = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun InstaPrepTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
