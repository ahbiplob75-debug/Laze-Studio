package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = AmberLantern,
    onPrimary = OnAmberLantern,
    primaryContainer = AmberContainerDark,
    onPrimaryContainer = OnAmberContainerDark,
    secondary = MatchaMoss,
    onSecondary = OnMatchaMoss,
    secondaryContainer = MatchaContainerDark,
    onSecondaryContainer = OnMatchaContainerDark,
    tertiary = MistyRainSlate,
    onTertiary = OnMistyRainSlate,
    tertiaryContainer = RainContainerDark,
    onTertiaryContainer = OnRainContainerDark,
    background = TwilightCharcoal,
    onBackground = WarmWashiCream,
    surface = TwilightSurface,
    onSurface = WarmWashiCream,
    surfaceVariant = TwilightSurfaceHigh,
    onSurfaceVariant = SageMutedText,
    surfaceContainerLowest = TwilightSurfaceLowest,
    surfaceContainerLow = TwilightSurfaceLow,
    surfaceContainer = TwilightSurface,
    surfaceContainerHigh = TwilightSurfaceHigh,
    surfaceContainerHighest = TwilightSurfaceHighest,
    outline = SubtlePineBorder,
    outlineVariant = SoftOutlineVariant,
    error = CrimsonError,
    onError = OnCrimsonError,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

private val LightColorScheme = lightColorScheme(
    primary = WashiAmber,
    onPrimary = WashiPaper,
    primaryContainer = WashiAmberContainer,
    onPrimaryContainer = SumiInk,
    secondary = WashiMatcha,
    onSecondary = WashiPaper,
    secondaryContainer = WashiMatchaContainer,
    onSecondaryContainer = SumiInk,
    tertiary = WashiRain,
    onTertiary = WashiPaper,
    tertiaryContainer = WashiRainContainer,
    onTertiaryContainer = SumiInk,
    background = WashiPaper,
    onBackground = SumiInk,
    surface = WashiSurfaceLow,
    onSurface = SumiInk,
    surfaceVariant = WashiSurfaceHigh,
    onSurfaceVariant = SumiMuted,
    surfaceContainerLowest = WashiPaper,
    surfaceContainerLow = WashiSurfaceLow,
    surfaceContainer = WashiSurface,
    surfaceContainerHigh = WashiSurfaceHigh,
    surfaceContainerHighest = WashiOutline,
    outline = WashiOutline,
    outlineVariant = WashiSurfaceHigh
)

val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun KazeStudioTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = StudioShapes,
        content = content
    )
}
