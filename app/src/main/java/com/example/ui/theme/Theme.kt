package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VoltPitchColorScheme = darkColorScheme(
    primary = P1Primary,
    onPrimary = TextPrimary,
    primaryContainer = P1Deep,
    onPrimaryContainer = P1Bright,
    secondary = P2Primary,
    onSecondary = TextPrimary,
    secondaryContainer = P2Deep,
    onSecondaryContainer = P2Bright,
    tertiary = VoltGreen,
    onTertiary = PitchBlack,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = CarbonSurface,
    onSurface = TextPrimary,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = TextSecondary,
    outline = CarbonBorder,
    outlineVariant = CarbonBorderSoft,
    error = AlertRed,
    onError = TextPrimary,
    errorContainer = AlertRedDeep,
    onErrorContainer = AlertRed
)

private val VoltPitchShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VoltPitchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VoltPitchColorScheme,
        typography = VoltPitchTypography,
        shapes = VoltPitchShapes,
        content = content
    )
}
