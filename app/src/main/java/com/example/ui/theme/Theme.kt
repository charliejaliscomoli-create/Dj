package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FamousDarkColorScheme = darkColorScheme(
    primary = NeonViolet,
    onPrimary = TextPrimary,
    primaryContainer = DeckSurfaceElevated,
    onPrimaryContainer = NeonVioletBright,
    secondary = NeonCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = DeckSurface,
    onSecondaryContainer = NeonCyanGlow,
    tertiary = ElectricBlue,
    onTertiary = TextPrimary,
    background = ObsidianBlack,
    onBackground = TextPrimary,
    surface = StudioMidnight,
    onSurface = TextPrimary,
    surfaceVariant = DeckSurface,
    onSurfaceVariant = TextSecondary,
    outline = DeckStroke,
    error = StatusCoral,
    onError = TextPrimary
)

private val FamousShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun FamousDjTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FamousDarkColorScheme,
        typography = FamousTypography,
        shapes = FamousShapes,
        content = content
    )
}
