package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LexSnapLightColorScheme = lightColorScheme(
    primary = SereneBlue,
    onPrimary = PureWhite,
    primaryContainer = SereneBlueSoft,
    onPrimaryContainer = DeepSereneInk,
    secondary = InkSecondary,
    onSecondary = PureWhite,
    secondaryContainer = IceSurface,
    onSecondaryContainer = InkPrimary,
    tertiary = GradeEasyTeal,
    onTertiary = PureWhite,
    tertiaryContainer = GradeEasySoft,
    onTertiaryContainer = InkPrimary,
    background = PureWhite,
    onBackground = InkPrimary,
    surface = PureWhite,
    onSurface = InkPrimary,
    surfaceVariant = IceSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = IceSurfaceLow,
    surfaceContainer = IceSurface,
    surfaceContainerHigh = IceSurfaceHigh,
    outline = HairlineOutlineStrong,
    outlineVariant = HairlineOutline,
    error = GradeAgainRose,
    onError = PureWhite,
    errorContainer = GradeAgainSoft,
    onErrorContainer = GradeAgainRose
)

val LexSnapShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LexSnapTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LexSnapLightColorScheme,
        typography = LexSnapTypography,
        shapes = LexSnapShapes,
        content = content
    )
}
