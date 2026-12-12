package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

private val HudDarkColorScheme = darkColorScheme(
    primary = HudCyan,
    onPrimary = HudOnCyan,
    primaryContainer = HudCyanContainer,
    onPrimaryContainer = HudOnCyanContainer,
    secondary = HudTeal,
    onSecondary = HudObsidian,
    secondaryContainer = HudTealContainer,
    onSecondaryContainer = HudOnTealContainer,
    tertiary = HudAmber,
    onTertiary = HudObsidian,
    tertiaryContainer = HudAmberContainer,
    onTertiaryContainer = Color(0xFFFFE082),
    error = HudCrimson,
    onError = Color.White,
    errorContainer = HudCrimsonContainer,
    onErrorContainer = Color(0xFFFFB3C1),
    background = HudObsidian,
    onBackground = HudTextPrimary,
    surface = HudSurface,
    onSurface = HudTextPrimary,
    surfaceVariant = HudSurfaceElevated,
    onSurfaceVariant = HudTextSecondary,
    outline = HudOutline,
    outlineVariant = HudOutlineStrong,
)

private val HudLightColorScheme = lightColorScheme(
    primary = LightCyanPrimary,
    onPrimary = Color.White,
    primaryContainer = LightCyanContainer,
    onPrimaryContainer = LightOnCyanContainer,
    secondary = LightTealSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC2F5E9),
    onSecondaryContainer = Color(0xFF00201A),
    tertiary = Color(0xFFB26A00),
    onTertiary = Color.White,
    error = Color(0xFFC62840),
    onError = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightOutline,
    outlineVariant = LightCyanPrimary,
)

val HudShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun MikeVaultTheme(
    darkTheme: Boolean = true,
    textScale: Float = 1.0f,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) HudDarkColorScheme else HudLightColorScheme
    val currentDensity = LocalDensity.current
    val scaledDensity = Density(
        density = currentDensity.density,
        fontScale = (currentDensity.fontScale * textScale).coerceIn(0.8f, 2.0f),
    )

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HudTypography,
            shapes = HudShapes,
            content = content,
        )
    }
}
