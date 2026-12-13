package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val VSeeDarkColorScheme = darkColorScheme(
    primary = TraktViolet,
    onPrimary = Color.White,
    primaryContainer = TraktVioletContainer,
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = MetallicSilverAccent,
    onSecondary = Color(0xFF072320),
    secondaryContainer = VSeeSecondaryContainer,
    onSecondaryContainer = VSeeOnSecondaryContainer,
    tertiary = EmeraldWatched,
    onTertiary = Color(0xFF002418),
    background = MetallicSlateCanvas,
    onBackground = TextPrimaryDark,
    surface = MetallicSlateSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = MetallicSilverPill,
    onSurfaceVariant = TextSecondaryDark,
    outline = MetallicSilverBorder,
    outlineVariant = Color(0x22CBD5E1),
    error = CoralError,
    onError = Color(0xFF33000B)
)

private val LightColorScheme = lightColorScheme(
    primary = DaylightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = DaylightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = DaylightBg,
    onBackground = TextPrimaryLight,
    surface = DaylightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = BorderSubtleLight,
    error = Color(0xFFDC2626),
    onError = Color.White
)

val VSeeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun VSeeTrakrTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) VSeeDarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = VSeeTypography,
        shapes = VSeeShapes,
        content = content
    )
}
