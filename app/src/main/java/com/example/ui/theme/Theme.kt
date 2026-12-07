package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val HashPulseDarkColorScheme = darkColorScheme(
    primary = TelemetryCyan,
    onPrimary = TextOnNeon,
    primaryContainer = TelemetryCyanDim,
    onPrimaryContainer = TelemetryCyan,
    secondary = MatrixEmerald,
    onSecondary = TextOnNeon,
    secondaryContainer = MatrixEmeraldDim,
    onSecondaryContainer = MatrixEmerald,
    tertiary = BitcoinAmber,
    onTertiary = TextOnNeon,
    tertiaryContainer = BitcoinAmberDim,
    onTertiaryContainer = BitcoinAmber,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = CarbonSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedGraphite,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = CarbonSurface,
    surfaceContainer = ElevatedGraphite,
    surfaceContainerHigh = SurfaceHigh,
    outline = RimOutline,
    outlineVariant = RimOutlineSubtle,
    error = ThermalRed,
    onError = TextPrimary,
    errorContainer = ThermalRedDim,
    onErrorContainer = ThermalRed
)

val HashPulseShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HashPulseTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = HashPulseDarkColorScheme,
        typography = Typography,
        shapes = HashPulseShapes,
        content = content
    )
}
