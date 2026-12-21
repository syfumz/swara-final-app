package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val SwaraDarkColorScheme = darkColorScheme(
    primary = SwaraTextPrimary,
    onPrimary = SwaraBackground,
    primaryContainer = SwaraForestMuted,
    onPrimaryContainer = SwaraTextPrimary,
    secondary = SwaraForestAccent,
    onSecondary = SwaraBackground,
    secondaryContainer = SwaraForestMuted,
    onSecondaryContainer = SwaraTextPrimary,
    tertiary = SwaraTextMuted,
    background = SwaraBackground,
    onBackground = SwaraTextPrimary,
    surface = SwaraSurfaceDeep,
    onSurface = SwaraTextPrimary,
    surfaceVariant = SwaraSheetBackground,
    onSurfaceVariant = SwaraTextSecondary,
    outline = SwaraGlassBorder,
)

private val SwaraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SwaraTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SwaraDarkColorScheme,
        typography = SwaraTypography,
        shapes = SwaraShapes,
        content = content,
    )
}
