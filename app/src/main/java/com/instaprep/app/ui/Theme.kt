package com.instaprep.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Clean, light kitchen palette: warm off-white, sage green, terracotta accent.
private val KitchenColors = lightColorScheme(
    primary = Color(0xFF3F7D5B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEEDF),
    onPrimaryContainer = Color(0xFF103822),
    secondary = Color(0xFFD9774B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBE3D6),
    onSecondaryContainer = Color(0xFF5A2A12),
    background = Color(0xFFFAF8F4),
    onBackground = Color(0xFF1F2421),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F2421),
    surfaceVariant = Color(0xFFF1EEE8),
    onSurfaceVariant = Color(0xFF5C625E),
    outline = Color(0xFFD9D4CB),
    outlineVariant = Color(0xFFE8E3DA),
)

private val KitchenShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun InstaPrepTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KitchenColors,
        typography = Typography(),
        shapes = KitchenShapes,
        content = content,
    )
}
